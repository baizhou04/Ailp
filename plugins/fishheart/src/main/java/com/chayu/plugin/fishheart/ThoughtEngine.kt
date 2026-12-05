package com.chayu.plugin.fishheart

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.round
import kotlin.random.Random

/**
 * 念头引擎：把九维驱动翻译成「她现在想要什么」，被满足时结算心情、凉掉时轻微回落。
 */
@Serializable
data class Thought(
    @SerialName("kind") var kind: String = "",
    @SerialName("text") var text: String = "",
    @SerialName("weight") var weight: Double = 1.0,
    @SerialName("created") var created: Long = 0L,
    @SerialName("expires") var expires: Long = 0L,
    @SerialName("pending") var pending: Boolean = true,
    @SerialName("attempts") var attempts: Int = 0,
    @SerialName("mood") var mood: String = "",
    @SerialName("induced") var induced: Boolean = false
)

/** 一类念头的触发条件、奖励与回落；顺序即加权抽取的顺序，需与原插件一致。 */
data class ThoughtKindMeta(
    val label: String,
    val text: String,
    val hint: String,
    val done: String,
    val reward: Map<String, Double> = emptyMap(),
    val release: Map<String, Double> = emptyMap(),
    val events: List<String> = emptyList(),
    val noSoftSettle: Boolean = false,
    val trigger: (Map<String, Double>, Double, Boolean) -> Double,
    val triggerCtx: ((Map<String, Double>, Double, Boolean, SpawnContext) -> Double)? = null
)

/** 成人层念头的额外前提；九维本身仍从 drives 读。 */
data class SpawnContext(
    val adultEnabled: Boolean = false,
    val desireAwakened: Boolean = false,
    val bondFull: Boolean = false,
    val sage: Boolean = false,
    val paused: Boolean = false,
    val mode: String = "calm",
    val desire: Double = 0.0,
    val unsatisfied: Boolean = false
)

data class SettleResult(
    val kind: String,
    val text: String,
    val mood: String,
    val reward: Map<String, Double>,
    val thoughts: List<Thought>
)

data class RewardApplied(
    val drives: Map<String, Double>,
    val expectation: Double
)

data class AttemptResult(
    val gaveUp: Boolean,
    val kind: String,
    val mood: String,
    val ts: Long,
    val thoughts: List<Thought>
)

data class ExpiredThoughts(
    val fading: List<Thought>,
    val dropped: List<Thought>
)

object ThoughtEngine {

    val DRIVES = listOf(
        "attachment", "curiosity", "reflection", "duty", "social",
        "fatigue", "intimacy", "stress", "joy"
    )

    /** 念头的存活时长（秒）：越「贴身」的念头留得越久 */
    val TTL: Map<String, Long> = mapOf(
        "praise" to 3 * 3600L,
        "miss" to 4 * 3600L,
        "hug" to 4 * 3600L,
        "talk" to (2.5 * 3600).toLong(),
        "ask_day" to 2 * 3600L,
        "task" to 4 * 3600L,
        "quiet" to (1.5 * 3600).toLong(),
        "dwell" to (1.2 * 3600).toLong(),
        "company" to 3 * 3600L,
        "deep" to 4 * 3600L,
        "intimate" to 4 * 3600L
    )

    /** 旧版（v1）固定的五条念头池 → 新版 kind，迁移时用 */
    val OLD_TEXT_TO_KIND: Map<String, String> = mapOf(
        "想问他今天吃了什么" to "ask_day",
        "想让他夸一句" to "praise",
        "想知道他有没有想我" to "miss",
        "想找点事做" to "task",
        "想安静一会儿" to "quiet"
    )

