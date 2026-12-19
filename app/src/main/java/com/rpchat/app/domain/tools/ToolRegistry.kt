package com.rpchat.app.domain.tools

import android.content.Context
import com.google.gson.JsonObject
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.MemoryEntity
import com.rpchat.app.domain.SkillManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 内置工具注册表：可由模型通过 function calling 调用。调用上下文（角色/会话）按次传入，避免并发串会话。 */
class ToolRegistry(private val container: AppContainer, private val appContext: Context) {
    private val client = OkHttpClient.Builder().build()

    private val tools = mutableListOf<Tool>()

    init {
        registerBuiltins()
    }

    fun all(): List<Tool> = tools.toList()

    fun toOpenAITools(): List<Map<String, Any>> = tools.map { it.toOpenAITool() }

    suspend fun execute(name: String, args: JsonObject, characterId: Long, sessionId: Long): String {
        val tool = tools.firstOrNull { it.name == name }
            ?: return "错误：未知工具 $name"
        return try {
            tool.execute(args, characterId, sessionId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            "工具执行失败：${e.message ?: "未知错误"}"
        }
    }

    private fun registerBuiltins() {
        tools += Tool(
            name = "load_skill",
            description = "按技能名加载技能的完整说明（SKILL.md 正文）。在需要使用某技能时先调用此工具。",
            properties = mapOf("name" to Tool.Param("string", "技能名称")),
            required = listOf("name")
        ) { args, _, _ ->
            val name = args.get("name")?.asString ?: ""
            val skill = container.database.skillDao().getByName(name)
                ?: return@Tool "未找到技能：$name"
            SkillManager.loadBody(skill)
        }

        tools += Tool(
            name = "memory_add",
            description = "添加一条记忆（角色级或会话级），用于长期记住人物、设定、剧情。",
            properties = mapOf(
                "content" to Tool.Param("string", "记忆内容"),
                "category" to Tool.Param("string", "分类标签，如人物/世界观/剧情"),
                "scope" to Tool.Param("string", "作用域：character=角色级 或 session=会话级")
            ),
            required = listOf("content")
        ) { args, characterId, sessionId ->
            val content = args.get("content")?.asString ?: ""
            val category = args.get("category")?.asString ?: ""
            val scope = args.get("scope")?.asString ?: "character"
            if (content.isBlank()) "错误：内容为空"
            else {
                container.database.memoryDao().insert(
                    MemoryEntity(
                        characterId = characterId,
                        sessionId = if (scope == "session") sessionId else 0L,
                        content = content,
                        category = category
                    )
                )
                "记忆已保存"
            }
        }

        tools += Tool(
            name = "memory_search",
            description = "搜索已保存的记忆，返回与关键词相关的条目。",
            properties = mapOf("query" to Tool.Param("string", "搜索关键词")),
            required = listOf("query")
        ) { args, characterId, sessionId ->
            val query = args.get("query")?.asString ?: ""
            val all = container.database.memoryDao().getForChatOnce(characterId, sessionId)
            val scored = container.memoryRetriever.retrieve(all, query, 5)
            if (scored.isEmpty()) "没有找到相关记忆"
            else container.memoryRetriever.formatForPrompt(scored)
        }

        tools += Tool(
            name = "file_read",
            description = "读取应用私有目录下技能或资料文件的内容。仅允许访问 filesDir 内的文件。",
            properties = mapOf("name" to Tool.Param("string", "文件名或相对路径")),
            required = listOf("name")
        ) { args, _, _ ->
            val name = args.get("name")?.asString ?: ""
            val base = appContext.filesDir.canonicalPath
            val file = File(appContext.filesDir, name)
            val canonical = file.canonicalPath
            // 必须带分隔符，防止 ../filesX 之类的前缀绕过
            val allowed = canonical == base || canonical.startsWith(base + File.separator)
            if (!allowed) "错误：禁止访问私有目录之外的文件"
            else if (!file.exists()) "文件不存在：$name"
            else if (file.length() > 200_000) "文件过大（>200KB），不予读取"
            else file.readText()
        }

        tools += Tool(
            name = "http_get",
            description = "发起 HTTP GET 请求获取网页或 API 数据（仅用于文本响应）。",
            properties = mapOf("url" to Tool.Param("string", "完整的 http/https URL")),
            required = listOf("url")
        ) { args, _, _ ->
            val url = args.get("url")?.asString ?: ""
            if (!url.startsWith("http://") && !url.startsWith("https://")) "错误：仅支持 http/https"
            else withContext(Dispatchers.IO) {
                try {
                    val request = Request.Builder().url(url).build()
                    client.newCall(request).execute().use { resp ->
                        // 只读取前 4000 字符，避免整包读入内存
                        val sb = StringBuilder()
                        resp.body?.charStream()?.use { reader ->
                            val buf = CharArray(1024)
                            while (sb.length < 4000) {
                                val n = reader.read(buf, 0, minOf(buf.size, 4000 - sb.length))
                                if (n < 0) break
                                sb.append(buf, 0, n)
                            }
                        }
                        "HTTP ${resp.code}\n$sb"
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "请求失败：${e.message}"
                }
            }
        }

        tools += Tool(
            name = "calculator",
            description = "计算数学表达式（四则运算与常见函数）。",
            properties = mapOf("expression" to Tool.Param("string", "数学表达式，如 (12+3)*2")),
            required = listOf("expression")
        ) { args, _, _ ->
            val expr = args.get("expression")?.asString ?: ""
            evalExpression(expr)
        }

        tools += Tool(
            name = "current_time",
            description = "获取当前日期与时间。",
            properties = emptyMap(),
            required = emptyList()
        ) { _, _, _ ->
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        }
    }

    private fun evalExpression(expr: String): String {
        // 只放行安全字符，防止脚本注入
        if (!expr.matches(Regex("[0-9+\\-*/().% \\t]+"))) return "错误：表达式含非法字符"
        return try {
            // 简单四则运算实现（不用 ScriptEngine，Android 不带 javax.script）
            val result = Evaluator(expr).eval()
            result.toString()
        } catch (e: Exception) {
            "计算失败：${e.message}"
        }
    }

    /** 递归下降四则运算求值器 */
    private class Evaluator(private val input: String) {
        private var pos = 0
        fun eval(): Double {
            val v = expr()
            skipWs()
            require(pos == input.length) { "表达式格式错误" }
            return v
        }
        private fun expr(): Double {
            var v = term()
            while (true) {
                skipWs()
                val op = peek()
                if (op != '+' && op != '-') break
                pos++
                val r = term()
                v = if (op == '+') v + r else v - r
            }
            return v
        }
        private fun term(): Double {
            var v = factor()
            while (true) {
                skipWs()
                val op = peek()
                if (op != '*' && op != '/' && op != '%') break
                pos++
                val r = factor()
                v = when (op) {
                    '*' -> v * r
                    '/' -> if (r == 0.0) throw Exception("除数为 0") else v / r
                    else -> v % r
                }
            }
            return v
        }
        private fun factor(): Double {
            skipWs()
            if (peek() == '-') { pos++; return -factor() }
            if (peek() == '+') { pos++; return factor() }
            if (peek() == '(') {
                pos++
                val v = expr()
                skipWs()
                require(peek() == ')') { "缺少右括号" }
                pos++
                return v
            }
            val start = pos
            while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) pos++
            require(pos > start) { "表达式格式错误" }
            return input.substring(start, pos).toDouble()
        }
        private fun peek(): Char = if (pos < input.length) input[pos] else '\u0000'
        private fun skipWs() { while (pos < input.length && input[pos].isWhitespace()) pos++ }
    }
}
