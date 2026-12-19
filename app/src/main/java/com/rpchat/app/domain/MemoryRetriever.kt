package com.rpchat.app.domain

import com.rpchat.app.data.db.MemoryEntity

/**
 * 轻量本地 RAG 检索器：不依赖向量模型，用字符二元组（bigram）重叠度打分。
 * 对中文友好，适合本机测试的记忆条目召回。
 */
class MemoryRetriever {

    /**
     * 从记忆条目中检索与 query 最相关的 topK 条。
     * @param entries 候选记忆条目（已按作用域筛选、enabled）
     * @param query 查询串（用户问题或当前对话上下文）
     * @param topK 召回条数
     * @return 按相关度降序的条目（分数>0）
     */
    fun retrieve(entries: List<MemoryEntity>, query: String, topK: Int): List<ScoredMemory> {
        if (entries.isEmpty() || query.isBlank()) return emptyList()
        val queryGrams = bigrams(normalize(query))
        if (queryGrams.isEmpty()) return emptyList()

        return entries.map { entry ->
            val docGrams = bigrams(normalize(entry.content))
            val score = when {
                docGrams.isEmpty() -> 0f
                else -> {
                    val overlap = queryGrams.count { it in docGrams }
                    // Jaccard 变体：重叠数 / query 二元组数，偏向覆盖问题面的条目
                    overlap.toFloat() / queryGrams.size.toFloat()
                }
            }
            ScoredMemory(entry, score)
        }
            .filter { it.score > 0f }
            .sortedByDescending { it.score }
            .take(topK.coerceAtLeast(0))
    }

    /** 用向量余弦相似度召回（向量由外部 embedding API 生成） */
    fun retrieveByVectors(
        entries: List<MemoryEntity>,
        entryVectors: Map<Long, List<Float>>,
        queryVector: List<Float>,
        topK: Int
    ): List<ScoredMemory> {
        if (entries.isEmpty() || queryVector.isEmpty()) return emptyList()
        return entries.mapNotNull { entry ->
            val vec = entryVectors[entry.id] ?: return@mapNotNull null
            val score = cosine(queryVector, vec)
            if (score > 0f) ScoredMemory(entry, score) else null
        }
            .sortedByDescending { it.score }
            .take(topK.coerceAtLeast(0))
    }

    fun cosine(a: List<Float>, b: List<Float>): Float {
        // 维度不一致（如切换了 embedding 模型）直接视为不相似，避免按短边静默算错
        if (a.isEmpty() || a.size != b.size) return 0f
        val n = a.size
        var dot = 0f
        var normA = 0f
        var normB = 0f
        for (i in 0 until n) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = kotlin.math.sqrt(normA) * kotlin.math.sqrt(normB)
        return if (denom == 0f) 0f else dot / denom
    }

    /** 把检索到的条目拼成可注入 prompt 的文本 */
    fun formatForPrompt(scored: List<ScoredMemory>): String = buildString {
        appendLine("【相关记忆（RAG 召回）】")
        scored.forEachIndexed { index, item ->
            val tag = if (item.memory.category.isNotBlank()) "（${item.memory.category}）" else ""
            appendLine("${index + 1}. ${item.memory.content}$tag")
        }
    }.trim()

    data class ScoredMemory(val memory: MemoryEntity, val score: Float)

    private fun normalize(s: String): String =
        s.lowercase().filter { !it.isWhitespace() && it !in setOf('，', '。', '！', '？', '、', ',', '.', '!', '?', '：', ':') }

    private fun bigrams(s: String): Set<String> {
        if (s.length < 2) return if (s.isEmpty()) emptySet() else setOf(s)
        val set = HashSet<String>(s.length)
        for (i in 0 until s.length - 1) {
            set.add(s.substring(i, i + 2))
        }
        return set
    }
}