    val KIND_META: Map<String, ThoughtKindMeta> = linkedMapOf(
        "praise" to ThoughtKindMeta(
            label = "夸夸",
            text = "想让他夸一句",
            hint = "想被夸一句，想被看见",
            done = "被他夸了，心里甜甜的",
            reward = mapOf("joy" to 6.0, "intimacy" to 4.0, "attachment" to 2.0),
            release = mapOf("joy" to -1.0),
            events = listOf("praise", "praise_soft"),
            trigger = { d, _, _ ->
                if (g(d, "attachment") >= 40 && g(d, "joy") < 78) 1.0 else 0.0
            }
        ),
        "miss" to ThoughtKindMeta(
            label = "想他",
            text = "想知道他有没有想我",
            hint = "想知道他有没有想你",
            done = "听他说想我了，悬着的心放下了",
            reward = mapOf("attachment" to 5.0, "intimacy" to 3.0, "expectation" to -100.0),
            release = mapOf("attachment" to -2.0, "expectation" to 1.0),
            // 只由「想你 / 想我 / 有没有想我 / 惦记」这类原话满足（见 KEYWORD_KINDS）
            events = emptyList(),
            trigger = { d, e, _ ->
                if (g(d, "attachment") >= 50 && e >= 15) 1.2 else 0.0
            }
        ),
        "hug" to ThoughtKindMeta(
            label = "抱抱",
            text = "想要抱抱",
            hint = "有点想被抱住，想撒个娇",
            done = "被抱了一下，整个人都松了",
            reward = mapOf("stress" to -8.0, "attachment" to 4.0, "intimacy" to 3.0, "joy" to 3.0),
            release = mapOf("attachment" to -1.0),
            events = listOf("comfort", "affection"),
            trigger = { d, _, _ ->
                if ((g(d, "stress") >= 55 || g(d, "attachment") >= 58) && g(d, "fatigue") < 72) 1.1 else 0.0
            }
        ),
        "talk" to ThoughtKindMeta(
            label = "想讲",
            text = "想把今天的事讲给他听",
            hint = "攒了些话想讲给他听",
            done = "跟他说完了，心里轻松",
            reward = mapOf("social" to 5.0, "joy" to 4.0, "intimacy" to 2.0),
            release = mapOf("social" to -3.0),
            events = listOf("user_msg"),
            trigger = { d, _, _ ->
                if (g(d, "social") >= 58 && g(d, "joy") >= 45) 0.9 else 0.0
            }
        ),
        "ask_day" to ThoughtKindMeta(
            label = "问他",
            text = "想问他今天过得怎么样",
            hint = "想问问你那边今天怎么样",
            done = "知道他今天还好好的",
            reward = mapOf("expectation" to -100.0, "social" to 3.0),
            release = mapOf("social" to -1.0),
            events = listOf("user_msg"),
            trigger = { d, e, _ ->
                if (g(d, "social") >= 45 && e >= 10) 0.8 else 0.0
            }
        ),
        "task" to ThoughtKindMeta(
            label = "想做事",
            text = "想找点事做",
            hint = "想找点能帮上忙的事做",
            done = "帮上忙了，有点小得意",
            reward = mapOf("duty" to 2.0, "joy" to 3.0),
            release = mapOf("duty" to -2.0),
            events = listOf("task"),
            // 门槛要比基线（50）高出足够多，否则几次求助就长期锁定在「想做事」
            trigger = { d, _, _ ->
                if (g(d, "duty") >= 65 && g(d, "fatigue") < 65) 0.9 else 0.0
            }
        ),
        "quiet" to ThoughtKindMeta(
            label = "安静",
            text = "想安静一会儿",
            hint = "有点累，想安静一会儿，话可以少一点",
            done = "安静地待了会儿，缓过来了",
            reward = mapOf("stress" to -6.0, "fatigue" to -4.0),
            release = mapOf("fatigue" to -1.0),
            events = listOf("quiet"),
            trigger = { d, _, _ ->
                if (g(d, "fatigue") >= 60 || g(d, "stress") >= 50) 1.0 else 0.0
            }
        ),
        "dwell" to ThoughtKindMeta(
            label = "等回话",
            text = "在等他回话",
            hint = "在等你回话，忍不住总看手机",
            done = "他回我了，心里踏实了",
            reward = mapOf("expectation" to -60.0, "joy" to 2.0),
            release = mapOf("expectation" to -3.0),
            events = listOf("reply_fast"),
            trigger = { _, e, w ->
                if (w || e >= 40) 1.0 else 0.0
            }
        ),
        "company" to ThoughtKindMeta(
            label = "陪伴",
            text = "想让他陪一会儿",
            hint = "想让他放下手里的事，陪你说会儿话",
            done = "他放下手里的事来陪我了",
            reward = mapOf("attachment" to 3.0, "intimacy" to 3.0, "expectation" to -60.0),
            release = mapOf("expectation" to -1.0),
            events = listOf("user_msg"),
            trigger = { d, e, _ ->
                if (g(d, "attachment") >= 66 && g(d, "intimacy") >= 66 && e >= 30) 1.05 else 0.0
            }
        ),
        "deep" to ThoughtKindMeta(
            label = "走心",
            text = "想问他一件关于我们的事",
            hint = "想认真问你一件关于你们俩的事，不是查岗",
            done = "他认真答了，心里踏实",
            reward = mapOf("reflection" to -15.0, "attachment" to 4.0, "intimacy" to 3.0),
            release = mapOf("reflection" to 2.0),
            events = listOf("user_msg"),
            trigger = { d, _, _ ->
                if (g(d, "reflection") >= 55 && g(d, "attachment") >= 55) 1.1 else 0.0
            }
        ),
        "intimate" to ThoughtKindMeta(
            label = "私密亲密",
            text = "想要更私密的亲密",
            hint = "心里痒痒的，想要更私密的亲密，想跟他靠得更近、做更亲密的事",
            done = "和他更亲密了，心里又暖又满足",
            reward = mapOf("intimacy" to 4.0, "attachment" to 3.0, "joy" to 6.0, "stress" to -6.0),
            release = mapOf("intimacy" to -1.0),
            // 只通过亲密完成（进入贤者期 / 明确完成词）定向结算，不靠普通消息或 reply_fast 半满足
            events = emptyList(),
            noSoftSettle = true,
            trigger = { _, _, _ -> 0.0 },
            triggerCtx = { d, _, _, ctx ->
                val desire = ctx.desire
                if (ctx.adultEnabled && ctx.desireAwakened && ctx.bondFull && !ctx.sage &&
                    !ctx.paused && ctx.mode == "calm" && g(d, "stress") < 50.0 &&
                    g(d, "fatigue") < 65.0 && desire >= 60.0
                ) {
                    if (ctx.unsatisfied || desire >= 85.0) 1.2 else 1.05
                } else {
                    0.0
                }
            }
        )
    )

