package com.chayu.ainv.data.model

import kotlinx.serialization.Serializable

/** 旧版 JSON 记忆的结构，只在首次打开新库时读一次做迁移 */
@Serializable
data class MemoryEntry(
    val id: String,
    val conversationId: String = "",
    val summary: String = "",
    val topics: List<String> = emptyList(),
    val keyFacts: List<String> = emptyList(),
    val sentiment: String = "neutral",
    val importance: Float = 0.5f,
    val createdAt: Long = System.currentTimeMillis(),
    val lastAccessAt: Long = 0L,
    val mergeCount: Int = 0
) {
    /** 检索与注入用的富文本：summary 加关键事实，和插件 content 一致 */
    val content: String
        get() {
            val facts = keyFacts.take(5).joinToString("；")
            return if (facts.isEmpty()) summary else "$summary | $facts"
        }
}

/** 尚未总结的一轮对话，攒够间隔后一次性抽取记忆 */
@Serializable
data class MemoryTurn(
    val id: String,
    val conversationId: String,
    val user: String,
    val assistant: String,
    val at: Long = System.currentTimeMillis()
)
