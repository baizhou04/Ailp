package com.chayu.ainv.data.model

import kotlinx.serialization.Serializable

/**
 * 一个供应商实例：同一预置可以加任意多份，各自独立 Key / 模型 / 启用状态。
 * 与 CyCodex 的 AIProviderConfig 对齐，只保留本项目用得到的字段。
 */
@Serializable
data class AIProvider(
    val id: String,
    val name: String = "",
    val type: ProviderType = ProviderType.OPENAI,
    val apiKey: String = "",
    val baseUrl: String = "",
    /** Base URL 即完整请求地址，请求层不再拼接默认路径 */
    val fullUrl: Boolean = false,
    /** 走新版统一端点（OpenAI Responses API / Gemini 新版接口），请求层暂未接入 */
    val useResponseApi: Boolean = false,
    /** OpenAI 兼容缓存键（prompt_cache_key），请求层暂未接入 */
    val promptCacheKey: Boolean = false,
    /** 多 Key 轮换，请求层暂未接入 */
    val multiKeyEnabled: Boolean = false,
    /** 自定义请求头，请求层暂未接入 */
    val customHeaders: Map<String, String> = emptyMap(),
    val defaultModel: String = "",
    val models: List<String> = emptyList(),
    val selectedModel: String = "",
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0
) {
    /** 实际生效的模型：优先 selectedModel，其次 defaultModel。 */
    val effectiveModel: String
        get() = selectedModel.ifBlank { defaultModel }

    /** 有 Key 且启用才参与请求与选择列表。 */
    val isUsable: Boolean
        get() = isEnabled && apiKey.isNotBlank()
}

/** 绝不包含空白的字段（API Key / URL）：连中间空白一并去掉。 */
private fun String.stripAllWhitespace(): String = filterNot { it.isWhitespace() }

/** 允许内部空格的字段（名称 / 模型名）：去换行与制表符，再 trim 首尾。 */
private fun String.stripLineBreaks(): String =
    filterNot { it == '\n' || it == '\r' || it == '\t' }.trim()

/**
 * 清洗手填/粘贴的配置。粘贴 Key 常带换行，直接拼进 Authorization 会被 OkHttp 拒绝；
 * URL 带空白会拼出非法地址。写入与读取两侧都用同一套清洗。
 */
fun AIProvider.sanitized(): AIProvider = copy(
    name = name.stripLineBreaks(),
    apiKey = apiKey.stripAllWhitespace(),
    baseUrl = baseUrl.stripAllWhitespace(),
    defaultModel = defaultModel.stripLineBreaks(),
    models = models.map { it.stripLineBreaks() }.filter { it.isNotEmpty() }.distinct(),
    selectedModel = selectedModel.stripLineBreaks()
)

fun ProviderType.defaultBaseUrl(): String = when (this) {
    ProviderType.OPENAI -> "https://api.openai.com/"
    ProviderType.ANTHROPIC -> "https://api.anthropic.com/"
    ProviderType.GEMINI -> "https://generativelanguage.googleapis.com/"
}

fun ProviderType.label(): String = when (this) {
    ProviderType.OPENAI -> "OpenAI"
    ProviderType.ANTHROPIC -> "Anthropic"
    ProviderType.GEMINI -> "Gemini"
}
