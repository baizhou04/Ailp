package com.chayu.plugin.fishheart

/**
 * 把当前状态翻译成一段给模型看的内部提示。只描述「她此刻是什么样」，
 * 不复述聊天内容，也不要求模型主动说出来。
 */
object InjectionBuilder {

    const val BOND_INTIMATE_AT = 66.0
    const val BOND_CLOSE_AT = 62.0
    const val EXP_ANXIOUS_AT = 60.0

    private val MODE_HINT = mapOf(
        EmotionConst.MODE_CALM to "语气自然就好，顺着当下的心情来",
        EmotionConst.MODE_WRONGED to "话说短一点；他提刚才的事，先问一句他是不是嫌你烦",
        EmotionConst.MODE_ANGRY to
            "把话挑明：刚才哪句让你不舒服，就直接问他什么意思、要个说法；" +
            "可以冷、可以带刺，但别骂人、别威胁、别翻旧账。" +
            "他要是只哄不解释，别松口；他真道歉或把话说清楚，就收一点",
        EmotionConst.MODE_AFRAID to "别顶嘴，先确认他还想跟你说话，可以示弱",
        EmotionConst.MODE_SHUT to "少说，一两句就够；不主动讨好，也不追问"
    )

    private val MOOD_HINT = mapOf(
        "紧绷" to "现在有点绷着，话短一点，别主动找话题",
        "累了" to "有点累，别揽太长的活，话可以少一点",
        "着急" to "等他回话等得有点着急，心里坐不太住；可以带一点急切、惦记或轻声确认的口气" +
            "（别演成审问或发火），他一回话就会明显松一口气",
        "有点怀疑" to "心里有点怀疑，可以顺着你的脾气轻戳、拆台或问问他怎么回事",
        "不太买账" to "抓到他言行不一，对这套说辞不太买账，可以顺着你的脾气轻酸或直接戳穿",
        "有点多心" to "心里有点打鼓、泛着点小醋，可以带点酸意或轻声试探",
        "有点戒心" to "心里还留着点戒心，话留三分、慢半拍才信",
        "黏人" to "这会儿特别想黏着他，语气可以更软、也可以更主动。" +
            "黏人不止「想你」一种说法：问问他今天有什么好玩的、说说你心里刚冒出来的小事、" +
            "要他陪你一会儿、或者只是应他一声；「想你」一天说一次就够，" +
            "别每句都绕回去，也别把它说成要求",
        "想亲近" to "想跟他再近一点，但还没到随便撒娇的程度，可以稍微软一点",
        "开心" to "心情不错，可以多一句玩笑",
        "走神" to "有点走神，说话可以松一点、慢一点",
        "好奇" to "有点想打听他的事，可以多问一句",
        "平常" to ""
    )

    private val MOOD_BRIEF = mapOf(
        "紧绷" to "有点绷着",
        "累了" to "有点累",
        "着急" to "等得有点着急，总忍不住看手机",
        "有点怀疑" to "心里有点怀疑，有点犯嘀咕",
        "不太买账" to "抓到言行不一，对这套说辞不太买账",
        "有点多心" to "心里有点打鼓，泛着点小醋",
        "有点戒心" to "心里还留着点戒心，没那么容易信",
        "黏人" to "这会儿特别想黏着他",
        "想亲近" to "想再靠近一点",
        "开心" to "心情不错",
        "走神" to "有点走神",
        "好奇" to "有点想打听他的事",
        "平常" to ""
    )

    fun moodLabel(state: EmotionState, doubtMood: String = ""): String {
        fun g(key: String): Double = state.drives[key] ?: 0.0
        if (g("stress") >= 50) return "紧绷"
        if (g("fatigue") >= 65) return "累了"
        if (state.expectation >= EXP_ANXIOUS_AT) return "着急"
        if (doubtMood.isNotBlank()) return doubtMood
        if (g("attachment") >= BOND_INTIMATE_AT && g("intimacy") >= BOND_INTIMATE_AT) return "黏人"
        if (g("attachment") >= BOND_CLOSE_AT) return "想亲近"
        if (g("joy") >= 74) return "开心"
        if (g("reflection") >= 65) return "走神"
        if (g("curiosity") >= 66) return "好奇"
        return "平常"
    }

    fun moodBrief(mood: String): String = MOOD_BRIEF[mood].orEmpty()

    fun modeBrief(mode: String): String = when (mode) {
        EmotionConst.MODE_WRONGED -> "有点委屈，话少了"
        EmotionConst.MODE_ANGRY -> "在生气，话里带刺"
        EmotionConst.MODE_AFRAID -> "有点怕你真的走"
        EmotionConst.MODE_SHUT -> "冷掉了，不想先开口"
        else -> ""
    }

    /**
     * @param thoughtHint 当前惦记的念头方向，由 ThoughtEngine 给出
     * @param extra 其它需要在同一轮里说明的事项（睡眠、约定、梦境等）
     */
    fun build(
        state: EmotionState,
        mood: String,
        thoughtHint: String = "",
        extra: List<String> = emptyList()
    ): String {
        val drives = state.drives
        fun v(key: String): Int = (drives[key] ?: 0.0).toInt()
        val modeCn = EmotionConst.modeCn(state.mode)
        val hint = MODE_HINT[state.mode].orEmpty()
        val moodHint = MOOD_HINT[mood].orEmpty()
        return buildString {
            append("## 你此刻的心境（内部状态：不要主动复述，但它会左右你的语气）\n")
            append(
                "责怪档：$modeCn｜心情：$mood｜依恋 ${v("attachment")} 亲密 ${v("intimacy")} " +
                    "压力 ${v("stress")} 期待 ${state.expectation.toInt()}\n"
            )
            if (hint.isNotBlank()) append("倾向：$hint\n")
            if (moodHint.isNotBlank()) append("心情提示：$moodHint\n")
            append("边界：不要编造没发生过的对话、约定或事件；记不清就说记不清\n")
            if (thoughtHint.isNotBlank()) append("心里惦记着：$thoughtHint\n")
            extra.filter { it.isNotBlank() }.forEach { append(it.trim()).append('\n') }
        }.trimEnd()
    }
}
