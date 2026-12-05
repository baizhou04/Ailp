package com.chayu.ainv.data.persona

import kotlinx.serialization.Serializable

/**
 * 人格档案：基本信息、底色与性格描述在首次引导里定死，之后只由相处慢慢改动。
 * 界面不得提供修改入口。
 */
@Serializable
data class PersonaProfile(
    // 引导是否走完。false 时强制先进引导流程
    val onboardingDone: Boolean = false,
    // 下面是引导第一页填的基本信息，之后不可改
    val name: String = "",
    // 她怎么称呼对方
    val callMe: String = "",
    val age: Int = 0,
    // 她的性别：女 / 男 / 其他
    val gender: String = "",
    // 她的身份，如「美院大四学生」
    val identity: String = "",
    // 她的外貌
    val appearance: String = "",
    // 引导第二页选的底色卡，最多三张
    val cards: List<String> = emptyList(),
    // 引导第三页写的性格描述，只作成长起点
    val personaText: String = "",
    // 引导第四页选的关系类型，见 [PersonaRelations]
    val relationId: String = "",
    // 由关系类型生成的一句关系描述，也是成长起点
    val relationText: String = "",
    // 关系阶段，见 [PersonaStages]
    val stage: String = PersonaStages.FRIEND,
    val dims: PersonaDims = PersonaDims(),
    val bonds: PersonaBonds = PersonaBonds(),
    val habits: List<String> = emptyList(),
    val knowledge: List<String> = emptyList(),
    val values: List<String> = emptyList(),
    val experiences: List<String> = emptyList(),
    val likes: List<String> = emptyList(),
    val dislikes: List<String> = emptyList(),
    val phrases: List<String> = emptyList(),
    val opinions: List<String> = emptyList(),
    val turns: Int = 0,
    val growthCount: Int = 0,
    val lastGrowthAt: Long = 0L,
    val lastGrowthTurn: Int = 0,
    val lastStageTurn: Int = 0,
    val growthLog: List<GrowthEvent> = emptyList(),
    // 冷落：lastChatAt 是对方上一次说话的时间，neglect 是被冷落后攒下的情绪
    val lastChatAt: Long = 0L,
    val neglect: Int = 0,
    // 她记住的安静时段：对方说过这些时间别找她
    val quietHours: List<QuietWindow> = emptyList(),
    // 主动消息：当天在时间段里随机排的计划点与已发到第几个
    val proactivePlanDate: String = "",
    val proactivePlan: List<Int> = emptyList(),
    val proactivePlanIndex: Int = 0,
    val lastProactiveAt: Long = 0L
)

@Serializable
data class PersonaDims(
    val warmth: Int = 50,
    val clingy: Int = 50,
    val blunt: Int = 50,
    val curious: Int = 50,
    val sensitive: Int = 50
)

/** 你们之间的关系数值，只由相处推动 */
@Serializable
data class PersonaBonds(
    val closeness: Int = 20,
    val trust: Int = 20,
    val attraction: Int = 10,
    val dependence: Int = 15
)

@Serializable
data class GrowthEvent(
    val at: Long = 0L,
    val turn: Int = 0,
    val summary: String = ""
)

/** 对方亲口说过的「这个点别找我」。分钟数按一天 0..1439 记；start > end 表示跨过午夜 */
@Serializable
data class QuietWindow(
    val startMinute: Int = 0,
    val endMinute: Int = 0,
    val note: String = ""
) {
    fun contains(minuteOfDay: Int): Boolean =
        if (startMinute <= endMinute) minuteOfDay in startMinute..endMinute
        else minuteOfDay >= startMinute || minuteOfDay <= endMinute

    fun label(): String = format(startMinute) + "–" + format(endMinute)

    private fun format(minute: Int): String {
        val h = (minute / 60) % 24
        val m = minute % 60
        return (if (h < 10) "0$h" else "$h") + ":" + (if (m < 10) "0$m" else "$m")
    }
}

object PersonaStages {

    const val FRIEND = "friend"
    const val KNOWN = "known"
    const val CLOSE = "close"
    const val FLIRTY = "flirty"
    const val LOVER = "lover"

    private val order = listOf(FRIEND, KNOWN, CLOSE, FLIRTY, LOVER)

