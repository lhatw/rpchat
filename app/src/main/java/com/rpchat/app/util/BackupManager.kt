package com.rpchat.app.util

import com.google.gson.GsonBuilder
import com.rpchat.app.data.db.AppDatabase
import com.rpchat.app.data.datastore.ApiConfigRepository
import com.rpchat.app.data.db.CharacterEntity
import com.rpchat.app.data.db.SessionEntity
import com.rpchat.app.data.db.MessageEntity
import com.rpchat.app.data.db.MemoryEntity
import com.rpchat.app.data.model.ApiCategory
import com.rpchat.app.data.model.ApiProfile
import kotlinx.coroutines.flow.first

/** 全量备份：角色 + 会话 + 消息 + API 配置，导出为单个 JSON */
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
        val apiConfigs: List<ApiConfigCloud> = emptyList()
    )

    /** API 配置以明文 Key 导出（备份文件用户自行保管） */
    data class ApiConfigCloud(
        val name: String,
        val baseUrl: String,
        val apiKey: String,
        val model: String,
        val category: String = com.rpchat.app.data.model.ApiCategory.CHAT,
        val temperature: Float,
        val topP: Float,
        val maxTokens: Int,
        val contextMessages: Int
    )

    suspend fun export(): String {
        val state = apiConfigRepo.state.first()
        val configs = state.profiles.map {
            ApiConfigCloud(
                name = it.name, baseUrl = it.baseUrl, apiKey = it.apiKey, model = it.model,
                category = it.category, temperature = it.temperature, topP = it.topP,
                maxTokens = it.maxTokens, contextMessages = it.contextMessages
            )
        }
        return gson.toJson(
            BackupData(
                characters = db.characterDao().getAllOnce(),
                sessions = db.sessionDao().getAllOnce(),
                messages = db.messageDao().getAllOnce(),
                memories = db.memoryDao().getAllOnce(),
                apiConfigs = configs
            )
        )
    }

    /** 返回导入结果说明 */
    suspend fun import(json: String): Result<String> {
        return try {
            val data = gson.fromJson(json, BackupData::class.java)
                ?: return Result.failure(Exception("文件为空或格式错误"))
            if (data.format != "rpchat-backup-v1") {
                return Result.failure(Exception("不是支持的备份格式"))
            }
            // 清空现有数据
            db.messageDao().deleteAll()
            db.memoryDao().deleteAll()
            db.sessionDao().deleteAll()
            db.characterDao().deleteAll()
            // 恢复：角色用原 id 插入以保留与会话的外键关联
            data.characters.forEach { db.characterDao().insert(it) }
            data.sessions.forEach { db.sessionDao().insert(it) }
            data.messages.forEach { db.messageDao().insert(it) }
            data.memories.forEach { db.memoryDao().insert(it) }
            // 恢复 API 配置（明文 Key 交由 repository 重新混淆存储）
            val restoredProfiles = data.apiConfigs.map { c ->
                ApiProfile(
                    id = java.util.UUID.randomUUID().toString(),
                    name = c.name, baseUrl = c.baseUrl, apiKey = c.apiKey, model = c.model,
                    category = c.category.ifBlank { ApiCategory.CHAT },
                    temperature = c.temperature, topP = c.topP,
                    maxTokens = c.maxTokens, contextMessages = c.contextMessages
                )
            }
            if (restoredProfiles.isNotEmpty()) apiConfigRepo.replaceAll(restoredProfiles)
            Result.success("已导入 ${data.characters.size} 个角色、${data.sessions.size} 个会话、${data.messages.size} 条消息、${data.memories.size} 条记忆、${restoredProfiles.size} 套 API 配置")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
