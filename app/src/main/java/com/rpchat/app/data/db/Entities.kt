package com.rpchat.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.rpchat.app.data.model.MessageRole

@Entity(tableName = "characters")
data class CharacterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "avatar_uri") val avatarUri: String? = null,
    val description: String = "",
    val opening: String = "",
    @ColumnInfo(name = "memory_doc") val memoryDoc: String = "",
    @ColumnInfo(name = "example_dialogue") val exampleDialogue: String = "",
    @ColumnInfo(name = "custom_prefix") val customPrefix: String = "",
    @ColumnInfo(name = "custom_suffix") val customSuffix: String = "",
    @ColumnInfo(name = "background_uri") val backgroundUri: String? = null,
    @ColumnInfo(name = "background_color") val backgroundColor: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "character_id") val characterId: Long,
    val title: String,
    val note: String = "",
    val pinned: Boolean = false,
    // ===== 会话级独立设置 =====
    @ColumnInfo(name = "use_session_override") val useSessionOverride: Boolean = false,
    @ColumnInfo(name = "override_profile_id") val overrideProfileId: String? = null,
    @ColumnInfo(name = "override_model") val overrideModel: String? = null,
    val temperature: Float? = null,
    @ColumnInfo(name = "top_p") val topP: Float? = null,
    @ColumnInfo(name = "max_tokens") val maxTokens: Int? = null,
    @ColumnInfo(name = "context_messages") val contextMessages: Int? = null,
    @ColumnInfo(name = "session_memory_doc") val sessionMemoryDoc: String = "",
    @ColumnInfo(name = "rag_enabled") val ragEnabled: Boolean = false,
    @ColumnInfo(name = "rag_top_k") val ragTopK: Int = 3,
    @ColumnInfo(name = "context_strategy") val contextStrategy: Int = 0,
    @ColumnInfo(name = "token_budget") val tokenBudget: Int = 0,
    @ColumnInfo(name = "tools_enabled") val toolsEnabled: Boolean = false,
    @ColumnInfo(name = "memory_profile_id") val memoryProfileId: String? = null,
    @ColumnInfo(name = "embedding_profile_id") val embeddingProfileId: String? = null,
    @ColumnInfo(name = "tts_profile_id") val ttsProfileId: String? = null,
    @ColumnInfo(name = "image_profile_id") val imageProfileId: String? = null,
    @ColumnInfo(name = "retrieval_mode") val retrievalMode: Int = 0,
    @ColumnInfo(name = "last_summary_msg_id") val lastSummaryMsgId: Long = 0,
    /** 角色状态面板：开关 / 字段定义 JSON 数组 / 当前状态 JSON 对象 */
    @ColumnInfo(name = "state_enabled") val stateEnabled: Boolean = false,
    @ColumnInfo(name = "state_schema") val stateSchema: String = "",
    @ColumnInfo(name = "state_json") val stateJson: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long,
    val role: MessageRole,
    val content: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "context_summaries")
data class SummaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long,
    val level: Int = 0,
    @ColumnInfo(name = "start_msg_id") val startMsgId: Long = 0,
    @ColumnInfo(name = "end_msg_id") val endMsgId: Long = 0,
    val content: String,
    @ColumnInfo(name = "token_estimate") val tokenEstimate: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "skills")
data class SkillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val path: String,
    val enabled: Boolean = false,
    val builtin: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

/** 酒馆预设（三级作用域：全局/角色/会话） */
@Entity(tableName = "presets")
data class PresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val scope: Int = 0,
    @ColumnInfo(name = "owner_id") val ownerId: Long = 0,
    val temperature: Float? = null,
    @ColumnInfo(name = "top_p") val topP: Float? = null,
    @ColumnInfo(name = "top_k") val topK: Int? = null,
    @ColumnInfo(name = "max_tokens") val maxTokens: Int? = null,
    @ColumnInfo(name = "presence_penalty") val presencePenalty: Float? = null,
    @ColumnInfo(name = "frequency_penalty") val frequencyPenalty: Float? = null,
    @ColumnInfo(name = "repetition_penalty") val repetitionPenalty: Float? = null,
    @ColumnInfo(name = "prompt_template") val promptTemplate: String = "",
    val enabled: Boolean = true,
    @ColumnInfo(name = "raw_json") val rawJson: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "character_id") val characterId: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long = 0,
    val content: String,
    val category: String = "",
    val enabled: Boolean = true,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis()
)
