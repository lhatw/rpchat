package com.rpchat.app.util

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * 头像存储：把用户从图库选中的图片复制到应用私有目录，避免原图被删后头像失效。
 * 只存私有目录，不写入系统相册。
 */
class AvatarStore(private val context: Context) {
    private val dir: File
        get() = File(context.filesDir, "avatars").apply { if (!exists()) mkdirs() }

    /** 复制 Uri 图片到私有目录，返回本地绝对路径 */
    fun saveFromUri(uri: Uri): Result<String> = try {
        val ext = when (context.contentResolver.getType(uri)) {
            "image/png" -> ".png"
            "image/webp" -> ".webp"
            "image/heic" -> ".heic"
            else -> ".jpg"
        }
        val file = File(dir, "avatar_${UUID.randomUUID()}$ext")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw Exception("无法读取图片")
        input.use { inputStream ->
            file.outputStream().use { output -> inputStream.copyTo(output) }
        }
        Result.success(file.absolutePath)
    } catch (e: Exception) {
        Result.failure(e)
    }

    /** 删除旧头像文件（存在且是私有目录下才删） */
    fun delete(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val file = File(path)
            if (file.exists() && file.parentFile?.absolutePath == dir.absolutePath) {
                file.delete()
            }
        } catch (_: Exception) { }
    }
}
