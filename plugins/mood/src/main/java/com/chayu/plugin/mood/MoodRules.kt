package com.chayu.plugin.mood

/** 关掉模型判断时（或模型调用失败）用的关键词兜底，只认明确的话。 */
object MoodRules {

    data class Hit(val mood: Int, val bond: Int, val why: String)

    private val warm = listOf(
        "喜欢你", "想你", "爱你", "乖", "可爱", "厉害", "谢谢", "辛苦", "真好", "抱抱", "晚安", "好梦", "宝宝"
    )

    private val hurt = listOf(
        "烦", "滚", "闭嘴", "笨", "讨厌", "随便", "没空", "敷衍", "无聊", "别说话"
    )

    fun detect(text: String): Hit {
        val good = warm.count { text.contains(it) }
        val bad = hurt.count { text.contains(it) }
        return when {
            bad > good -> Hit(-6 * bad.coerceAtMost(2), -4, "被凶了")
            good > bad -> Hit(5 * good.coerceAtMost(2), 3, "被夸了")
            else -> Hit(0, 0, "")
        }
    }
}