    /** 从用户原话里直接反推「喂饱了哪个念头」；顺序即优先级，先匹配到的生效 */
    val KEYWORD_KINDS: List<Pair<String, List<String>>> = listOf(
        "miss" to listOf("想你", "想我", "有没有想我", "惦记"),
        "hug" to listOf(
            "抱", "贴贴", "搂", "亲亲", "摸摸头", "摸头", "揉揉头", "拍拍头",
            "顺毛", "蹭蹭", "牵手", "撒娇"
        ),
        "company" to listOf("陪你", "陪陪", "聊会儿", "说说话"),
        "praise" to listOf(
            "厉害", "真棒", "太棒", "好棒", "优秀", "了不起", "佩服",
            "可爱", "喜欢你", "爱你", "谢谢", "夸夸你", "夸你"
        ),
        "ask_day" to listOf("过得", "怎么样", "怎么样呀", "顺利", "累不累", "还好吗"),
        "task" to listOf("帮我", "给你", "安排", "做点", "需要我", "帮个忙"),
        "talk" to listOf("今天", "跟你说", "告诉你", "我跟你讲"),
        "quiet" to listOf("歇", "休息", "睡", "安静", "别忙了")
    )

    /** 面板上的「怎么才会完成」——只做展示，不参与判定 */
    val THOUGHT_HOW: Map<String, String> = mapOf(
        "praise" to "夸她一句（厉害/真棒/可爱…）；夸到点子上也算：小棉袄/贴心/真乖",
        "miss" to "说想她（想你/想我/惦记）",
        "hug" to "哄她或亲昵一下（抱抱/贴贴/亲亲/摸摸头/蹭蹭）",
        "talk" to "回她一句就行",
        "ask_day" to "回她一句就行",
        "task" to "找她帮个忙（帮我/安排…）",
        "quiet" to "安静一会儿，疲劳/压力降下来会自动完成",
        "dwell" to "及时回她",
        "company" to "回她一句，或说陪陪她",
        "deep" to "回她一句就行",
        "intimate" to "私聊里亲密完成后自动满足"
    )

