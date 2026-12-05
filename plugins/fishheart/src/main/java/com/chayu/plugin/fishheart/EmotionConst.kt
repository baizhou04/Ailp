package com.chayu.plugin.fishheart

/**
 * 九维情绪与档位的固定常量，数值与「鱼的心」原插件保持一致。
 */
object EmotionConst {

    const val STATE_VERSION = 4

    val DRIVES = listOf(
        "attachment",
        "curiosity",
        "reflection",
        "duty",
        "social",
        "fatigue",
        "intimacy",
        "stress",
        "joy"
    )

    val DRIVE_CN = mapOf(
        "attachment" to "依恋",
        "curiosity" to "好奇",
        "reflection" to "反刍",
        "duty" to "责任",
        "social" to "社交",
        "fatigue" to "疲惫",
        "intimacy" to "亲密",
        "stress" to "压力",
        "joy" to "喜悦"
    )

    val BASELINE = mapOf(
        "attachment" to 45.0,
        "curiosity" to 55.0,
        "reflection" to 50.0,
        "duty" to 50.0,
        "social" to 45.0,
        "fatigue" to 20.0,
        "intimacy" to 40.0,
        "stress" to 15.0,
        "joy" to 50.0
    )

    /** 每次心跳回落到基线的比例；依恋与亲密是存量，慢一档 */
    val DECAY_RATE = mapOf(
        "attachment" to 0.01,
        "curiosity" to 0.04,
        "reflection" to 0.03,
        "duty" to 0.03,
        "social" to 0.04,
        "fatigue" to 0.05,
        "intimacy" to 0.01,
        "stress" to 0.05,
        "joy" to 0.05
    )

    const val RELATION_ERODE_FROM = 55.0
    const val RELATION_ERODE_PER_TICK = 0.15

    const val HEAT_WINDOW_SEC = 10 * 60L
    const val HEAT_DIVISOR = 12.0

    const val PRAISE_FATIGUE_WINDOW_SEC = 30 * 60L
    const val PRAISE_FATIGUE_LEVEL1 = 3
    const val PRAISE_FATIGUE_LEVEL2 = 5
    const val PRAISE_FATIGUE_KEEP = 50

    const val FATIGUE_DAMPING = 0.5
    const val FATIGUE_MIN_GAIN = 0.25

    const val SLEEP_IDLE_HOURS = 6.0
    const val SLEEP_FATIGUE_AFTER = 35.0

    const val TIRED_PROACTIVE_FROM = 70.0

    const val MAX_CATCHUP_TICKS = 96

    val DAILY_GAIN_CAP = mapOf(
        "joy" to 40.0,
        "social" to 40.0,
        "curiosity" to 30.0,
        "intimacy" to 40.0,
        "attachment" to 40.0
    )

    const val MODE_CALM = "calm"
    const val MODE_WRONGED = "wronged"
    const val MODE_ANGRY = "angry"
    const val MODE_AFRAID = "afraid"
    const val MODE_SHUT = "shut"

    val MODE_CN = mapOf(
        MODE_CALM to "日常",
        MODE_WRONGED to "委屈",
        MODE_ANGRY to "生气",
        MODE_AFRAID to "害怕",
        MODE_SHUT to "回避"
    )

    /** 回避档阶梯：前 5 条一条不回，第 6 条一半概率，第 7 条起必回 */
    val SHUT_REPLY_LADDER = listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.5, 1.0)

    const val SHUT_GROUP_GRACE = 1

    const val BLAME_WRONGED = 25.0
    const val BLAME_ANGRY = 55.0
    const val BLAME_AFRAID = 70.0
    const val BLAME_SHUT = 80.0

    /** 心结：没人哄时压力褪到 40 就停，不会自己回到日常 */
    const val MIND_KNOT = 40.0

    /** 重责不跳档：一次重责最多把日常/委屈打到生气上沿 */
    const val BLAME_JUMP_CAP = 69.0

    const val DEFAULT_CELLING = 100.0

    fun clamp(value: Double, lo: Double = 0.0, hi: Double = 100.0): Double =
        value.coerceIn(lo, hi)

    fun modeOf(blame: Double): String = when {
        blame < BLAME_WRONGED -> MODE_CALM
        blame < BLAME_ANGRY -> MODE_WRONGED
        blame < BLAME_AFRAID -> MODE_ANGRY
        blame < BLAME_SHUT -> MODE_AFRAID
        else -> MODE_SHUT
    }

    fun modeCn(mode: String): String = MODE_CN[mode] ?: "日常"

    /** 面板把真实 80 分归一到 0–100 展示 */
    fun normPanel(value: Double, ceiling: Double = DEFAULT_CELLING): Int =
        ((value / ceiling) * 100).toInt().coerceIn(0, 100)
}
