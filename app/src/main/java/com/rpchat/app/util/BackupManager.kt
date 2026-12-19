package com.rpchat.app.util

import androidx.room.withTransaction
import com.google.gson.GsonBuilder
import com.rpchat.app.data.db.AppDatabase
import com.rpchat.app.data.db.CharacterEntity
import com.rpchat.app.data.db.SessionEntity
import com.rpchat.app.data.db.MessageEntity
import com.rpchat.app.data.db.MemoryEntity
import com.rpchat.app.data.db.PresetEntity
import com.rpchat.app.data.db.SummaryEntity
import com.rpchat.app.data.datastore.ApiConfigRepository
import com.rpchat.app.data.model.ApiCategory
import com.rpchat.app.data.model.ApiProfile
import kotlinx.coroutines.flow.first

/** 全量备份：角色 + 会话 + 消息 + 记忆 + 摘要 + 预设 + API 配置，导出为单个 JSON */
class BackupManager(
    private val db: AppDatabase,
    private val apiConfigRepo: ApiConfigRepository
) {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    data class BackupData(
        val format: String = "rpchat-backup-v1",
        val exportedAt: Long = System.currentTimeMillis(),
        val characters: List<CharacterEntity> = emptyList(),
        val sessions: List<SessionEntity> = emptyList(),
        val messages: List<MessageEntity> = emptyList(),
        val memories: List<MemoryEntity> = emptyList(),
        val apiConfigs: List<ApiConfigCloud> = emptyList(),
        // v0.13 新增：旧备份文件没有这两个字段时按空列表处理
        val summaries: List<SummaryEntity> = emptyList(),
        val presets: List<PresetEntity> = emptyList()
    )

    /** API 配置以明文 Key 导出（备份文件用户自行保管） */
    data class ApiConfigCloud(
        val name: String,
        val baseUrl: String,
        val apiKey: String,
        val model: String,
        val category: String = ApiCategory.CHAT,
        val temperature: Float = 0.8f,
        val topP: Float = 0.9f,
        val maxTokens: Int = 2048,
        val contextMessages: Int = 40,
        val id: String = "",
        val streamEnabled: Boolean = true,
        val topK: Int? = null,
        val presencePenalty: Float? = null,
        val frequencyPenalty: Float? = null,
        val repetitionPenalty: Float? = null,
        val createdAt: Long = 0L
    )

    suspend fun export(): String {
        val state = apiConfigRepo.state.first()
        val configs = state.profiles.map {
            ApiConfigCloud(
                name = it.name, baseUrl = it.baseUrl, apiKey = it.apiKey, model = it.model,
                category = it.category, temperature = it.temperature, topP = it.topP,
                maxTokens = it.maxTokens, contextMessages = it.contextMessages,
                id = it.id, streamEnabled = it.streamEnabled, topK = it.topK,
                presencePenalty = it.presencePenalty, frequencyPenalty = it.frequencyPenalty,
                repetitionPenalty = it.repetitionPenalty, createdAt = it.createdAt
            )
        }
        return gson.toJson(
            BackupData(
                characters = db.characterDao().getAllOnce(),
                sessions = db.sessionDao().getAllOnce(),
                messages = db.messageDao().getAllOnce(),
                memories = db.memoryDao().getAllOnce(),
                apiConfigs = configs,
                summaries = db.summaryDao().getAllOnce(),
                presets = db.presetDao().getAllOnce()
            )
        )
    }

    /** 返回导入结果说明（数据恢复在事务内完成，失败自动回滚） */
    suspend fun import(json: String): Result<String> {
        return try {
            val data = gson.fromJson(json, BackupData::class.java)
                ?: return Result.failure(Exception("文件为空或格式错误"))
            if (data.format != "rpchat-backup-v1") {
                return Result.failure(Exception("不是支持的备份格式"))
            }
            // 重新生成 API 配置 id，并建立 旧id -> 新id 映射，供会话级引用重映射
            val idMap = mutableMapOf<String, String>()
            val restoredProfiles = data.apiConfigs.map { c ->
                val oldId = c.id
                val newId = java.util.UUID.randomUUID().toString()
                if (oldId.isNotBlank()) idMap[oldId] = newId
                ApiProfile(
                    id = newId,
                    name = c.name, baseUrl = c.baseUrl, apiKey = c.apiKey, model = c.model,
                    category = c.category.ifBlank { ApiCategory.CHAT },
                    temperature = c.temperature, topP = c.topP,
                    maxTokens = c.maxTokens, contextMessages = c.contextMessages,
                    streamEnabled = c.streamEnabled, topK = c.topK,
                    presencePenalty = c.presencePenalty, frequencyPenalty = c.frequencyPenalty,
                    repetitionPenalty = c.repetitionPenalty,
                    createdAt = if (c.createdAt > 0) c.createdAt else System.currentTimeMillis()
                )
            }
            fun remap(id: String?): String? = if (id.isNullOrBlank()) null else idMap[id]

            db.withTransaction {
                db.messageDao().deleteAll()
                db.summaryDao().deleteAll()
                db.memoryDao().deleteAll()
                db.presetDao().deleteAll()
                db.sessionDao().deleteAll()
                db.characterDao().deleteAll()

                data.characters.forEach { db.characterDao().insert(it) }
                data.sessions.forEach { s ->
                    db.sessionDao().insert(
                        s.copy(
                            overrideProfileId = remap(s.overrideProfileId),
                            memoryProfileId = remap(s.memoryProfileId),
                            embeddingProfileId = remap(s.embeddingProfileId),
                            ttsProfileId = remap(s.ttsProfileId),
                            imageProfileId = remap(s.imageProfileId)
                        )
                    )
                }
                data.messages.forEach { db.messageDao().insert(it) }
                data.memories.forEach { db.memoryDao().insert(it) }
                data.summaries.forEach { db.summaryDao().insert(it) }
                data.presets.forEach { db.presetDao().insert(it) }
            }
            if (restoredProfiles.isNotEmpty()) apiConfigRepo.replaceAll(restoredProfiles)
            Result.success(
                "已导入 ${data.characters.size} 个角色、${data.sessions.size} 个会话、${data.messages.size} 条消息、" +
                    "${data.memories.size} 条记忆、${restoredProfiles.size} 套 API 配置"
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
