package com.chayu.ainv.data.persona

/**
 * 从对方一句话里认出「这个点别找我」。
 * 必须同时出现打扰类意图和时间线索才认，宁可漏认也不要把普通对话记成安静时段。
 */
object QuietHours {

    private val INTENT = Regex(
        "别找我|别找|不要找我|别发消息|别发信息|不要发|别打扰|不要打扰|别吵|勿扰|静音|不想被打扰|看不到手机|不方便|在忙|上班|上课|开会|睡觉|睡了"
    )

    private val CLOCK = Regex("(\\d{1,2})\\s*[点时:：]")

    private val RANGE = Regex("(\\d{1,2})\\s*[点时:：]\\s*(?:到|至|-|~|—)\\s*(\\d{1,2})\\s*[点时:：]?")

    private val PERIODS = listOf(
        "凌晨" to (0 to 6),
        "半夜" to (0 to 6),
        "睡前" to (22 to 24),
        "早上" to (6 to 9),
        "上午" to (8 to 12),
        "中午" to (12 to 14),
        "下午" to (13 to 18),
        "傍晚" to (17 to 19),
        "晚上" to (19 to 23),
        "白天" to (8 to 18),
        "上班" to (9 to 18),
        "上课" to (8 to 17),
        "开会" to (9 to 18)
    )

    fun detect(text: String): QuietWindow? {
        val raw = text.trim()
        if (raw.isEmpty() || raw.length > 140) return null
        if (!INTENT.containsMatchIn(raw)) return null
        val note = raw.take(30)

        RANGE.find(raw)?.let { match ->
            val start = match.groupValues[1].toIntOrNull() ?: return@let
            val end = match.groupValues[2].toIntOrNull() ?: return@let
            return window(start, end, note)
        }

        val clocks = CLOCK.findAll(raw).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
        if (clocks.size >= 2) return window(clocks[0], clocks[1], note)
        if (clocks.size == 1) {
            val hour = clocks[0]
            return when {
                raw.contains("以后") || raw.contains("之后") || raw.contains("后") -> window(hour, 24, note)
                raw.contains("以前") || raw.contains("之前") || raw.contains("前") -> window(0, hour, note)
                // 只说了一个点，按前后各一小时理解
                else -> window(hour - 1, hour + 1, note)
            }
        }

        val period = PERIODS.firstOrNull { raw.contains(it.first) } ?: return null
        return window(period.second.first, period.second.second, note)
    }

    private fun window(start: Int, end: Int, note: String): QuietWindow? {
        val s = start.coerceIn(0, 24) * 60
        // 24 点当作跨过午夜的 0 点
        val e = if (end >= 24) 0 else end.coerceIn(0, 23) * 60
        if (s == e) return null
        return QuietWindow(
            startMinute = s.coerceIn(0, 1439),
            endMinute = e.coerceIn(0, 1439),
            note = note
        )
    }
}
