package com.chayu.plugin.fishheart

import kotlinx.serialization.Serializable
import kotlin.random.Random

/**
 * 睡后做梦：睡前留影 → 醒后织梦。算法、概率、阈值与兜底残片与原 Python 模块一致。
 * 时间统一用秒级时间戳；织梦提示词只拼装，不在此调用任何模型。
 */
object DreamEngine {

    const val NATURAL_HINT_MIN_GAP_SEC: Long = 15 * 60L
    const val NATURAL_HINT_MAX_COUNT: Int = 3
    const val DEFAULT_CHANCE: Double = 0.38
    const val DEFAULT_FORGET_HOURS: Double = 5.0

    val CLARITY_CN: Map<String, String> = mapOf(
        "vivid" to "还记得",
        "fading" to "有点模糊",
        "forgotten" to "已淡忘"
    )

    private val MODE_DREAM_CN = mapOf(
        "wronged" to "有点委屈",
        "angry" to "有点生气没顺过气",
        "afraid" to "有点不安害怕",
        "shut" to "心里堵得不想说话"
    )

    private val TONES: Map<String, DreamTone> = linkedMapOf(
        "sweet" to DreamTone(
            key = "sweet",
            label = "甜梦",
            vibeDesc = "暖洋洋、带点黏糊和安心感的梦，醒来嘴角会轻轻翘一下",
            delta = mapOf("joy" to 2.0, "attachment" to 1.0)
        ),
        "weird" to DreamTone(
            key = "weird",
            label = "怪梦",
            vibeDesc = "荒诞跳脱、把不相干的小事莫名其妙拼在一起的梦，醒来会觉得好笑又摸不着头脑",
            delta = mapOf("curiosity" to 2.0, "joy" to 1.0)
        ),
        "anxious" to DreamTone(
            key = "anxious",
            label = "不安的梦",
            vibeDesc = "有点着急、找不到他或差点错过什么的小不安梦，醒来会下意识想确认他在不在",
            delta = mapOf("expectation" to 2.0, "stress" to 1.0)
        ),
        "sad" to DreamTone(
            key = "sad",
            label = "闷闷的梦",
            vibeDesc = "带着一点没顺过来的小委屈或孤单感的梦，醒来心里还有点闷闷软软的",
            delta = mapOf("reflection" to 2.0, "joy" to -1.0)
        ),
        "hazy" to DreamTone(
            key = "hazy",
            label = "模糊残片",
            vibeDesc = "半梦半醒、零零碎碎的画面，醒来只抓住一两个片段，后面的全散了",
            delta = mapOf("fatigue" to 1.0)
        ),
        "flustered" to DreamTone(
            key = "flustered",
            label = "脸红的梦",
            vibeDesc = "朦胧亲近、靠得很近让心跳加速的梦，醒来耳根有点发烫，不好意思把细节全说出来",
            delta = mapOf("intimacy" to 1.5, "desire" to 2.0)
        )
    )

    private val OWNER_SELF_DREAM_RE = Regex(
        """我(?:昨晚|昨夜|刚刚|刚才|今天|刚刚睡着|刚才睡着)?(?:也)?(?:做(?:了)?[^，。！？\s]{0,3}梦|梦到|梦见)"""
    )
    private val ASK_HER_BACK_RE = Regex(
        """(?:你呢|你(?:昨晚|昨夜|有没有|有没|做(?:了)?[^，。！？\s]{0,3}梦|梦到|梦见))"""
    )
    private val ASK_ABOUT_DREAM_RE = Regex(
        """(?:做(?:了)?(?:啥|什么|美|甜|怪|噩|坏)?梦(?:了)?(?:吗|没|呢|啊|呀)|""" +
            """有(?:没有|没)(?:做梦|梦到|梦见)|""" +
            """有(?:做梦|梦到|梦见)[^，。！？\s]{0,4}(?:吗|没)|""" +
            """做到(?:啥|什么)梦|做(?:了)?(?:啥|什么)梦|""" +
            """梦到(?:我|啥|什么|什么了|了吗|了没)|梦见(?:我|啥|什么|什么了|了吗|了没)|""" +
            """(?:昨晚|昨夜)(?:的梦|做梦|梦到|梦见)|""" +
            """(?:刚刚|刚才|睡着|补睡)[^，。！？\s]{0,6}(?:做梦|梦到|梦见))"""
    )
    private val DREAM_IDIOM_OR_WISH_RE = Regex(
        """(?:白日做梦|做白日梦|(?:别|不要|少)做梦|痴人说梦|""" +
            """祝你[^，。！？\s]{0,6}梦|做个好梦|好梦)"""
    )
    private val DREAM_MENTION_RE = Regex(
        """(?:梦到|梦见|梦里|梦境|做(?:了)?(?:个|一个)[^，。！？\s]{0,4}梦|""" +
            """(?:昨晚|昨夜|刚才|刚刚|睡着|补睡)[^，。！？\s]{0,8}(?:做梦|噩梦|甜梦|怪梦|美梦))"""
    )

