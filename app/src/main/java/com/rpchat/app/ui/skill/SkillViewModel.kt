package com.rpchat.app.ui.skill

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.SkillEntity

class SkillViewModel(private val container: AppContainer) : ViewModel() {
    val skills = container.database.skillDao().getAll()

    suspend fun setEnabled(entity: SkillEntity, enabled: Boolean) =
        container.skillRepo.setEnabled(entity, enabled)

    suspend fun delete(entity: SkillEntity) = container.skillRepo.delete(entity)

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SkillViewModel(container) as T
    }
}