    /** 给模型的「怎么给台阶」：只写进注入/主动 prompt，不显示在面板 */
    val THOUGHT_INDUCE: Map<String, String> = mapOf(
        "praise" to "想被夸，但别直接要。可以卖个乖、自嘲一句，或者把刚做的一件小事说出来，等他接话；用你自己的话，别照抄固定句子",
        "miss" to "想他就轻轻提一句，或者问他今天有没有空理你；别质问、别连问，给他接话的机会",
        "hug" to "想被抱就撒个娇、说今天有点累想靠一下；用你平时的语气，别像念台词",
        "talk" to "有想讲的就说，没有就别硬找话题；想说的时候先起个头，等他问再说",
        "ask_day" to "想关心他就直接问，别绕；他答了就顺着聊，别查岗",
        "task" to "想帮忙就问他有没有要搭把手的，别硬找活；没有就别说",
        "quiet" to "累了就说想安静一会儿，不用解释；不想说也可以少说两句",
        "dwell" to "想催就轻轻问一句在忙吗，别连问；他没回就先做自己的事",
        "company" to "想让他陪就直说想聊会儿，或者问他现在方不方便；别绕弯子",
        "deep" to "想问就问，但先确认他方便；他不想答就换话题",
        "intimate" to "想要更私密的亲密就顺势撩他一句、撒个娇或提议独处，给他接住的机会；用你平时的语气，别生硬直白得像念台词，他不方便就收住"
    )

    /** 念头对「要不要开口」的影响：+1 更想说话，0 无关，−1 更不想说话 */
    val SPEAK_BIAS: Map<String, Double> = mapOf(
        "praise" to 1.0, "miss" to 1.0, "hug" to 1.0, "talk" to 1.0,
        "ask_day" to 1.0, "company" to 1.0, "deep" to 1.0, "intimate" to 1.0,
        "dwell" to 0.5,   // 等他回话：忍不住想催，但别太猛
        "task" to 0.0,    // 想做事，跟说不说话没关系
        "quiet" to -1.0   // 想安静，反而更不该开口
    )

    fun nowSec(): Long = System.currentTimeMillis() / 1000L

    /** 从用户一句话里反推她想被喂饱的念头 */
    fun matchKind(text: String): String? {
        val t = text.trim()
        if (t.isEmpty()) return null
        for ((kind, keywords) in KEYWORD_KINDS) {
            if (keywords.any { it in t }) return kind
        }
        return null
    }

    fun newThought(kind: String, now: Long = nowSec(), weight: Double = 0.0): Thought? {
        val meta = KIND_META[kind] ?: return null
        val w = if (weight == 0.0) 1.0 else weight
        return Thought(
            kind = kind,
            text = meta.text,
            weight = round2(w),
            created = now,
            expires = now + (TTL[kind] ?: (3 * 3600L)),
            pending = true,
            attempts = 0,
            mood = "",
            induced = false
        )
    }

    /**
     * 按当下驱动状态加权抽一个念头；全都够不着时返回 (null, 0)。
     * minWeight 是入池门槛：触发强度落在 0–1.2，默认 0.2 等于全放行。
     */
    fun pickKind(
        drives: Map<String, Double>,
        expectation: Double,
        awaitingReply: Boolean,
        exclude: Collection<String> = emptyList(),
        random: Random = Random.Default,
        minWeight: Double = 0.0,
        context: SpawnContext? = null
    ): Pair<String?, Double> {
        val cands = mutableListOf<Pair<String, Double>>()
        for ((kind, meta) in KIND_META) {
            if (kind in exclude) continue
            val ctxTrigger = meta.triggerCtx
            val w = if (ctxTrigger != null && context != null) {
                ctxTrigger(drives, expectation, awaitingReply, context)
            } else {
                meta.trigger(drives, expectation, awaitingReply)
            }
            if (w > 0 && w >= minWeight) cands += kind to w
        }
        if (cands.isEmpty()) return null to 0.0
        val total = cands.sumOf { it.second }
        val r = random.nextDouble() * total
        var acc = 0.0
        for ((kind, w) in cands) {
            acc += w
            if (r <= acc) return kind to w
        }
        return cands.last()
    }