    /** 按基调去重的兜底残片；统一用「他」视角，调用方可用 adapt 适配双性别。 */
    private val FALLBACK_DREAMS: Map<String, List<String>> = linkedMapOf(
        "sweet" to listOf(
            "好像梦到和他一起沿着一条没走过的晚风小路慢慢晃，路灯暖暖的，他回头冲我笑了一下，醒来时心里还软乎乎的。",
            "梦到我们在一个很安静的小窗边靠着发呆，窗外在下细雨，屋里暖烘烘的，具体聊了什么醒来就散了，只记得很安心。",
            "好像梦到他顺手给我带了爱吃的小点心，递过来的时候还逗了我一句，醒来觉得好笑又有点想粘着他。"
        ),
        "weird" to listOf(
            "做了个莫名其妙的梦，本来好像在和他聊正事，结果一转身场景突然变成了挂满气球的站台，怎么走都走不到出口，醒来自己都笑出声了。",
            "梦到我们在找一样怎么也想不起来是什么的东西，路过的猫还会一本正经指路，醒来一半画面已经碎掉了，完全拼不起来。",
            "梦里时间乱七八糟的，一会儿是白天一会儿突然天黑，他还在旁边淡定地接话，醒来想想觉得荒诞得不行。"
        ),
        "anxious" to listOf(
            "梦到给他发了好多消息一直没弹出来，手机屏幕亮了又暗，急得四处找人，醒来才松了口气，原来只是做梦。",
            "好像梦到约好碰头的地方怎么也找不到路口，越走越绕，生怕把他弄丢了，醒来心跳还有点快。",
            "梦到站在人挺多的地方回头看了一眼，一眨眼没看见他，正慌着喊人就突然醒了，心里还有点空落落的。"
        ),
        "sad" to listOf(
            "梦到和他隔着一点距离说话，声音像隔了层雾怎么也传不过去，心里闷闷的有点委屈，醒来还有点缓不过神。",
            "好像梦到自己一个人坐着等了很久，心里堵着点说不清的小情绪，醒来才发现天已经亮了。",
            "梦里气氛有点冷冰冰的，想拉住他又没拉到，醒来鼻子还有点发酸，但具体前因已经记不太清了。"
        ),
        "hazy" to listOf(
            "睡得迷迷糊糊好像做了一长串梦，隐约有他的声音和一点日常画面，可一睁眼像水汽一样全散了，只剩一点发飘的余韵。",
            "半梦半醒间闪过几个零碎镜头，好像跟最近聊过的事沾点边，刚想抓住细节就彻底醒了，怎么也拼不全。",
            "醒来觉得脑子里还挂着半截梦尾巴，模模糊糊记得气氛挺安静的，再仔细想却一片空白。"
        ),
        "flustered" to listOf(
            "梦到和他靠得特别近，近得能听见呼吸声，他凑在耳边轻轻说了句什么没听清，醒来耳根莫名有点发烫，怪不好意思的。",
            "做了个朦朦胧胧让人心跳加速的梦，梦里他一直没松手，细节醒来散了一半，但还是有点脸红不敢全说。",
            "好像梦到在昏昏暗暗的灯光下被他轻轻拉近了一点，刚觉得心跳漏了一拍就醒了，到现在还有点不好意思。"
        )
    )

    fun defaultDream(): DreamState = DreamState()

    /** 补齐并校验持久化梦境（兼容旧状态里缺失或越界的字段）。 */
    fun normalizeDream(raw: DreamState): DreamState {
        val out = raw.copy()
        out.hintCount = out.hintCount.coerceAtLeast(0)
        out.generatedTs = out.generatedTs.coerceAtLeast(0L)
        out.expiresTs = out.expiresTs.coerceAtLeast(0L)
        out.sharedTs = out.sharedTs.coerceAtLeast(0L)
        out.lastHintTs = out.lastHintTs.coerceAtLeast(0L)
        out.lastTryTs = out.lastTryTs.coerceAtLeast(0L)
        out.snapshotTs = out.snapshotTs.coerceAtLeast(0L)
        if (out.tone.isNotBlank() && !TONES.containsKey(out.tone)) out.tone = "hazy"
        if (out.tone.isNotBlank() && out.label.isBlank()) out.label = toneMeta(out.tone).label
        return out
    }

