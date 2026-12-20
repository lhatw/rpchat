package com.rpchat.app.domain

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * 角色状态面板：
 * - 开启后提示模型在每轮回复末尾输出 `<state>{...}</state>`；
 * - 解析该 JSON，剥离标签（不展示给用户、不存入消息正文），合并进会话当前状态并持久化；
 * - 面板以字段卡片形式展示，0-100 的数值字段额外显示进度条（如好感度）。
 *
 * 解析尽量宽松：支持大小写标签、代码块包裹、多余文字/换行、单引号、尾逗号、未加引号的键名，
 * 以及无标签但回复末尾附带了含状态字段的 JSON 对象；解析失败时不会误伤正文。
 */
object CharacterState {
    val DEFAULT_FIELDS = listOf("时间", "地点", "好感度", "心情")
    private val gson = Gson()

    // 注意：Android ICU 正则要求花括号成对转义，未转义的 `}` 会在首次加载时抛 PatternSyntaxException
    private val blockRegex = Regex(
        """<(?:state|状态)>\s*(.*?)\s*</(?:state|状态)>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val openTagRegex = Regex("""<(?:state|状态)>""", RegexOption.IGNORE_CASE)
    private val fenceRegex = Regex("""```(?:json|state)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)
    private val jsonObjectRegex = Regex("""\{[^{}]*\}""")
    private val trailingCommaRegex = Regex(""",(\s*[}\]])""")
    private val bareKeyRegex = Regex("""([{,]\s*)([A-Za-z_\u4e00-\u9fa5][\w\u4e00-\u9fa5]*)(\s*:)""")
    private val numericTextRegex = Regex("""^\s*([0-9]{1,3}(?:\.[0-9]+)?)\s*(?:/\s*100|%)?\s*$""")

    data class Item(val text: String, val number: Float? = null)

    /** 解析字段定义（JSON 数组）；空/非法时回退默认字段 */
    fun fields(schema: String): List<String> {
        if (schema.isBlank()) return DEFAULT_FIELDS
        val list = runCatching {
            JsonParser.parseString(schema).asJsonArray.mapNotNull { el ->
                if (el.isJsonPrimitive) el.asString.trim().takeIf { it.isNotEmpty() } else null
            }
        }.getOrNull().orEmpty()
        return list.distinct().ifEmpty { DEFAULT_FIELDS }
    }

    fun encodeFields(fields: List<String>): String =
        gson.toJson(fields.map { it.trim() }.filter { it.isNotEmpty() }.distinct())

    /** 把文本解析为 JSON 对象，宽松处理代码围栏、单引号、尾逗号、未加引号键名、中文引号 */
    private fun parseJsonObjectLoose(text: String): JsonObject? {
        var t = text.trim()
        if (t.isEmpty()) return null
        // 去掉首尾代码围栏行
        t = t.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            .removeSuffix("```").trim()
        var body = t
        if (!body.startsWith("{")) {
            val first = body.indexOf('{')
            val last = body.lastIndexOf('}')
            if (first < 0 || last <= first) return null
            body = body.substring(first, last + 1)
        }
        fun tryParse(s: String): JsonObject? = runCatching {
            val el = JsonParser.parseString(s)
            if (el.isJsonObject) el.asJsonObject else null
        }.getOrNull()

        tryParse(body)?.let { return it }
        // 宽松修复：中文引号/单引号 -> 双引号，去尾逗号，给裸键名补引号
        var fixed = body
            .replace('“', '"').replace('”', '"')
            .replace('\'', '"')
        fixed = trailingCommaRegex.replace(fixed, "$1")
        fixed = bareKeyRegex.replace(fixed) { m ->
            "${m.groupValues[1]}\"${m.groupValues[2]}\"${m.groupValues[3]}"
        }
        tryParse(fixed)?.let { return it }
        tryParse(fixed.replace(Regex(""",(\s*[}\]])"""), "$1"))?.let { return it }
        return null
    }

    private fun hasAnyField(obj: JsonObject, fieldList: List<String>): Boolean =
        obj.keySet().any { it in fieldList }

