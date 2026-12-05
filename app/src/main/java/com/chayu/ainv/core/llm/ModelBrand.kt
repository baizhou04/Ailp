package com.chayu.ainv.core.llm

import com.chayu.ainv.R

/** 按厂商归并出来的一个模型分区 */
data class ModelGroup(val title: String, val models: List<String>)

/**
 * 与 CyCodex 的 modelBrandKey 保持同一套匹配顺序，改动前先对照
 * CyCode /app/src/main/java/com/aicode/feature/settings/presentation/component/ProviderLogo.kt。
 * 顺序本身是规则的一部分：minimax 必须排在 grok 之前（minimaxai 含 xai），
 * ollama 必须排在 meta 之前（ollama 含 llama）；zhipu 先于 alibaba 以免 glm 被误判。
 * 小米 MiMo 是 CyCodex 品牌表里没有的，单独留一个 key。
 */
fun modelBrandKey(modelName: String): String {
    val target = modelName.lowercase()
    return when {
        target.contains("doubao") || target.contains("豆包") -> "doubao"
        target.contains("mimo") || target.contains("xiaomi") -> "xiaomi"
        target.contains("minimax") || target.contains("abab") -> "minimax"
        target.contains("moonshot") || target.contains("kimi") -> "moonshot"
        target.contains("zhipu") || target.contains("智谱") || target.contains("bigmodel") ||
            target.contains("glm") -> "zhipu"
        target.contains("qwen") || target.contains("通义") || target.contains("alibaba") ||
            target.contains("aliyun") || target.contains("dashscope") -> "alibaba"
        target.contains("deepseek") || target.contains("deep-seek") -> "deepseek"
        target.contains("grok") || target.contains("xai") -> "grok"
        target.contains("groq") -> "groq"
        target.contains("claude") || target.contains("anthropic") -> "anthropic"
        target.contains("google") || target.contains("gemini") || target.contains("gemma") -> "google"
        target.contains("hunyuan") || target.contains("混元") || target.contains("tencent") ||
            target.contains("hy") -> "hunyuan"
        target.contains("openrouter") -> "openrouter"
        target.contains("perplexity") -> "perplexity"
        target.contains("siliconflow") || target.contains("硅基") -> "siliconflow"
        target.contains("ollama") -> "ollama"
        target.contains("meta") || target.contains("llama") -> "meta"
        target.contains("mistral") -> "mistral"
        target.contains("gpt") || target.contains("o1") || target.contains("o3") ||
            target.contains("o4") || target.contains("openai") || target.contains("chatgpt") ||
            target.contains("dall-e") -> "openai"
        else -> "other"
    }
}

/** 品牌 key → 显示名，与 CyCodex 的中文文案一致；认不出的归「其他」 */
fun brandDisplayName(key: String): String = when (key) {
    "doubao" -> "豆包"
    "xiaomi" -> "小米 MiMo"
    "minimax" -> "MiniMax"
    "moonshot" -> "Moonshot"
    "zhipu" -> "智谱"
    "alibaba" -> "Alibaba"
    "deepseek" -> "DeepSeek"
    "grok" -> "Grok"
    "groq" -> "Groq"
    "anthropic" -> "Anthropic"
    "google" -> "Google"
    "hunyuan" -> "混元"
    "openrouter" -> "OpenRouter"
    "perplexity" -> "Perplexity"
    "siliconflow" -> "硅基流动"
    "ollama" -> "Ollama"
    "meta" -> "Meta"
    "mistral" -> "Mistral"
    "openai" -> "OpenAI"
    else -> "其他"
}

/** 品牌 key → logo 资源；认不出的返回 null（界面用通用图标代替） */
fun brandLogoRes(key: String): Int? = when (key) {
    "doubao" -> R.drawable.logo_doubao
    "minimax" -> R.drawable.logo_minimax
    "moonshot" -> R.drawable.logo_moonshot
    "zhipu" -> R.drawable.logo_zhipu
    "alibaba" -> R.drawable.logo_qwen
    "deepseek" -> R.drawable.logo_deepseek
    "grok" -> R.drawable.logo_grok
    "groq" -> R.drawable.logo_groq
    "anthropic" -> R.drawable.logo_anthropic
    "google" -> R.drawable.logo_gemini
    "hunyuan" -> R.drawable.logo_hunyuan
    "openrouter" -> R.drawable.logo_openrouter
    "perplexity" -> R.drawable.logo_perplexity
    "siliconflow" -> R.drawable.logo_siliconflow
    "ollama" -> R.drawable.logo_ollama
    "meta" -> R.drawable.logo_meta
    "mistral" -> R.drawable.logo_mistral
    "openai" -> R.drawable.logo_openai
    else -> null
}

/** 单色品牌 logo 需要跟随主题色（浅色主题黑、深色主题白），多色 logo 保持原色 */
fun brandLogoNeedsTint(key: String): Boolean =
    key == "grok" || key == "groq" || key == "moonshot" || key == "openai" ||
        key == "openrouter" || key == "perplexity" ||
        key == "ollama" || key == "meta" || key == "mistral"

/**
 * 按品牌分组，组顺序与 CyCodex 一致：other 固定最后，其余按显示名排。
 * 组内按模型名自然排序（忽略大小写、数字按数值），避免 glm-4-10b 排在 glm-4-9b 前面。
 */
fun groupModelsByBrand(models: List<String>): List<ModelGroup> =
    models.distinct()
        .groupBy { modelBrandKey(it) }
        .map { (key, list) -> ModelGroup(brandDisplayName(key), list.sortedWith(::compareModelName)) }
        .sortedWith(compareBy({ it.title == brandDisplayName("other") }, { it.title }))

private val NAME_CHUNK = Regex("\\d+|\\D+")

private fun compareModelName(a: String, b: String): Int {
    val left = NAME_CHUNK.findAll(a.lowercase()).map { it.value }.toList()
    val right = NAME_CHUNK.findAll(b.lowercase()).map { it.value }.toList()
    for (i in 0 until minOf(left.size, right.size)) {
        val x = left[i]
        val y = right[i]
        val xn = x.toLongOrNull()
        val yn = y.toLongOrNull()
        val cmp = if (xn != null && yn != null) xn.compareTo(yn) else x.compareTo(y)
        if (cmp != 0) return cmp
    }
    val lengthCmp = left.size.compareTo(right.size)
    return if (lengthCmp != 0) lengthCmp else a.compareTo(b)
}
