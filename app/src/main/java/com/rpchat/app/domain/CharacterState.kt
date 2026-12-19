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
 */
object CharacterState {
    val DEFAULT_FIELDS = listOf("时间", "地点", "好感度", "心情")
    private val gson = Gson()
    // 注意：Android ICU 正则要求花括号成对转义，未转义的 `}` 会在首次加载时抛 PatternSyntaxException
    private val blockRegex = Regex("""<state>\s*(\{.*?\})\s*</state>""", RegexOption.DOT_MATCHES_ALL)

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

    /**
     * 从模型原始回复中提取状态块。
     * @return Pair(去掉状态块后的正文, 状态更新对象)；未找到合法 JSON 块时更新对象为 null。
     *         若仅存在被截断的未闭合 `<state>` 片段（如中途停止生成），也会从正文尾部截掉。
     */
    fun parseBlock(raw: String): Pair<String, JsonObject?> {
        val matches = blockRegex.findAll(raw).toList()
        if (matches.isEmpty()) {
            val open = raw.lastIndexOf("<state>")
            if (open >= 0) {
                val tail = raw.substring(open)
                // 只有标签后像 JSON 或明显是刚输出的空标签时才截断，避免误伤正文中正常提到的 <state>
                if (tail.length <= 7 || tail.contains("\"") || tail.contains("{")) {
                    return raw.substring(0, open).trimEnd() to null
                }
            }
            return raw to null
        }
        // 取最后一个合法 JSON 块作为状态更新
        var lastObj: JsonObject? = null
        for (m in matches.asReversed()) {
            val parsed = runCatching { JsonParser.parseString(m.groupValues[1]).asJsonObject }.getOrNull()
            if (parsed != null) {
                lastObj = parsed
                break
            }
        }
        if (lastObj == null) return raw to null
        var clean = raw
        matches.reversed().forEach { m -> clean = clean.removeRange(m.range) }
        val open = clean.lastIndexOf("<state>")
        if (open >= 0) clean = clean.substring(0, open)
        // 容错：模型若用代码块包裹状态块，移除残留的 ``` 围栏行
        clean = clean.lineSequence()
            .filterNot { line ->
                val t = line.trim()
                t == "```" || t == "```json" || t == "```state"
            }
            .joinToString("\n")
        return clean.trim() to lastObj
    }

    /** 流式展示用：隐藏已经输出或正在输出的状态块，避免状态 JSON 出现在气泡中间 */
    fun stripForDisplay(raw: String): String {
        var out = raw
        while (true) {
            val m = blockRegex.find(out) ?: break
            out = out.removeRange(m.range)
        }
        val open = out.lastIndexOf("<state>")
        if (open >= 0) out = out.substring(0, open)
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
            return Item(p.asString)
        }
        return Item(el.toString())
    }

    /** 注入 system prompt 的状态面板说明 */
    fun buildPrompt(fieldList: List<String>, stateJson: String): String = buildString {
        val current = stateJson.takeIf { it.isNotBlank() } ?: "{}"
        appendLine("当前状态：$current")
        appendLine("状态字段：${fieldList.joinToString("、")}。其中数值字段（如好感度）用 0-100 的数字表示，其余用简短文字。")
        appendLine("请根据本轮剧情更新角色状态，并在回复的最后单独输出一行状态块（不要在正文中提及、不要用代码块包裹）：")
        appendLine("<state>{${fieldList.joinToString(",") { "\"$it\":\"内容\"" }}}</state>")
        appendLine("只输出发生变化或需要更新的字段即可；数值字段不加引号；状态块不会展示给用户，正文里不要重复它的内容。")
    }
}