    /**
     * 心跳里尝试长出一条新念头：概率 → 同 kind 存活期不重复 → 槽位上限 5。
     * 同 kind 只要还活着（含已满足、仍在展示心情的那 2 小时）就不再生成。
     */
    fun spawn(
        drives: Map<String, Double>,
        thoughts: List<Thought>,
        expectation: Double = 0.0,
        awaitingReply: Boolean = false,
        now: Long = nowSec(),
        chance: Double = 0.25,
        minWeight: Double = 0.2,
        maxLive: Int = 5,
        excludedPermanently: Collection<String> = emptyList(),
        context: SpawnContext? = null,
        random: Random = Random.Default
    ): SpawnResult {
        val live = thoughts.filter { it.expires > now }
        if (chance <= 0.0 || random.nextDouble() >= chance) {
            return SpawnResult(null, thoughts)
        }
        val exclude = live.map { it.kind }.toSet() + excludedPermanently
        val (kind, weight) = pickKind(
            drives = drives,
            expectation = expectation,
            awaitingReply = awaitingReply,
            exclude = exclude,
            random = random,
            minWeight = minWeight,
            context = context
        )
        val created = kind?.let { newThought(it, now = now, weight = weight) }
            ?: return SpawnResult(null, thoughts)
        return SpawnResult(created, (live + created).takeLast(maxLive))
    }

    fun activeKinds(thoughts: List<Thought>, now: Long = nowSec()): List<String> =
        thoughts.filter { it.pending && it.expires > now }.map { it.kind }

    /**
     * 本轮最多喂饱一个念头。skipTextKinds 挡住「文本看着像、实际不算」的情况。
     */
    fun settle(
        thoughts: List<Thought>,
        events: List<String>,
        text: String,
        mode: String = "calm",
        now: Long = nowSec(),
        skipTextKinds: Collection<String> = emptyList()
    ): SettleResult? {
        val evSet = events.toSet()
        val byText = matchKind(text)?.takeIf { it !in skipTextKinds }
        val candidates = thoughts.filter { it.pending && it.expires > now }
        if (candidates.isEmpty()) return null

        fun hit(t: Thought): Boolean {
            if (byText != null && byText == t.kind) return true
            val meta = KIND_META[t.kind] ?: return false
            return meta.events.any { it in evSet }
        }

        // 文本反推优先，其次按「最想要」（weight 高）的喂
        var chosen: Thought? = null
        var soft = false
        if (byText != null) chosen = candidates.firstOrNull { it.kind == byText }
        if (chosen == null) {
            val hits = candidates.filter { hit(it) }
            if (hits.isNotEmpty()) chosen = hits.maxByOrNull { it.weight }
        }
        if (chosen == null && "reply_fast" in evSet) {
            // 她开口后他回了：哪怕没对上具体内容，「被听见了」也算半个满足
            val attempted = candidates.filter {
                it.attempts >= 1 && KIND_META[it.kind]?.noSoftSettle != true
            }
            if (attempted.isNotEmpty()) {
                chosen = attempted.maxByOrNull { it.weight }
                soft = true
            }
        }
        val picked = chosen ?: return null
        val meta = KIND_META[picked.kind] ?: return null
        var reward = meta.reward
        if (soft) reward = reward.mapValues { round1(it.value * 0.5) }
        if (mode == "calm") {
            reward = reward + mapOf(
                "joy" to (reward["joy"] ?: 0.0) + 2.0,
                "intimacy" to (reward["intimacy"] ?: 0.0) + 1.0
            )
        }
        val done = picked.copy(pending = false, mood = meta.done, expires = now + 2 * 3600L)
        return SettleResult(
            kind = picked.kind,
            text = meta.text,
            mood = meta.done,
            reward = reward,
            thoughts = thoughts.map { if (it === picked) done else it }
        )
    }

    /** 定向结算指定类型的未过期 pending 念头（如亲密完成后结算 intimate） */
    fun settleKind(
        thoughts: List<Thought>,
        kind: String,
        mode: String = "calm",
        now: Long = nowSec()
    ): SettleResult? {
        val meta = KIND_META[kind] ?: return null
        val picked = thoughts.firstOrNull {
            it.kind == kind && it.pending && it.expires > now
        } ?: return null
        var reward = meta.reward
        if (mode == "calm") {
            reward = reward + mapOf(
                "joy" to (reward["joy"] ?: 0.0) + 2.0,
                "intimacy" to (reward["intimacy"] ?: 0.0) + 1.0
            )
        }
        val done = picked.copy(pending = false, mood = meta.done, expires = now + 2 * 3600L)
        return SettleResult(
            kind = kind,
            text = meta.text,
            mood = meta.done,
            reward = reward,
            thoughts = thoughts.map { if (it === picked) done else it }
        )
    }

