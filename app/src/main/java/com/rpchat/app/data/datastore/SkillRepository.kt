package com.rpchat.app.data.datastore

import android.content.Context
import android.net.Uri
import com.rpchat.app.data.db.AppDatabase
import com.rpchat.app.data.db.SkillEntity
import com.rpchat.app.domain.SkillManager
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** 技能仓库：导入 SKILL.md / ZIP，管理启用状态 */
class SkillRepository(private val context: Context, private val db: AppDatabase) {
    private val dao = db.skillDao()
    private val skillsDir: File
        get() = File(context.filesDir, "skills").apply { if (!exists()) mkdirs() }

    fun getAll() = dao.getAll()

    suspend fun setEnabled(entity: SkillEntity, enabled: Boolean) {
        dao.update(entity.copy(enabled = enabled))
    }

    suspend fun delete(entity: SkillEntity) {
        dao.delete(entity)
        runCatching { File(entity.path).delete() }
        // 尝试删除同名目录
        runCatching { File(entity.path).parentFile?.delete() }
    }

    /** 从 Uri 导入：支持单文件 SKILL.md 或 ZIP（含多个 SKILL.md） */
    suspend fun importFromUri(uri: Uri): Result<Int> = try {
        val type = context.contentResolver.getType(uri) ?: ""
        val isZip = type.contains("zip") || (context.contentResolver.openInputStream(uri)?.use { isZipStream(it) } ?: false)
        var count = 0
        if (isZip) {
            context.contentResolver.openInputStream(uri)?.use { count = importZip(it) }
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val text = stream.bufferedReader().use { it.readText() }
                val parsed = SkillManager.parse(text)
                if (parsed != null) {
                    saveParsedSkill(parsed, text)
                    count = 1
                }
            }
        }
        if (count == 0) Result.failure(Exception("未找到有效的 SKILL.md")) else Result.success(count)
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun isZipStream(input: InputStream): Boolean {
        val sig = ByteArray(4)
        return try {
            input.mark(4)
            val read = input.read(sig)
            input.reset()
            read == 4 && sig[0] == 0x50.toByte() && sig[1] == 0x4B.toByte()
        } catch (_: Exception) { false }
    }

    private suspend fun importZip(input: InputStream): Int {
        var count = 0
        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.substringAfterLast('/').equals("SKILL.md", ignoreCase = true)) {
                    // 不能用 bufferedReader().use，它会关闭整个 ZipInputStream 导致后续 entry 读取失败；
                    // ZipInputStream.readBytes() 只读到当前 entry 末尾，不关闭底层流。
                    val text = String(zis.readBytes(), Charsets.UTF_8)
                    SkillManager.parse(text)?.let { parsed ->
                        saveParsedSkill(parsed, text)
                        count++
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return count
    }

    suspend fun saveParsedSkill(parsed: SkillManager.ParsedSkill, rawText: String) {
        val safeName = parsed.name.replace(Regex("[^\\w.-]"), "_").take(60)
        val dir = File(skillsDir, safeName).apply { if (!exists()) mkdirs() }
        val file = File(dir, "SKILL.md")
        file.writeText(rawText)
        val existing = dao.getByName(parsed.name)
        dao.insert(
            SkillEntity(
                id = existing?.id ?: 0,
                name = parsed.name,
                description = parsed.description,
                path = file.absolutePath,
                enabled = existing?.enabled ?: false,
                builtin = false,
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
        )
    }
}