    /**
     * 从模型原始回复中提取状态块。
     * @return Pair(去掉状态块后的正文, 状态更新对象)；未找到合法 JSON 时更新对象为 null。
     *         若仅存在被截断的未闭合 `<state>` 片段（如中途停止生成），也会从正文尾部截掉。
     */
    fun parseBlock(raw: String, fieldList: List<String> = DEFAULT_FIELDS): Pair<String, JsonObject?> {
        val matches = blockRegex.findAll(raw).toList()
        if (matches.isNotEmpty()) {
            // 取最后一个能解析为 JSON 的状态块
            var chosen: JsonObject? = null
            for (m in matches.asReversed()) {
                val obj = parseJsonObjectLoose(m.groupValues[1])
                if (obj != null) {
                    chosen = obj
                    break
                }
            }
            var clean = raw
            matches.asReversed().forEach { m -> clean = clean.removeRange(m.range) }
            // 若标签内不是 JSON（例如模型写成了纯文本），仍然把状态块从正文移除，避免露出标签
            return clean.trim() to chosen
        }

        // 没有闭合的 <state> 标签：尝试解析其中已输出的 JSON，或从正文尾部截掉
        val open = openTagRegex.findAll(raw).lastOrNull()
        if (open != null) {
            val tail = raw.substring(open.range.first + open.value.length)
            val body = raw.substring(0, open.range.first)
            val parsed = parseJsonObjectLoose(tail)
            if (parsed != null) return body.trim().removeTrailingFence() to parsed
            if (tail.length <= 7 || tail.contains("\"") || tail.contains("{") || tail.contains("：") || tail.contains(":")) {
                return body.trim().removeTrailingFence() to null
            }
        }

        // 兜底：无标签，但回复末尾带代码块/JSON（含声明的状态字段），如模型忘了写 <state> 标签
        val tailStart = (raw.length - 400).coerceAtLeast(0)
        fenceRegex.findAll(raw).toList().asReversed().forEach { fm ->
            if (fm.range.first >= tailStart) {
                val inner = parseJsonObjectLoose(fm.groupValues[1])
                if (inner != null && hasAnyField(inner, fieldList)) {
                    return raw.removeRange(fm.range).trimEnd() to inner
                }
            }
        }
        jsonObjectRegex.findAll(raw).toList().asReversed().forEach { jm ->
            if (jm.range.first >= tailStart) {
                val obj = parseJsonObjectLoose(jm.value)
                if (obj != null && hasAnyField(obj, fieldList)) {
                    return raw.removeRange(jm.range).trimEnd().removeTrailingFence() to obj
                }
            }
        }
        return raw to null
    }

    /**
     * 供独立提取调用使用：从模型仅返回的文本里找出状态 JSON 对象（必须包含声明的字段）。
     * 忽略正文中的普通文字；解析宽松（代码块/单引号/尾逗号/裸键名）。
     */
    fun extractStateJson(text: String, fieldList: List<String>): JsonObject? {
        parseJsonObjectLoose(text)?.let { if (hasAnyField(it, fieldList)) return it }
        fenceRegex.findAll(text).toList().asReversed().forEach { fm ->
            val obj = parseJsonObjectLoose(fm.groupValues[1])
            if (obj != null && hasAnyField(obj, fieldList)) return obj
        }
        jsonObjectRegex.findAll(text).toList().asReversed().forEach { jm ->
            val obj = parseJsonObjectLoose(jm.value)
            if (obj != null && hasAnyField(obj, fieldList)) return obj
        }
        return null
    }

    private fun String.removeTrailingFence(): String =
        this.lineSequence()
            .filterNot { line ->
                val t = line.trim()
                t == "```" || t == "```json" || t == "```JSON" || t == "```state"
            }
            .joinToString("\n")
            .trimEnd()

