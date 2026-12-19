package com.rpchat.app.domain

import com.rpchat.app.data.db.MessageEntity
import com.rpchat.app.data.db.SummaryEntity
import com.rpchat.app.data.model.ChatMessage
import com.rpchat.app.data.model.ContextBreakdown
import com.rpchat.app.data.model.MessageRole

/**
 * 上下文管理：分层摘要 + token 预算控制。
 * 层次：system/skills/memory/rag → level1 汇总摘要 → level0 分块摘要 → 最近原文。
 */
class ContextManager(
    private val tokenEstimator: TokenEstimator = TokenEstimator
) {

    data class OrganizedContext(
        val messages: List<ChatMessage>,
        val breakdown: ContextBreakdown,
        val usedSummaryIds: Set<Long>
    )

    /**
     * 依据预算组织最终请求 messages。
     * @param strategy 0=仅截断 1=分层摘要
     * @param recentRounds 保留最近多少轮原文（1轮=1问1答）
     */
    fun organize(
        systemPrompt: String,
        skillsText: String,
        ragText: String,
        history: List<MessageEntity>,
        summaries: List<SummaryEntity>,
        strategy: Int,
        budget: Int,
        reserveForReply: Int,
        recentRounds: Int
    ): OrganizedContext {
        val systemTokens = tokenEstimator.estimate(systemPrompt)
        val skillTokens = tokenEstimator.estimate(skillsText)
        // 从 systemPrompt 中拆出 memory 部分较困难，这里把 memory/rag 单独计入
        val ragTokens = tokenEstimator.estimate(ragText)
        val usableBudget = (budget - reserveForReply).coerceAtLeast(512)

        val messages = mutableListOf<ChatMessage>()
        // system 合并 skills 与 rag
        val combinedSystem = buildString {
            append(systemPrompt)
            if (skillsText.isNotBlank()) append("\n\n").append(skillsText)
            if (ragText.isNotBlank()) append("\n\n").append(ragText)
        }
        messages += ChatMessage(role = MessageRole.SYSTEM, content = combinedSystem)

        var usedTokens = systemTokens + skillTokens + ragTokens
        val usedSummaryIds = mutableSetOf<Long>()
        var summaryTokens = 0
        var historyTokens = 0

        if (strategy == 1 && summaries.isNotEmpty()) {
            // level1 汇总摘要（最外层，覆盖最早历史）
            val level1 = summaries.filter { it.level == 1 }
            for (s in level1) {
                val t = tokenEstimator.estimate(s.content)
                if (usedTokens + t <= usableBudget) {
                    messages += ChatMessage(role = MessageRole.SYSTEM, content = "[历史汇总]\n" + s.content)
                    usedTokens += t
                    summaryTokens += t
                    usedSummaryIds += s.id
                }
            }
            // level0 分块摘要
            val level0 = summaries.filter { it.level == 0 }
            for (s in level0) {
                val t = tokenEstimator.estimate(s.content)
                if (usedTokens + t <= usableBudget) {
                    messages += ChatMessage(role = MessageRole.SYSTEM, content = "[剧情摘要]\n" + s.content)
                    usedTokens += t
                    summaryTokens += t
                    usedSummaryIds += s.id
                }
            }
        }

        // 最近原文：从后往前放，直到预算用尽
        val recent = history.takeLast(recentRounds * 2)
        val kept = mutableListOf<ChatMessage>()
        for (m in recent.asReversed()) {
            val t = tokenEstimator.estimate(m.content) + 4
            if (usedTokens + t > usableBudget) break
            kept += ChatMessage(role = m.role, content = m.content)
            usedTokens += t
            historyTokens += t
        }
        messages += kept.asReversed()

        val breakdown = ContextBreakdown(
            systemTokens = systemTokens,
            skillListTokens = skillTokens,
            ragTokens = ragTokens,
            summaryTokens = summaryTokens,
            historyTokens = historyTokens,
            reserveTokens = reserveForReply,
            totalTokens = usedTokens + reserveForReply,
            budget = budget
        )
        return OrganizedContext(messages, breakdown, usedSummaryIds)
    }

    /**
     * 判断是否需要生成新摘要：未被摘要覆盖的最早消息数量超过阈值。
     */
    fun needsSummary(history: List<MessageEntity>, summaries: List<SummaryEntity>, chunkSize: Int): Boolean {
        val covered = summaries.filter { it.level == 0 }.maxOfOrNull { it.endMsgId } ?: 0L
        val uncovered = history.count { it.id > covered }
        return uncovered >= chunkSize * 2
    }

    /** 取一批未摘要的原文用于生成 level0 摘要 */
    fun nextChunk(history: List<MessageEntity>, summaries: List<SummaryEntity>, chunkSize: Int): List<MessageEntity> {
        val covered = summaries.filter { it.level == 0 }.maxOfOrNull { it.endMsgId } ?: 0L
        return history.filter { it.id > covered }.take(chunkSize * 2)
    }

    /** level0 摘要积累到一定数量后，生成 level1 汇总 */
    fun needsRollup(summaries: List<SummaryEntity>, threshold: Int): Boolean =
        summaries.count { it.level == 0 } >= threshold
}