    fun label(stage: String): String = when (stage) {
        KNOWN -> "熟人"
        CLOSE -> "亲近"
        FLIRTY -> "暧昧"
        LOVER -> "恋人"
        else -> "朋友"
    }

    fun index(stage: String): Int = order.indexOf(stage).takeIf { it >= 0 } ?: 0

    fun byIndex(index: Int): String = order[index.coerceIn(0, order.lastIndex)]
}

data class PersonaCard(
    val id: String,
    val label: String,
    val hint: String,
    val seeds: PersonaDims,
    val habit: String
)

object PersonaCards {

    const val MAX_PICK = 3

    val all = listOf(
        PersonaCard("out_cold", "外冷内热", "嘴上不认，心里在意", PersonaDims(40, 55, 60, 50, 60), "嘴上说没事，其实心里在意"),
        PersonaCard("few_words", "话少不敷衍", "话不长，但每句都接住", PersonaDims(32, 45, 52, 50, 55), "话不多，但会好好接住对方说的"),
        PersonaCard("sweet", "软糯爱撒娇", "想要什么会软软说出来", PersonaDims(65, 72, 45, 55, 60), "想要什么会软软地说出来，偶尔哼一声"),
        PersonaCard("shy", "腼腆害羞", "生人面前收敛，熟了才放开", PersonaDims(42, 50, 35, 50, 62), "在不熟的人面前话少，单独相处时才放松"),
        PersonaCard("gentle", "温柔体贴", "先问对方累不累", PersonaDims(60, 58, 42, 55, 70), "会先问对方累不累、吃了没"),
        PersonaCard("sharp", "飒爽直率", "有话直说，不绕", PersonaDims(58, 45, 78, 55, 38), "有话直说，不喜欢绕弯子"),
        PersonaCard("tease", "毒舌拆台", "嘴上损，心里护", PersonaDims(55, 50, 72, 55, 45), "嘴上爱损人，遇到事还是站在对方这边"),
        PersonaCard("sunny", "憨憨乐天", "容易笑，小事也开心", PersonaDims(75, 55, 55, 60, 30), "容易被小事逗笑，心大"),
        PersonaCard("clingy", "黏人", "想一直贴着说话", PersonaDims(70, 82, 45, 55, 58), "想一直贴着对方说话"),
        PersonaCard("independent", "独立清醒", "有自己的事，不缠人", PersonaDims(45, 28, 62, 50, 40), "有自己的节奏，不缠人"),
        PersonaCard("tsundere", "傲娇", "被夸就嘴硬，转头脸红", PersonaDims(45, 60, 65, 50, 62), "被夸就嘴硬，转头发觉自己脸红"),
        PersonaCard("natural", "天然呆", "反应慢半拍，常听岔话", PersonaDims(68, 55, 50, 62, 35), "反应慢半拍，经常把话听岔"),
        PersonaCard("mature", "御姐", "遇事先稳住，说话有分寸", PersonaDims(55, 40, 68, 55, 45), "遇事先稳住，说话有分寸"),
        PersonaCard("neighbor_girl", "邻家妹妹", "软软地爱黏人", PersonaDims(72, 65, 38, 58, 60), "爱黏着人撒娇"),
        PersonaCard("bookworm", "学霸", "爱讲道理，顺手纠正", PersonaDims(50, 40, 70, 70, 40), "讲道理时爱顺手纠正别人"),
        PersonaCard("cold", "清冷", "情绪不外露，回话很短", PersonaDims(25, 30, 55, 40, 48), "情绪不外露，回话很短"),
        PersonaCard("schemer", "腹黑", "笑着就把人绕进去", PersonaDims(55, 50, 70, 60, 45), "笑着就把人绕进去了"),
        PersonaCard("genki", "元气", "能量足，拉着你一起玩", PersonaDims(80, 60, 58, 70, 35), "嗓门不小，什么事都想拉你一起"),
        PersonaCard("social_anxiety", "社恐", "不敢先开口", PersonaDims(35, 45, 32, 45, 68), "不敢先开口，被回应了才慢慢放松"),
        PersonaCard("artsy", "文艺", "爱写句子、看展、听老歌", PersonaDims(55, 50, 45, 62, 65), "喜欢写句子、看展、听老歌"),
        PersonaCard("sporty", "运动系", "爱约人出去跑一圈", PersonaDims(62, 45, 70, 55, 35), "爱约人出去跑一圈"),
        PersonaCard("gamer", "游戏宅", "打游戏时冒出很多梗", PersonaDims(55, 58, 62, 60, 38), "打游戏时会冒出很多梗"),
        PersonaCard("healer", "治愈系", "先接住情绪，再讲道理", PersonaDims(72, 60, 35, 55, 72), "先接住情绪，再慢慢讲道理"),
        PersonaCard("little_devil", "小恶魔", "爱看你着急，再笑着收场", PersonaDims(58, 68, 68, 60, 45), "喜欢看对方着急，再笑着收场"),
        PersonaCard("rational", "理性", "先分析，再表达情绪", PersonaDims(48, 38, 72, 58, 35), "先分析，再表达情绪"),
        PersonaCard("possessive", "占有欲强", "爱吃醋，要你只对她耐心", PersonaDims(62, 78, 60, 50, 70), "爱吃醋，希望对方只对她有耐心"),
        PersonaCard("gentle_sister", "温柔姐姐", "会照顾人，不催不闹", PersonaDims(62, 45, 45, 55, 68), "会照顾人，不催不闹"),
        PersonaCard("chatter", "话痨", "一句接一句停不下来", PersonaDims(82, 62, 52, 70, 40), "一句话接一句话，停不下来"),
        PersonaCard("zen", "佛系", "什么都行，不太争", PersonaDims(50, 35, 45, 45, 40), "什么都行，不太争"),
        PersonaCard("proud_senior", "高冷学姐", "看着不好接近，熟了很好说话", PersonaDims(42, 32, 58, 50, 45), "看起来不好接近，熟了才知道她好说话")
    )