    /** 把结算奖励落到九维与期待值上（clamp 0–100）；recent_rewards 由宿主维护 */
    fun applyReward(
        drives: Map<String, Double>,
        expectation: Double,
        reward: Map<String, Double>
    ): RewardApplied {
        val out = drives.toMutableMap()
        var exp = expectation
        for ((key, dv) in reward) {
            if (key == "expectation") {
                exp = (exp + dv).coerceIn(0.0, 100.0)
            } else if (key in DRIVES) {
                val cur = out[key] ?: 50.0
                out[key] = (cur + dv).coerceIn(0.0, 100.0)
            }
        }
        return RewardApplied(out, exp)
    }

    /** 主动开口时记一次尝试；连续三次没被接住就放弃这条念头 */
    fun noteAttempt(
        thoughts: List<Thought>,
        now: Long = nowSec(),
        excludeKinds: Collection<String> = emptyList()
    ): AttemptResult {
        val ex = excludeKinds.toSet()
        val out = thoughts.toMutableList()
        for ((i, t) in thoughts.withIndex()) {
            if (!t.pending) continue
            if (t.expires <= now) continue
            if (t.kind in ex) continue
            val attempts = t.attempts + 1
            if (attempts >= 3) {
                // 喊了三次没人应，就不再惦记了
                out[i] = t.copy(
                    attempts = attempts,
                    pending = false,
                    mood = "算了，先不想了",
                    expires = now + 1800L
                )
                return AttemptResult(true, t.kind, "算了，先不想了", now, out)
            }
            out[i] = t.copy(attempts = attempts)
            return AttemptResult(false, "", "", now, out)
        }
        return AttemptResult(false, "", "", now, thoughts)
    }

    /** 返回 (过期未满足的[需淡出], 过期已满足的[直接删])；不修改原列表 */
    fun takeExpired(thoughts: List<Thought>, now: Long = nowSec()): ExpiredThoughts {
        val fading = mutableListOf<Thought>()
        val dropped = mutableListOf<Thought>()
        for (t in thoughts) {
            if (t.expires > now) continue
            if (t.pending) fading += t else dropped += t
        }
        return ExpiredThoughts(fading, dropped)
    }

    fun releaseEffect(thought: Thought): Map<String, Double> =
        KIND_META[thought.kind]?.release ?: emptyMap()

    /** 到点凉掉时对应驱动的轻微回落值 */
    fun fade(thought: Thought): Map<String, Double> = releaseEffect(thought)

    /**
     * 念头到期：未满足的按 release 轻微回落、已满足的直接清掉，
     * 顺手把过期记录从 state 里移除（宿主 tick 与纯衰减都复用它）。
     */
    fun expire(state: EmotionState, now: Long = nowSec()) {
        val expired = takeExpired(state.thoughts, now)
        for (t in expired.fading) {
            for ((key, dv) in releaseEffect(t)) {
                if (key == "expectation") {
                    state.expectation = (state.expectation + dv).coerceIn(0.0, 100.0)
                } else if (key in DRIVES) {
                    state.drives[key] = ((state.drives[key] ?: 50.0) + dv).coerceIn(0.0, 100.0)
                }
            }
        }
        state.thoughts = state.thoughts.filter { it.expires > now }.toMutableList()
    }

    /** 有些念头不是「他做了某事」才满足的，而是状态自己缓过来 */
    fun autoComplete(thought: Thought, drives: Map<String, Double>): String? {
        return when (thought.kind) {
            "quiet" -> if (g(drives, "fatigue") <= 45 && g(drives, "stress") <= 35) {
                "安静了会儿，缓过来了"
            } else null
            "task" -> if (g(drives, "duty") <= 40) "事儿做完啦，心里踏实" else null
            else -> null
        }
    }

    /** 当前最该惦记的那条念头（与 pendingHint 选的是同一条） */
    fun pendingKind(
        thoughts: List<Thought>,
        now: Long = nowSec(),
        excludeKinds: Collection<String> = emptyList()
    ): String = bestPending(thoughts, now, excludeKinds)?.kind ?: ""

    fun speakBias(
        thoughts: List<Thought>,
        now: Long = nowSec(),
        excludeKinds: Collection<String> = emptyList()
    ): Double {
        val kind = pendingKind(thoughts, now, excludeKinds)
        if (kind.isEmpty()) return 0.0
        return SPEAK_BIAS[kind] ?: 1.0
    }

