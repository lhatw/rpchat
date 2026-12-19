package com.rpchat.app.ui.memory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.MemoryEntity
import com.rpchat.app.data.model.MessageRole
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
    fun summarize(requirement: String, appendToDoc: Boolean) = viewModelScope.launch {
        if (requirement.isBlank()) return@launch
        _summary.value = SummaryState.Loading
        val allState = container.apiConfigRepo.state.first()
        val profile = memoryProfileId.value?.let { id -> allState.profiles.firstOrNull { it.id == id } }
            ?: allState.activeProfile
        if (profile == null) {
            _summary.value = SummaryState.Error("请先配置 API（记忆助手专用或全局默认）")
            return@launch
        }
        val char = db.characterDao().getById(characterId)
        val messages = db.messageDao().getBySessionOnce(sessionId)
            .filter { it.role != MessageRole.SYSTEM }
            .takeLast(80)
            .joinToString("\n") { "${it.role}: ${it.content.take(300)}" }
        val existingMemories = memoryDao.getForChatOnce(characterId, sessionId)
            .joinToString("\n") { "- ${it.content}" }
        val system = buildString {
            appendLine("你是记忆整理助手。根据用户要求，从对话与现有记忆中提炼需要长期记住的事实。")
            appendLine("输出格式：每行一条记忆，不要编号、不要多余解释。只输出确实发生/明确提及的内容，不要编造。")
        }
        val user = buildString {
            appendLine("【用户要求】\n$requirement")
            appendLine("\n【对话记录】\n$messages")
            appendLine("\n【现有记忆】\n$existingMemories")
        }
        val result = container.modelGateway.askOnce(profile, system, user)
        if (result.error != null) {
            _summary.value = SummaryState.Error(result.error)
            return@launch
        }
        val lines = result.content.lines()
            .map { it.trim().removePrefix("- ").removePrefix("* ").trim() }
            .filter { it.length >= 2 }
        // 写入记忆条目
        lines.forEach { line ->
            memoryDao.insert(
                MemoryEntity(characterId = characterId, sessionId = 0L, content = line, category = "助手总结")
            )
        }
        // 追加到角色记忆文档
        if (appendToDoc && char != null && lines.isNotEmpty()) {
            val updated = char.memoryDoc.trim() + "\n\n【助手总结 ${System.currentTimeMillis()}】\n" + lines.joinToString("\n")
            db.characterDao().update(char.copy(memoryDoc = updated, updatedAt = System.currentTimeMillis()))
        }
        _summary.value = SummaryState.Success(lines)
    }

    sealed class SummaryState {
        object Idle : SummaryState()
        object Loading : SummaryState()
        data class Success(val entries: List<String>) : SummaryState()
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

    /** 记忆提问：RAG 召回 + 模型问答 */
    fun ask(question: String) = viewModelScope.launch {
        if (question.isBlank()) return@launch
        _answer.value = AnswerState.Loading
        val profile = container.apiConfigRepo.state.first().activeProfile
        if (profile == null) {
            _answer.value = AnswerState.Error("请先在「配置」页添加并启用 API 配置")
            return@launch
        }
        val char = db.characterDao().getById(characterId)
        val candidates = memoryDao.getForChatOnce(characterId, sessionId)
        val retrieved = container.memoryRetriever.retrieve(candidates, question, 6)
        val ragText = container.memoryRetriever.formatForPrompt(retrieved)
        val baseContext = buildString {
            appendLine("你是记忆问答助手。严格依据下面提供的记忆内容回答用户问题；如果记忆中没有相关信息，如实说明「记忆中没有相关记录」。")
            if (char != null && char.memoryDoc.isNotBlank()) {
                appendLine("\n【角色记忆文档】\n" + char.memoryDoc)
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