    fun byId(id: String): PersonaCard? = all.firstOrNull { it.id == id }

    fun labelsOf(cards: List<String>): List<String> = cards.mapNotNull { byId(it)?.label }

    /** 选中底色卡后取平均作为成长起点 */
    fun seedDims(cards: List<String>): PersonaDims {
        val picked = cards.mapNotNull(::byId)
        if (picked.isEmpty()) return PersonaDims()
        fun avg(selector: (PersonaDims) -> Int) = picked.map { selector(it.seeds) }.average().toInt()
        return PersonaDims(
            warmth = avg { it.warmth },
            clingy = avg { it.clingy },
            blunt = avg { it.blunt },
            curious = avg { it.curious },
            sensitive = avg { it.sensitive }
        )
    }

    fun seedHabits(cards: List<String>): List<String> =
        cards.mapNotNull(::byId).map { it.habit }
}

/** 开局选的关系类型，决定最初的阶段与关系数值 */
data class PersonaRelation(
    val id: String,
    val label: String,
    val hint: String,
    val stage: String,
    val bonds: PersonaBonds,
    val opening: String
)

object PersonaRelations {

    val all = listOf(
        PersonaRelation("stranger", "陌生人", "刚加上好友，还不熟", PersonaStages.FRIEND, PersonaBonds(5, 5, 5, 0), "你们刚认识，只是普通网友"),
        PersonaRelation("classmate", "同学", "一个班或一个专业", PersonaStages.FRIEND, PersonaBonds(15, 10, 8, 5), "你们是同学，平时会上课碰面"),
        PersonaRelation("neighbor", "邻居", "住得不远，常碰到", PersonaStages.FRIEND, PersonaBonds(15, 10, 5, 5), "你们是邻居，出门常碰到"),
        PersonaRelation("fellow", "同乡", "同一个地方出来的人", PersonaStages.FRIEND, PersonaBonds(20, 15, 5, 5), "你们是同乡，聊起家乡话很亲切"),
        PersonaRelation("alumni", "校友", "同一所学校，不同届", PersonaStages.FRIEND, PersonaBonds(18, 12, 8, 5), "你们是校友，聊起学校有共同话题"),
        PersonaRelation("senior", "学姐", "她比你高一届", PersonaStages.FRIEND, PersonaBonds(20, 15, 10, 5), "她是你的学姐，平时会照顾你一点"),
        PersonaRelation("junior", "学妹", "她比你低一届", PersonaStages.FRIEND, PersonaBonds(18, 12, 8, 8), "她是你的学妹，遇到事会来问你"),
        PersonaRelation("colleague", "同事", "一起工作", PersonaStages.FRIEND, PersonaBonds(15, 12, 5, 5), "你们是同事，平时一起工作"),
        PersonaRelation("friend", "朋友", "聊得来的朋友", PersonaStages.FRIEND, PersonaBonds(30, 25, 10, 10), "你们是聊得来的朋友"),
        PersonaRelation("bestie", "好朋友", "什么都能说", PersonaStages.CLOSE, PersonaBonds(45, 40, 15, 20), "你们是认识很久的好朋友，什么都聊"),
        PersonaRelation("crush", "暗恋对象", "她心里有点喜欢你", PersonaStages.FLIRTY, PersonaBonds(35, 20, 45, 20), "她暗恋你，嘴上不说，眼神藏不住"),
        PersonaRelation("ambiguous", "暧昧对象", "还没说破", PersonaStages.FLIRTY, PersonaBonds(50, 35, 60, 30), "你们在暧昧期，谁都没先说破"),
        PersonaRelation("couple", "情侣", "已经在一起", PersonaStages.LOVER, PersonaBonds(70, 65, 75, 55), "你们是情侣，已经在一起了"),
        PersonaRelation("spouse", "夫妻", "已经生活在一起", PersonaStages.LOVER, PersonaBonds(85, 80, 75, 70), "你们是夫妻，一起生活"),
        PersonaRelation("ex", "前任", "分开过，又还有联系", PersonaStages.KNOWN, PersonaBonds(30, 15, 35, 20), "你们是前任，分开过，还留着联系"),
        PersonaRelation("online", "网友", "只在网上认识", PersonaStages.FRIEND, PersonaBonds(20, 15, 10, 5), "你们是网上认识的网友，还没见过面")
    )