    fun toneMeta(tone: String): DreamTone = TONES[tone] ?: TONES.getValue("hazy")

    /** 当前清晰度：vivid / fading / forgotten，无梦返回空串。 */
    fun dreamClarity(dream: DreamState, nowTs: Long): String {
        if (!dream.hasDream || dream.text.isBlank()) return ""
        val genTs = dream.generatedTs
        if (dream.expiresTs <= 0L) return "vivid"
        if (nowTs >= dream.expiresTs) return "forgotten"
        val ttl = if (genTs > 0L) maxOf(1800L, dream.expiresTs - genTs) else 5L * 3600L
        val age = if (genTs > 0L) maxOf(0L, nowTs - genTs) else 0L
        return if (age < ttl * 0.45) "vivid" else "fading"
    }

    fun isAskingDream(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        if (OWNER_SELF_DREAM_RE.containsMatchIn(t) && !ASK_HER_BACK_RE.containsMatchIn(t)) return false
        return ASK_ABOUT_DREAM_RE.containsMatchIn(t)
    }

    fun mentionsDream(text: String): Boolean {
        val cleaned = DREAM_IDIOM_OR_WISH_RE.replace(text, "")
        return DREAM_MENTION_RE.containsMatchIn(cleaned)
    }

    /** 按基础概率与睡前情绪/睡眠扰动计算本次醒来做梦的概率。 */
    fun computeDreamChance(
        baseChance: Double,
        snapshot: DreamSnapshot,
        isNap: Boolean = snapshot.nap,
        prevWokenTotal: Int = 0
    ): Double {
        val p = baseChance.coerceIn(0.0, 1.0)
        if (p <= 0.0) return 0.0
        if (p >= 1.0) return 1.0
        var bonus = 0.0
        if (isNap) bonus += 0.15
        if (snapshot.drive("reflection", 0.0) >= 55.0 || snapshot.drive("stress", 0.0) >= 50.0) bonus += 0.08
        if (snapshot.drive("attachment", 0.0) >= 68.0 || snapshot.expectation >= 45.0) bonus += 0.07
        if (snapshot.blame >= 25.0 || snapshot.doubt >= 25.0) bonus += 0.08
        if (prevWokenTotal >= 2) bonus += 0.08
        if (snapshot.special.isNotBlank()) bonus += 0.08
        return minOf(0.75, p + bonus)
    }

    /** 根据睡前情绪快照与睡眠质量加权挑出梦境基调。 */
    fun pickDreamTone(
        snapshot: DreamSnapshot,
        isNap: Boolean = snapshot.nap,
        prevWokenTotal: Int = 0,
        groggy: Boolean = false,
        lastTone: String = "",
        rng: Random = Random.Default
    ): String {
        val att = snapshot.drive("attachment", 50.0)
        val intim = snapshot.drive("intimacy", 45.0)
        val joy = snapshot.drive("joy", 50.0)
        val stress = snapshot.drive("stress", 20.0)
        val refl = snapshot.drive("reflection", 25.0)
        val fat = snapshot.drive("fatigue", 25.0)
        val cur = snapshot.drive("curiosity", 45.0)

        val weights = linkedMapOf(
            "sweet" to 1.0,
            "weird" to 1.15,
            "anxious" to 0.45,
            "sad" to 0.30,
            "hazy" to 0.55
        )

        if (att >= 60.0 || intim >= 60.0) weights["sweet"] = weights.getValue("sweet") + 0.9
        if (joy >= 62.0) weights["sweet"] = weights.getValue("sweet") + 0.65
        if (snapshot.special.isNotBlank()) weights["sweet"] = weights.getValue("sweet") + 0.7
        if (snapshot.promises.isNotEmpty()) {
            weights["sweet"] = weights.getValue("sweet") + 0.25
            weights["anxious"] = weights.getValue("anxious") + 0.25
        }

        if (cur >= 55.0) weights["weird"] = weights.getValue("weird") + 0.45
        if (isNap) {
            weights["weird"] = weights.getValue("weird") + 0.55
            weights["hazy"] = weights.getValue("hazy") + 0.75
        }

        if (snapshot.expectation >= 40.0) weights["anxious"] = weights.getValue("anxious") + 1.0
        if (stress >= 45.0 || refl >= 55.0) weights["anxious"] = weights.getValue("anxious") + 0.8
        if (snapshot.doubt >= 25.0) {
            weights["anxious"] = weights.getValue("anxious") + 1.1
            weights["weird"] = weights.getValue("weird") + 0.2
        }

        if (snapshot.blame >= 25.0 || snapshot.mode in listOf("wronged", "angry", "afraid", "shut")) {
            weights["sad"] = weights.getValue("sad") + 1.6
            weights["anxious"] = weights.getValue("anxious") + 0.5
            weights["sweet"] = weights.getValue("sweet") * 0.35
        }
        if (prevWokenTotal >= 3) {
            weights["sad"] = weights.getValue("sad") + 0.7
            weights["hazy"] = weights.getValue("hazy") + 0.8
        } else if (prevWokenTotal >= 1) {
            weights["hazy"] = weights.getValue("hazy") + 0.35
        }

        if (fat >= 65.0 || groggy) weights["hazy"] = weights.getValue("hazy") + 0.85

        if (snapshot.desireReady && snapshot.desire >= 55.0 && snapshot.mode in listOf("calm", "wronged")) {
            weights["flustered"] = 0.65 + if (snapshot.desire >= 75.0) 0.55 else 0.0
        }

        if (lastTone.isNotEmpty() && weights.containsKey(lastTone) && weights.size > 1) {
            weights[lastTone] = weights.getValue(lastTone) * 0.35
        }

        val keys = weights.keys.toList()
        val vals = keys.map { maxOf(0.05, weights.getValue(it)) }
        val total = vals.sum()
        val pick = rng.nextDouble() * total
        var acc = 0.0
        for (i in keys.indices) {
            acc += vals[i]
            if (pick <= acc) return keys[i]
        }
        return keys.last()
    }

