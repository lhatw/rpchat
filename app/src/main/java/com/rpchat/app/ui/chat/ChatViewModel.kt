package com.rpchat.app.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.CharacterEntity
import com.rpchat.app.data.db.MessageEntity
import com.rpchat.app.data.db.SessionEntity
import com.rpchat.app.data.model.ApiProfile
import com.rpchat.app.data.model.ChatMessage
import com.rpchat.app.data.model.MessageRole
import com.rpchat.app.data.model.ContextBreakdown
import com.rpchat.app.data.model.ToolChatMessage
import com.google.gson.JsonParser
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ChatViewModel(
    private val container: AppContainer,
    private val sessionId: Long
) : ViewModel() {

    private val db = container.database
    private var generateJob: Job? = null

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

    /** 发送用户输入并生成 AI 回复（支持斜杠指令） */
    fun send(text: String) {
        val content = text.trim()
        if (content.isEmpty() || _generating.value) return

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
                clearAllMessages()
                viewModelScope.launch { _error.send("已清空当前会话的聊天记录") }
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

    /** 对话内记忆提问：检索记忆 + 模型问答，结果作为消息插入会话 */
    private fun askMemoryInChat(question: String) {
        if (question.isBlank()) return
        viewModelScope.launch {
            db.messageDao().insert(MessageEntity(sessionId = sessionId, role = MessageRole.USER, content = "/记忆 $question"))
            _generating.value = true
            _streamingText.value = ""
            val profile = resolveProfile(session.value)
            if (profile == null) {
                _error.send("请先在「配置」页添加并启用 API 配置")
                _generating.value = false
                return@launch
            }
            val char = character.value
            val entries = if (char != null) db.memoryDao().getForChatOnce(char.id, sessionId) else emptyList()
            val scored = container.memoryRetriever.retrieve(entries, question, 6)
            val contextText = buildString {
                append("你是角色的记忆助手。以下是已知记忆，请严格依据它们回答问题；没有相关信息就如实说明。\n")
                if (scored.isNotEmpty()) append("\n").append(container.memoryRetriever.formatForPrompt(scored))
            }
            val result = container.modelGateway.askOnce(profile, contextText, question)
            val answer = result.error ?: result.content
            db.messageDao().insert(MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = answer))
            touchSession()
            _generating.value = false
        }
    }

    /** 重新生成最后一条 AI 回复 */
    fun regenerate() {
        if (_generating.value) return
        viewModelScope.launch {
            val msgs = db.messageDao().getBySessionOnce(sessionId)
            msgs.lastOrNull { it.role == MessageRole.ASSISTANT }?.let { db.messageDao().delete(it) }
            generate()
        }
    }

    /** 编辑某条消息并从此重发 */
    fun editAndResend(messageId: Long, newContent: String) {
        if (_generating.value) return
        viewModelScope.launch {
            val msgs = db.messageDao().getBySessionOnce(sessionId)
            val index = msgs.indexOfFirst { it.id == messageId }
            if (index < 0) return@launch
            msgs.drop(index).forEach { db.messageDao().delete(it) }
            db.messageDao().insert(MessageEntity(sessionId = sessionId, role = MessageRole.USER, content = newContent))
            touchSession()
            generate()
        }
    }

    fun stop() {
        generateJob?.cancel()
        viewModelScope.launch {
            val text = _streamingText.value
            if (text.isNotBlank()) {
                db.messageDao().insert(MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = text))
            }
            _streamingText.value = ""
            _generating.value = false
        }
    }

    fun clearAllMessages() = viewModelScope.launch {
        if (_generating.value) return@launch
        db.messageDao().deleteBySession(sessionId)
        // 保留角色开场白作为第一条 AI 消息
        val char = character.value
        if (!char?.opening.isNullOrBlank()) {
            db.messageDao().insert(
                MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = char.opening)
            )
        }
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

    /** 解析本会话实际使用的 API 配置：会话覆盖 > 全局默认 */
    private suspend fun resolveProfile(s: SessionEntity?): ApiProfile? {
        val allState = container.apiConfigRepo.state.first()
        if (s == null || !s.useSessionOverride) return allState.activeProfile

        val base: ApiProfile = (if (!s.overrideProfileId.isNullOrBlank()) {
            allState.profiles.firstOrNull { it.id == s.overrideProfileId }
        } else {
            allState.activeProfile
        }) ?: return null

        // 会话级参数覆盖
        return base.copy(
            model = s.overrideModel?.takeIf { it.isNotBlank() } ?: base.model,
            temperature = s.temperature ?: base.temperature,
            topP = s.topP ?: base.topP,
            maxTokens = s.maxTokens ?: base.maxTokens,
            contextMessages = s.contextMessages ?: base.contextMessages
        )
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
        // 酒馆预设：会话>角色>全局 逐字段合并，会话手动参数 > 预设 > 配置默认
        val preset = container.presetRepo.resolve(char.id, sessionId)
        profile = profile.copy(
            temperature = s?.temperature ?: preset.temperature ?: profile.temperature,
            topP = s?.topP ?: preset.topP ?: profile.topP,
            maxTokens = s?.maxTokens ?: preset.maxTokens ?: profile.maxTokens,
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
            val mode = s.retrievalMode
            val allState = container.apiConfigRepo.state.first()
            val sessionVectorProfile = s.embeddingProfileId?.let { id -> allState.profiles.firstOrNull { it.id == id } }
            val vectorProfile = sessionVectorProfile ?: container.embeddingRepo.findEmbeddingProfile()

            val useVector = when (mode) {
                1 -> false
                2 -> true
                else -> vectorProfile != null
            }
            if (useVector && vectorProfile != null) {
                val vecs = container.embeddingRepo.ensureVectors(memoryEntries, vectorProfile)
                val qv = container.embeddingRepo.embedQuery(lastUser, vectorProfile)
                val scored = if (vecs.isSuccess && qv.isSuccess && qv.getOrThrow().isNotEmpty()) {
                    container.memoryRetriever.retrieveByVectors(memoryEntries, vecs.getOrThrow(), qv.getOrThrow(), s.ragTopK)
                } else emptyList()
                if (scored.isNotEmpty()) {
                    ragText = container.memoryRetriever.formatForPrompt(scored)
                    _retrievalUsed.value = "向量API（${vectorProfile.name}）"
                } else {
                    // 向量失败回退本地
                    val local = container.memoryRetriever.retrieve(memoryEntries, lastUser, s.ragTopK)
                    if (local.isNotEmpty()) ragText = container.memoryRetriever.formatForPrompt(local)
                    _retrievalUsed.value = "本地字符（向量不可用，已回退）"
                }
            } else {
                val local = container.memoryRetriever.retrieve(memoryEntries, lastUser, s.ragTopK)
                if (local.isNotEmpty()) ragText = container.memoryRetriever.formatForPrompt(local)
                _retrievalUsed.value = if (mode == 2) "向量API（未配置，已回退本地）" else "本地字符"
            }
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
            presetPrompt = preset.promptTemplate
        )

        // 技能清单（渐进式披露）
        val skillsText = if (s?.toolsEnabled == true && settings.toolsEnabled) {
            val enabled = db.skillDao().getEnabledOnce()
            com.rpchat.app.domain.SkillManager.buildSkillsPrompt(enabled)
        } else ""

        val strategy = s?.contextStrategy ?: 0
        val budget = (s?.tokenBudget?.takeIf { it > 0 } ?: settings.tokenBudget).coerceAtLeast(1024)
        val summaries = db.summaryDao().getBySessionOnce(sessionId)

        // 分层摘要：若开启且需要，先生成 level0 摘要（不阻塞太久，用 askOnce）
        if (strategy == 1 && container.contextManager.needsSummary(historyEntities, summaries, 12)) {
            generateLevel0Summary(profile, char.name, historyEntities, summaries)
        }

        val organized = container.contextManager.organize(
            systemPrompt = systemPrompt,
            skillsText = skillsText,
            ragText = ragText,
            history = historyEntities,
            summaries = db.summaryDao().getBySessionOnce(sessionId),
            strategy = strategy,
            budget = budget,
            reserveForReply = profile.maxTokens / 2,
            recentRounds = profile.contextMessages / 2
        )
        _contextBreakdown.value = organized.breakdown

        val toolsOn = s?.toolsEnabled == true && settings.toolsEnabled
        if (toolsOn) {
            generateWithTools(profile, char.name, organized.messages, s)
        } else {
            generateStream(profile, organized.messages)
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
            if (sb.isNotBlank()) {
                db.messageDao().insert(
                    MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = sb.toString())
                )
                touchSession()
            }
            _streamingText.value = ""
            _generating.value = false
        }
    }

    /** 工具调用多轮循环（非流式，逐轮执行 tool_calls） */
    private fun generateWithTools(profile: ApiProfile, charName: String, requestMessages: List<ChatMessage>, s: SessionEntity?) {
        _generating.value = true
        _streamingText.value = ""
        generateJob = viewModelScope.launch {
            val registry = container.toolRegistry
            registry.currentCharacterId = s?.characterId ?: 0L
            registry.currentSessionId = sessionId
            val tools = registry.toOpenAITools()
            val msgs = requestMessages.map { m ->
                ToolChatMessage(role = m.role.name.lowercase(), content = m.content)
            }.toMutableList()

            var finalAnswer = ""
            var rounds = 0
            val maxRounds = 6
            while (rounds < maxRounds) {
                rounds++
                val result = container.modelGateway.chatWithTools(profile, msgs, tools)
                if (result.error != null) {
                    _error.trySend(result.error)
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
                // 执行每个工具并追加结果
                result.toolCalls.forEach { call ->
                    val args = runCatching {
                        JsonParser.parseString(call.argumentsJson).asJsonObject
                    }.getOrDefault(com.google.gson.JsonObject())
                    val output = registry.execute(call.name, args).take(8000)
                    msgs += ToolChatMessage(role = "tool", content = output, toolCallId = call.id)
                }
            }
            if (finalAnswer.isBlank() && rounds >= maxRounds) {
                finalAnswer = "（工具调用达到上限，未产生最终回复）"
            }
            if (finalAnswer.isNotBlank()) {
                db.messageDao().insert(
                    MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = finalAnswer)
                )
                touchSession()
            }
            _generating.value = false
        }
    }

    /** 生成 level0 分块摘要 */
    private suspend fun generateLevel0Summary(
        profile: ApiProfile,
        charName: String,
        history: List<MessageEntity>,
        summaries: List<com.rpchat.app.data.db.SummaryEntity>
    ) {
        val chunk = container.contextManager.nextChunk(history, summaries, 12)
        if (chunk.isEmpty()) return
        val text = chunk.joinToString("\n") { "${it.role}: ${it.content.take(200)}" }
        val prompt = "请把下面这段角色扮演对话压缩成一段客观摘要（第三人称，保留关键事件、人物关系、设定变化），控制在300字内：\n\n$text"
        val result = container.modelGateway.askOnce(profile, "你是剧情摘要助手，与角色「$charName」无关，只做客观总结。", prompt)
        if (result.error == null && result.content.isNotBlank()) {
            db.summaryDao().insert(
                com.rpchat.app.data.db.SummaryEntity(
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

    /** 删除单条消息（真删库，AI 后续不会再读到） */
    fun deleteMessage(messageId: Long) = viewModelScope.launch {
        db.messageDao().getById(messageId)?.let { db.messageDao().delete(it) }
    }

    /** 批量删除消息（多选模式） */
    fun deleteMessages(ids: Set<Long>) = viewModelScope.launch {
        ids.forEach { id -> db.messageDao().getById(id)?.let { db.messageDao().delete(it) } }
    }

    /** 续写：删掉该条之后的消息，从该条继续生成新回复 */
    fun continueFrom(messageId: Long) {
        if (_generating.value) return
        viewModelScope.launch {
            val msgs = db.messageDao().getBySessionOnce(sessionId)
            val index = msgs.indexOfFirst { it.id == messageId }
            if (index < 0) return@launch
            msgs.drop(index + 1).forEach { db.messageDao().delete(it) }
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
            generate()
        }
    }

    /** 从某条消息建立分支：新会话复制记忆，消息截断到该条 */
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
                toolsEnabled = s.toolsEnabled
            )
        )
        // 复制会话级记忆条目到新会话
        db.memoryDao().getBySession(s.characterId, sessionId).first().forEach { m ->
            db.memoryDao().insert(
                m.copy(id = 0, sessionId = newId, createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis())
            )
        }
        // 复制消息到分支点（含该条），重映射到新 sessionId
        msgs.take(index + 1).forEach { m ->
            db.messageDao().insert(
                MessageEntity(sessionId = newId, role = m.role, content = m.content, createdAt = m.createdAt)
            )
        }
        onCreated(newId)
    }

    /** 记忆助手（聊天页入口）：增量总结并写入单条会话记忆 */
    fun summarizeInChat(requirement: String, appendToDoc: Boolean, onResult: (String) -> Unit) {
        if (requirement.isBlank()) return
        viewModelScope.launch {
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
                com.rpchat.app.data.db.MemoryEntity(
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