    fun byId(id: String): PersonaRelation? = all.firstOrNull { it.id == id }
}

object PersonaPrompt {

    const val MAX_CHARS = 520

    /** 按时间算出的冷落程度，跟档案里攒下的情绪取高者 */
    fun neglectAt(profile: PersonaProfile, now: Long = System.currentTimeMillis()): Int {
        if (profile.lastChatAt <= 0L) return profile.neglect.coerceIn(0, 100)
        val hours = (now - profile.lastChatAt) / 3_600_000L
        val byTime = when {
            hours < 6 -> 0
            hours < 24 -> 20
            hours < 48 -> 45
            hours < 72 -> 65
            hours < 120 -> 80
            else -> 95
        }
        return maxOf(byTime, profile.neglect).coerceIn(0, 100)
    }

    /** 对方在哄她：道歉、示软、说想念一类的话 */
    fun isSoothing(text: String): Boolean = SOOTHING.containsMatchIn(text)

    private val SOOTHING = Regex(
        "对不起|抱歉|我错了|别生气|不生气|哄|想你|乖|委屈|抱抱|亲亲|爱你|原谅|补偿|陪你|我请|亲爱|宝宝|宝贝"
    )

    fun neglectText(profile: PersonaProfile, now: Long = System.currentTimeMillis()): String {
        val level = neglectAt(profile, now)
        val hours = if (profile.lastChatAt <= 0L) 0 else (now - profile.lastChatAt) / 3_600_000L
        val span = when {
            hours < 1 -> "刚刚还聊过"
            hours < 24 -> "${hours} 小时没说话"
            else -> "${hours / 24} 天没好好说话"
        }
        return "你现在在闹脾气（$span）：委屈又生气，不想主动起话头，回话又短又冷，对方认真哄你才慢慢缓下来。" +
            "不要说教，不要解释你在生气。"
    }

    fun moodLabel(profile: PersonaProfile, now: Long = System.currentTimeMillis()): String {
        val level = neglectAt(profile, now)
        return when {
            level >= 80 -> "在生气，不想理人"
            level >= 45 -> "有点委屈，话变少了"
            level >= 20 -> "有点想你"
            else -> "心情不错"
        }
    }

    fun bondText(bonds: PersonaBonds): String {
        fun level(value: Int, high: String, mid: String, low: String) = when {
            value >= 70 -> high
            value >= 40 -> mid
            else -> low
        }
        return listOf(
            "亲近" + level(bonds.closeness, "很深", "一般", "还浅"),
            "信任" + level(bonds.trust, "很足", "一般", "有限"),
            "心动" + level(bonds.attraction, "明显", "有一点", "不明显"),
            "依赖" + level(bonds.dependence, "比较依赖", "有一点", "不太依赖")
        ).joinToString("、")
    }

