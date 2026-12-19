package com.rpchat.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rpchat.app.AppContainer
import com.rpchat.app.data.model.AppSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = container.settingsRepo.settings.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings()
    )

    fun setTheme(mode: Int) = viewModelScope.launch { container.settingsRepo.setTheme(mode) }
    fun setFontSize(size: Int) = viewModelScope.launch { container.settingsRepo.setFontSize(size) }
    fun setDeveloperMode(enabled: Boolean) = viewModelScope.launch { container.settingsRepo.setDeveloperMode(enabled) }
    fun setShowKeyPlain(enabled: Boolean) = viewModelScope.launch { container.settingsRepo.setShowKeyPlain(enabled) }
    fun setUserName(name: String) = viewModelScope.launch { container.settingsRepo.setUserName(name) }
    fun setUserAvatar(uri: String?) = viewModelScope.launch { container.settingsRepo.setUserAvatarUri(uri) }
    fun setTokenBudget(budget: Int) = viewModelScope.launch { container.settingsRepo.setTokenBudget(budget) }
    fun setToolsEnabled(enabled: Boolean) = viewModelScope.launch { container.settingsRepo.setToolsEnabled(enabled) }
    fun setThemePrimary(argb: Long) = viewModelScope.launch { container.settingsRepo.setThemePrimary(argb) }
    fun setBubbleStyle(style: Int) = viewModelScope.launch { container.settingsRepo.setBubbleStyle(style) }
    fun setBubbleRadius(radius: Int) = viewModelScope.launch { container.settingsRepo.setBubbleRadius(radius) }
    fun setBubbleAlpha(alpha: Float) = viewModelScope.launch { container.settingsRepo.setBubbleAlpha(alpha) }
    fun setChatFont(font: Int) = viewModelScope.launch { container.settingsRepo.setChatFont(font) }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SettingsViewModel(container) as T
    }
}
