package com.rpchat.app.domain

import com.rpchat.app.data.db.CharacterEntity
import com.rpchat.app.data.db.MemoryEntity
import com.rpchat.app.data.model.ChatMessage
import com.rpchat.app.data.model.MessageRole

/**
 * 把角色模板 + 记忆文档 + 记忆条目 + RAG 召回 + 会话备注拼装为 system prompt。
 * 占位符：{{char}} {{user}} {{memory}} {{description}} {{opening}} {{example}}
 */
class PromptBuilder {

    fun buildSystemPrompt(
        character: CharacterEntity,
        userName: String = "用户",
        sessionNote: String = "",
        sessionMemoryDoc: String = "",
        memoryEntries: List<MemoryEntity> = emptyList(),
        ragText: String = "",
        /** 酒馆预设的提示词模板/jailbreak，置于最前作为基础指令 */
        presetPrompt: String = "",
        /** 角色状态面板说明（开启后要求模型在回复末尾附带 <state> 状态块） */
        statePrompt: String = ""
    ): String {
        val memoryDocText = buildString {
            if (character.memoryDoc.isNotBlank()) append(character.memoryDoc)
            if (sessionMemoryDoc.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append("[会话记忆文档]\n").append(sessionMemoryDoc)
            }
        }.trim()

        val variables = mapOf(
            "char" to character.name,
            "user" to userName,
            "memory" to memoryDocText,
            "description" to character.description,
            "opening" to character.opening,
            "example" to character.exampleDialogue
        )

        val parts = mutableListOf<String>()
        // 酒馆预设提示词模板（最高优先级，作为基础指令）
        if (presetPrompt.isNotBlank()) {
            parts += replace(presetPrompt, variables)
        }
        if (character.customPrefix.isNotBlank()) {
            parts += replace(character.customPrefix, variables)
        }
        if (character.description.isNotBlank()) {
            parts += replace(character.description, variables)
        }
        // 记忆文档：角色级 + 会话级合并，统一注入
        if (memoryDocText.isNotBlank()) {
            parts += "【记忆文档】\n" + replace(memoryDocText, variables)
        }
        // 结构化记忆条目
        if (memoryEntries.isNotEmpty()) {
            parts += formatEntries(memoryEntries)
        }
        // RAG 召回（按当前查询动态注入）
        if (ragText.isNotBlank()) {
            parts += ragText
        }
        if (sessionNote.isNotBlank()) {
            parts += "【会话备注】\n" + sessionNote
        }
        if (character.exampleDialogue.isNotBlank()) {
            parts += "【示例对白】\n" + replace(character.exampleDialogue, variables)
        }
        if (character.customSuffix.isNotBlank()) {
            parts += replace(character.customSuffix, variables)
        }
        // 角色状态面板说明放在 system prompt 最后：离模型输出最近，遵守率最高
        if (statePrompt.isNotBlank()) {
            parts += "【角色状态面板（必须遵守）】\n" + statePrompt
        }
        return parts.joinToString("\n\n").trim()
    }

    /** 记忆条目格式化为 prompt 片段 */
    fun formatEntries(entries: List<MemoryEntity>): String = buildString {
        appendLine("【记忆条目】")
        entries.forEachIndexed { index, item ->
            val tag = if (item.category.isNotBlank()) "（${item.category}）" else ""
            appendLine("${index + 1}. ${item.content}$tag")
        }
    }.trim()

    /**
     * 生成最终请求 messages：system + 最近 contextMessages 条历史。
     * 历史中的 system 消息会被跳过。
     */
    fun buildMessages(
        systemPrompt: String,
        history: List<ChatMessage>,
        contextMessages: Int,
        userInput: String
    ): List<ChatMessage> {
        val recent = history
            .filter { it.role != MessageRole.SYSTEM }
            .takeLast(contextMessages.coerceAtLeast(0))
        val result = mutableListOf<ChatMessage>()
        result += ChatMessage(role = MessageRole.SYSTEM, content = systemPrompt)
        result += recent
        if (userInput.isNotBlank()) {
            result += ChatMessage(role = MessageRole.USER, content = userInput)
        }
        return result
    }

    fun replace(template: String, variables: Map<String, String>): String {
        var out = template
        for ((key, value) in variables) {
            out = out.replace("{{$key}}", value)
        }
        return out
    }
}