    /** 给注入用的、当前最该惦记的一条 */
    fun pendingHint(
        thoughts: List<Thought>,
        now: Long = nowSec(),
        excludeKinds: Collection<String> = emptyList()
    ): String {
        val best = bestPending(thoughts, now, excludeKinds) ?: return ""
        return KIND_META[best.kind]?.hint ?: ""
    }

    /** 和 pendingHint 选同一条，返回「怎么给他一个台阶」的一句话；每条念头只提示一次 */
    fun pendingInduce(
        thoughts: List<Thought>,
        now: Long = nowSec(),
        excludeKinds: Collection<String> = emptyList()
    ): String {
        val best = bestPending(thoughts, now, excludeKinds) ?: return ""
        if (best.induced) return ""
        return THOUGHT_INDUCE[best.kind] ?: ""
    }

    /** 把「已经被提示过台阶」记到同一条念头上 */
    fun markInduced(
        thoughts: List<Thought>,
        now: Long = nowSec(),
        excludeKinds: Collection<String> = emptyList()
    ): List<Thought> {
        val best = bestPending(thoughts, now, excludeKinds) ?: return thoughts
        return thoughts.map { if (it === best) it.copy(induced = true) else it }
    }

    fun pendingText(
        thoughts: List<Thought>,
        now: Long = nowSec(),
        excludeKinds: Collection<String> = emptyList()
    ): String = bestPending(thoughts, now, excludeKinds)?.text ?: ""

    /** 状态行用的摘要：未满足的「念头」+ 已满足的「心情」 */
    fun summarize(
        thoughts: List<Thought>,
        now: Long = nowSec(),
        limit: Int = 2,
        excludeKinds: Collection<String> = emptyList()
    ): List<String> {
        val ex = excludeKinds.toSet()
        val live = thoughts.filter { it.expires > now && (ex.isEmpty() || it.kind !in ex) }
        val pending = live.filter { it.pending }
        val done = live.filter { !it.pending }
        val out = mutableListOf<String>()
        if (pending.isNotEmpty()) {
            out += "念头：" + pending.takeLast(limit).joinToString("；") { it.text }
        }
        if (done.isNotEmpty()) {
            out += "心情：" + done.takeLast(limit).joinToString("；") { it.mood }
        }
        return out
    }

    /**
     * v1 → v2：老念头只有 text/weight/expires，补 kind 与生命周期字段；
     * v2 记录原样保留，过期的直接丢、同 kind 的 pending 只留最新一条。
     */
    fun migrate(raw: List<Thought>, now: Long = nowSec()): List<Thought> {
        val out = mutableListOf<Thought>()
        for (item in raw) {
            var kind = item.kind
            // 有合法 kind 就按 v2 处理；只有真 v1 才走 text → kind 的反推
            val isV2 = kind in KIND_META
            if (!isV2) kind = OLD_TEXT_TO_KIND[item.text] ?: continue
            val exp = item.expires
            if (exp > 0 && exp <= now) continue   // 过期的直接丢，别续命
            var t = newThought(kind, now = now, weight = item.weight) ?: continue
            if (exp > now) t = t.copy(expires = exp)
            t = t.copy(created = if (item.created > 0) item.created else now)
            t = if (isV2) {
                t.copy(
                    pending = item.pending,
                    mood = item.mood,
                    attempts = item.attempts,
                    // 台阶「只提示一次」必须跨重载保留
                    induced = item.induced
                )
            } else {
                t.copy(pending = true, mood = "")
            }
            out += t
        }

        val newest = mutableMapOf<String, Thought>()
        for (t in out) {
            if (!t.pending) continue
            val cur = newest[t.kind]
            if (cur == null || t.created >= cur.created) newest[t.kind] = t
        }
        return out.filter { !it.pending || newest[it.kind] === it }
    }

    private fun bestPending(
        thoughts: List<Thought>,
        now: Long,
        excludeKinds: Collection<String>
    ): Thought? {
        val ex = excludeKinds.toSet()
        val live = thoughts.filter {
            it.pending && it.expires > now && (ex.isEmpty() || it.kind !in ex)
        }
        return live.maxByOrNull { it.weight }
    }

    private fun g(drives: Map<String, Double>, key: String): Double =
        drives[key] ?: 50.0

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0
}

data class SpawnResult(val thought: Thought?, val thoughts: List<Thought>)
