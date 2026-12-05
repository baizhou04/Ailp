package com.chayu.plugin.fishheart

import kotlinx.serialization.Serializable

/**
 * 鱼主与鱼的性别及代词适配：单次正则扫描同时替换，避免「男鱼 × 女鱼主」时二次覆盖。
 * 仅用于插件文案模板与提示词，绝不改写用户聊天原文与自定义人设。
 */
object PronounAdapter {

    val VALID_GENDERS: List<String> = listOf("female", "male", "neutral")

    private val GENDER_PRONOUN: Map<String, String> = mapOf(
        "female" to "她",
        "male" to "他",
        "neutral" to "TA"
    )

    private val GENDER_LABEL: Map<String, String> = mapOf(
        "female" to "女",
        "male" to "男",
        "neutral" to "不指定"
    )

    private val GENDER_SYMBOL: Map<String, String> = mapOf(
        "female" to "♀",
        "male" to "♂",
        "neutral" to "✦"
    )

    // 跳过「其他/吉他/利他/排他」「他们/他人/他妈/他乡/他国/他处/他日/他年/他杀/他山」「她们」
    private val PRONOUN_RE = Regex(
        """(?<!其)(?<!吉)(?<!利)(?<!排)他(?!们|人|妈|乡|国|处|日|年|杀|山)|她(?!们)"""
    )

    /** 规范化性别配置值为 female / male / neutral。 */
    fun normGender(raw: String?, default: String = "female"): String {
        val s = raw.orEmpty().trim().lowercase()
        if (s in listOf("female", "f", "girl", "woman", "女", "女性", "她")) return "female"
        if (s in listOf("male", "m", "boy", "man", "男", "男性", "他")) return "male"
        if (s in listOf("neutral", "n", "none", "other", "ta", "中性", "不指定", "保密")) return "neutral"
        return if (default in VALID_GENDERS) default else "female"
    }

    /** 性别 → 中文人称代词（她 / 他 / TA）。 */
    fun pronounOf(gender: String?, default: String = "female"): String =
        GENDER_PRONOUN.getValue(normGender(gender, default))

    /** 生成给面板与日志使用的标准化性别身份快照。 */
    fun identityInfo(
        fishGender: String? = "female",
        ownerGender: String? = "male"
    ): IdentityInfo {
        val fg = normGender(fishGender, "female")
        val og = normGender(ownerGender, "male")
        return IdentityInfo(
            fishGender = fg,
            ownerGender = og,
            fishPronoun = GENDER_PRONOUN.getValue(fg),
            ownerPronoun = GENDER_PRONOUN.getValue(og),
            fishLabel = GENDER_LABEL.getValue(fg),
            ownerLabel = GENDER_LABEL.getValue(og),
            fishSymbol = GENDER_SYMBOL.getValue(fg),
            ownerSymbol = GENDER_SYMBOL.getValue(og)
        )
    }

    /** 单次同时替换基准「他=鱼主、她=鱼」；默认组合直接返回原文。 */
    fun swapPronouns(text: String?, heTo: String, sheTo: String): String {
        val s = text.orEmpty()
        if (s.isEmpty() || (heTo == "他" && sheTo == "她")) return s
        return PRONOUN_RE.replace(s) { m ->
            if (m.value == "他") heTo else sheTo
        }
    }

    /** 适配面向 LLM 提示词与命令展示的文本（基准：她=鱼，他=鱼主）。 */
    fun adaptPrompt(
        text: String?,
        fishGender: String? = "female",
        ownerGender: String? = "male"
    ): String {
        val fishP = pronounOf(fishGender, "female")
        val ownerP = pronounOf(ownerGender, "male")
        return swapPronouns(text, heTo = ownerP, sheTo = fishP)
    }

    /** 兼容别名：命令回复与提示词共用同一基准替换规则。 */
    fun adaptUserText(
        text: String?,
        fishGender: String? = "female",
        ownerGender: String? = "male"
    ): String = adaptPrompt(text, fishGender, ownerGender)

    /** 适配面向面板展示的文本：基准「他→你」「她→鱼代词」。 */
    fun adaptUiText(text: String?, fishGender: String? = "female"): String {
        val fishP = pronounOf(fishGender, "female")
        return swapPronouns(text, heTo = "你", sheTo = fishP)
    }

    /** 适配群聊非鱼主对象文本：基准「他→对方」「她→鱼代词」。 */
    fun adaptPartnerText(
        text: String?,
        fishGender: String? = "female",
        partner: String = "对方"
    ): String {
        val fishP = pronounOf(fishGender, "female")
        return swapPronouns(text, heTo = partner, sheTo = fishP)
    }
}

@Serializable
data class IdentityInfo(
    val fishGender: String = "female",
    val ownerGender: String = "male",
    val fishPronoun: String = "她",
    val ownerPronoun: String = "他",
    val fishLabel: String = "女",
    val ownerLabel: String = "男",
    val fishSymbol: String = "♀",
    val ownerSymbol: String = "♂"
)