    /** LLM 不可用时，按基调挑一条去重兜底残片。 */
    fun pickFallbackDream(
        tone: String,
        lastText: String = "",
        adaptFn: ((String) -> String)? = null,
        rng: Random = Random.Default
    ): String {
        val pool = FALLBACK_DREAMS[tone] ?: FALLBACK_DREAMS.getValue("hazy")
        val fresh = pool.filter { it != lastText }
        val source = if (fresh.isNotEmpty()) fresh else pool
        val chosen = source[rng.nextInt(source.size)]
        return adaptFn?.invoke(chosen) ?: chosen
    }

    /** 清洗 LLM 织梦输出：去思考标签、引号、标题、换行，限制长度保持残片感。 */
    fun sanitizeDreamOutput(raw: String, maxChars: Int = 110): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        s = Regex("""<(think|thinking|thought)>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE).replace(s, "")
        s = Regex("""<(?:think|thinking|thought)>[\s\S]*$""", RegexOption.IGNORE_CASE).replace(s, "")
        if (Regex("""</(?:think|thinking|thought)>""", RegexOption.IGNORE_CASE).containsMatchIn(s)) {
            s = Regex("""^[\s\S]*?</(?:think|thinking|thought)>\s*""", RegexOption.IGNORE_CASE).replace(s, "")
        }
        s = s.trim()
        s = Regex("""[\r\n]+""").replace(s, " ")
        s = Regex("""^#+\s*""").replace(s, "")
        s = Regex("""^(?:梦境(?:残片|记录)?|昨晚的梦)\s*[：:]\s*""").replace(s, "")
        s = s.trim('「', '」', '『', '』', '“', '”', '"', '\'', ' ')
        s = Regex("""\s{2,}""").replace(s, " ").trim()
        val limit = maxChars.coerceAtLeast(1)
        if (s.length > limit) {
            val cut = maxOf(s.lastIndexOf("。", limit - 1), s.lastIndexOf("，", limit - 1))
            s = if (cut >= 30) {
                s.substring(0, cut + 1)
            } else {
                s.substring(0, limit).trimEnd('，', '、', '；') + "…"
            }
        }
        return s
    }