    /**
     * 流式展示用：隐藏已经输出或正在输出的状态块，避免状态 JSON 出现在气泡中间。
     * 只处理 <state> 标签/代码围栏，绝不裁剪普通正文（含用户自己提示词生成的 时间/地点 等行）。
     */
    fun stripForDisplay(raw: String): String {
        var out = blockRegex.replace(raw, "")
        val open = openTagRegex.find(out)
        if (open != null) out = out.substring(0, open.range.first)
        // 仅在 <state> 标签已出现时，才隐藏其后未闭合/未解析的 ``` 围栏；正文开头的代码块不动
        val lastFence = out.lastIndexOf("```")
        if (lastFence >= 0) {
            val tail = out.substring(lastFence)
            val stateGone = out.lastIndexOf("<state>", ignoreCase = true) >= 0 ||
                out.lastIndexOf("</state>", ignoreCase = true) >= 0 ||
                out.lastIndexOf("<状态>", ignoreCase = true) >= 0
            if (!tail.contains("\n```") && tail.length < 600 && stateGone) {
                out = out.substring(0, lastFence)
            }
        }
        return out.trimEnd()
    }

    /** 把更新合并进已有状态，只保留字段表中声明的字段，按字段顺序输出 */
    fun merge(existingJson: String, updates: JsonObject, fieldList: List<String>): String {
        val existing = runCatching { JsonParser.parseString(existingJson).asJsonObject }.getOrNull()
        val out = JsonObject()
        fieldList.forEach { name ->
            val upd = updates.get(name)
            val cur = existing?.get(name)
            val value: JsonElement? = when {
                upd != null && upd.isJsonPrimitive -> upd
                cur != null && cur.isJsonPrimitive -> cur
                else -> null
            }
            if (value != null) out.add(name, value)
        }
        return out.toString()
    }

    /** 供面板展示：按字段顺序给出 (字段名, 展示值/数值) */
    fun items(stateJson: String, fieldList: List<String>): List<Pair<String, Item>> {
        val obj = runCatching { JsonParser.parseString(stateJson).asJsonObject }.getOrNull()
            ?: return fieldList.map { it to Item("") }
        return fieldList.map { name -> name to toItem(obj.get(name)) }
    }

    private fun toItem(el: JsonElement?): Item {
        if (el == null || el.isJsonNull) return Item("")
        if (el.isJsonPrimitive) {
            val p = el.asJsonPrimitive
            if (p.isNumber) {
                val d = p.asDouble
                val text = if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()
                val number = if (d in 0.0..100.0) d.toFloat() else null
                return Item(text, number)
            }
            val s = p.asString
            // 纯文本状态值里的数字（如 "70"、"70/100"）也按数值字段处理，方便显示进度条
            numericTextRegex.matchEntire(s)?.let { m ->
                val d = m.groupValues[1].toFloatOrNull()
                if (d != null && d in 0f..100f) return Item(m.groupValues[1], d)
            }
            return Item(s)
        }
        return Item(el.toString())
    }

    /** 注入 system prompt 的状态面板说明（放在 system prompt 最后，强化格式与必填要求） */
    fun buildPrompt(fieldList: List<String>, stateJson: String): String = buildString {
        val current = stateJson.takeIf { it.isNotBlank() } ?: "{}"
        val example = fieldList.joinToString(",") { name ->
            val value = if (name.contains("好感") || name.contains("度") || name.contains("值")) "60" else "\"当前${name}\""
            "\"$name\":$value"
        }
        appendLine("当前状态：$current")
        appendLine("状态字段：${fieldList.joinToString("、")}。数值字段（如好感度）用 0-100 的数字表示，其余用简短文字。")
        appendLine("【必须遵守】每次回复结束时，都必须在正文最后另起一行输出状态块，格式严格为：")
        appendLine("<state>{$example}</state>")
        appendLine("要求：1) 每轮都必须输出，即使状态没有变化也要输出当前状态；2) 只输出需要更新或变化的字段即可；3) 数值字段直接写数字不要加引号；4) 标签内必须是合法 JSON；5) 不要用代码块包裹；6) 状态块不会展示给用户，正文中不要重复或提及它。")
    }
}
