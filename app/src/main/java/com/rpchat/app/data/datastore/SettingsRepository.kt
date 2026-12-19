package com.rpchat.app.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.rpchat.app.data.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private val kTheme = intPreferencesKey("theme_mode")
    private val kFont = intPreferencesKey("font_size")
    private val kDev = booleanPreferencesKey("developer_mode")
    private val kShowKey = booleanPreferencesKey("show_key_plain")
    private val kUserName = stringPreferencesKey("user_name")
    private val kUserAvatar = stringPreferencesKey("user_avatar_uri")
    private val kTokenBudget = intPreferencesKey("token_budget")
    private val kToolsEnabled = booleanPreferencesKey("tools_enabled")
    // 外观自定义
    private val kThemePrimary = longPreferencesKey("theme_primary")
    private val kBubbleStyle = intPreferencesKey("bubble_style")
    private val kBubbleRadius = intPreferencesKey("bubble_radius")
    private val kBubbleAlpha = floatPreferencesKey("bubble_alpha")
    private val kChatFont = intPreferencesKey("chat_font")

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[kTheme] ?: 0,
            fontSize = prefs[kFont] ?: 16,
            developerMode = prefs[kDev] ?: false,
            showKeyPlain = prefs[kShowKey] ?: false,
            userName = prefs[kUserName] ?: "用户",
            userAvatarUri = prefs[kUserAvatar],
            tokenBudget = prefs[kTokenBudget] ?: 8000,
            toolsEnabled = prefs[kToolsEnabled] ?: false,
            themePrimary = prefs[kThemePrimary] ?: 0L,
            bubbleStyle = prefs[kBubbleStyle] ?: 0,
            bubbleRadius = prefs[kBubbleRadius] ?: 16,
            bubbleAlpha = prefs[kBubbleAlpha] ?: 1f,
            chatFont = prefs[kChatFont] ?: 0
        )
    }

    suspend fun setTheme(mode: Int) = context.settingsDataStore.edit { it[kTheme] = mode }
    suspend fun setFontSize(size: Int) = context.settingsDataStore.edit { it[kFont] = size }
    suspend fun setDeveloperMode(enabled: Boolean) = context.settingsDataStore.edit { it[kDev] = enabled }
    suspend fun setShowKeyPlain(enabled: Boolean) = context.settingsDataStore.edit { it[kShowKey] = enabled }
    suspend fun setUserName(name: String) = context.settingsDataStore.edit { it[kUserName] = name }
    suspend fun setUserAvatarUri(uri: String?) = context.settingsDataStore.edit { prefs ->
        if (uri == null) prefs.remove(kUserAvatar) else prefs[kUserAvatar] = uri
    }
    suspend fun setTokenBudget(budget: Int) = context.settingsDataStore.edit { it[kTokenBudget] = budget }
    suspend fun setToolsEnabled(enabled: Boolean) = context.settingsDataStore.edit { it[kToolsEnabled] = enabled }
    suspend fun setThemePrimary(argb: Long) = context.settingsDataStore.edit { it[kThemePrimary] = argb }
    suspend fun setBubbleStyle(style: Int) = context.settingsDataStore.edit { it[kBubbleStyle] = style }
    suspend fun setBubbleRadius(radius: Int) = context.settingsDataStore.edit { it[kBubbleRadius] = radius }
    suspend fun setBubbleAlpha(alpha: Float) = context.settingsDataStore.edit { it[kBubbleAlpha] = alpha }
    suspend fun setChatFont(font: Int) = context.settingsDataStore.edit { it[kChatFont] = font }
}
