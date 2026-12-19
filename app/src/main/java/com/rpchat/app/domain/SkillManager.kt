package com.rpchat.app.domain

import com.rpchat.app.data.db.SkillEntity
import java.io.File

/**
 * 技能管理：SKILL.md 解析（YAML frontmatter + 正文）、渐进式披露清单生成。
 * 兼容 AstrBot / Claude Agent Skills 的 SKILL.md 格式，但只使用提示词正文，不执行脚本。
 */
object SkillManager {

    data class ParsedSkill(val name: String, val description: String, val body: String)

    /** 解析 SKILL.md 文本 */
    fun parse(text: String): ParsedSkill? {
        var name = ""
        var description = ""
        var body = text
        val trimmed = text.trimStart()
        if (trimmed.startsWith("---")) {
            val end = trimmed.indexOf("---", 3)
            if (end > 0) {
                val frontmatter = trimmed.substring(3, end)
                body = trimmed.substring(end + 3).trimStart()
                frontmatter.lineSequence().forEach { line ->
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val key = line.substring(0, idx).trim()
                        val value = line.substring(idx + 1).trim().trim('"', '\'')
                        when (key) {
                            "name" -> name = value
                            "description" -> description = value
                        }
                    }
                }
            }
        }
        return if (name.isBlank()) null else ParsedSkill(name, description, body.trim())
    }

    /** 渐进式披露：system prompt 只放技能名+描述+路径，模型按需加载全文 */
    fun buildSkillsPrompt(skills: List<SkillEntity>): String {
        if (skills.isEmpty()) return ""
        return buildString {
            appendLine("【可用技能 Skills】")
            appendLine("下面是可用技能清单。如需使用某技能，请调用 load_skill 工具读取完整说明后按其中步骤执行。")
            skills.forEach { s ->
                appendLine("- ${s.name}: ${s.description}（path: ${s.path}）")
            }
        }.trim()
    }

    /** 读取技能完整正文 */
    fun loadBody(skill: SkillEntity): String {
        val file = File(skill.path)
        if (!file.exists()) return "（技能文件不存在：${skill.path}）"
        val parsed = parse(file.readText())
        return parsed?.body ?: file.readText()
    }
}