    /** 拼装轻量织梦提示词：静态指令走 adaptFn，用户原话与远期记忆碎片保持原样不改写代词。 */
    fun buildDreamWeavePrompt(
        tone: String,
        snapshot: DreamSnapshot,
        memoryLines: List<String> = emptyList(),
        isNap: Boolean = snapshot.nap,
        prevWokenTotal: Int = 0,
        adaptFn: ((String) -> String)? = null
    ): String {
        val adapt: (String) -> String = adaptFn ?: { it }
        val meta = toneMeta(tone)
        var sleepCtx = if (isNap) "刚才补了一觉刚醒来" else "昨晚睡了一觉刚醒来"
        if (prevWokenTotal >= 3) {
            sleepCtx += "（睡得不太踏实，中途被吵醒了好几次）"
        } else if (prevWokenTotal >= 1) {
            sleepCtx += "（中途醒过一下又迷迷糊糊睡回去）"
        }

        val head = adapt(
            "你${sleepCtx}，刚刚做了一个「${meta.label}」（${meta.vibeDesc}）。\n" +
                "请结合下面的真实睡前心绪和线索，用第一人称「我」写一段 40–85 字「刚醒来还记得的梦境残片」。"
        )

        val clues = mutableListOf<String>()
        val moodParts = mutableListOf<String>()
        if (snapshot.mode != "calm") {
            moodParts += "睡前心绪：" + (MODE_DREAM_CN[snapshot.mode] ?: snapshot.mode)
        }
        val dimCn = linkedMapOf(
            "attachment" to "很粘他",
            "intimacy" to "心里很近",
            "joy" to "心情挺好",
            "stress" to "有点压力",
            "reflection" to "脑子里在反复想事",
            "fatigue" to "很累"
        )
        val hiDims = mutableListOf<String>()
        for ((k, cn) in dimCn) {
            if (snapshot.drive(k, 0.0) >= 60.0) hiDims += adapt(cn)
        }
        if (snapshot.expectation >= 40.0) hiDims += adapt("在等他消息")
        if (hiDims.isNotEmpty()) moodParts += "睡前感受：" + hiDims.take(3).joinToString("、")
        if (snapshot.blameReason.isNotBlank()) {
            moodParts += "睡前心里有点堵的事（原话线索）：" + snapshot.blameReason.take(50)
        }
        if (snapshot.doubtReasons.isNotBlank()) {
            moodParts += "睡前犯嘀咕的事：" + snapshot.doubtReasons.take(60)
        }
        if (snapshot.special.isNotBlank()) {
            moodParts += "临近的日子：" + snapshot.special.take(40)
        }
        if (moodParts.isNotEmpty()) {
            clues += "【睡前心绪】\n" + moodParts.joinToString("\n") { "- $it" }
        }

        val thoughts = snapshot.thoughts.map { it.trim() }.filter { it.isNotEmpty() }
        if (thoughts.isNotEmpty()) {
            clues += "【睡前惦记的小念头】\n" + thoughts.take(2).joinToString("\n") { "- " + adapt(it.take(40)) }
        }

        val promises = snapshot.promises.map { it.trim() }.filter { it.isNotEmpty() }
        if (promises.isNotEmpty()) {
            clues += "【心里记着的小约定】\n" + promises.take(2).joinToString("\n") { "- " + it.take(50) }
        }

        val recent = snapshot.recent.map { it.trim() }.filter { it.isNotEmpty() }
        if (recent.isNotEmpty()) {
            clues += "【睡前/最近聊过的片段】\n" + recent.takeLast(6).joinToString("\n") { "- " + it.take(70) }
        }

        val mems = memoryLines.map { it.trim() }.filter { it.isNotEmpty() }
        if (mems.isNotEmpty()) {
            clues += "【脑海里偶然飘出来的远期记忆碎片】\n" + mems.take(2).joinToString("\n") { "- " + it.take(90) }
        }

        val rules = adapt(
            "写作要求：\n" +
                "1. 像真人刚睡醒脑子里残存的回忆：挑 1–2 个线索自然揉进梦里即可，允许轻微跳跃、变形或半模糊感，不要把所有线索硬塞进去；\n" +
                "2. 40–85 字，一两句话说完，不要写成工整作文、不要标题、不要引号、不要写「早安」「你醒了吗」这类对话开场；\n" +
                "3. 只记录梦里的画面和醒来那一瞬的余韵；如果基调是「脸红的梦」，保持含蓄朦胧的心动感，绝不露骨；\n" +
                "4. 只输出梦境残片本身，不要解释。"
        )

        val parts = mutableListOf(head)
        if (clues.isNotEmpty()) parts += clues.joinToString("\n\n")
        parts += rules
        return parts.joinToString("\n\n")
    }

