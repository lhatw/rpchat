package com.rpchat.app.ui.config

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rpchat.app.AppContainer
import com.rpchat.app.data.model.ApiProfile
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ConfigViewModel(private val container: AppContainer) : ViewModel() {
    val state: StateFlow<com.rpchat.app.data.datastore.ApiConfigState> =
        container.apiConfigRepo.state.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000),
            com.rpchat.app.data.datastore.ApiConfigState()
        )

    fun saveProfile(profile: ApiProfile) = viewModelScope.launch {
        container.apiConfigRepo.saveProfile(profile)
    }

    fun deleteProfile(id: String) = viewModelScope.launch {
        container.apiConfigRepo.deleteProfile(id)
    }

    fun setActive(id: String) = viewModelScope.launch {
        container.apiConfigRepo.setActive(id)
    }

    fun duplicateProfile(id: String) = viewModelScope.launch {
        container.apiConfigRepo.duplicateProfile(id)
    }

    suspend fun testConnection(profile: ApiProfile) = container.modelGateway.testConnection(profile)

    suspend fun fetchModels(profile: ApiProfile) = container.modelGateway.fetchModels(profile)

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
            ConfigViewModel(container) as T
    }
}
