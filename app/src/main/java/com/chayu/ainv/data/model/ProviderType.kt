package com.chayu.ainv.data.model

import kotlinx.serialization.Serializable

/** 请求协议类型：决定 LlmClient 走哪套 URL、请求头与响应解析 */
@Serializable
enum class ProviderType {
    OPENAI,
    ANTHROPIC,
    GEMINI
}

/**
 * 内置的预置供应商条目，清单与 CyCodex 的 providers.json 对齐。
 * [websiteUrl] 为空时添加弹层不显示「立即注册」；[tags] 用于弹层里的胶囊标签。
 */
data class PresetProvider(
    val id: String,
    val name: String,
    val type: ProviderType,
    val baseUrl: String,
    val websiteUrl: String? = null,
    val tags: List<String> = emptyList()
)

val PRESET_PROVIDERS = listOf(
    PresetProvider(
        "openai", "OpenAI", ProviderType.OPENAI, "https://api.openai.com/",
        websiteUrl = "https://platform.openai.com/api-keys"
    ),
    PresetProvider(
        "anthropic", "Anthropic", ProviderType.ANTHROPIC, "https://api.anthropic.com/",
        websiteUrl = "https://console.anthropic.com/"
    ),
    PresetProvider(
        "deepseek", "DeepSeek", ProviderType.OPENAI, "https://api.deepseek.com/",
        websiteUrl = "https://platform.deepseek.com/", tags = listOf("国内直连")
    ),
    PresetProvider(
        "google", "Google", ProviderType.GEMINI, "https://generativelanguage.googleapis.com/",
        websiteUrl = "https://aistudio.google.com/app/apikey"
    ),
    PresetProvider(
        "xai", "xAI (Grok)", ProviderType.OPENAI, "https://api.x.ai/",
        websiteUrl = "https://console.x.ai/"
    ),
    PresetProvider(
        "alibaba", "Qwen", ProviderType.OPENAI, "https://dashscope.aliyuncs.com/compatible-mode/v1",
        websiteUrl = "https://bailian.console.aliyun.com/", tags = listOf("国内直连")
    ),
    PresetProvider(
        "zai", "Z.AI (智谱)", ProviderType.OPENAI, "https://open.bigmodel.cn/api/paas/v4",
        websiteUrl = "https://open.bigmodel.cn/", tags = listOf("国内直连")
    ),
    PresetProvider(
        "moonshotai", "Kimi", ProviderType.OPENAI, "https://api.moonshot.cn/v1",
        websiteUrl = "https://platform.moonshot.cn/", tags = listOf("长上下文")
    ),
    PresetProvider(
        "minimax", "MiniMax", ProviderType.OPENAI, "https://api.minimax.io/",
        websiteUrl = "https://platform.minimaxi.com/"
    ),
    PresetProvider("xiaomi", "MiMo", ProviderType.OPENAI, "https://api.xiaomimimo.com/v1"),
    PresetProvider("aicode", "AiCode", ProviderType.OPENAI, "https://ai.murk.top/v1"),
    PresetProvider(
        "siliconflow", "SiliconFlow", ProviderType.OPENAI, "https://api.siliconflow.cn/v1",
        websiteUrl = "https://cloud.siliconflow.cn/", tags = listOf("国内直连")
    ),
    PresetProvider(
        "qiniu", "七牛云 AI", ProviderType.OPENAI, "https://api.qnaigc.com/v1",
        websiteUrl = "https://portal.qiniu.com/ai-inference/api-key", tags = listOf("国内直连")
    )
)
