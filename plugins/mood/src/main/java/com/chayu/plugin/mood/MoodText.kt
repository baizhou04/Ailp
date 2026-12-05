package com.chayu.plugin.mood

/** 心情与亲近度翻译成人话：给提示词用的一句话，和给面板看的标签。 */
object MoodText {

    fun moodLabel(mood: Int): String = when {
        mood >= 78 -> "很开心"
        mood >= 62 -> "心情不错"
        mood >= 40 -> "平常"
        mood >= 26 -> "有点闷"
        else -> "低落"
    }

    fun bondLabel(bond: Int): String = when {
        bond >= 80 -> "很亲近"
        bond >= 60 -> "亲近"
        bond >= 40 -> "熟络"
        bond >= 20 -> "刚认识"
        else -> "还不熟"
    }

    fun tone(mood: Int): String = when {
        mood >= 78 -> "可以比平时更放得开，多一句玩笑也无妨"
        mood >= 62 -> "语气轻快一点"
        mood >= 40 -> "照常说话就行"
        mood >= 26 -> "话可以短一点，别主动起新话头"
        else -> "回答简短些，不用强打精神"
    }

    fun brief(state: MoodState): String = "${moodLabel(state.mood)}，${bondLabel(state.bond)}"

    /** 只给一句，不展开状态，避免长段描述把人设带偏。 */
    fun block(state: MoodState): String? {
        return "【此刻心情】${moodLabel(state.mood)}，${bondLabel(state.bond)}。" +
            "${tone(state.mood)}。这是当下的状态，只用语气带出来，别复述、也别解释自己是什么心情。"
    }
}
