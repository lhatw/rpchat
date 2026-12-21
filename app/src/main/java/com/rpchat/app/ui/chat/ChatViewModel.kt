package com.rpchat.app.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.CharacterEntity
import com.rpchat.app.data.db.MemoryEntity
import com.rpchat.app.data.db.MessageEntity
import com.rpchat.app.data.db.SessionEntity
import com.rpchat.app.data.db.SummaryEntity
import com.rpchat.app.data.model.ApiProfile
import com.rpchat.app.data.model.ChatMessage
import com.rpchat.app.data.model.MessageRole
import com.rpchat.app.data.model.ContextBreakdown
import com.rpchat.app.data.model.ToolChatMessage
import com.rpchat.app.domain.CharacterState
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ChatViewModel(
    private val container: AppContainer,
    private val sessionId: Long
) : ViewModel() {

    private val db = container.database
    private var generateJob: Job? = null
    private var summarizeRunning = false
    private val stateExtractMutex = Mutex()

    val session: StateFlow<SessionEntity?> = db.sessionDao().getByIdFlow(sessionId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val character: StateFlow<CharacterEntity?> = session.flatMapLatest { s ->
        if (s == null) flowOf(null) else db.characterDao().getByIdFlow(s.characterId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val messages: StateFlow<List<MessageEntity>> = db.messageDao().getBySession(sessionId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _generating = MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    private val _error = Channel<String>(Channel.BUFFERED)
    val error = _error.receiveAsFlow()

    private val _debugPrompt = MutableStateFlow("")
    val debugPrompt: StateFlow<String> = _debugPrompt.asStateFlow()

    private val _contextBreakdown = MutableStateFlow(ContextBreakdown())
    val contextBreakdown: StateFlow<ContextBreakdown> = _contextBreakdown.asStateFlow()

    /** 当前实际使用的检索方式描述（显示给用户） */
    private val _retrievalUsed = MutableStateFlow("未启用")
    val retrievalUsed: StateFlow<String> = _retrievalUsed.asStateFlow()

    /** 记忆助手是否正在总结（防止连点重复提交） */
    private val _summarizing = MutableStateFlow(false)
    val summarizing: StateFlow<Boolean> = _summarizing.asStateFlow()

    /** 更新上下文策略/预算/工具开关 */
    fun updateContextTools(strategy: Int, budget: Int, tools: Boolean) = viewModelScope.launch {
        db.sessionDao().updateContextTools(sessionId, strategy, budget, tools, System.currentTimeMillis())
    }

    /** 更新各功能专用 API 配置与检索方式 */
    fun setFunctionProfiles(
        memoryId: String?, embeddingId: String?, ttsId: String?, imageId: String?, mode: Int
    ) = viewModelScope.launch {
        db.sessionDao().setFunctionProfiles(sessionId, memoryId, embeddingId, ttsId, imageId, mode)
    }

    /** 角色状态面板：开关与字段定义（字段减少/改名时自动清理无效状态值） */
    fun setStateConfig(enabled: Boolean, schema: String) = viewModelScope.launch {
        val current = db.sessionDao().getById(sessionId)
        if (!current?.stateJson.isNullOrBlank()) {
            val cleaned = CharacterState.merge(current!!.stateJson, com.google.gson.JsonObject(), CharacterState.fields(schema))
            db.sessionDao().setStateJson(sessionId, cleaned)
        }
        db.sessionDao().updateStateConfig(sessionId, enabled, schema)
    }

    /** 清空当前状态值（保留字段定义与开关） */
    fun clearState() = viewModelScope.launch {
        db.sessionDao().setStateJson(sessionId, "")
    }

    /** 发送用户输入并生成 AI 回复（支持斜杠指令） */
    fun send(text: String) {
        val content = text.trim()
        if (content.isEmpty()) return
        if (_generating.value) {
            if (content.startsWith("/")) {
                viewModelScope.launch { _error.send("正在生成中，请先停止后再执行指令") }
            }
            return
        }

        when {
            content.startsWith("/记忆 ") -> {
                askMemoryInChat(content.removePrefix("/记忆 ").trim())
                return
            }
            content == "/记忆" -> {
                viewModelScope.launch { _error.send("用法：/记忆 你的问题") }
                return
            }
            content == "/清空" -> {
                viewModelScope.launch {
                    val ok = clearAllMessagesInternal()
                    if (ok) _error.send("已清空当前会话的聊天记录（保留开场白）")
                    else _error.send("正在生成中，请先停止后再清空")
                }
                return
            }
            content == "/重生成" -> {
                regenerate()
                return
            }
            content == "/帮助" -> {
                viewModelScope.launch {
                    val help = Commands.ALL.joinToString("\n") { "${it.usage}  —  ${it.description}" }
                    db.messageDao().insert(
                        MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = "可用指令：\n$help")
                    )
                    touchSession()
                }
                return
            }
        }

        viewModelScope.launch {
            db.messageDao().insert(MessageEntity(sessionId = sessionId, role = MessageRole.USER, content = content))
            touchSession()
            generate()
        }
    }

    /** 对话内记忆提问：使用会话记忆助手 API 配置 + 按检索方式召回记忆，结果作为消息插入会话 */
    private fun askMemoryInChat(question: String) {
        if (question.isBlank()) return
        viewModelScope.launch {
            db.messageDao().insert(MessageEntity(sessionId = sessionId, role = MessageRole.USER, content = "/记忆 $question"))
            _generating.value = true
            _streamingText.value = ""
            try {
                val s = session.value
                val allState = container.apiConfigRepo.state.first()
                // 优先使用会话指定的记忆助手 API 配置
                val profile = s?.memoryProfileId?.let { id -> allState.profiles.firstOrNull { it.id == id } }
                    ?: allState.activeProfile
                if (profile == null) {
                    _error.send("请先在「配置」页添加并启用 API 配置")
                    return@launch
                }
                val char = character.value
                val entries = if (char != null) db.memoryDao().getForChatOnce(char.id, sessionId) else emptyList()
                val (rag, _) = buildRag(s, entries, question)
                val contextText = buildString {
                    append("你是角色的记忆助手。以下是已知记忆，请严格依据它们回答问题；没有相关信息就如实说明。\n")
                    if (!char?.memoryDoc.isNullOrBlank()) {
                        append("\n【角色记忆文档】\n").append(char!!.memoryDoc)
                    }
                    if (!s?.sessionMemoryDoc.isNullOrBlank()) {
                        append("\n【会话记忆文档】\n").append(s!!.sessionMemoryDoc)
                    }
                    if (rag.isNotBlank()) append("\n").append(rag)
                }
                val result = container.modelGateway.askOnce(profile, contextText, question)
                val answer = result.error ?: result.content
                db.messageDao().insert(MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = answer))
                touchSession()
            } finally {
                _generating.value = false
            }
        }
    }

    /** 重新生成最后一条 AI 回复（仅当最后一条确实是 AI 回复时才删除，避免误删更早的正常回复） */
    fun regenerate() {
        if (_generating.value) return
        viewModelScope.launch {
            val msgs = db.messageDao().getBySessionOnce(sessionId)
            val last = msgs.lastOrNull()
            if (last != null && last.role == MessageRole.ASSISTANT) {
                db.messageDao().delete(last)
                onMessagesRemoved(last.id)
            }
            generate()
        }
    }

    /** 编辑某条消息并从此重发 */
    fun editAndResend(messageId: Long, newContent: String) {
        if (_generating.value) return
        if (newContent.isBlank()) return
        viewModelScope.launch {
            val msgs = db.messageDao().getBySessionOnce(sessionId)
            val index = msgs.indexOfFirst { it.id == messageId }
            if (index < 0) return@launch
            msgs.drop(index).forEach { db.messageDao().delete(it) }
            onMessagesRemoved(messageId)
            db.messageDao().insert(MessageEntity(sessionId = sessionId, role = MessageRole.USER, content = newContent.trim()))
            touchSession()
            generate()
        }
    }

    /** 停止生成：取消协程，由 generateStream/工具循环的收尾逻辑保存已生成内容并复位状态 */
    fun stop() {
        val job = generateJob
        if (job != null && job.isActive) {
            job.cancel()
        } else {
            _generating.value = false
            _streamingText.value = ""
        }
    }

    fun clearAllMessages() = viewModelScope.launch {
        if (!clearAllMessagesInternal()) _error.send("正在生成中，请先停止后再清空")
    }

    private suspend fun clearAllMessagesInternal(): Boolean {
        if (_generating.value) return false
        db.messageDao().deleteBySession(sessionId)
        // 清空后旧摘要/总结节点/角色状态必须失效，否则 AI 仍会“记得”已清空的内容
        db.summaryDao().deleteBySession(sessionId)
        db.sessionDao().setLastSummaryMsgId(sessionId, 0)
        db.sessionDao().setStateJson(sessionId, "")
        // 保留角色开场白作为第一条 AI 消息
        val char = character.value
        if (!char?.opening.isNullOrBlank()) {
            db.messageDao().insert(
                MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = char.opening)
            )
        }
        return true
    }

    fun updateSessionMeta(title: String, note: String) = viewModelScope.launch {
        db.sessionDao().updateMeta(sessionId, title, note, System.currentTimeMillis())
    }

    /** 会话级设置保存 */
    fun updateSessionConfig(
        enabled: Boolean, profileId: String?, model: String?,
        temperature: Float?, topP: Float?, maxTokens: Int?, contextMessages: Int?,
        memoryDoc: String, ragEnabled: Boolean, ragTopK: Int
    ) = viewModelScope.launch {
        db.sessionDao().updateSessionConfig(
            sessionId, enabled, profileId, model, temperature, topP, maxTokens,
            contextMessages, memoryDoc, ragEnabled, ragTopK, System.currentTimeMillis()
        )
    }

    /** 解析本会话实际使用的 API 配置：会话覆盖 > 全局默认（覆盖配置被删时回退全局默认） */
    private suspend fun resolveProfile(s: SessionEntity?): ApiProfile? {
        val allState = container.apiConfigRepo.state.first()
        if (s == null || !s.useSessionOverride) return allState.activeProfile

        val base: ApiProfile = (if (!s.overrideProfileId.isNullOrBlank()) {
            allState.profiles.firstOrNull { it.id == s.overrideProfileId }
        } else {
            null
        }) ?: allState.activeProfile ?: return null

        // 会话级参数覆盖
        return base.copy(
            model = s.overrideModel?.takeIf { it.isNotBlank() } ?: base.model,
            temperature = s.temperature ?: base.temperature,
            topP = s.topP ?: base.topP,
            maxTokens = s.maxTokens ?: base.maxTokens,
            contextMessages = s.contextMessages ?: base.contextMessages
        )
    }

    /**
     * 按会话的检索方式召回记忆：
     * - mode 0 自动：有向量配置用向量，否则本地
     * - mode 1 本地字符；mode 2 向量 API（未配置则回退本地）
     * 返回 (注入 system prompt 的召回文本, 实际使用方式描述)
     */
    private suspend fun buildRag(s: SessionEntity?, entries: List<MemoryEntity>, query: String): Pair<String, String> {
        if (entries.isEmpty()) return "" to "已启用（无记忆条目）"
        if (query.isBlank()) return "" to "已启用（无可用查询）"
        val topK = (s?.ragTopK ?: 3).coerceAtLeast(1)
        val mode = s?.retrievalMode ?: 0
        val allState = container.apiConfigRepo.state.first()
        val sessionVector = s?.embeddingProfileId?.let { id -> allState.profiles.firstOrNull { it.id == id } }
        val vectorProfile = sessionVector ?: container.embeddingRepo.findEmbeddingProfile()
        val useVector = when (mode) {
            1 -> false
            2 -> true
            else -> vectorProfile != null
        }
        if (useVector && vectorProfile != null) {
            val vecs = container.embeddingRepo.ensureVectors(entries, vectorProfile)
            val qv = container.embeddingRepo.embedQuery(query, vectorProfile)
            if (vecs.isSuccess && qv.isSuccess && qv.getOrThrow().isNotEmpty()) {
                val scored = container.memoryRetriever.retrieveByVectors(entries, vecs.getOrThrow(), qv.getOrThrow(), topK)
                val text = if (scored.isNotEmpty()) container.memoryRetriever.formatForPrompt(scored) else ""
                // 向量调用成功但无得分>0 的条目属于正常结果，不再误报为“向量不可用”
                return text to "向量API（${vectorProfile.name}）"
            }
            // 向量调用失败才回退本地
            val local = container.memoryRetriever.retrieve(entries, query, topK)
            val text = if (local.isNotEmpty()) container.memoryRetriever.formatForPrompt(local) else ""
            return text to "本地字符（向量调用失败，已回退）"
        }
        val local = container.memoryRetriever.retrieve(entries, query, topK)
        val text = if (local.isNotEmpty()) container.memoryRetriever.formatForPrompt(local) else ""
        val label = if (mode == 2) "向量API（未配置，已回退本地）" else "本地字符"
        return text to label
    }

    private suspend fun generate() {
        val char = character.value ?: run {
            _error.send("角色不存在")
            return
        }
        val s = session.value
        var profile = resolveProfile(s)
        if (profile == null) {
            _error.send("请先在「配置」页添加并启用 API 配置")
            return
        }
        // 会话手动参数只在开启“启用会话级设置”时生效
        val sessTemp = if (s?.useSessionOverride == true) s.temperature else null
        val sessTopP = if (s?.useSessionOverride == true) s.topP else null
        val sessMaxTokens = if (s?.useSessionOverride == true) s.maxTokens else null
        // 酒馆预设：会话>角色>全局 逐字段合并，会话手动参数 > 预设 > 配置默认
        val preset = container.presetRepo.resolve(char.id, sessionId)
        profile = profile.copy(
            temperature = sessTemp ?: preset.temperature ?: profile.temperature,
            topP = sessTopP ?: preset.topP ?: profile.topP,
            maxTokens = sessMaxTokens ?: preset.maxTokens ?: profile.maxTokens,
            topK = preset.topK,
            presencePenalty = preset.presencePenalty,
            frequencyPenalty = preset.frequencyPenalty,
            repetitionPenalty = preset.repetitionPenalty
        )
        val historyEntities = db.messageDao().getBySessionOnce(sessionId)
        val settings = container.settingsRepo.settings.first()
        val userName = settings.userName
        val memoryEntries = db.memoryDao().getForChatOnce(char.id, sessionId)

        // RAG：按会话检索方式（自动/本地/向量）召回
        var ragText = ""
        if (s?.ragEnabled == true) {
            val lastUser = historyEntities.lastOrNull { it.role == MessageRole.USER }?.content.orEmpty()
            val (text, label) = buildRag(s, memoryEntries, lastUser)
            ragText = text
            _retrievalUsed.value = label
        } else {
            _retrievalUsed.value = "未启用"
        }

        val systemPrompt = container.promptBuilder.buildSystemPrompt(
            character = char,
            userName = userName,
            sessionNote = s?.note ?: "",
            sessionMemoryDoc = s?.sessionMemoryDoc ?: "",
            memoryEntries = memoryEntries,
            ragText = ragText,
            presetPrompt = preset.promptTemplate,
            statePrompt = if (s?.stateEnabled == true) {
                CharacterState.buildPrompt(CharacterState.fields(s.stateSchema), s.stateJson)
            } else ""
        )
        val memoryTokensText = buildString {
            if (char.memoryDoc.isNotBlank()) append(char.memoryDoc)
            if (!s?.sessionMemoryDoc.isNullOrBlank()) append("\n\n").append(s!!.sessionMemoryDoc)
            if (memoryEntries.isNotEmpty()) append("\n\n").append(container.promptBuilder.formatEntries(memoryEntries))
        }

        // 技能清单（渐进式披露）
        val skillsText = if (s?.toolsEnabled == true && settings.toolsEnabled) {
            val enabled = db.skillDao().getEnabledOnce()
            com.rpchat.app.domain.SkillManager.buildSkillsPrompt(enabled)
        } else ""

        val strategy = s?.contextStrategy ?: 0
        val budget = (s?.tokenBudget?.takeIf { it > 0 } ?: settings.tokenBudget).coerceAtLeast(1024)

        // 分层摘要：先生成 level0 分块摘要，积累足够多后合并为 level1 汇总
        if (strategy == 1) {
            val before = db.summaryDao().getBySessionOnce(sessionId)
            if (container.contextManager.needsSummary(historyEntities, before, 12)) {
                generateLevel0Summary(profile, char.name, historyEntities, before)
            }
            val after = db.summaryDao().getBySessionOnce(sessionId)
            if (container.contextManager.needsRollup(after, 4)) {
                generateLevel1Rollup(profile, char.name, after)
            }
        }
        val summaries = db.summaryDao().getBySessionOnce(sessionId)
        val organized = container.contextManager.organize(
            systemPrompt = systemPrompt,
            skillsText = skillsText,
            ragText = ragText,
            history = historyEntities,
            summaries = summaries,
            strategy = strategy,
            budget = budget,
            // 回复预留最多占预算的一半，避免 max_tokens 过大时把可用上下文压到 512
            reserveForReply = (profile.maxTokens / 2).coerceAtMost(budget / 2),
            recentRounds = (profile.contextMessages / 2).coerceAtLeast(1),
            memoryText = memoryTokensText
        )
        _contextBreakdown.value = organized.breakdown

        val toolsOn = s?.toolsEnabled == true && settings.toolsEnabled
        if (toolsOn) {
            generateWithTools(profile, char.name, organized.messages, s)
        } else {
            generateStream(profile, organized.messages)
        }
    }

    /**
     * 解析模型回复末尾的 <state>{...}</state> 状态块：
     * 标签及其中 JSON 从正文剥离（不展示/不落库），字段值合并进会话当前状态并持久化。
     * 未开启状态面板时原样返回；若模型未按格式输出状态块，则不阻塞消息，后台用一次轻量提取调用补录状态。
     */
    private suspend fun applyStateUpdate(raw: String, profile: ApiProfile): String {
        val s = db.sessionDao().getById(sessionId) ?: return raw
        if (!s.stateEnabled) return raw
        val fields = CharacterState.fields(s.stateSchema)
        val (clean, updates) = CharacterState.parseBlock(raw, fields)
        if (updates != null) {
            persistStateUpdate(s, fields, updates)
        } else if (clean.isNotBlank()) {
            // 模型没按格式附带状态块（例如被角色卡/自带提示词的输出格式带偏）：后台自动提取
            viewModelScope.launch {
                extractStateFromReply(s.stateSchema, clean, profile)
            }
        }
        return clean
    }

    private suspend fun persistStateUpdate(s: SessionEntity, fields: List<String>, updates: com.google.gson.JsonObject) {
        // 模型实际输出的状态字段若不在定义里，自动追加到字段定义中，避免解析出来却展示不了
        val newKeys = updates.keySet().filter { key -> fields.none { it.equals(key, ignoreCase = true) } }
            .filter { it.isNotBlank() && it.length <= 12 }
            .take(8)
        val effectiveFields = fields + newKeys
        if (newKeys.isNotEmpty()) {
            db.sessionDao().updateStateConfig(sessionId, s.stateEnabled, CharacterState.encodeFields(effectiveFields))
        }
        val merged = CharacterState.merge(s.stateJson, updates, effectiveFields)
        if (merged != s.stateJson) db.sessionDao().setStateJson(sessionId, merged)
    }

    /**
     * 兜底状态提取：主回复里没有 <state> 块时，用一次独立的非流式调用让模型只输出状态 JSON。
     * 优先使用会话的「记忆助手 API」，未配置则用当前对话 API；失败/非法内容静默忽略，不影响聊天。
     */
    private suspend fun extractStateFromReply(schema: String, reply: String, chatProfile: ApiProfile) {
        stateExtractMutex.withLock {
            try {
                val latest = db.sessionDao().getById(sessionId) ?: return
                if (!latest.stateEnabled) return
                val fields = CharacterState.fields(schema)
                val allState = container.apiConfigRepo.state.first()
                val extractProfile = latest.memoryProfileId
                    ?.let { id -> allState.profiles.firstOrNull { it.id == id } }
                    ?: chatProfile
                val sys = "你是角色扮演对话的状态提取助手。只输出一个 JSON 对象，不要输出解释、标点或代码块。"
                val question = buildString {
                    appendLine("需要提取的状态字段：${fields.joinToString("、")}")
                    appendLine("当前已记录的状态：${latest.stateJson.ifBlank { "{}" }}")
                    appendLine("请从下面这段角色回复中提取这些字段的最新值；回复里没提到或没有变化的字段可以省略，数值字段直接输出数字。")
                    appendLine("只输出 JSON 对象，键名必须是：${fields.joinToString("、")}")
                    appendLine("角色回复：")
                    append(reply.take(6000))
                }
                val result = container.modelGateway.askOnce(
                    extractProfile.copy(
                        temperature = 0.2f,
                        maxTokens = extractProfile.maxTokens.coerceIn(64, 800)
                    ),
                    sys,
                    question
                )
                if (result.error != null || result.content.isBlank()) return
                val updates = CharacterState.extractStateJson(result.content, fields) ?: return
                val fresh = db.sessionDao().getById(sessionId) ?: return
                if (!fresh.stateEnabled) return
                persistStateUpdate(fresh, CharacterState.fields(fresh.stateSchema).ifEmpty { fields }, updates)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 静默失败，不影响正常聊天
            }
        }
    }

    /** 普通流式生成 */
    private fun generateStream(profile: ApiProfile, requestMessages: List<ChatMessage>) {
        _debugPrompt.value = debugDump(profile.model, requestMessages)
        _streamingText.value = ""
        _generating.value = true
        val sb = StringBuilder()
        var failed = false
        generateJob = viewModelScope.launch {
            try {
                container.modelGateway.chatStream(profile, requestMessages)
                    .collect { result ->
                        if (result.error != null) {
                            failed = true
                            _error.trySend(result.error)
                        } else {
                            sb.append(result.content)
                            _streamingText.value = sb.toString()
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } finally {
                // 取消后仍需落库已生成内容，必须在 NonCancellable 中执行挂起操作
                withContext(NonCancellable) {
                    if (!failed && sb.isNotBlank()) {
                        // 状态面板：剥离 <state> 块并更新会话状态后再落库
                        val clean = applyStateUpdate(sb.toString(), profile)
                        if (clean.isNotBlank()) {
                            db.messageDao().insert(
                                MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = clean)
                            )
                            touchSession()
                        }
                    }
                    _streamingText.value = ""
                    _generating.value = false
                }
            }
        }
    }

    /** 工具调用多轮循环（非流式，逐轮执行 tool_calls） */
    private fun generateWithTools(profile: ApiProfile, charName: String, requestMessages: List<ChatMessage>, s: SessionEntity?) {
        _debugPrompt.value = debugDump(profile.model, requestMessages)
        _generating.value = true
        _streamingText.value = ""
        val cid = s?.characterId ?: 0L
        generateJob = viewModelScope.launch {
            try {
                val registry = container.toolRegistry
                val tools = registry.toOpenAITools()
                val msgs = requestMessages.map { m ->
                    ToolChatMessage(role = m.role.name.lowercase(), content = m.content)
                }.toMutableList()

                var finalAnswer = ""
                var errorMsg: String? = null
                var rounds = 0
                val maxRounds = 6
                while (rounds < maxRounds) {
                    rounds++
                    val result = container.modelGateway.chatWithTools(profile, msgs, tools)
                    if (result.error != null) {
                        errorMsg = result.error
                        break
                    }
                    if (result.toolCalls.isEmpty()) {
                        finalAnswer = result.content.orEmpty()
                        break
                    }
                    // 追加 assistant 的 tool_calls 消息
                    msgs += ToolChatMessage(
                        role = "assistant",
                        content = result.content,
                        toolCalls = result.toolCalls.map {
                            ToolChatMessage.ToolCallOut(it.id, it.name, it.argumentsJson)
                        }
                    )
                    // 执行每个工具并追加结果（按次传入角色/会话 id，避免全局状态串会话）
                    result.toolCalls.forEach { call ->
                        val args = runCatching {
                            JsonParser.parseString(call.argumentsJson).asJsonObject
                        }.getOrDefault(com.google.gson.JsonObject())
                        val output = registry.execute(call.name, args, cid, sessionId).take(8000)
                        msgs += ToolChatMessage(role = "tool", content = output, toolCallId = call.id)
                    }
                }
                if (errorMsg != null) {
                    _error.send(errorMsg)
                } else {
                    if (finalAnswer.isBlank() && rounds >= maxRounds) {
                        finalAnswer = "（工具调用达到上限，未产生最终回复）"
                    }
                    if (finalAnswer.isBlank()) {
                        _error.send("模型未返回内容")
                    } else {
                        val clean = applyStateUpdate(finalAnswer, profile)
                        if (clean.isNotBlank()) {
                            db.messageDao().insert(
                                MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = clean)
                            )
                            touchSession()
                        }
                    }
                }
            } finally {
                withContext(NonCancellable) { _generating.value = false }
            }
        }
    }

    /** 生成 level0 分块摘要 */
    private suspend fun generateLevel0Summary(
        profile: ApiProfile,
        charName: String,
        history: List<MessageEntity>,
        summaries: List<SummaryEntity>
    ) {
        val chunk = container.contextManager.nextChunk(history, summaries, 12)
        if (chunk.isEmpty()) return
        val text = chunk.joinToString("\n") { "${it.role}: ${it.content.take(200)}" }
        val prompt = "请把下面这段角色扮演对话压缩成一段客观摘要（第三人称，保留关键事件、人物关系、设定变化），控制在300字内：\n\n$text"
        val result = container.modelGateway.askOnce(profile, "你是剧情摘要助手，与角色「$charName」无关，只做客观总结。", prompt)
        if (result.error == null && result.content.isNotBlank()) {
            db.summaryDao().insert(
                SummaryEntity(
                    sessionId = sessionId,
                    level = 0,
                    startMsgId = chunk.first().id,
                    endMsgId = chunk.last().id,
                    content = result.content,
                    tokenEstimate = container.tokenEstimator.estimate(result.content)
                )
            )
        }
    }

    /** 把若干 level0 摘要汇总为 level1 长程摘要，并清理被覆盖的 level0 摘要 */
    private suspend fun generateLevel1Rollup(
        profile: ApiProfile,
        charName: String,
        summaries: List<SummaryEntity>
    ) {
        val level0 = summaries.filter { it.level == 0 }.sortedBy { it.endMsgId }
        if (level0.size < 2) return
        val existingL1 = summaries.filter { it.level == 1 }
        val text = buildString {
            if (existingL1.isNotEmpty()) {
                appendLine("已有历史汇总：")
                existingL1.forEach { appendLine("- ${it.content}") }
                appendLine()
            }
            appendLine("新增剧情摘要：")
            level0.forEach { appendLine("- ${it.content}") }
        }
        val prompt = "请把下面的剧情摘要进一步汇总为一段更精炼的长期剧情概要（第三人称，保留关键人物、关系、设定、约定与重要事件），控制在500字内：\n\n$text"
        val result = container.modelGateway.askOnce(profile, "你是剧情汇总助手，与角色「$charName」无关，只做客观归纳。", prompt)
        if (result.error == null && result.content.isNotBlank()) {
            db.summaryDao().insert(
                SummaryEntity(
                    sessionId = sessionId,
                    level = 1,
                    startMsgId = level0.first().startMsgId,
                    endMsgId = level0.last().endMsgId,
                    content = result.content,
                    tokenEstimate = container.tokenEstimator.estimate(result.content)
                )
            )
            // 旧的 level0 已被新 level1 覆盖；保留旧 level1 会重复，这里一并清掉旧 level1 后重建单条
            existingL1.forEach { db.summaryDao().delete(it) }
            db.summaryDao().deleteLevel0BySession(sessionId)
        }
    }

    /** 删除单条消息（真删库，AI 后续不会再读到） */
    fun deleteMessage(messageId: Long) = viewModelScope.launch {
        db.messageDao().getById(messageId)?.let { db.messageDao().delete(it) }
        onMessagesRemoved(messageId)
    }

    /** 批量删除消息（多选模式） */
    fun deleteMessages(ids: Set<Long>) = viewModelScope.launch {
        if (ids.isEmpty()) return@launch
        ids.forEach { id -> db.messageDao().getById(id)?.let { db.messageDao().delete(it) } }
        onMessagesRemoved(ids.min())
    }

    /** 续写：删掉该条之后的消息，从该条继续生成新回复 */
    fun continueFrom(messageId: Long) {
        if (_generating.value) return
        viewModelScope.launch {
            val msgs = db.messageDao().getBySessionOnce(sessionId)
            val index = msgs.indexOfFirst { it.id == messageId }
            if (index < 0) return@launch
            val following = msgs.drop(index + 1)
            following.forEach { db.messageDao().delete(it) }
            following.firstOrNull()?.let { onMessagesRemoved(it.id) }
            generate()
        }
    }

    /** 重答：删掉该条 AI 回复及其之后的消息，重新生成 */
    fun regenerateAt(messageId: Long) {
        if (_generating.value) return
        viewModelScope.launch {
            val msgs = db.messageDao().getBySessionOnce(sessionId)
            val index = msgs.indexOfFirst { it.id == messageId }
            if (index < 0) return@launch
            msgs.drop(index).forEach { db.messageDao().delete(it) }
            onMessagesRemoved(messageId)
            generate()
        }
    }

    /** 消息被删除/编辑后：清理覆盖到这些消息的摘要，并把总结节点回退到更早的消息 */
    private suspend fun onMessagesRemoved(fromMsgId: Long) {
        db.summaryDao().deleteFromMsg(sessionId, fromMsgId)
        val s = db.sessionDao().getById(sessionId) ?: return
        if (s.lastSummaryMsgId >= fromMsgId) {
            val prev = db.messageDao().getBySessionOnce(sessionId).lastOrNull { it.id < fromMsgId }?.id ?: 0L
            db.sessionDao().setLastSummaryMsgId(sessionId, prev)
        }
    }

    /** 从某条消息建立分支：新会话复制记忆与全部会话级设置，消息截断到该条 */
    fun createBranch(messageId: Long, onCreated: (Long) -> Unit) = viewModelScope.launch {
        val s = session.value ?: return@launch
        val msgs = db.messageDao().getBySessionOnce(sessionId)
        val index = msgs.indexOfFirst { it.id == messageId }
        if (index < 0) return@launch

        // 新建会话，复制会话级设置与记忆
        val newId = db.sessionDao().insert(
            SessionEntity(
                characterId = s.characterId,
                title = s.title + " · 分支",
                note = s.note,
                sessionMemoryDoc = s.sessionMemoryDoc,
                useSessionOverride = s.useSessionOverride,
                overrideProfileId = s.overrideProfileId,
                overrideModel = s.overrideModel,
                temperature = s.temperature,
                topP = s.topP,
                maxTokens = s.maxTokens,
                contextMessages = s.contextMessages,
                ragEnabled = s.ragEnabled,
                ragTopK = s.ragTopK,
                contextStrategy = s.contextStrategy,
                tokenBudget = s.tokenBudget,
                toolsEnabled = s.toolsEnabled,
                memoryProfileId = s.memoryProfileId,
                embeddingProfileId = s.embeddingProfileId,
                ttsProfileId = s.ttsProfileId,
                imageProfileId = s.imageProfileId,
                retrievalMode = s.retrievalMode,
                lastSummaryMsgId = 0L,
                stateEnabled = s.stateEnabled,
                stateSchema = s.stateSchema,
                stateJson = s.stateJson
            )
        )
        // 复制会话级记忆条目到新会话
        db.memoryDao().getBySession(s.characterId, sessionId).first().forEach { m ->
            db.memoryDao().insert(
                m.copy(id = 0, sessionId = newId, createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())
            )
        }
        // 复制消息到分支点（含该条）
        msgs.take(index + 1).forEach { m ->
            db.messageDao().insert(
                MessageEntity(sessionId = newId, role = m.role, content = m.content, createdAt = m.createdAt)
            )
        }
        onCreated(newId)
    }

    /** 记忆助手（聊天页入口）：增量总结并写入单条会话记忆；失败/空结果不更新节点且不推进节点 */
    fun summarizeInChat(requirement: String, appendToDoc: Boolean, onResult: (String) -> Unit) {
        if (requirement.isBlank() || summarizeRunning) return
        summarizeRunning = true
        _summarizing.value = true
        viewModelScope.launch {
            try {
                val s = session.value ?: return@launch
                val allState = container.apiConfigRepo.state.first()
                val profile = s.memoryProfileId?.let { id -> allState.profiles.firstOrNull { it.id == id } }
                    ?: allState.activeProfile
                if (profile == null) {
                    onResult("请先在「配置」页添加并启用 API 配置")
                    return@launch
                }
                val newMessages = db.messageDao().getAfterOnce(sessionId, s.lastSummaryMsgId)
                    .filter { it.role != MessageRole.SYSTEM }
                if (newMessages.isEmpty()) {
                    onResult("自上次总结以来没有新消息")
                    return@launch
                }
                val char = character.value
                val existing = db.memoryDao().getForChatOnce(char?.id ?: 0L, sessionId)
                    .joinToString("\n") { "- ${it.content}" }
                val system = "你是记忆整理助手。根据用户要求，从对话中提炼需长期记住的事实。每行一条，不要编号和解释，只输出确实提及的内容。"
                val user = buildString {
                    appendLine("【要求】\n$requirement")
                    appendLine("\n【本次待总结的新对话】\n" + newMessages.joinToString("\n") { "${it.role}: ${it.content.take(300)}" })
                    appendLine("\n【已有记忆（避免重复）】\n$existing")
                }
                val result = container.modelGateway.askOnce(profile, system, user)
                if (result.error != null) {
                    onResult("${result.error}（节点未更新）")
                    return@launch
                }
                val invalidMarkers = listOf("模型未返回内容", "无有效记忆", "没有需要记忆", "无新记忆", "暂无")
                val lines = result.content.lines()
                    .map { it.trim().removePrefix("- ").removePrefix("* ").trim() }
                    .filter { it.length >= 2 && invalidMarkers.none { marker -> it.contains(marker) } }
                if (lines.isEmpty()) {
                    onResult("模型未返回有效记忆内容，节点未更新")
                    return@launch
                }
                val merged = lines.joinToString("\n") { "· $it" }
                db.memoryDao().insert(
                    MemoryEntity(
                        characterId = char?.id ?: 0L,
                        sessionId = sessionId,
                        content = merged,
                        category = "助手总结"
                    )
                )
                db.sessionDao().setLastSummaryMsgId(sessionId, newMessages.last().id)
                if (appendToDoc && char != null) {
                    val updated = char.memoryDoc.trim() + "\n\n【助手总结】\n$merged"
                    db.characterDao().update(char.copy(memoryDoc = updated, updatedAt = System.currentTimeMillis()))
                }
                onResult("已生成 ${lines.size} 条记忆并保存到会话记忆")
            } finally {
                summarizeRunning = false
                _summarizing.value = false
            }
        }
    }

    private suspend fun touchSession() {
        db.sessionDao().getById(sessionId)?.let {
            db.sessionDao().update(it.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    private fun debugDump(model: String, messages: List<ChatMessage>): String = buildString {
        appendLine("模型：$model")
        appendLine("——— system prompt ———")
        messages.filter { it.role == MessageRole.SYSTEM }.forEach { appendLine(it.content) }
        appendLine("——— context（${messages.count { it.role != MessageRole.SYSTEM }} 条）———")
        messages.filter { it.role != MessageRole.SYSTEM }.forEach {
            appendLine("[${it.role}] ${it.content.take(120)}")
        }
    }

    class Factory(private val container: AppContainer, private val sessionId: Long) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
            ChatViewModel(container, sessionId) as T
    }
}
