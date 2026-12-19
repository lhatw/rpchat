package com.rpchat.app.data.model

/**
 * API 连接配置（BYOK）。存于 DataStore，使用 Gson 序列化为 JSON 列表。
 */
data class ApiProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    /** 配置分类：对话/文本、向量检索、TTS、图像生成 等 */
    val category: String = ApiCategory.CHAT,
    val temperature: Float = 0.8f,
    val topP: Float = 0.9f,
    val maxTokens: Int = 2048,
    val contextMessages: Int = 40,
    val streamEnabled: Boolean = true,
    /** 酒馆预设可选参数：为空则不发送，交给服务端默认 */
    val topK: Int? = null,
    val presencePenalty: Float? = null,
    val frequencyPenalty: Float? = null,
    val repetitionPenalty: Float? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    /** 仅展示 Key 尾号，避免明文泄露 */
    fun maskedKey(): String = when {
        apiKey.length <= 6 -> "••••"
        else -> "••••" + apiKey.takeLast(4)
    }

    fun normalizedBaseUrl(): String = baseUrl.trim().trimEnd('/')
}

/** 角色模板：一组提示词片段，发送时拼装为 system prompt */
data class CharacterTemplate(
    val id: Long = 0,
    val name: String,
    val avatarUri: String? = null,
    val description: String = "",
    val opening: String = "",
    val memoryDoc: String = "",
    val exampleDialogue: String = "",
    val customPrefix: String = "",
    val customSuffix: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/** 会话（含会话级独立设置：模型 / 推理参数 / 会话记忆文档） */
data class ChatSession(
    val id: Long = 0,
    val characterId: Long,
    val title: String,
    val note: String = "",
    val pinned: Boolean = false,
    /** 是否启用会话级设置覆盖全局 API 配置 */
    val useSessionOverride: Boolean = false,
    /** 会话指定使用的 API 配置 id；为空则用全局默认 */
    val overrideProfileId: String? = null,
    /** 会话指定模型名；为空则用配置的模型 */
    val overrideModel: String? = null,
    val temperature: Float? = null,
    val topP: Float? = null,
    val maxTokens: Int? = null,
    val contextMessages: Int? = null,
    /** 会话记忆文档（独立于角色记忆文档，追加注入） */
    val sessionMemoryDoc: String = "",
    /** 是否启用轻量 RAG 检索注入 */
    val ragEnabled: Boolean = false,
    /** RAG 召回条数 */
    val ragTopK: Int = 3,
    /** 上下文策略：0=仅截断 1=分层摘要 */
    val contextStrategy: Int = 0,
    /** token 预算（含 system+历史+回复预留），0 表示用全局默认 */
    val tokenBudget: Int = 0,
    /** 是否启用工具调用 */
    val toolsEnabled: Boolean = false,
    /** 记忆助手专用 API 配置 id（为空用全局默认） */
    val memoryProfileId: String? = null,
    /** 向量检索专用 API 配置 id（为空用配置分类里的向量配置） */
    val embeddingProfileId: String? = null,
    /** TTS 专用 API 配置 id */
    val ttsProfileId: String? = null,
    /** 图像生成专用 API 配置 id */
    val imageProfileId: String? = null,
    /** 检索方式：0=自动(有向量配置则用向量) 1=本地字符 2=向量API */
    val retrievalMode: Int = 0,
    /** 上次记忆总结覆盖到的消息 id（增量总结起点） */
    val lastSummaryMsgId: Long = 0,
    /** 角色状态面板：是否启用（每轮要求模型附带 <state>{...}</state> 并解析持久化） */
    val stateEnabled: Boolean = false,
    /** 状态字段定义（JSON 字符串数组；为空用默认字段 时间/地点/好感度/心情） */
    val stateSchema: String = "",
    /** 当前状态值（JSON 对象，键为字段名） */
    val stateJson: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/** 记忆条目（记忆系统的结构化单元） */
data class MemoryEntry(
    val id: Long = 0,
    /** 归属角色；0 表示全局 */
    val characterId: Long = 0,
    /** 归属会话；0 表示角色级（跨会话），>0 表示仅该会话 */
    val sessionId: Long = 0,
    val content: String,
    /** 分类标签，如「人物」「世界观」「剧情」 */
    val category: String = "",
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/** 消息角色 */
enum class MessageRole { SYSTEM, USER, ASSISTANT }

/** 消息 */
data class ChatMessage(
    val id: Long = 0,
    val sessionId: Long = 0,
    val role: MessageRole,
    val content: String,
    val createdAt: Long = System.currentTimeMillis()
)

/** 工具调用：发送给模型的消息（role 可为 system/user/assistant/tool） */
data class ToolChatMessage(
    val role: String,
    val content: String? = null,
    val toolCallId: String? = null,
    val toolCalls: List<ToolCallOut>? = null
) {
    data class ToolCallOut(val id: String, val name: String, val arguments: String)
}

/** 分层摘要：level 0=对原文分块摘要，level 1=对 level0 摘要再汇总 */
data class ContextSummary(
    val id: Long = 0,
    val sessionId: Long,
    val level: Int = 0,
    /** 覆盖的消息 id 范围 [startMsgId, endMsgId] */
    val startMsgId: Long = 0,
    val endMsgId: Long = 0,
    val content: String,
    val tokenEstimate: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/** 技能（SKILL.md 导入或内置） */
data class SkillInfo(
    val id: Long = 0,
    val name: String,
    val description: String,
    /** SKILL.md 绝对路径（应用私有目录） */
    val path: String,
    val enabled: Boolean = false,
    val builtin: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

/** 上下文构成统计（用于预算可视化） */
data class ContextBreakdown(
    val systemTokens: Int = 0,
    val skillListTokens: Int = 0,
    val memoryTokens: Int = 0,
    val ragTokens: Int = 0,
    val summaryTokens: Int = 0,
    val historyTokens: Int = 0,
    val reserveTokens: Int = 0,
    val totalTokens: Int = 0,
    val budget: Int = 0
) {
    val usagePercent: Int get() = if (budget > 0) (totalTokens * 100 / budget) else 0
}

/** API 配置分类 */
object ApiCategory {
    const val CHAT = "对话/文本模型"
    const val EMBEDDING = "向量检索"
    const val TTS = "语音合成 TTS"
    const val IMAGE = "图像生成"
    const val OTHER = "其他"

    val ALL = listOf(CHAT, EMBEDDING, TTS, IMAGE, OTHER)
}

/** 酒馆（SillyTavern）预设：作用域 0=全局 1=角色 2=会话 */
object PresetScope {
    const val GLOBAL = 0
    const val CHARACTER = 1
    const val SESSION = 2
}

/**
 * 推理预设（从酒馆 preset JSON 导入）。
 * 所有参数可空：为空表示该级不覆盖，交给下一级回退。三级按 会话>角色>全局 逐项合并。
 */
data class Preset(
    val id: Long = 0,
    val name: String,
    /** 作用域：见 PresetScope */
    val scope: Int = PresetScope.GLOBAL,
    /** 归属 id：角色 id 或会话 id；全局为 0 */
    val ownerId: Long = 0,
    val temperature: Float? = null,
    val topP: Float? = null,
    val topK: Int? = null,
    val maxTokens: Int? = null,
    val presencePenalty: Float? = null,
    val frequencyPenalty: Float? = null,
    val repetitionPenalty: Float? = null,
    /** 提示词模板 / jailbreak，注入 system prompt */
    val promptTemplate: String = "",
    /** 是否启用（每级可有多个，启用者参与合并；同级多启用取更新的一条） */
    val enabled: Boolean = true,
    /** 原始 JSON，便于查看 */
    val rawJson: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/** 应用设置 */
data class AppSettings(
    val themeMode: Int = 0, // 0 跟随系统 1 浅色 2 深色
    val fontSize: Int = 16,
    val developerMode: Boolean = false,
    val showKeyPlain: Boolean = false,
    /** 用户昵称，用于头像末字与 {{user}} 占位符 */
    val userName: String = "用户",
    /** 用户头像本地路径（应用私有目录） */
    val userAvatarUri: String? = null,
    /** 全局默认 token 预算 */
    val tokenBudget: Int = 8000,
    /** 全局工具调用开关 */
    val toolsEnabled: Boolean = false,
    /** 自定义主题色 ARGB（0 表示不自定义） */
    val themePrimary: Long = 0L,
    /** 气泡样式：0 圆角 1 直角 2 胶囊 3 极简（无底色） */
    val bubbleStyle: Int = 0,
    /** 气泡圆角 dp（圆角样式生效） */
    val bubbleRadius: Int = 16,
    /** 气泡不透明度 0.2..1.0 */
    val bubbleAlpha: Float = 1f,
    /** 聊天字体：0 默认 1 衬线 2 等宽 3 手写 */
    val chatFont: Int = 0
)