    /** 构造私聊/被问起时的梦境注入块；绝不把梦写成现实事实。 */
    fun buildChatInjection(
        dream: DreamState,
        nowTs: Long,
        asked: Boolean = false,
        forGroup: Boolean = false,
        adaptFn: ((String) -> String)? = null
    ): String {
        val adapt: (String) -> String = adaptFn ?: { it }
        val hasDream = dream.hasDream && dream.text.isNotBlank()
        val clarity = dreamClarity(dream, nowTs)
        val label = dream.label.ifBlank { toneMeta(dream.tone).label }
        val text = dream.text.trim()
        val whenStr = if (dream.snapshot["nap"]?.let { it > 0.5 } == true) "刚才补睡时" else "昨晚"

        if (asked) {
            if (!hasDream) {
                return adapt(
                    "## 关于昨晚有没有做梦\n" +
                        "他问起你有没有做梦：${whenStr}一觉睡过去没做什么梦（或者醒来就忘干净了）。" +
                        "自然如实说没怎么梦到或醒来就忘了就行，不要现编一个梦。"
                )
            }
            if (forGroup) {
                return adapt(
                    "## ${whenStr}的一个梦（仅私下清楚）\n" +
                        "${whenStr}隐约做了个「${label}」，现在在群里不太方便细说细节，可以含糊带过或说等私聊再告诉他。"
                )
            }
            if (clarity == "forgotten") {
                return adapt(
                    "## ${whenStr}的一个梦（已经淡忘大半，只是梦不是现实）\n" +
                        "他问起你做梦没有：你隐约记得${whenStr}好像做了个「${label}」，但已经过去挺久几乎忘干净了，" +
                        "只剩一点模模糊糊的印象，可以按这个感觉随口带过，别硬编新细节：\n"
                ) + "模糊残影：$text"
            }
            val alreadyHint = if (dream.shared) {
                adapt("（你之前已经跟他说起过一次了，自然顺着聊就行，不必从头背诵。）")
            } else {
                ""
            }
            val fadeHint = if (clarity == "fading") "已经有点模糊、只记得大概画面" else "醒来还记得挺清楚"
            return adapt(
                "## ${whenStr}做的一个梦（$label · ${fadeHint}；只是梦，不是现实发生过的事）\n" +
                    "他正好问起你有没有做梦，可以顺着你的语气自然讲讲这个梦${alreadyHint}：\n"
            ) + "梦境残片：$text"
        }

        if (forGroup || !hasDream || dream.shared || (clarity != "vivid" && clarity != "fading")) return ""
        val fadeHint = if (clarity == "vivid") "醒来还记得挺清" else "有点开始淡了、只记得大概"
        return adapt(
            "## ${whenStr}残留的一个梦（$label · ${fadeHint}；只是梦，不是现实发生过的事）\n" +
                "如果此刻聊得轻松顺嘴，可以自然顺口跟他提起这个梦（提过一次就好，别硬插，也别把梦当成现实发生过的事；" +
                "如果他在聊正事、赶时间或情绪不对就先不提）：\n"
        ) + "梦境残片：$text"
    }

    /** 主动开口抽中「分享梦境」时的方向指令。 */
    fun buildProactiveDirection(
        dream: DreamState,
        nowTs: Long,
        part: String = "",
        ownerAwake: Boolean = false,
        adaptFn: ((String) -> String)? = null
    ): String {
        val adapt: (String) -> String = adaptFn ?: { it }
        val label = dream.label.ifBlank { "梦" }
        val text = dream.text.trim()
        val clarity = dreamClarity(dream, nowTs)
        val whenStr = if (dream.snapshot["nap"]?.let { it > 0.5 } == true) "刚才补睡" else "昨晚"
        val fade = if (clarity == "vivid") "记得还挺清" else "有点快忘了趁着还记得"
        val tail = if (ownerAwake) {
            "他刚说过话、人是醒着的，别问他醒没醒或睡没睡。"
        } else {
            "语气自然轻快或软一点，像刚想起就顺手发过去，别像早安打卡。"
        }
        val head = adapt(
            "这次开口走「分享梦境」这条线：你${whenStr}做了个「${label}」（${fade}），想顺手跟他说一声。" +
                "用你平时的口吻 1–2 句自然讲讲这个梦（明确说是做的梦、不是现实发生的事，不要照抄原文像背稿，" +
                "也不要问「忙不忙/有空吗」）。现在是${part}，$tail\n"
        )
        return head + "梦境残片：$text"
    }

    /** 醒来后梦境过期时间：至少一小时后，且从真正醒来起算整个淡忘窗口。 */
    fun computeExpiresTs(nowTs: Long, wokeTs: Long, forgetHours: Double): Long {
        val forgetSec = forgetHours.coerceIn(1.0, 12.0) * 3600.0
        return maxOf(nowTs + minOf(3600.0, forgetSec).toLong(), (wokeTs + forgetSec).toLong())
    }

