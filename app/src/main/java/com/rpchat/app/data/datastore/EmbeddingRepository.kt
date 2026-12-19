package com.rpchat.app.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.rpchat.app.data.model.ApiCategory
import com.rpchat.app.data.model.ApiProfile
import com.rpchat.app.data.db.MemoryEntity
import com.rpchat.app.network.ModelGateway
import kotlinx.coroutines.flow.first

private val Context.embeddingDataStore: DataStore<Preferences> by preferencesDataStore(name = "embeddings")

/** 向量仓库：找向量配置、批量 embed、缓存向量到 DataStore */
class EmbeddingRepository(
    private val context: Context,
    private val apiConfigRepo: ApiConfigRepository,
    private val modelGateway: ModelGateway
) {
    private val gson = Gson()
    private val keyCache = stringPreferencesKey("memory_vectors_json")
    private val keyHash = stringPreferencesKey("content_hash_json")

    /** 找第一个向量检索类配置 */
    suspend fun findEmbeddingProfile(): ApiProfile? =
        apiConfigRepo.state.first().profiles.firstOrNull { it.category == ApiCategory.EMBEDDING }

    private suspend fun cache(): MutableMap<String, List<Float>> {
        val json = context.embeddingDataStore.data.first()[keyCache] ?: "{}"
        val type = object : TypeToken<Map<String, List<Float>>>() {}.type
        return runCatching { gson.fromJson<Map<String, List<Float>>>(json, type) }.getOrDefault(emptyMap()).toMutableMap()
    }

    private suspend fun hashes(): MutableMap<String, String> {
        val json = context.embeddingDataStore.data.first()[keyHash] ?: "{}"
        val type = object : TypeToken<Map<String, String>>() {}.type
        return runCatching { gson.fromJson<Map<String, String>>(json, type) }.getOrDefault(emptyMap()).toMutableMap()
    }

    private fun cacheKey(profile: ApiProfile, memoryId: Long): String =
        "${profile.model}|${profile.baseUrl.trimEnd('/')}|$memoryId"

    private fun hashOf(profile: ApiProfile, content: String): String =
        "${profile.model}|${content.hashCode()}"

    /** 为记忆条目生成/更新向量（按模型隔离缓存，内容变了才重算；批量分批请求） */
    suspend fun ensureVectors(entries: List<MemoryEntity>, profile: ApiProfile): Result<Map<Long, List<Float>>> {
        if (entries.isEmpty()) return Result.success(emptyMap())
        val cache = cache()
        val hashes = hashes()
        val toCompute = entries.filter { entry ->
            val key = cacheKey(profile, entry.id)
            hashes[key] != hashOf(profile, entry.content) || cache[key].isNullOrEmpty()
        }
        if (toCompute.isNotEmpty()) {
            // 分批请求，避免记忆条数过多时单次请求失败
            for (batch in toCompute.chunked(64)) {
                val result = modelGateway.embed(profile, batch.map { it.content })
                if (result.isFailure) return Result.failure(result.exceptionOrNull() ?: Exception("embedding 失败"))
                val vectors = result.getOrThrow()
                if (vectors.size != batch.size) {
                    return Result.failure(Exception("向量接口返回数量不匹配（${vectors.size}/${batch.size}）"))
                }
                batch.forEachIndexed { i, entry ->
                    val key = cacheKey(profile, entry.id)
                    cache[key] = vectors[i]
                    hashes[key] = hashOf(profile, entry.content)
                }
            }
            context.embeddingDataStore.edit { prefs ->
                prefs[keyCache] = gson.toJson(cache)
                prefs[keyHash] = gson.toJson(hashes)
            }
        }
        return Result.success(entries.mapNotNull { e ->
            cache[cacheKey(profile, e.id)]?.takeIf { it.isNotEmpty() }?.let { e.id to it }
        }.toMap())
    }

    /** 为查询文本生成向量 */
    suspend fun embedQuery(query: String, profile: ApiProfile): Result<List<Float>> {
        val result = modelGateway.embed(profile, listOf(query))
        return result.mapCatching { it.firstOrNull() ?: emptyList() }
    }

    suspend fun clearCache() = context.embeddingDataStore.edit { prefs ->
        prefs.remove(keyCache)
        prefs.remove(keyHash)
    }
}
