package com.rpchat.app.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.CharacterEntity
import com.rpchat.app.data.db.MessageEntity
import com.rpchat.app.data.db.SessionEntity
import com.rpchat.app.data.model.MessageRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** 会话列表管理（按角色筛选） */
class CharacterViewModelForSessions(private val container: AppContainer) : ViewModel() {
    private val db = container.database

    fun sessions(characterId: Long): Flow<List<SessionEntity>> =
        db.sessionDao().getByCharacter(characterId)

    fun character(characterId: Long): Flow<CharacterEntity?> =
        db.characterDao().getByIdFlow(characterId)

    suspend fun create(characterId: Long, title: String): Long {
        val id = db.sessionDao().insert(SessionEntity(characterId = characterId, title = title))
        // 开场白作为第一条 AI 消息
        val character = db.characterDao().getById(characterId)
        if (!character?.opening.isNullOrBlank()) {
            db.messageDao().insert(
                MessageEntity(sessionId = id, role = MessageRole.ASSISTANT, content = character.opening)
            )
        }
        return id
    }

    fun delete(session: SessionEntity) = viewModelScope.launch {
        db.messageDao().deleteBySession(session.id)
        db.summaryDao().deleteBySession(session.id)
        db.memoryDao().deleteBySession(session.id)
        db.presetDao().deleteByOwner(com.rpchat.app.data.model.PresetScope.SESSION, session.id)
        db.sessionDao().delete(session)
    }

    fun togglePin(session: SessionEntity) = viewModelScope.launch {
        db.sessionDao().setPinned(session.id, !session.pinned)
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CharacterViewModelForSessions(container) as T
    }
}
