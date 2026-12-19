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
        // 级联删除会话与消息，避免孤儿数据
        val sessions = container.database.sessionDao().getByCharacterOnce(character.id)
        sessions.forEach { container.database.messageDao().deleteBySession(it.id) }
        container.database.sessionDao().deleteByCharacter(character.id)
        container.database.characterDao().delete(character)
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
            CharacterViewModel(container) as T
    }
}