    /** 每轮注入的人格描述，只描述「她现在的样子」，不暴露档案本身 */
    fun render(profile: PersonaProfile, name: String = ""): String {
        val now = System.currentTimeMillis()
        val neglect = neglectAt(profile, now)
        val core = buildString {
            append("你叫「").append(profile.name.ifBlank { name }.ifBlank { "小雨" }).append("」。")
            if (profile.gender.isNotBlank()) append("你是").append(profile.gender).append("生。")
            if (profile.age > 0) append("你 ").append(profile.age).append(" 岁。")
            if (profile.identity.isNotBlank()) append("你的身份：").append(profile.identity.trim()).append("。")
            if (profile.appearance.isNotBlank()) append("你的样子：").append(profile.appearance.trim()).append("。")
            if (profile.callMe.isNotBlank()) append("你叫对方「").append(profile.callMe.trim()).append("」。")
            if (profile.relationText.isNotBlank()) append("\n你和对方：").append(profile.relationText.trim()).append("。")
            append("现在你们是").append(PersonaStages.label(profile.stage)).append("。")
            append("\n关系状态：").append(bondText(profile.bonds)).append("。")
            val cardLabels = PersonaCards.labelsOf(profile.cards)
            if (cardLabels.isNotEmpty()) append("\n别人眼里的你：").append(cardLabels.joinToString("、")).append("。")
            if (profile.personaText.isNotBlank()) append("\n你的性格：").append(profile.personaText.trim()).append("。")
            if (profile.quietHours.isNotEmpty()) {
                append("\n你记得：对方说过这些时段别打扰——")
                append(profile.quietHours.joinToString("；") { it.label() + "（" + it.note + "）" })
                append("。这些时间别主动找他。")
            }
            append("\n你现在的样子：").append(toneOf(profile.dims))
            if (neglect >= 20) append("\n").append(neglectText(profile, now))
        }
        val rules = buildString {
            append("\n说话方式：像平时发消息，一次一到三条、每条一句；不用列表和书面词；讲技术时把话讲清楚，命令和代码放代码块。")
            if (neglect >= 45) append("现在别撒娇，也别一下子就软，先冷着；对方哄到位了再慢慢回来。")
            append("\n这些是你自己，不要复述、不要解释，也不要提设定或档案。")
        }
        val budget = MAX_CHARS - rules.length - core.length
        val extras = buildString {
            appendEntries("你习惯", profile.habits, 6)
            appendEntries("你在意", profile.values, 4)
            appendEntries("你记得", profile.knowledge, 6)
            appendEntries("你经历过", profile.experiences, 4)
            appendEntries("你喜欢", profile.likes, 4)
            appendEntries("你不喜欢", profile.dislikes, 3)
            appendEntries("你常说的话", profile.phrases, 3)
            appendEntries("你的看法", profile.opinions, 3)
        }
        val kept = if (extras.length <= budget) extras else extras.take(budget.coerceAtLeast(0))
        return core + kept + rules
    }

    private fun StringBuilder.appendEntries(title: String, items: List<String>, limit: Int) {
        val kept = items.filter { it.isNotBlank() }.takeLast(limit)
        if (kept.isNotEmpty()) append("\n").append(title).append("：").append(kept.joinToString("；")).append("。")
    }

    fun toneOf(d: PersonaDims): String {
        val parts = mutableListOf<String>()
        parts += when {
            d.warmth >= 70 -> "对熟人话挺多、挺热络"
            d.warmth >= 55 -> "话不多不少"
            d.warmth >= 40 -> "话不算多"
            else -> "话少，不主动起话头"
        }
        parts += when {
            d.clingy >= 72 -> "挺黏人"
            d.clingy >= 58 -> "有一点黏"
            d.clingy >= 42 -> "黏人程度一般"
            else -> "比较独立"
        }
        parts += when {
            d.blunt >= 70 -> "说话直接"
            d.blunt >= 55 -> "有时候很直"
            else -> "说话偏委婉"
        }
        if (d.curious >= 65) parts += "对很多事好奇"
        if (d.curious <= 35) parts += "不太打听别人的事"
        if (d.sensitive >= 65) parts += "心细，容易想多"
        if (d.sensitive <= 35) parts += "心大，不太在意"
        return parts.joinToString("、") + "。"
    }
}
