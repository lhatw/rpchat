package com.rpchat.app.ui.character

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.CharacterEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CharacterViewModel(private val container: AppContainer) : ViewModel() {
    val characters: StateFlow<List<CharacterEntity>> =
        container.database.characterDao().getAll().stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )

    suspend fun getById(id: Long) = container.database.characterDao().getById(id)

    fun save(character: CharacterEntity) = viewModelScope.launch {
        if (character.id == 0L) {
            container.database.characterDao().insert(character)
        } else {
            container.database.characterDao().update(character.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    fun delete(character: CharacterEntity) = viewModelScope.launch {
        // 级联删除会话、消息、摘要、记忆、预设与本地图片，避免孤儿数据与残留设置继续生效
        val db = container.database
        val sessions = db.sessionDao().getByCharacterOnce(character.id)
        sessions.forEach { s ->
            db.messageDao().deleteBySession(s.id)
            db.summaryDao().deleteBySession(s.id)
            db.memoryDao().deleteBySession(s.id)
            db.presetDao().deleteByOwner(com.rpchat.app.data.model.PresetScope.SESSION, s.id)
        }
        db.sessionDao().deleteByCharacter(character.id)
        db.memoryDao().deleteByCharacter(character.id)
        db.presetDao().deleteByOwner(com.rpchat.app.data.model.PresetScope.CHARACTER, character.id)
        db.characterDao().delete(character)
        container.avatarStore.delete(character.avatarUri)
        container.avatarStore.delete(character.backgroundUri)
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
            CharacterViewModel(container) as T
    }
}
