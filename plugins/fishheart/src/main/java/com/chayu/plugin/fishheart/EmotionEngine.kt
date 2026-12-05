package com.chayu.plugin.fishheart

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.random.Random

/**
 * 九维情绪核心状态机：心跳回落、事件增益、责怪档位与期待值。
 *
 * 时间一律由调用方传入秒级时间戳（补算 missed ticks 时才能对齐原时间线），
 * 随机只用构造时注入的 [random]，保证同一个随机源下可复现。
 */
class EmotionEngine(
    private val state: EmotionState,
    private val random: Random = Random.Default
) {

    // ---------------- 心跳 ----------------

    /**
     * 心跳。`missed > 1` 表示关机/重载期间错过的心跳：回落用闭式解一次算完，
     * 耦合、关系侵蚀、责怪褪色仍然只跑一遍（原实现如此，避免关机三天叠三天）。
     */
    fun tick(missed: Int = 1, now: Long = System.currentTimeMillis() / 1000) {
        val n = missed.coerceIn(1, EmotionConst.MAX_CATCHUP_TICKS)
        val inDebt = isAllNighterDebt(now)
        val inNap = isInCatchUpNap(now)
        val inChatDelay = state.sleepChatHoldUntilTs > now

        decayTowardBaseline(n, skipFatigue = inDebt || inNap || inChatDelay)

        if (inDebt && !inNap) {
            addFatigue(3.0 * TUNING_FATIGUE_SCALE * min(n, 8))
        }
        applyIdleSleepReset(now, skip = inDebt || inNap || inChatDelay)

        applyCoupling()

        if (state.blamePressure >= EmotionConst.RELATION_ERODE_FROM) {
            state.drives["attachment"] = EmotionConst.clamp(drive("attachment") - EmotionConst.RELATION_ERODE_PER_TICK)
            state.drives["intimacy"] = EmotionConst.clamp(drive("intimacy") - EmotionConst.RELATION_ERODE_PER_TICK)
        }

        applySilentExpectation(now)
        fadeBlame(now)

        ThoughtEngine.expire(state, now)

        state.mode = EmotionConst.modeOf(state.blamePressure)
    }

    /** 长时间无心跳后的补算入口：只补回落/耦合/侵蚀，不触发事件与念头生成。 */
    fun applyDecayOnly(seconds: Long, now: Long = System.currentTimeMillis() / 1000) {
        if (seconds <= 0) return
        val ticks = (seconds / NOMINAL_TICK_SECONDS)
            .coerceIn(1L, EmotionConst.MAX_CATCHUP_TICKS.toLong())
            .toInt()
        decayTowardBaseline(ticks, skipFatigue = isAllNighterDebt(now) || isInCatchUpNap(now))
        applyCoupling()
        if (state.blamePressure >= EmotionConst.RELATION_ERODE_FROM) {
            state.drives["attachment"] = EmotionConst.clamp(drive("attachment") - EmotionConst.RELATION_ERODE_PER_TICK)
            state.drives["intimacy"] = EmotionConst.clamp(drive("intimacy") - EmotionConst.RELATION_ERODE_PER_TICK)
        }
        ThoughtEngine.expire(state, now)
    }

    // ---------------- 事件 ----------------

    /**
     * 单个事件对九维 / 责怪 / 期待值的作用，返回实际生效的增量（面板「最近的变化」用）。
     *
     * 通道权重由调用方折进 [weight]：群聊衰减、群友模式的成员正负系数都属于渠道层，
     * 引擎只按原 `_apply_event` 的顺序叠加天花板、热度、每日上限与疲惫阻尼。
     */
    fun applyEvent(
        event: String,
        weight: Double = 1.0,
        speakerKey: String = OWNER_KEY,
        isOwner: Boolean = true,
        now: Long = System.currentTimeMillis() / 1000,
        isGroup: Boolean = false
    ): Map<String, Double> {
        val eff = EVENT_EFFECTS[event] ?: return emptyMap()
        val blameBefore = state.blamePressure
        val mult = weight

        val groupNegative = isGroup && event in NEGATIVE_EVENTS
        // 鱼主与群友各记一桶：一个人的刷屏不该稀释另一个人的第一次
        val negativeHeat = if (groupNegative) {
            heatFactor("negative:" + (if (isOwner) "owner" else "member"), now)
        } else {
            1.0
        }
        // 夸奖疲劳用固定数值，不再乘热度，否则第 3/5 次会被再打一次折
        val heat = when {
            groupNegative -> 1.0
            event in PRAISE_FATIGUE_EVENTS -> 1.0
            else -> heatFactor(event, now)
        }

        val applied = linkedMapOf<String, Double>()
        for ((k, raw) in eff) {
            var delta = raw * mult * negativeHeat
            if (delta == 0.0 || !delta.isFinite()) continue
            when {
                k == "blame" -> {
                    if (delta > 0) delta *= TUNING_BLAME_SCALE
                    val old = state.blamePressure
                    var next = EmotionConst.clamp(old + delta)
                    val before = EmotionConst.modeOf(old)
                    if (event in NEGATIVE_EVENTS &&
                        (before == EmotionConst.MODE_CALM || before == EmotionConst.MODE_WRONGED) &&
                        next >= EmotionConst.BLAME_AFRAID
                    ) {
                        next = EmotionConst.BLAME_JUMP_CAP
                    }
                    state.blamePressure = next
                    applied[k] = (applied[k] ?: 0.0) + (next - old)
                }

                k == "expectation" -> {
                    val old = state.expectation
                    state.expectation = EmotionConst.clamp(old + delta)
                    applied[k] = (applied[k] ?: 0.0) + (state.expectation - old)
                }

                k in state.drives || k in EmotionConst.BASELINE -> {
                    val old = drive(k)
                    if (delta < 0 && k == "fatigue" && isAllNighterDebt(now)) continue
                    if (delta > 0 && k == "fatigue") {
                        delta *= maxOf(EmotionConst.FATIGUE_MIN_GAIN, 1.0 - EmotionConst.FATIGUE_DAMPING * old / 100.0)
                        delta *= TUNING_FATIGUE_SCALE
                        if (delta <= 0.0) continue
                    } else if (delta > 0 && k != "stress") {
                        val ceiling = EmotionConst.DEFAULT_CELLING
                        delta *= maxOf(0.0, 1.0 - old / ceiling)
                        delta *= heat
                        if (k == "attachment" || k == "intimacy") delta *= TUNING_BOND_GAIN_SCALE
                    }
                    if (delta > 0 && k in EmotionConst.DAILY_GAIN_CAP) {
                        delta = clipDailyGain(k, delta, now)
                        if (delta <= 0.0) continue
                    }
                    var next = EmotionConst.clamp(old + delta)
                    if (isGroup && delta > 0) {
                        val cap = GROUP_CAPS[k]
                        if (cap != null) next = min(next, maxOf(cap, old))
                    }
                    state.drives[k] = next
                    applied[k] = (applied[k] ?: 0.0) + (next - old)
                }
            }
        }

        if (event in NEGATIVE_EVENTS) {
            val blameDelta = applied["blame"] ?: 0.0
            state.comfortStreak = 0
            state.accountStreak = 0
            state.blameNoticedTs = now
            noteBlame(event, now, isGroup)
            noteAngerTarget(speakerKey, blameDelta)
        }

        // 刚跨进回避：群里先放她回受伤的那一句，之后才彻底闭麦
        if (event in NEGATIVE_EVENTS &&
            EmotionConst.modeOf(blameBefore) != EmotionConst.MODE_SHUT &&
            EmotionConst.modeOf(state.blamePressure) == EmotionConst.MODE_SHUT
        ) {
            state.groupGrace = EmotionConst.SHUT_GROUP_GRACE
        }

        if (applied.isNotEmpty()) noteEvent(event, applied, now)
        return applied
    }

    /** 一次事件列表结算（EventDetector 的输出直接喂进来）。 */
    fun applyHits(hits: List<EventDetector.Hit>, now: Long = System.currentTimeMillis() / 1000) {
        for (hit in hits) {
            val group = hit.speakerKey.startsWith(MEMBER_PREFIX)
            applyEvent(hit.event, hit.weight, hit.speakerKey, hit.isOwner, now, group)
        }
        state.mode = EmotionConst.modeOf(state.blamePressure)
    }

    /** 责怪：level 支持 mild/mid/hard（也接受轻/中/重与事件名），返回结算后的档位。 */
    fun applyBlame(
        level: String,
        weight: Double = 1.0,
        speakerKey: String = OWNER_KEY,
        now: Long = System.currentTimeMillis() / 1000
    ): String {
        val event = blameEventOf(level)
        if (event.isNotEmpty()) {
            applyEvent(event, weight, speakerKey, speakerKey == OWNER_KEY, now)
        }
        state.mode = EmotionConst.modeOf(state.blamePressure)
        return state.mode
    }

    // ---------------- 哄 / 夸奖 / 期待 ----------------

    /**
     * 真哄的进度结算。生气档只认道歉或「把话说清楚」，普通抱抱不算；
     * 生气按人拆，别人来安慰不能替惹她的那个人消气。
     *
     * [modeBefore] 是本轮事件处理**之前**的档位：道歉本身带 −6 责怪，可能先把 55 压到委屈线以下，
     * 不能因此改用委屈的恢复量。
     */
    fun satisfyComfort(
        isApologyOrExplain: Boolean,
        weight: Double = 1.0,
        speakerKey: String = OWNER_KEY,
        modeBefore: String? = null,
        now: Long = System.currentTimeMillis() / 1000
    ): Boolean {
        val blame = state.blamePressure
        val mode = EmotionConst.modeOf(blame)
        if (modeBefore == EmotionConst.MODE_ANGRY && speakerKey.isNotBlank() &&
            isAngerTarget(speakerKey) && state.accountStreak >= 1 && hasOtherAngerTarget(speakerKey)
        ) {
            removeAngerTarget(speakerKey)
            resetRepairStreaks()
            return false
        }
        if (mode == EmotionConst.MODE_ANGRY && speakerKey.isNotBlank() && !isAngerTarget(speakerKey)) {
            resetRepairStreaks()
            return false
        }
        val ruleMode = if (modeBefore == EmotionConst.MODE_ANGRY) EmotionConst.MODE_ANGRY else mode
        if (ruleMode == EmotionConst.MODE_CALM && blame <= 0.5) {
            resetRepairStreaks()
            return false
        }

        if (isApologyOrExplain) {
            state.comfortStreak += 1
            state.accountStreak += 1
        } else if (ruleMode != EmotionConst.MODE_ANGRY) {
            // 生气档的普通哄不计进度，也不留到褪成委屈后突然生效
            state.comfortStreak += 1
        }

        val need = RECOVERY_ROUNDS[ruleMode] ?: 1
        val streak = if (ruleMode == EmotionConst.MODE_ANGRY) state.accountStreak else state.comfortStreak
        if (streak < need) {
            if (ruleMode == EmotionConst.MODE_ANGRY) state.comfortStreak = 0
            return false
        }

        val next = EmotionConst.clamp(blame - (RECOVERY[ruleMode] ?: 20.0) * weight)
        state.blamePressure = next
        resetRepairStreaks()
        state.mode = EmotionConst.modeOf(next)
        if (next < EmotionConst.BLAME_ANGRY) clearAngerTargets()
        if (next < EmotionConst.MIND_KNOT) state.mindKnot = false
        return true
    }

    /** 只记录「这个人在窗口内夸过几次」并按疲劳换档，不结算九维。 */
    fun resolvePraise(
        tier: String,
        speakerKey: String = OWNER_KEY,
        craving: Boolean = false,
        now: Long = System.currentTimeMillis() / 1000
    ): String {
        if (tier.isEmpty()) return ""
        val key = speakerKey.ifBlank { OWNER_KEY }
        val rows = praiseRows(key, now)
        val n = rows.size + 1
        rows += now
        state.praiseRecent[key] = rows.takeLast(EmotionConst.PRAISE_FATIGUE_KEEP).toMutableList()
        if (craving && n == 1) return tier
        if (n >= EmotionConst.PRAISE_FATIGUE_LEVEL2) return PRAISE_BORED
        if (n >= EmotionConst.PRAISE_FATIGUE_LEVEL1) return PRAISE_TIRED
        return tier
    }

    /** 夸奖（含疲惫换档）并直接结算九维，返回实际生效的事件名。 */
    fun satisfyPraise(
        tier: String,
        speakerKey: String = OWNER_KEY,
        isOwner: Boolean = true,
        weight: Double = 1.0,
        craving: Boolean = false,
        now: Long = System.currentTimeMillis() / 1000
    ): String {
        val event = resolvePraise(tier, speakerKey, craving, now)
        if (event.isEmpty()) return ""
        applyEvent(event, weight, speakerKey, isOwner, now)
        return event
    }

    /** 期待值增减（±）。到 60 时 [moodLabel] 会切成「着急」，秒回/晚安由事件清零。 */
    fun noteExpectation(delta: Double, now: Long = System.currentTimeMillis() / 1000): Double {
        state.expectation = EmotionConst.clamp(state.expectation + delta)
        return state.expectation
    }

    /** 她主动开口了：期待值 +40、依恋 +3，并进入等待回复态。 */
    fun noteProactiveSpoke(now: Long = System.currentTimeMillis() / 1000) {
        state.expectation = EmotionConst.clamp(state.expectation + EXP_PROACTIVE_GAIN)
        state.drives["attachment"] = EmotionConst.clamp(drive("attachment") + PROACTIVE_ATTACHMENT_GAIN)
        state.awaitingReply = true
        state.penalized6h = false
        state.penalized24h = false
        state.lastProactive = now
    }

    /**
     * 他回话了：私聊里 30 分钟内算秒回（期望清零），否则带着着急回完再温和回落 −40；
     * 群里应一句不算「他回我了」，等待态只由私聊解除。
     */
    fun noteReply(
        isGroup: Boolean = false,
        isGoodnight: Boolean = false,
        now: Long = System.currentTimeMillis() / 1000
    ): String? {
        var applied: String? = null
        if (state.awaitingReply && !isGroup) {
            if (now - state.lastProactive <= FAST_REPLY_WINDOW_SEC) {
                applyEvent(REPLY_FAST, 1.0, OWNER_KEY, true, now)
                applied = REPLY_FAST
            }
            state.awaitingReply = false
            state.penalized6h = false
            state.penalized24h = false
        }
        if (!isGroup && state.expectation > 0.0 && applied != REPLY_FAST && !isGoodnight) {
            state.expectation = EmotionConst.clamp(state.expectation - EXP_REPLY_RELIEF)
        }
        return applied
    }

    // ---------------- 展示 ----------------

    fun moodLabel(doubtMood: String = ""): String {
        if (drive("stress") >= 50.0) return "紧绷"
        if (drive("fatigue") >= 65.0) return "累了"
        if (state.expectation >= EXP_ANXIOUS_AT) return "着急"
        if (doubtMood.isNotBlank()) return doubtMood
        if (drive("attachment") >= BOND_INTIMATE_AT && drive("intimacy") >= BOND_INTIMATE_AT) return "黏人"
        if (drive("attachment") >= BOND_CLOSE_AT) return "想亲近"
        if (drive("joy") >= 74.0) return "开心"
        if (drive("reflection") >= 65.0) return "走神"
        if (drive("curiosity") >= 66.0) return "好奇"
        return "平常"
    }

    fun modeLabel(): String {
        val cn = EmotionConst.modeCn(state.mode)
        return if (state.mindKnot && state.mode == EmotionConst.MODE_WRONGED) cn + "·心结旧账" else cn
    }

    fun panelSnapshot(): Map<String, Double> {
        val out = linkedMapOf<String, Double>()
        for (key in EmotionConst.DRIVES) out[key] = round1(drive(key))
        out["expectation"] = round1(state.expectation)
        out["blame"] = round1(state.blamePressure)
        out["doubt"] = round1(state.doubt)
        out["mind_knot"] = if (state.mindKnot) 1.0 else 0.0
        out["comfort_streak"] = state.comfortStreak.toDouble()
        out["account_streak"] = state.accountStreak.toDouble()
        return out
    }

    /** 这条消息该用哪个档位：生气只落在惹她的那个人身上，别人看到的是委屈。 */
    fun modeForSpeaker(speakerKey: String): String {
        val base = EmotionConst.modeOf(state.blamePressure)
        if (base != EmotionConst.MODE_ANGRY) return base
        pruneAngerTargets()
        val rows = state.angerTargets
        if (rows.isEmpty()) {
            return when {
                speakerKey == OWNER_KEY -> EmotionConst.MODE_ANGRY
                state.blamePressure >= EmotionConst.BLAME_WRONGED -> EmotionConst.MODE_WRONGED
                else -> EmotionConst.MODE_CALM
            }
        }
        if (rows[speakerKey]?.let { it > 0.0 } == true) return EmotionConst.MODE_ANGRY
        return if (state.blamePressure >= EmotionConst.BLAME_WRONGED) EmotionConst.MODE_WRONGED else EmotionConst.MODE_CALM
    }

    fun isAngerTarget(speakerKey: String): Boolean {
        if (speakerKey.isBlank()) return false
        pruneAngerTargets()
        val rows = state.angerTargets
        if (rows.isEmpty()) return speakerKey == OWNER_KEY
        return (rows[speakerKey] ?: 0.0) > 0.0
    }

    // ---------------- 回落 / 耦合 ----------------

    private fun decayTowardBaseline(n: Int, skipFatigue: Boolean) {
        for (key in EmotionConst.DRIVES) {
            val base = EmotionConst.BASELINE[key] ?: continue
            val cur = drive(key)
            if (key == "fatigue" && skipFatigue && cur > base) continue
            var rate = EmotionConst.DECAY_RATE[key] ?: 0.0
            if ((key == "fatigue" || key == "stress") && cur > base) rate *= TUNING_RECOVERY_SCALE
            val next = if (n == 1) {
                cur + (base - cur) * rate
            } else {
                base + (cur - base) * (1.0 - rate).pow(n)
            }
            state.drives[key] = EmotionConst.clamp(next)
        }
    }

    private fun applyCoupling() {
        if (drive("attachment") > 70.0 && drive("intimacy") < drive("attachment")) {
            state.drives["intimacy"] = EmotionConst.clamp(
                drive("intimacy") + 0.06 * (drive("attachment") - drive("intimacy"))
            )
        }
        if (drive("intimacy") > 75.0 && drive("attachment") < drive("intimacy")) {
            state.drives["attachment"] = EmotionConst.clamp(
                drive("attachment") + 0.04 * (drive("intimacy") - drive("attachment"))
            )
        }
        if (drive("stress") > 60.0) {
            state.drives["joy"] = EmotionConst.clamp(
                drive("joy") - 1.5 * (drive("stress") - 60.0) / 40.0
            )
        }
        if (drive("fatigue") > 60.0) {
            state.drives["curiosity"] = EmotionConst.clamp(
                drive("curiosity") - 1.0 * (drive("fatigue") - 60.0) / 40.0
            )
        }
        if (drive("curiosity") > 75.0) {
            state.drives["joy"] = EmotionConst.clamp(
                drive("joy") + 0.8 * (drive("curiosity") - 75.0) / 25.0
            )
        }
        if (drive("social") < 30.0) {
            state.drives["attachment"] = EmotionConst.clamp(
                drive("attachment") - 0.8 * (30.0 - drive("social")) / 30.0
            )
        }
        if (drive("joy") > 75.0) {
            state.drives["stress"] = EmotionConst.clamp(
                drive("stress") - 1.0 * (drive("joy") - 75.0) / 25.0
            )
        }
    }

    private fun applyIdleSleepReset(now: Long, skip: Boolean) {
        if (skip) return
        val lastAct = maxOf(
            state.lastUserMsg,
            state.lastOwnerGroupMsg,
            state.lastAssistantMsg,
            state.lastProactive,
            state.wokenHangoverTs
        )
        if (lastAct <= 0L) return
        if (now - lastAct < (EmotionConst.SLEEP_IDLE_HOURS * 3600).toLong()) return
        if (drive("fatigue") > EmotionConst.SLEEP_FATIGUE_AFTER) {
            state.drives["fatigue"] = EmotionConst.SLEEP_FATIGUE_AFTER
        }
    }

    private fun addFatigue(gain: Double) {
        if (gain <= 0.0) return
        state.drives["fatigue"] = EmotionConst.clamp(drive("fatigue") + gain)
    }

    // ---------------- 快变量 ----------------

    private fun applySilentExpectation(now: Long) {
        if (!state.awaitingReply) return
        val hours = (now - state.lastProactive) / 3600.0
        if (hours >= 6.0 && !state.penalized6h) {
            applyEvent("silent_6h", 1.0, OWNER_KEY, true, now)
            state.penalized6h = true
        }
        if (hours >= 24.0 && !state.penalized24h) {
            applyEvent("silent_24h", 1.0, OWNER_KEY, true, now)
            state.penalized24h = true
        }
    }

    /**
     * 责怪没人哄就每 6 小时褪 8 点，但止于心结 40：越过 40 的旧账钉在 40，
     * 只有被哄到 40 以下（或哄到日常线以下）才翻篇。
     */
    private fun fadeBlame(now: Long) {
        var blame = state.blamePressure
        if (blame > 0.0 && state.blameNoticedTs > 0L) {
            val since = now - state.blameNoticedTs
            if (since >= BLAME_FADE_INTERVAL_SEC) {
                val steps = (since / BLAME_FADE_INTERVAL_SEC).toInt()
                val fade = BLAME_FADE_PER_6H * steps
                val pinned = state.mindKnot || blame > EmotionConst.MIND_KNOT
                if (pinned && blame >= EmotionConst.MIND_KNOT) {
                    blame = maxOf(EmotionConst.MIND_KNOT, blame - fade)
                    state.mindKnot = true
                    decayAngerTargets(fade)
                } else {
                    blame = maxOf(0.0, blame - fade)
                }
                state.blameNoticedTs = now
            }
            state.blamePressure = EmotionConst.clamp(blame)
        }
        if (state.blamePressure < EmotionConst.BLAME_WRONGED) state.mindKnot = false
        if (state.blamePressure < EmotionConst.BLAME_ANGRY) clearAngerTargets() else pruneAngerTargets()
    }

    private fun heatFactor(name: String, now: Long): Double {
        val rows = heatRows.getOrPut(name) { mutableListOf<Long>() }
        rows.removeAll { now - it > EmotionConst.HEAT_WINDOW_SEC }
        val factor = 1.0 / (1.0 + rows.size / EmotionConst.HEAT_DIVISOR)
        rows += now
        while (rows.size > HEAT_ROWS_KEEP) rows.removeAt(0)
        state.eventHeat[name] = now
        return factor
    }

    private fun clipDailyGain(key: String, delta: Double, now: Long): Double {
        val cap = EmotionConst.DAILY_GAIN_CAP[key] ?: return delta
        val day = dayKey(now)
        if (state.dailyGainDay != day) {
            state.dailyGainDay = day
            state.dailyGain.clear()
        }
        val used = state.dailyGain[key] ?: 0.0
        val room = cap - used
        if (room <= 0.0) return 0.0
        val take = min(delta, room)
        state.dailyGain[key] = used + take
        return take
    }

    private fun praiseRows(key: String, now: Long): MutableList<Long> {
        val book = state.praiseRecent
        val rows = (book[key] ?: mutableListOf())
            .filter { now - it <= EmotionConst.PRAISE_FATIGUE_WINDOW_SEC }
            .toMutableList()
        if (rows.isEmpty()) {
            book.remove(key)
        } else {
            book[key] = rows.takeLast(EmotionConst.PRAISE_FATIGUE_KEEP).toMutableList()
        }
        if (book.size > PRAISE_SPEAKER_CAP) {
            val stale = book.entries
                .sortedBy { it.value.maxOrNull() ?: 0L }
                .take(book.size - PRAISE_SPEAKER_CAP)
            for (entry in stale) book.remove(entry.key)
        }
        return rows
    }

    // ---------------- 生气对象 / 日志 ----------------

    private fun noteAngerTarget(speakerKey: String, delta: Double) {
        if (speakerKey.isBlank() || delta <= 0.0) return
        pruneAngerTargets()
        state.angerTargets[speakerKey] = EmotionConst.clamp((state.angerTargets[speakerKey] ?: 0.0) + delta)
        pruneAngerTargets()
    }

    private fun hasOtherAngerTarget(speakerKey: String): Boolean {
        pruneAngerTargets()
        return state.angerTargets.keys.any { it != speakerKey }
    }

    private fun removeAngerTarget(speakerKey: String) {
        state.angerTargets.remove(speakerKey)
    }

    private fun clearAngerTargets() {
        if (state.angerTargets.isNotEmpty()) state.angerTargets.clear()
    }

    /**
     * 状态里只留「每个人贡献了多少」，没有时间戳：过期清理靠责怪褪色时同步递减，
     * 再按贡献留前 8 条；没有对象时按老状态处理（鱼主仍算生气对象）。
     */
    private fun pruneAngerTargets() {
        val rows = state.angerTargets
        for (key in rows.keys.toList()) {
            if ((rows[key] ?: 0.0) <= 0.0) rows.remove(key)
        }
        if (rows.size > ANGER_TARGET_CAP) {
            val keep = rows.entries.sortedByDescending { it.value }.take(ANGER_TARGET_CAP)
            rows.clear()
            for (entry in keep) rows[entry.key] = entry.value
        }
    }

    private fun decayAngerTargets(amount: Double) {
        if (amount <= 0.0) return
        for (key in state.angerTargets.keys.toList()) {
            val next = (state.angerTargets[key] ?: 0.0) - amount
            if (next <= 0.0) state.angerTargets.remove(key) else state.angerTargets[key] = next
        }
    }

    private fun resetRepairStreaks() {
        state.comfortStreak = 0
        state.accountStreak = 0
    }

    private fun noteBlame(event: String, now: Long, isGroup: Boolean) {
        state.blameLog += BlameLog(
            text = "",
            at = now,
            channel = if (isGroup) "group" else "private",
            level = event
        )
        while (state.blameLog.size > 5) state.blameLog.removeAt(0)
    }

    private fun noteEvent(event: String, applied: Map<String, Double>, now: Long) {
        val top = applied.entries
            .filter { it.value != 0.0 }
            .sortedByDescending { abs(it.value) }
            .take(3)
        val detail = top.joinToString(",") { "${it.key}${if (it.value > 0) "+" else ""}${round1(it.value)}" }
        state.recentEvents += "${EVENT_CN[event] ?: event}@$now $detail"
        while (state.recentEvents.size > 24) state.recentEvents.removeAt(0)
    }

    // ---------------- 小工具 ----------------

    private fun drive(key: String): Double =
        state.drives[key] ?: EmotionConst.BASELINE[key] ?: 0.0

    private fun isAllNighterDebt(now: Long): Boolean {
        val start = state.sleepAnStartTs
        if (state.sleepAnDay.isEmpty() || start <= 0L) return false
        val end = if (state.sleepNapUntilTs > 0L) state.sleepNapUntilTs else state.sleepAnMaxTs
        return end > start && now >= start && now < end
    }

    private fun isInCatchUpNap(now: Long): Boolean =
        state.sleepNapUntilTs > 0L && state.sleepNapStartTs <= now && now < state.sleepNapUntilTs

    private fun blameEventOf(level: String): String = when (level.trim()) {
        "mild", "轻", "blame_mild" -> "blame_mild"
        "mid", "中", "blame_mid" -> "blame_mid"
        "hard", "重", "blame_hard" -> "blame_hard"
        else -> ""
    }

    /** 每日上限按东八区自然日清零：引擎不持有作息配置，作息逻辑日由调用方决定。 */
    private fun dayKey(now: Long): String = ((now + DAY_OFFSET_SEC) / 86400L).toString()

    private fun round1(value: Double): Double = round(value * 10.0) / 10.0

    /** 同热度窗口内的重复事件计数是引擎内存态（10 分钟窗口本就不跨进程）；state.eventHeat 留最后一次触发时间。 */
    private val heatRows = mutableMapOf<String, MutableList<Long>>()

    private companion object {
        const val OWNER_KEY = "owner"
        const val MEMBER_PREFIX = "member:"
        const val REPLY_FAST = "reply_fast"
        const val PRAISE_TIRED = "praise_tired"
        const val PRAISE_BORED = "praise_bored"

        const val BLAME_FADE_INTERVAL_SEC = 6 * 3600L
        const val BLAME_FADE_PER_6H = 8.0
        const val ANGER_TARGET_CAP = 8
        const val PRAISE_SPEAKER_CAP = 20
        const val FAST_REPLY_WINDOW_SEC = 30 * 60L
        const val HEAT_ROWS_KEEP = 200
        const val NOMINAL_TICK_SECONDS = 45 * 60L
        const val DAY_OFFSET_SEC = 8 * 3600L

        const val EXP_ANXIOUS_AT = 60.0
        const val EXP_REPLY_RELIEF = 40.0
        const val EXP_PROACTIVE_GAIN = 40.0
        const val PROACTIVE_ATTACHMENT_GAIN = 3.0
        const val BOND_INTIMATE_AT = 66.0
        const val BOND_CLOSE_AT = 62.0

        // 原插件的 tuning.* 系数默认值；引擎不读配置，群聊渠道权重已由调用方折进 weight
        const val TUNING_BLAME_SCALE = 1.0
        const val TUNING_FATIGUE_SCALE = 1.0
        const val TUNING_RECOVERY_SCALE = 1.0
        const val TUNING_BOND_GAIN_SCALE = 1.0

        val GROUP_CAPS = mapOf("intimacy" to 70.0, "attachment" to 80.0)

        val NEGATIVE_EVENTS = setOf("blame_mild", "blame_mid", "blame_hard", "fake_comfort")

        val PRAISE_FATIGUE_EVENTS = setOf(PRAISE_TIRED, PRAISE_BORED)

        val RECOVERY = mapOf(
            EmotionConst.MODE_CALM to 12.0,
            EmotionConst.MODE_WRONGED to 30.0,
            EmotionConst.MODE_ANGRY to 20.0,
            EmotionConst.MODE_AFRAID to 20.0,
            EmotionConst.MODE_SHUT to 18.0
        )

        val RECOVERY_ROUNDS = mapOf(
            EmotionConst.MODE_CALM to 1,
            EmotionConst.MODE_WRONGED to 1,
            EmotionConst.MODE_ANGRY to 1,
            EmotionConst.MODE_AFRAID to 2,
            EmotionConst.MODE_SHUT to 2
        )

        val EVENT_CN = mapOf(
            "user_msg" to "说话",
            "praise" to "夸奖",
            "praise_soft" to "含蓄夸奖",
            PRAISE_TIRED to "夸奖（听腻了）",
            PRAISE_BORED to "夸奖（夸过头了）",
            "comfort" to "哄她",
            "affection" to "亲昵",
            "care" to "安抚",
            "seeking" to "撒娇",
            "apology" to "道歉",
            "explain" to "解释",
            "share" to "分享",
            "request" to "求助",
            "tease" to "调侃",
            "goodnight" to "晚安",
            REPLY_FAST to "及时回",
            "silent_6h" to "沉默 6h",
            "silent_24h" to "沉默 24h",
            "blame_mild" to "责怪",
            "blame_mid" to "责怪",
            "blame_hard" to "重责",
            "fake_comfort" to "敷衍",
            "dismissive" to "不耐烦",
            "woken" to "被吵醒"
        )

        val EVENT_EFFECTS: Map<String, Map<String, Double>> = mapOf(
            "user_msg" to mapOf(
                "social" to 1.8, "joy" to 1.0, "curiosity" to 0.5, "fatigue" to 0.35, "intimacy" to 0.1
            ),
            "share" to mapOf("curiosity" to 2.5, "joy" to 1.6, "social" to 0.8),
            "request" to mapOf("duty" to 4.0, "social" to 1.0, "fatigue" to 1.0),
            "apology" to mapOf(
                "stress" to -3.0, "blame" to -6.0, "joy" to 2.0, "attachment" to 1.0, "reflection" to -3.0
            ),
            "explain" to mapOf("stress" to -2.0, "blame" to -3.0, "joy" to 1.0, "reflection" to -2.0),
            "tease" to mapOf("joy" to 3.0, "intimacy" to 2.0, "stress" to -1.0),
            "goodnight" to mapOf("attachment" to 2.0, "joy" to 2.0, "expectation" to -100.0),
            REPLY_FAST to mapOf(
                "attachment" to 4.0, "stress" to -5.0, "intimacy" to 2.0,
                "expectation" to -100.0, "joy" to 4.0
            ),
            "silent_6h" to mapOf(
                "expectation" to 8.0, "attachment" to -1.0, "stress" to 3.0, "reflection" to 3.0
            ),
            "silent_24h" to mapOf("stress" to 10.0, "attachment" to -3.0, "joy" to -5.0),
            "praise" to mapOf("joy" to 7.0, "intimacy" to 3.5, "stress" to -3.0, "attachment" to 1.6),
            "praise_soft" to mapOf("joy" to 4.0, "intimacy" to 1.8, "stress" to -1.5, "attachment" to 0.8),
            PRAISE_TIRED to mapOf("joy" to 1.5, "intimacy" to 0.5, "stress" to 0.5),
            PRAISE_BORED to mapOf("joy" to -1.0, "stress" to 2.0),
            "blame_mild" to mapOf("stress" to 6.0, "blame" to 10.0, "joy" to -4.0, "reflection" to 2.0),
            "blame_mid" to mapOf(
                "stress" to 12.0, "blame" to 25.0, "joy" to -8.0, "attachment" to -1.5, "reflection" to 3.0
            ),
            "blame_hard" to mapOf(
                "stress" to 20.0, "blame" to 40.0, "joy" to -12.0, "attachment" to -3.0, "reflection" to 5.0
            ),
            "comfort" to mapOf("stress" to -8.0, "joy" to 5.0, "attachment" to 2.0, "reflection" to -5.0),
            "affection" to mapOf("joy" to 5.5, "intimacy" to 3.5, "attachment" to 2.2, "stress" to -3.0),
            "care" to mapOf("joy" to 4.0, "stress" to -4.0, "attachment" to 1.8, "intimacy" to 1.2),
            "fake_comfort" to mapOf("blame" to 10.0, "joy" to -3.0, "stress" to 4.0, "reflection" to 2.0),
            "dismissive" to mapOf("stress" to 3.0, "joy" to -1.0, "reflection" to 1.0),
            "seeking" to mapOf("attachment" to 3.0, "intimacy" to 3.0, "joy" to 2.0),
            "woken" to mapOf("stress" to 2.0, "joy" to -1.0, "fatigue" to 1.0, "reflection" to 1.0)
        )
    }
}
