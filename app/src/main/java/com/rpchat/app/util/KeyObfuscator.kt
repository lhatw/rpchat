package com.rpchat.app.util

/**
 * 轻量 Key 混淆：仅防止明文直接落盘被随手看到，非强加密。
 * 适合本机测试场景；使用 Base64 + 固定盐异或。
 */
object KeyObfuscator {
    private const val SALT = "rpchat-local-key-2026"

    fun encode(plain: String): String {
        if (plain.isEmpty()) return ""
        val bytes = plain.toByteArray(Charsets.UTF_8)
        val saltBytes = SALT.toByteArray(Charsets.UTF_8)
        val obfuscated = ByteArray(bytes.size) { i -> (bytes[i].toInt() xor saltBytes[i % saltBytes.size].toInt()).toByte() }
        return android.util.Base64.encodeToString(obfuscated, android.util.Base64.NO_WRAP)
    }

    fun decode(encoded: String): String {
        if (encoded.isEmpty()) return ""
        return try {
            val bytes = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
            val saltBytes = SALT.toByteArray(Charsets.UTF_8)
            val plain = ByteArray(bytes.size) { i -> (bytes[i].toInt() xor saltBytes[i % saltBytes.size].toInt()).toByte() }
            String(plain, Charsets.UTF_8)
        } catch (e: Exception) {
            ""
        }
    }
}
