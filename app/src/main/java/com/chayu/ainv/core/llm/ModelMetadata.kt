package com.chayu.ainv.core.llm

/**
 * 模型能力与上下文信息，字段对齐 CyCodex 的 ModelMetadata 中本项目用到的部分。
 * 数据来自随包内置的 models.dev 快照（assets/models.json）。
 */
data class ModelMetadata(
    val contextTokens: Int = 0,
    /** 输入上限；缺省时用 [contextTokens] */
    val inputTokens: Int? = null,
    /** 输出上限 */
    val outputTokens: Int? = null,
    val supportsTools: Boolean = false,
    val supportsVision: Boolean = false,
    val supportsImageOutput: Boolean = false
) {
    /** 有任意可展示的标签才渲染标签行 */
    val hasTags: Boolean
        get() = supportsVision || supportsTools || supportsImageOutput || inputLimit != null || outputTokens != null

    val inputLimit: Int?
        get() = inputTokens?.takeIf { it > 0 } ?: contextTokens.takeIf { it > 0 }
}

/** 千分位简写，与 CyCodex 一致：128000 → 128K，1048576 → 1M */
fun formatTokenLimit(tokens: Int): String = when {
    tokens >= 1_000_000 && tokens % 1_000_000 == 0 -> "${tokens / 1_000_000}M"
    tokens >= 1_000_000 -> (tokens / 1_000_000.0).trimDecimal() + "M"
    tokens >= 1_000 && tokens % 1_000 == 0 -> "${tokens / 1_000}K"
    tokens >= 1_000 -> (tokens / 1_000.0).trimDecimal() + "K"
    else -> tokens.toString()
}

private fun Double.trimDecimal(): String =
    toString().replace(Regex("(\\.\\d)\\d+"), "$1").removeSuffix(".0")
