package com.rpchat.app.ui.memory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.MemoryEntity
import com.rpchat.app.data.model.MessageRole
import com.rpchat.app.domain.MemoryRetriever
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MemoryViewModel(
    private val container: AppContainer,
    private val characterId: Long,
    private val sessionId: Long
) : ViewModel() {
    private val db = container.database
    private val memoryDao = db.memoryDao()
    private var summarizing = false

    /** 角色级条目（跨会话） */
    fun characterMemories(): Flow<List<MemoryEntity>> = memoryDao.getByCharacter(characterId)

    /** 当前会话级条目 */
    fun sessionMemories(): Flow<List<MemoryEntity>> = memoryDao.getBySession(characterId, sessionId)

    fun getCharacterEntries(): Flow<List<MemoryEntity>> = characterMemories()
    fun getSessionEntries(): Flow<List<MemoryEntity>> = sessionMemories()

    fun toggle(entry: MemoryEntity) = viewModelScope.launch {
        memoryDao.update(entry.copy(enabled = !entry.enabled, updatedAt = System.currentTimeMillis()))
    }

    private val _answer = MutableStateFlow<AnswerState>(AnswerState.Idle)
    val answer: StateFlow<AnswerState> = _answer.asStateFlow()

    private val _summary = MutableStateFlow<SummaryState>(SummaryState.Idle)
    val summary: StateFlow<SummaryState> = _summary.asStateFlow()

    /** 会话专用记忆 API 配置 id */
    val memoryProfileId = MutableStateFlow<String?>(null)
    init {
        viewModelScope.launch {
            memoryProfileId.value = db.sessionDao().getById(sessionId)?.memoryProfileId
        }
    }

    fun setMemoryProfile(profileId: String?) = viewModelScope.launch {
        db.sessionDao().setMemoryProfile(sessionId, profileId)
        memoryProfileId.value = profileId
    }

    /**
     * 记忆助手：按用户要求总结记忆。
     * @param requirement 用户的总结要求
     * @param appendToDoc 是否把结果追加到角色记忆文档
     */
    fun summarize(requirement: String, appendToDoc: Boolean) {
        if (requirement.isBlank() || summarizing) return
        summarizing = true
        _summary.value = SummaryState.Loading
        viewModelScope.launch {
            try {
                val allState = container.apiConfigRepo.state.first()
                val profile = memoryProfileId.value?.let { id -> allState.profiles.firstOrNull { it.id == id } }
                    ?: allState.activeProfile
                if (profile == null) {
                    _summary.value = SummaryState.Error("请先配置 API（记忆助手专用或全局默认）")
                    return@launch
                }
                val char = db.characterDao().getById(characterId)
                val session = db.sessionDao().getById(sessionId)
                val lastId = session?.lastSummaryMsgId ?: 0L
                // 增量范围：上次总结节点之后的消息
                val newMessages = db.messageDao().getAfterOnce(sessionId, lastId)
                    .filter { it.role != MessageRole.SYSTEM }
                if (newMessages.isEmpty()) {
                    _summary.value = SummaryState.Error("自上次总结以来没有新消息")
                    return@launch
                }
                val messages = newMessages.joinToString("\n") { "${it.role}: ${it.content.take(300)}" }
                val existingMemories = memoryDao.getForChatOnce(characterId, sessionId)
                    .joinToString("\n") { "- ${it.content}" }
                val system = buildString {
                    appendLine("你是记忆整理助手。根据用户要求，从对话中提炼需要长期记住的事实。")
                    appendLine("输出格式：每行一条记忆，不要编号、不要多余解释。只输出确实发生/明确提及的内容，不要编造。")
                }
                val user = buildString {
                    appendLine("【用户要求】\n$requirement")
                    appendLine("\n【本次待总结的新对话】\n$messages")
                    appendLine("\n【已有记忆（避免重复）】\n$existingMemories")
                }
                val result = container.modelGateway.askOnce(profile, system, user)
                if (result.error != null) {
                    _summary.value = SummaryState.Error("${result.error}（节点未更新）")
                    return@launch
                }
                val invalidMarkers = listOf("模型未返回内容", "无有效记忆", "没有需要记忆", "无新记忆", "暂无")
                val lines = result.content.lines()
                    .map { it.trim().removePrefix("- ").removePrefix("* ").trim() }
                    .filter { it.length >= 2 && invalidMarkers.none { marker -> it.contains(marker) } }
                if (lines.isEmpty()) {
                    _summary.value = SummaryState.Error("模型未返回有效记忆内容，节点未更新")
                    return@launch
                }
                // 合并为单条会话记忆（sessionId = 当前会话）
                val merged = lines.joinToString("\n") { "· $it" }
                memoryDao.insert(
                    MemoryEntity(
                        characterId = characterId,
                        sessionId = sessionId,
                        content = merged,
                        category = "助手总结 · ${java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date())}"
                    )
                )
                // 更新总结节点到本批最后一条消息 id
                val newLastId = newMessages.last().id
                db.sessionDao().setLastSummaryMsgId(sessionId, newLastId)
                // 追加到角色记忆文档（可选）
                var appended = false
                if (appendToDoc && char != null) {
                    val updated = char.memoryDoc.trim() + "\n\n【助手总结】\n$merged"
                    db.characterDao().update(char.copy(memoryDoc = updated, updatedAt = System.currentTimeMillis()))
                    appended = true
                }
                _summary.value = SummaryState.Success(lines, appended)
            } finally {
                summarizing = false
            }
        }
    }

    sealed class SummaryState {
        object Idle : SummaryState()
        object Loading : SummaryState()
        data class Success(val entries: List<String>, val appended: Boolean = false) : SummaryState()
        data class Error(val message: String) : SummaryState()
    }

    fun addEntry(entry: MemoryEntity) = viewModelScope.launch {
        if (entry.content.isBlank()) return@launch
        memoryDao.insert(
            entry.copy(
                characterId = if (entry.characterId == 0L) characterId else entry.characterId,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    fun add(content: String, category: String, scope: Int) = viewModelScope.launch {
        if (content.isBlank()) return@launch
        val sid = if (scope == 0) 0L else sessionId
        memoryDao.insert(
            MemoryEntity(characterId = characterId, sessionId = sid, content = content.trim(), category = category.trim())
        )
    }

    fun update(entity: MemoryEntity) = viewModelScope.launch {
        memoryDao.update(entity.copy(updatedAt = System.currentTimeMillis()))
    }

    fun delete(entity: MemoryEntity) = viewModelScope.launch { memoryDao.delete(entity) }

    /** 从记忆文档文本按行导入为条目（跳过空行） */
    fun importFromDoc(text: String, scope: Int) = viewModelScope.launch {
        val sid = if (scope == 0) 0L else sessionId
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() && it.length >= 2 }
        if (lines.isEmpty()) return@launch
        memoryDao.insertAll(lines.map { line ->
            MemoryEntity(characterId = characterId, sessionId = sid, content = line)
        })
    }

    /** 记忆提问：按会话设置的记忆助手 API、检索方式（本地/向量）召回 + 模型问答 */
    fun ask(question: String) = viewModelScope.launch {
        if (question.isBlank()) return@launch
        _answer.value = AnswerState.Loading
        val allState = container.apiConfigRepo.state.first()
        val profile = memoryProfileId.value?.let { id -> allState.profiles.firstOrNull { it.id == id } }
            ?: allState.activeProfile
        if (profile == null) {
            _answer.value = AnswerState.Error("请先在「配置」页添加并启用 API 配置")
            return@launch
        }
        val char = db.characterDao().getById(characterId)
        val session = db.sessionDao().getById(sessionId)
        val candidates = memoryDao.getForChatOnce(characterId, sessionId)
        val sessionVector = session?.embeddingProfileId?.let { id -> allState.profiles.firstOrNull { it.id == id } }
        val vectorProfile = sessionVector ?: container.embeddingRepo.findEmbeddingProfile()
        val mode = session?.retrievalMode ?: 0
        val useVector = when (mode) {
            1 -> false
            2 -> true
            else -> vectorProfile != null
        }
        var retrieved: List<MemoryRetriever.ScoredMemory> = emptyList()
        if (candidates.isNotEmpty() && question.isNotBlank()) {
            var vectorOk = false
            if (useVector && vectorProfile != null) {
                val vecs = container.embeddingRepo.ensureVectors(candidates, vectorProfile)
                val qv = container.embeddingRepo.embedQuery(question, vectorProfile)
                if (vecs.isSuccess && qv.isSuccess && qv.getOrThrow().isNotEmpty()) {
                    retrieved = container.memoryRetriever.retrieveByVectors(
                        candidates, vecs.getOrThrow(), qv.getOrThrow(), 6
                    )
                    vectorOk = true
                }
            }
            if (!vectorOk) {
                retrieved = container.memoryRetriever.retrieve(candidates, question, 6)
            }
        }
        // 没有召回结果时不插入空的 RAG 标题
        val ragText = if (retrieved.isNotEmpty()) container.memoryRetriever.formatForPrompt(retrieved) else ""
        val baseContext = buildString {
            appendLine("你是记忆问答助手。严格依据下面提供的记忆内容回答用户问题；如果记忆中没有相关信息，如实说明「记忆中没有相关记录」。")
            if (char != null && char.memoryDoc.isNotBlank()) {
                appendLine("\n【角色记忆文档】\n" + char.memoryDoc)
            }
            if (!session?.sessionMemoryDoc.isNullOrBlank()) {
                appendLine("\n【会话记忆文档】\n" + session!!.sessionMemoryDoc)
            }
            if (ragText.isNotBlank()) appendLine("\n" + ragText)
        }
        val result = container.modelGateway.askOnce(profile, baseContext, question)
        _answer.value = if (result.error != null) {
            AnswerState.Error(result.error)
        } else {
            AnswerState.Success(question, result.content, retrieved.size)
        }
    }

    fun clearAnswer() { _answer.value = AnswerState.Idle }

    sealed class AnswerState {
        object Idle : AnswerState()
        object Loading : AnswerState()
        data class Success(val question: String, val answer: String, val usedMemories: Int) : AnswerState()
        data class Error(val message: String) : AnswerState()
    }

    class Factory(private val container: AppContainer, private val characterId: Long, private val sessionId: Long) :
        ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            MemoryViewModel(container, characterId, sessionId) as T
    }
}
