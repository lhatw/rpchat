package com.rpchat.app.domain

/**
 * 轻量 token 估算（无需外部 tokenizer）：
 * - CJK 字符按 1.5 token/字 估算（保守）
 * - 其他字符按 4 字符 ≈ 1 token
 * 误差存在但足以做预算控制与可视化。
 */
object TokenEstimator {
    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        var cjk = 0
        var other = 0
        for (c in text) {
            if (c.isCjk()) cjk++ else other++
        }
        // CJK 约 1.5 token/字；英文等约 0.25 token/字符
        val raw = cjk * 1.5 + other * 0.25
        return kotlin.math.ceil(raw).toInt().coerceAtLeast(0)
    }

    fun estimateMessages(messages: List<Pair<String, String>>): Int =
        messages.sumOf { estimate(it.first) + estimate(it.second) + 4 }

    private fun Char.isCjk(): Boolean =
        this in '\u4E00'..'\u9FFF' ||       // CJK 统一汉字
        this in '\u3400'..'\u4DBF' ||       // 扩展 A
        this in '\uF900'..'\uFAFF' ||       // 兼容表意文字
        this in '\u3040'..'\u30FF' ||       // 日文假名
        this in '\uAC00'..'\uD7AF'          // 韩文
}
