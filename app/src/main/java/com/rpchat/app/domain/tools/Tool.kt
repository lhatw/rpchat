package com.rpchat.app.domain.tools

import com.google.gson.JsonObject

/** 工具定义：给模型的 function calling schema + 执行逻辑（含调用上下文 角色id/会话id） */
data class Tool(
    val name: String,
    val description: String,
    /** 参数 schema（简化：参数名 -> 类型 -> 描述），用于生成 JSON Schema */
    val properties: Map<String, Param> = emptyMap(),
    val required: List<String> = emptyList(),
    val execute: suspend (args: JsonObject, characterId: Long, sessionId: Long) -> String
) {
    data class Param(val type: String, val description: String)

    /** 生成 OpenAI tools 数组的单个元素（用 Map 便于 Gson 序列化） */
    fun toOpenAITool(): Map<String, Any> {
        val props = properties.mapValues { (_, p) ->
            mapOf("type" to p.type, "description" to p.description)
        }
        return mapOf(
            "type" to "function",
            "function" to mapOf(
                "name" to name,
                "description" to description,
                "parameters" to mapOf(
                    "type" to "object",
                    "properties" to props,
                    "required" to required
                )
            )
        )
    }
}