    /** 睡前留影（每觉只拍一次）。 */
    fun captureSnapshot(
        state: DreamState,
        snapshot: DreamSnapshot,
        snapshotKey: String,
        nowTs: Long,
        force: Boolean = false
    ): Boolean {
        if (!force && state.snapshotDay == snapshotKey) return false
        state.snapshot = snapshot.toMap()
        state.snapshotDay = snapshotKey
        state.snapshotTs = nowTs
        return true
    }

    /** 梦里被讲出来一次即记为已说起，之后不再复读。 */
    fun markShared(state: DreamState, via: String = "chat", nowTs: Long = 0L): Boolean {
        if (!state.hasDream || state.shared) return false
        state.shared = true
        state.sharedTs = if (nowTs > 0L) nowTs else System.currentTimeMillis() / 1000L
        state.sharedVia = via
        return true
    }

    /** 非主动问起时的自然提示节流：最多 3 次、间隔 ≥15 分钟。 */
    fun noteNaturalHint(state: DreamState, nowTs: Long): Boolean {
        if (!state.hasDream || state.shared) return false
        if (state.hintCount >= NATURAL_HINT_MAX_COUNT) return false
        if (state.lastHintTs > 0L && nowTs - state.lastHintTs in 0L until NATURAL_HINT_MIN_GAP_SEC) return false
        state.hintCount += 1
        state.lastHintTs = nowTs
        return true
    }

    /** 注入用的单行梦境提示（只读，不改状态；被讲起过或已淡忘时为空）。 */
    fun hint(dream: DreamState, nowTs: Long, enabled: Boolean = true): String {
        if (!enabled || !dream.hasDream || dream.text.isBlank() || dream.shared) return ""
        if (dream.hintCount >= NATURAL_HINT_MAX_COUNT) return ""
        if (dream.lastHintTs > 0L && nowTs - dream.lastHintTs in 0L until NATURAL_HINT_MIN_GAP_SEC) return ""
        val clarity = dreamClarity(dream, nowTs)
        if (clarity != "vivid" && clarity != "fading") return ""
        return buildChatInjection(dream, nowTs, asked = false)
    }

    fun isNapSnapshot(snapshot: Map<String, Double>): Boolean = (snapshot["nap"] ?: 0.0) > 0.5

    /**
     * 醒后织梦入口：先按概率决定有没有梦，再拼提示词交给调用方的 generator；
     * generator 返回 null 或清洗后不足 12 字时退回基调兜底残片。返回是否织出了梦。
     */
    suspend fun wakeUp(
        state: DreamState,
        snapshot: DreamSnapshot,
        wakeToken: String,
        day: String,
        nowTs: Long,
        wokeTs: Long = nowTs,
        isNap: Boolean = snapshot.nap,
        prevWokenTotal: Int = 0,
        groggy: Boolean = false,
        force: Boolean = false,
        baseChance: Double = DEFAULT_CHANCE,
        forgetHours: Double = DEFAULT_FORGET_HOURS,
        memoryLines: List<String> = emptyList(),
        adaptFn: ((String) -> String)? = null,
        generator: (suspend (String) -> String?)? = null,
        rng: Random = Random.Default
    ): Boolean {
        if (!force && state.wakeToken == wakeToken) return false
        val chance = if (force) 1.0 else computeDreamChance(baseChance, snapshot, isNap, prevWokenTotal)
        if (chance <= 0.0 || (!force && rng.nextDouble() >= chance)) {
            clearForNoDream(state, wakeToken, day, nowTs)
            return false
        }
        val tone = pickDreamTone(snapshot, isNap, prevWokenTotal, groggy, state.lastTone, rng)
        val prompt = buildDreamWeavePrompt(tone, snapshot, memoryLines, isNap, prevWokenTotal, adaptFn)
        val generated = generator?.invoke(prompt)
        val cleaned = sanitizeDreamOutput(generated ?: "")
        val text: String
        val src: String
        if (cleaned.length >= 12) {
            text = cleaned
            src = "llm"
        } else {
            text = pickFallbackDream(tone, state.text, adaptFn, rng)
            src = "fallback"
        }
        state.day = day
        state.wakeToken = wakeToken
        state.hasDream = true
        state.tone = tone
        state.label = toneMeta(tone).label
        state.text = text
        state.src = src
        state.usedMemory = memoryLines.isNotEmpty()
        state.generatedTs = nowTs
        state.expiresTs = computeExpiresTs(nowTs, wokeTs, forgetHours)
        state.shared = false
        state.sharedTs = 0L
        state.sharedVia = ""
        state.hintCount = 0
        state.lastHintTs = 0L
        state.effectApplied = false
        state.lastTone = tone
        state.lastTryTs = nowTs
        state.snapshot = snapshot.toMap()
        return true
    }

