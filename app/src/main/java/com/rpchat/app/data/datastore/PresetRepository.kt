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
     * 解析酒馆 preset JSON。兼容两类常见格式：
     * 1) 采样参数在顶层的扁平格式（temperature/top_p/max_tokens…，也兼容 temp、openai_max_tokens 等别名）
     * 2) SillyTavern Chat Completion 预设：prompts[] 数组里的 main / jailbreak 条目作为提示词模板
     */
    fun parse(json: String, fallbackName: String = "酒馆预设"): Result<Preset> = runCatching {
        val parsedEl = JsonParser.parseString(json)
        require(parsedEl.isJsonObject) { "不是 JSON 对象" }
        val obj = parsedEl.asJsonObject
        fun f(vararg keys: String): Float? = keys.firstNotNullOfOrNull { key ->
            runCatching {
                if (obj.has(key) && !obj.get(key).isJsonNull) obj.get(key).asFloat else null
            }.getOrNull()
        }
        fun i(vararg keys: String): Int? = keys.firstNotNullOfOrNull { key ->
            runCatching {
                if (obj.has(key) && !obj.get(key).isJsonNull) obj.get(key).asInt else null
            }.getOrNull()
        }
        fun s(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
            runCatching {
                if (obj.has(key) && !obj.get(key).isJsonNull) obj.get(key).asString else null
            }.getOrNull()
        }

        val name = s("name")?.takeIf { it.isNotBlank() } ?: fallbackName

        // 提示词模板：优先 prompts[] 里的 main + jailbreak，再回退顶层 prompt / jailbreak / system_prompt
        val arrayPrompt = runCatching {
            val arr = obj.getAsJsonArray("prompts") ?: return@runCatching ""
            val wanted = setOf("main", "jailbreak")
            buildString {
                arr.forEach { el ->
                    if (!el.isJsonObject) return@forEach
                    val o = el.asJsonObject
                    val ident = runCatching { o.get("identifier")?.asString ?: "" }.getOrDefault("")
                    val enabled = runCatching {
                        if (o.has("enabled") && !o.get("enabled").isJsonNull) o.get("enabled").asBoolean else true
                    }.getOrDefault(true)
                    val content = runCatching {
                        if (o.has("content") && !o.get("content").isJsonNull) o.get("content").asString else ""
                    }.getOrDefault("")
                    if (ident.lowercase() in wanted && enabled && content.isNotBlank()) {
                        if (isNotEmpty()) append("\n\n")
                        append(content)
                    }
                }
            }.trim()
        }.getOrDefault("")
        val topPrompt = listOf("prompt", "jailbreak", "system_prompt")
            .firstNotNullOfOrNull { s(it)?.takeIf { v -> v.isNotBlank() } } ?: ""
        val prompt = arrayPrompt.ifBlank { topPrompt }

        val preset = Preset(
            name = name,
            temperature = f("temperature", "temp"),
            topP = f("top_p"),
            topK = i("top_k"),
            maxTokens = i("max_tokens", "openai_max_tokens", "max_length", "max_new_tokens"),
            presencePenalty = f("presence_penalty"),
            frequencyPenalty = f("frequency_penalty"),
            repetitionPenalty = f("repetition_penalty"),
            promptTemplate = prompt,
            enabled = true,
            rawJson = json
        )
        // 完全没有任何可用参数/提示词的 JSON（如 {}）视为非预设，避免导入空预设
        val hasAny = preset.temperature != null || preset.topP != null || preset.topK != null ||
            preset.maxTokens != null || preset.presencePenalty != null ||
            preset.frequencyPenalty != null || preset.repetitionPenalty != null ||
            preset.promptTemplate.isNotBlank()
        require(hasAny) { "未识别的酒馆预设格式（没有可用参数或提示词）" }
        preset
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
