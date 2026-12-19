package com.rpchat.app.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.rpchat.app.data.model.ApiProfile
import com.rpchat.app.util.KeyObfuscator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.apiDataStore: DataStore<Preferences> by preferencesDataStore(name = "api_config")

data class ApiConfigState(
    val profiles: List<ApiProfile> = emptyList(),
    val activeProfileId: String? = null
) {
    val activeProfile: ApiProfile?
        get() = profiles.firstOrNull { it.id == activeProfileId }
}

class ApiConfigRepository(private val context: Context) {
    private val gson = Gson()

    private val keyProfiles = stringPreferencesKey("profiles_json")
    private val keyActive = stringPreferencesKey("active_profile_id")

    val state: Flow<ApiConfigState> = context.apiDataStore.data.map { prefs ->
        val json = prefs[keyProfiles] ?: "[]"
        val type = object : TypeToken<List<ApiProfile>>() {}.type
        val raw: List<ApiProfile> = runCatching { gson.fromJson<List<ApiProfile>>(json, type) }.getOrDefault(emptyList())
        // 解码 Key
        val decoded = raw.map { it.copy(apiKey = KeyObfuscator.decode(it.apiKey)) }
        ApiConfigState(
            profiles = decoded,
            activeProfileId = prefs[keyActive]
        )
    }

    suspend fun saveProfile(profile: ApiProfile) {
        val current = currentDecoded().toMutableList()
        val index = current.indexOfFirst { it.id == profile.id }
        if (index >= 0) current[index] = profile else current.add(profile)
        persist(current)
    }

    /** 批量替换（备份恢复用），profiles 为明文 Key，内部会混淆存储 */
    suspend fun replaceAll(profiles: List<ApiProfile>) {
        persist(profiles)
        val first = profiles.firstOrNull()?.id
        if (first != null) setActive(first)
    }

    suspend fun deleteProfile(id: String) {
        val current = currentDecoded().filterNot { it.id == id }.toMutableList()
        persist(current)
        context.apiDataStore.edit { prefs ->
            if (prefs[keyActive] == id) {
                // 删除当前默认配置后自动切换到剩余的第一套，避免悬空引用
                val next = current.firstOrNull()?.id
                if (next != null) prefs[keyActive] = next else prefs.remove(keyActive)
            }
        }
    }

    suspend fun setActive(id: String) {
        context.apiDataStore.edit { prefs -> prefs[keyActive] = id }
    }

    suspend fun duplicateProfile(id: String): ApiProfile? {
        val source = currentDecoded().firstOrNull { it.id == id } ?: return null
        val copy = source.copy(
            id = java.util.UUID.randomUUID().toString(),
            name = source.name + " 副本",
            createdAt = System.currentTimeMillis()
        )
        saveProfile(copy)
        return copy
    }

    /**
     * 读取并解码为明文 Key。注意：存储态是混淆的，任何增删改都必须先解码再回写，
     * 否则会二次编码导致 Key 变成乱码、请求 401。
     */
    private suspend fun currentDecoded(): List<ApiProfile> =
        context.apiDataStore.data.map { prefs ->
            val json = prefs[keyProfiles] ?: "[]"
            val type = object : TypeToken<List<ApiProfile>>() {}.type
            val raw: List<ApiProfile> = runCatching { gson.fromJson<List<ApiProfile>>(json, type) }.getOrDefault(emptyList())
            raw.map { it.copy(apiKey = KeyObfuscator.decode(it.apiKey)) }
        }.first()

    private suspend fun persist(profiles: List<ApiProfile>) {
        val encoded = profiles.map { it.copy(apiKey = KeyObfuscator.encode(it.apiKey)) }
        val json = gson.toJson(encoded)
        context.apiDataStore.edit { prefs -> prefs[keyProfiles] = json }
    }
}