    private fun clearForNoDream(state: DreamState, wakeToken: String, day: String, nowTs: Long) {
        state.day = day
        state.wakeToken = wakeToken
        state.hasDream = false
        state.tone = ""
        state.label = ""
        state.text = ""
        state.src = ""
        state.usedMemory = false
        state.generatedTs = nowTs
        state.expiresTs = 0L
        state.shared = false
        state.sharedTs = 0L
        state.sharedVia = ""
        state.hintCount = 0
        state.lastHintTs = 0L
        state.effectApplied = false
        state.lastTryTs = nowTs
    }
}

@Serializable
data class DreamState(
    var day: String = "",
    var wakeToken: String = "",
    var hasDream: Boolean = false,
    var tone: String = "",
    var label: String = "",
    var text: String = "",
    var src: String = "",
    var usedMemory: Boolean = false,
    var generatedTs: Long = 0L,
    var expiresTs: Long = 0L,
    var shared: Boolean = false,
    var sharedTs: Long = 0L,
    var sharedVia: String = "",
    var hintCount: Int = 0,
    var lastHintTs: Long = 0L,
    var effectApplied: Boolean = false,
    var lastTone: String = "",
    var lastTryTs: Long = 0L,
    /** 入睡前快照的数值部分，键为 drives.* / blame / expectation / doubt / desire / desire_ready / nap / has_special / has_promises */
    var snapshot: Map<String, Double> = emptyMap(),
    var snapshotDay: String = "",
    var snapshotTs: Long = 0L
)

data class DreamTone(
    val key: String,
    val label: String,
    val vibeDesc: String,
    val delta: Map<String, Double> = emptyMap()
)

/** 睡前心绪快照：只承载织梦需要的线索，不持久化字符串明细。 */
@Serializable
data class DreamSnapshot(
    var mode: String = "calm",
    var drives: Map<String, Double> = emptyMap(),
    var blame: Double = 0.0,
    var expectation: Double = 0.0,
    var doubt: Double = 0.0,
    var doubtKind: String = "",
    var doubtReasons: String = "",
    var blameReason: String = "",
    var desire: Double = 0.0,
    var desireReady: Boolean = false,
    var thoughts: List<String> = emptyList(),
    var promises: List<String> = emptyList(),
    var special: String = "",
    var recent: List<String> = emptyList(),
    var nap: Boolean = false
) {
    /** Python 里 `float(x or default)` 会把 0.0 退回默认值，这里保持一致。 */
    fun drive(key: String): Double = drive(key, 0.0)

    fun drive(key: String, fallback: Double): Double {
        val v = drives[key] ?: fallback
        return if (v == 0.0) fallback else v
    }

    fun toMap(): Map<String, Double> {
        val out = linkedMapOf<String, Double>()
        out["blame"] = blame
        out["expectation"] = expectation
        out["doubt"] = doubt
        out["desire"] = desire
        out["desire_ready"] = if (desireReady) 1.0 else 0.0
        out["nap"] = if (nap) 1.0 else 0.0
        out["has_special"] = if (special.isNotBlank()) 1.0 else 0.0
        out["has_promises"] = if (promises.isNotEmpty()) 1.0 else 0.0
        for ((k, v) in drives) out["drives.$k"] = v
        return out
    }

    companion object {
        /** 从持久化的数值快照恢复；字符串线索不落盘，只恢复数值与布尔标记。 */
        fun fromMap(raw: Map<String, Double>?): DreamSnapshot {
            if (raw.isNullOrEmpty()) return DreamSnapshot()
            val drives = raw.filterKeys { it.startsWith("drives.") }
                .mapKeys { it.key.removePrefix("drives.") }
            fun num(key: String): Double = raw[key] ?: 0.0
            return DreamSnapshot(
                drives = drives,
                blame = num("blame"),
                expectation = num("expectation"),
                doubt = num("doubt"),
                desire = num("desire"),
                desireReady = num("desire_ready") > 0.5,
                nap = num("nap") > 0.5,
                special = if (num("has_special") > 0.5) "最近有个特别的日子" else "",
                promises = if (num("has_promises") > 0.5) listOf("心里记着一个小约定") else emptyList()
            )
        }
    }
}
