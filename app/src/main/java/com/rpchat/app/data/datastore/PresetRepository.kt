package com.rpchat.app.data.datastore

import com.google.gson.JsonParser
import com.rpchat.app.data.db.PresetDao
import com.rpchat.app.data.db.PresetEntity
import com.rpchat.app.data.model.Preset
import com.rpchat.app.data.model.PresetScope
import kotlinx.coroutines.flow.Flow

/**
 * 酒馆（SillyTavern）预设仓库：解析 preset JSON、CRUD、三级合并。
 * 合并优先级：会话 > 角色 > 全局，逐字段覆盖（高层为空则回退低层）。
 */
class PresetRepository(private val dao: PresetDao) {

    fun getAll(): Flow<List<PresetEntity>> = dao.getAll()
    fun getByOwner(scope: Int, ownerId: Long): Flow<List<PresetEntity>> = dao.getByOwner(scope, ownerId)

    suspend fun getById(id: Long): PresetEntity? = dao.getById(id)

    suspend fun insert(scope: Int, ownerId: Long, preset: Preset): Long = dao.insert(
        PresetEntity(
            name = preset.name,
            scope = scope,
            ownerId = ownerId,
            temperature = preset.temperature,
            topP = preset.topP,
            topK = preset.topK,
            maxTokens = preset.maxTokens,
            presencePenalty = preset.presencePenalty,
            frequencyPenalty = preset.frequencyPenalty,
            repetitionPenalty = preset.repetitionPenalty,
            promptTemplate = preset.promptTemplate,
            enabled = preset.enabled,
            rawJson = preset.rawJson,
            createdAt = System.currentTimeMillis()
        )
    )

    suspend fun setEnabled(entity: PresetEntity, enabled: Boolean) =
        dao.update(entity.copy(enabled = enabled))

    suspend fun delete(entity: PresetEntity) = dao.delete(entity)

    /**
     * 解析酒馆 preset JSON。宽松映射，缺字段为 null；长度/名称兼容多种键名。
     */
    fun parse(json: String, fallbackName: String = "酒馆预设"): Result<Preset> = runCatching {
        val obj = JsonParser.parseString(json).asJsonObject
        fun f(key: String): Float? = runCatching {
            if (obj.has(key) && !obj.get(key).isJsonNull) obj.get(key).asFloat else null
        }.getOrNull()
        fun i(key: String): Int? = runCatching {
            if (obj.has(key) && !obj.get(key).isJsonNull) obj.get(key).asInt else null
        }.getOrNull()
        fun s(key: String): String? = runCatching {
            if (obj.has(key) && !obj.get(key).isJsonNull) obj.get(key).asString else null
        }.getOrNull()

        val name = s("name")?.takeIf { it.isNotBlank() } ?: fallbackName
        // 提示词模板：优先 prompt，兼容 jailbreak / system_prompt
        val prompt = listOf("prompt", "jailbreak", "system_prompt")
            .firstNotNullOfOrNull { s(it)?.takeIf { v -> v.isNotBlank() } } ?: ""

        Preset(
            name = name,
            temperature = f("temperature"),
            topP = f("top_p"),
            topK = i("top_k"),
            maxTokens = i("max_tokens") ?: i("max_length") ?: i("max_new_tokens"),
            presencePenalty = f("presence_penalty"),
            frequencyPenalty = f("frequency_penalty"),
            repetitionPenalty = f("repetition_penalty"),
            promptTemplate = prompt,
            enabled = true,
            rawJson = json
        )
    }

    /**
     * 取三级最新的启用预设，逐字段合并为一个有效预设。
     * 参数为 null 表示不覆盖；提示词模板取最高优先级非空者。
     */
    suspend fun resolve(characterId: Long, sessionId: Long): Preset {
        val global = dao.getEnabledByOwnerOnce(PresetScope.GLOBAL, 0L).firstOrNull()
        val character = dao.getEnabledByOwnerOnce(PresetScope.CHARACTER, characterId).firstOrNull()
        val session = dao.getEnabledByOwnerOnce(PresetScope.SESSION, sessionId).firstOrNull()

        fun pick(high: Float?, mid: Float?, low: Float?) = high ?: mid ?: low
        fun pickI(high: Int?, mid: Int?, low: Int?) = high ?: mid ?: low

        return Preset(
            name = listOfNotNull(
                session?.name, character?.name, global?.name
            ).firstOrNull() ?: "",
            temperature = pick(session?.temperature, character?.temperature, global?.temperature),
            topP = pick(session?.topP, character?.topP, global?.topP),
            topK = pickI(session?.topK, character?.topK, global?.topK),
            maxTokens = pickI(session?.maxTokens, character?.maxTokens, global?.maxTokens),
            presencePenalty = pick(session?.presencePenalty, character?.presencePenalty, global?.presencePenalty),
            frequencyPenalty = pick(session?.frequencyPenalty, character?.frequencyPenalty, global?.frequencyPenalty),
            repetitionPenalty = pick(session?.repetitionPenalty, character?.repetitionPenalty, global?.repetitionPenalty),
            promptTemplate = listOfNotNull(
                session?.promptTemplate?.takeIf { it.isNotBlank() },
                character?.promptTemplate?.takeIf { it.isNotBlank() },
                global?.promptTemplate?.takeIf { it.isNotBlank() }
            ).firstOrNull() ?: ""
        )
    }

    suspend fun hasAny(): Boolean = dao.getEnabledByOwnerOnce(PresetScope.GLOBAL, 0L).isNotEmpty()
}
