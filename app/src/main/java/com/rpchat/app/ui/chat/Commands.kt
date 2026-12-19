package com.rpchat.app.ui.chat

/** 内置斜杠指令定义（输入框输入 / 时提示） */
data class ChatCommand(
    val command: String,
    val usage: String,
    val description: String
) {
    /** 是否为"带参数"指令（需要空格） */
    val needsArg: Boolean get() = usage.contains(" ")
}

object Commands {
    val ALL = listOf(
        ChatCommand("/记忆", "/记忆 问题", "基于记忆文档与记忆条目回答提问"),
        ChatCommand("/清空", "/清空", "清空当前会话的全部聊天记录"),
        ChatCommand("/重生成", "/重生成", "重新生成最后一条 AI 回复"),
        ChatCommand("/帮助", "/帮助", "显示所有可用指令")
    )

    /** 根据当前输入过滤指令 */
    fun filter(input: String): List<ChatCommand> {
        if (!input.startsWith("/")) return emptyList()
        val query = input.removePrefix("/").substringBefore(" ").trim()
        return ALL.filter { it.command.removePrefix("/").startsWith(query, ignoreCase = true) }
    }
}
