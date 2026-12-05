package com.chayu.plugin.fishheart

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round

/**
 * 怀疑与戒心：只按可证明的客观行为反差维护 catch / insecure / guarded 三种风味。
 */
@Serializable
data class DoubtRow(
    @SerialName("ts") var ts: Long = 0L,
    @SerialName("kind") var kind: String = "catch",
    @SerialName("code") var code: String = "",
    @SerialName("d") var d: Double = 0.0,
    @SerialName("why") var why: String = "",
    @SerialName("private") var isPrivate: Boolean = false
)

@Serializable
data class GuardedMember(
    @SerialName("label") var label: String = "这个人",
    @SerialName("ts") var ts: Long = 0L,
    @SerialName("until") var until: Long = 0L,
    @SerialName("why") var why: String = "之前刚把你惹生气过"
)

/**
 * 一轮/一次心跳里可被证实的客观信号。事件类字段由识别层给出，这里不做关键词臆测。
 */
data class DoubtInputs(
    val now: Long = 0L,
    val mode: String = "calm",
    val isGroup: Boolean = false,
    /** 群友模式下被惹的是某个群友，不是鱼主：只维护个人定向戒心，不动全局怀疑值 */
    val isMember: Boolean = false,
    val speakerKey: String = "",
    val speakerLabel: String = "",
    val justGuarded: Boolean = false,
    // —— 本轮事件（客观判定结果）——
    val fakeComfort: Boolean = false,
    val negativeEvent: Boolean = false,
    val mindKnot: Boolean = false,
    val praiseBored: Boolean = false,
    val blameMidOrHard: Boolean = false,
    val apology: Boolean = false,
    val explain: Boolean = false,
    val comfort: Boolean = false,
    val replyFast: Boolean = false,
    val wasAwaiting: Boolean = false,
    val isWakeUp: Boolean = false,
    val isGoodnight: Boolean = false,
    val goodnightStyle: String = "",
    // —— 晚安抓包 ——
    val lastPrivateMsgTs: Long = 0L,
    // —— 晾私聊聊群 ——
    val awaitingReply: Boolean = false,
    val lastProactiveTs: Long = 0L,
    // —— 小约定（私聊）——
    val promiseExpired: String = "",
    val promiseDeferred: String = "",
    // —— 长沉默（心跳）——
    val silentHours: Double = 0.0,
    val penalized6h: Boolean = false,
    val penalized24h: Boolean = false,
    val attachment: Double = 0.0,
    val reflection: Double = 0.0
)

data class DoubtResult(
    val doubt: Double,
    val level: Int,
    val prevLevel: Int,
    val kind: String,
    val code: String,
    val mood: String,
    val reasons: String,
    /** 注入给模型的怀疑提示行；被压制或未达门槛时为空 */
    val injection: String,
    /** 是否新跨级（0/1/2 任意变化），levelUp 只在往上跨时为真 */
    val crossed: Boolean,
    val levelUp: Boolean,
    val log: List<DoubtRow>,
    val meta: DoubtMeta,
    val guardedMembers: Map<String, GuardedMember>,
    /** 本跳新触发的长沉默惩罚 code，宿主据此置位 penalized6h / penalized24h */
    val newPenalties: List<String>,
    val appliedCodes: List<String>
)

data class DoubtChange(val doubt: Double, val log: List<DoubtRow>, val applied: Boolean)

data class DoubtRelief(val doubt: Double, val log: List<DoubtRow>, val dropped: Double)

data class GuardClear(val book: Map<String, GuardedMember>, val cleared: Boolean)

data class DoubtInjection(val level: Int, val kind: String, val sig: String, val line: String)

data class GuardInjection(val sig: String, val line: String)

object DoubtEngine {

    const val KIND_CATCH = "catch"          // 有点怀疑 / 拆台
    const val KIND_INSECURE = "insecure"    // 有点多心 / 吃小醋
    const val KIND_GUARDED = "guarded"      // 有点戒心 / 吵后防备
    val VALID_KINDS = listOf(KIND_CATCH, KIND_INSECURE, KIND_GUARDED)

    const val DOUBT_MILD_AT = 25.0          // 轻度犯嘀咕门槛（进心情标签 & 注入）
    const val DOUBT_HIGH_AT = 55.0          // 较重怀疑门槛（暂收隐藏欲/成人层 & 主动聚焦）
    const val DOUBT_LOG_CAP = 4
    const val DOUBT_LOG_KEEP_HOURS = 48.0
    const val DOUBT_DECAY_RATE = 0.08       // 每心跳自然回落 8%（约 6h 掉半，12h 明显淡去）

    // 客观行为反差窗口
    const val GOODNIGHT_CATCH_MIN_SEC = 5 * 60L          // 道晚安 5 分钟后在群里冒泡才算抓包
    const val GOODNIGHT_CATCH_MAX_SEC = 4 * 3600L        // 超过 4 小时不算同一晚的晚安抓包
    const val DM_IGNORE_MIN_SEC = 30 * 60L               // 主动私聊等满 30 分钟未回
    const val DM_IGNORE_GROUP_MIN_MSGS = 2               // 期间在群里至少连聊 2 句
    const val WHIPLASH_WINDOW_SEC = 12 * 3600L           // 刚哄好 12 小时内又挨凶
    const val MEMBER_GUARD_HOURS = 24.0                  // 群友定向戒心时长
    const val MEMBER_GUARD_CAP = 8

    val KIND_MOOD_CN: Map<String, String> = mapOf(
        KIND_CATCH to "有点怀疑",
        KIND_INSECURE to "有点多心",
        KIND_GUARDED to "有点戒心"
    )

    val KIND_MOOD_HIGH_CN: Map<String, String> = mapOf(
        KIND_CATCH to "不太相信",
        KIND_INSECURE to "胡思乱想",
        KIND_GUARDED to "心存戒备"
    )

    // 特定铁证型起因的专属轻度心情词（如晚安抓包已抓现行）
    val CODE_MOOD_CN: Map<String, String> = mapOf(
        "goodnight_group" to "不太买账"
    )

    /** 「最近的变化」里的短事件名；完整起因看虚线框 */
    val CODE_EVENT_CN: Map<String, String> = mapOf(
        "goodnight_group" to "晚安抓包",
        "dm_ignore_group" to "晾私聊聊群",
        "fake_comfort" to "敷衍打发",
        "mind_knot_fake" to "旧账又敷衍",
        "praise_bored" to "连夸敷衍",
        "promise_expired" to "约定过期",
        "promise_deferred" to "约定推脱",
        "silent_6h" to "久等没回",
        "silent_24h" to "一天没回",
        "whiplash" to "吵后反复"
    )

    val KIND_BRIEF: Map<String, String> = mapOf(
        KIND_CATCH to "心里有点怀疑，有点犯嘀咕",
        KIND_INSECURE to "心里有点打鼓，泛着点小醋",
        KIND_GUARDED to "心里还留着点戒心，没那么容易信"
    )

    /** 兜底主动台词（LLM 不可用时使用，均不编造具体近况） */
    val FALLBACK_PROACTIVE: Map<String, List<String>> = mapOf(
        KIND_CATCH to listOf(
            "总觉得你刚才那话有点敷衍，真的假的呀",
            "问你个事，你之前说的还算数吗",
            "刚才那件事，我其实还有点不太信"
        ),
        KIND_INSECURE to listOf(
            "你这会儿是不是没那么想理我呀",
            "等半天不见你回，心里有点没底",
            "是不是我有点烦人了，怎么半天不理我"
        ),
        KIND_GUARDED to listOf(
            "前头那件事我其实还没完全信过去，你认真跟我说说",
            "嘴上说没事，但我心里还是有点打鼓",
            "你这次说的是认真的吗"
        )
    )

    val SLEEP_CATCH_DM_FALLBACK = listOf(
        "不是说睡了吗，怎么还在群里冒泡",
        "刚道完晚安就跑群里聊天去啦",
        "抓到啦，刚才不是说去睡了吗"
    )

    val SLEEP_CATCH_DM_FALLBACK_SLEEP = listOf(
        "不是说睡了吗，怎么还在群里冒泡",
        "抓到啦，刚才不是说去睡了吗",
        "不是刚说要去睡吗，怎么又跑群里聊天去啦"
    )

    fun nowSec(): Long = System.currentTimeMillis() / 1000L

    fun clampDoubt(v: Double): Double {
        if (v.isNaN()) return 0.0
        return v.coerceIn(0.0, 100.0)
    }

    fun doubtLevel(value: Double): Int {
        val v = clampDoubt(value)
        return when {
            v >= DOUBT_HIGH_AT -> 2
            v >= DOUBT_MILD_AT -> 1
            else -> 0
        }
    }

    /** 生气 / 害怕 / 回避档由主冲突接管，怀疑层退隐不打架 */
    fun isDoubtSuppressed(mode: String): Boolean =
        (mode.ifBlank { "calm" }) !in listOf("calm", "wronged")

    /** 类型化后的 metadata 再做一次校验（对应原 normalize_meta 的语义） */
    fun sanitizeMeta(meta: DoubtMeta): DoubtMeta {
        val m = meta.copy(cooldowns = meta.cooldowns.toMutableMap())
        m.lastGoodnightTs = m.lastGoodnightTs.coerceAtLeast(0L)
        m.goodnightCaughtTs = m.goodnightCaughtTs.coerceAtLeast(0L)
        m.dmIgnoreCaughtTs = m.dmIgnoreCaughtTs.coerceAtLeast(0L)
        m.lastCalmRecoverTs = m.lastCalmRecoverTs.coerceAtLeast(0L)
        m.sleepCatchDmDueTs = m.sleepCatchDmDueTs.coerceAtLeast(0L)
        m.sleepCatchDmExpiresTs = m.sleepCatchDmExpiresTs.coerceAtLeast(0L)
        m.sleepCatchDmCatchTs = m.sleepCatchDmCatchTs.coerceAtLeast(0L)
        m.sleepCatchDmLastTs = m.sleepCatchDmLastTs.coerceAtLeast(0L)
        m.dmIgnoreGroupCount = m.dmIgnoreGroupCount.coerceAtLeast(0)
        m.sleepCatchDmLastText = m.sleepCatchDmLastText.trim().take(120)
        m.sleepCatchDmText = m.sleepCatchDmText.trim().take(80)
        m.lastGoodnightStyle = when (m.lastGoodnightStyle.trim()) {
            "goodnight", "sleep" -> m.lastGoodnightStyle.trim()
            else -> ""
        }
        m.sleepCatchDmStyle = when (m.sleepCatchDmStyle.trim()) {
            "goodnight", "sleep" -> m.sleepCatchDmStyle.trim()
            else -> ""
        }
        val clean = mutableMapOf<String, Long>()
        for ((k, v) in m.cooldowns) {
            if (v > 0 && k.isNotBlank()) clean[k.take(40)] = v
        }
        m.cooldowns = clean
        return m
    }

    /**
     * 修剪怀疑起因：只留 48 小时内、写清 why 的记录，按时间排序后取最近 4 条。
     */
    fun pruneDoubtLog(rows: List<DoubtRow>?, now: Long = nowSec()): List<DoubtRow> {
        val keepSec = (DOUBT_LOG_KEEP_HOURS * 3600.0).toLong()
        val out = mutableListOf<DoubtRow>()
        for (row in rows ?: emptyList()) {
            if (row.ts <= 0 || now - row.ts > keepSec) continue
            val kind = if (row.kind in VALID_KINDS) row.kind else KIND_CATCH
            val why = row.why.trim().take(48)
            if (why.isEmpty()) continue
            out += DoubtRow(
                ts = row.ts,
                kind = kind,
                code = row.code.take(32),
                d = round1(row.d),
                why = why,
                isPrivate = row.isPrivate
            )
        }
        return out.sortedBy { it.ts }.takeLast(DOUBT_LOG_CAP)
    }

    fun dominantKind(rows: List<DoubtRow>?, now: Long = nowSec()): String {
        val clean = pruneDoubtLog(rows, now)
        return clean.lastOrNull()?.kind ?: KIND_CATCH
    }

    fun dominantCode(rows: List<DoubtRow>?, now: Long = nowSec()): String {
        val clean = pruneDoubtLog(rows, now)
        return clean.lastOrNull()?.code ?: ""
    }

    fun moodCnForKind(kind: String, level: Int = 1, code: String = ""): String {
        val k = if (kind in VALID_KINDS) kind else KIND_CATCH
        if (level >= 2) return KIND_MOOD_HIGH_CN[k] ?: "不太相信"
        val c = code.trim()
        if (c.isNotEmpty()) CODE_MOOD_CN[c]?.let { return it }
        return KIND_MOOD_CN[k] ?: "有点怀疑"
    }

    fun moodForDoubt(
        value: Double,
        rows: List<DoubtRow>?,
        mode: String = "calm",
        now: Long = nowSec()
    ): String {
        if (isDoubtSuppressed(mode)) return ""
        val level = doubtLevel(value)
        if (level <= 0) return ""
        val kind = dominantKind(rows, now)
        val code = dominantCode(rows, now)
        return moodCnForKind(kind, level, code)
    }

    fun decayDoubt(value: Double, n: Int = 1): Double {
        val cur = clampDoubt(value)
        if (cur <= 0.0) return 0.0
        val steps = max(1, n)
        val nxt = cur * (1.0 - DOUBT_DECAY_RATE).pow(steps)
        return if (nxt < 1.0) 0.0 else round2(nxt)
    }

    /** 累加怀疑值并记一条客观起因；命中冷却时不重复叠加 */
    fun addDoubt(
        curValue: Double,
        log: List<DoubtRow>?,
        meta: DoubtMeta,
        delta: Double,
        kind: String,
        code: String,
        why: String,
        now: Long = nowSec(),
        isPrivate: Boolean = false,
        cooldownSec: Long = 0L,
        cooldownKey: String = ""
    ): DoubtChange {
        val cur = clampDoubt(curValue)
        var rows = pruneDoubtLog(log, now)
        if (delta <= 0.0) return DoubtChange(cur, rows, false)

        val cds = meta.cooldowns
        // 清理超过 24 小时的旧冷却键，防止状态膨胀
        for (ck in cds.keys.toList()) {
            val ts = cds[ck] ?: 0L
            if (ts <= 0L || now - ts > 24 * 3600L) cds.remove(ck)
        }

        val cdKey = (if (cooldownKey.isNotBlank()) cooldownKey else code).trim().take(40)
        if (cooldownSec > 0 && cdKey.isNotEmpty()) {
            val last = cds[cdKey] ?: 0L
            if (last > 0 && now - last < cooldownSec) return DoubtChange(cur, rows, false)
            cds[cdKey] = now
        }

        val k = if (kind in VALID_KINDS) kind else KIND_CATCH
        val reason = why.trim().take(48)
        val nxt = round2(clampDoubt(cur + delta))
        if (reason.isNotEmpty()) {
            rows = (rows + DoubtRow(
                ts = now,
                kind = k,
                code = code.take(32),
                d = round1(delta),
                why = reason,
                isPrivate = isPrivate
            )).takeLast(DOUBT_LOG_CAP)
        }
        return DoubtChange(nxt, rows, true)
    }

    /** 按真诚解释 / 道歉 / 哄 / 兑现约定等正向动作消解怀疑值 */
    fun relieveDoubt(
        curValue: Double,
        log: List<DoubtRow>?,
        amount: Double,
        now: Long = nowSec(),
        dropCodes: List<String> = emptyList()
    ): DoubtRelief {
        val cur = clampDoubt(curValue)
        var rows = pruneDoubtLog(log, now)
        val dec = max(0.0, amount)
        if (cur <= 0.0 || dec <= 0.0) return DoubtRelief(cur, rows, 0.0)
        val nxt = cur - dec
        if (nxt < 1.0) return DoubtRelief(0.0, emptyList(), round2(cur))
        val rounded = round2(nxt)
        if (dropCodes.isNotEmpty()) {
            val kept = rows.filter { it.code !in dropCodes }
            // 只有还剩别的起因时才剔除，避免「还有怀疑值却说不出来由、风味退回 catch」
            if (kept.isNotEmpty()) rows = kept
        }
        return DoubtRelief(rounded, rows, round2(cur - rounded))
    }

    fun hasActiveCode(
        rows: List<DoubtRow>?,
        code: String,
        now: Long = nowSec(),
        maxAgeHours: Double = 6.0
    ): Boolean {
        val maxSec = (max(0.0, maxAgeHours) * 3600.0).toLong()
        return pruneDoubtLog(rows, now).any { it.code == code && now - it.ts <= maxSec }
    }

    /** 返回指定 code 最近一条未过期的怀疑起因，无则返回 null */
    fun latestCodeRow(
        rows: List<DoubtRow>?,
        code: String,
        now: Long = nowSec(),
        maxAgeHours: Double = DOUBT_LOG_KEEP_HOURS
    ): DoubtRow? {
        val maxSec = (max(0.0, maxAgeHours) * 3600.0).toLong()
        return pruneDoubtLog(rows, now)
            .asReversed()
            .firstOrNull { it.code == code && now - it.ts <= maxSec }
    }

    fun pruneGuardedMembers(
        book: Map<String, GuardedMember>?,
        now: Long = nowSec()
    ): Map<String, GuardedMember> {
        if (book.isNullOrEmpty()) return emptyMap()
        val items = mutableListOf<Pair<String, GuardedMember>>()
        for ((k, v) in book) {
            val key = k.trim()
            if (key.isEmpty() || key == "owner") continue
            if (v.until <= now) continue
            items += key to GuardedMember(
                label = v.label.trim().take(20).ifEmpty { "这个人" },
                ts = if (v.ts > 0) v.ts else now,
                until = v.until,
                why = v.why.trim().take(40).ifEmpty { "之前刚把你惹生气过" }
            )
        }
        val out = linkedMapOf<String, GuardedMember>()
        for ((k, v) in items.sortedBy { it.second.ts }.takeLast(MEMBER_GUARD_CAP)) out[k] = v
        return out
    }

    /** 群友把她惹生气消气后，对其个人记 24 小时定向戒心（绝不迁怒鱼主） */
    fun noteGuardedMember(
        book: Map<String, GuardedMember>?,
        key: String,
        label: String,
        now: Long = nowSec(),
        hours: Double = MEMBER_GUARD_HOURS
    ): Map<String, GuardedMember> {
        val clean = pruneGuardedMembers(book, now).toMutableMap()
        val k = key.trim()
        if (k.isEmpty() || k == "owner") return clean
        clean[k] = GuardedMember(
            label = label.trim().take(20).ifEmpty { "这个人" },
            ts = now,
            until = now + (max(1.0, hours) * 3600.0).toLong(),
            why = "之前刚把你惹生气过，还没完全放防备"
        )
        return pruneGuardedMembers(clean, now)
    }

    fun clearGuardedMember(
        book: Map<String, GuardedMember>?,
        key: String,
        now: Long = nowSec()
    ): GuardClear {
        val clean = pruneGuardedMembers(book, now).toMutableMap()
        val k = key.trim()
        if (k.isEmpty() || !clean.containsKey(k)) return GuardClear(clean, false)
        clean.remove(k)
        return GuardClear(clean, true)
    }

    /** 提炼最近 1–2 条起因；群聊场景自动脱敏私聊小约定原文，防隐私外溢 */
    fun formatReasons(
        rows: List<DoubtRow>?,
        now: Long = nowSec(),
        isGroup: Boolean = false,
        limit: Int = 2
    ): String {
        val clean = pruneDoubtLog(rows, now)
        if (clean.isEmpty()) return ""
        val picked = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (row in clean.asReversed()) {
            var why = row.why.trim()
            if (why.isEmpty()) continue
            if (isGroup && row.isPrivate) {
                if (row.code in listOf("promise_expired", "promise_deferred")) {
                    why = "之前答应的事一直没下文"
                } else {
                    continue
                }
            }
            if (!seen.add(why)) continue
            picked += why
            if (picked.size >= max(1, limit)) break
        }
        return picked.joinToString("；")
    }

    /** 生成注入给模型的怀疑提示行；被压制或未达门槛时返回全空 */
    fun buildDoubtInjection(
        value: Double,
        log: List<DoubtRow>?,
        mode: String = "calm",
        isGroup: Boolean = false,
        now: Long = nowSec(),
        adapt: (String) -> String = { it }
    ): DoubtInjection {
        if (isDoubtSuppressed(mode)) return DoubtInjection(0, "", "", "")
        val level = doubtLevel(value)
        if (level <= 0) return DoubtInjection(0, "", "", "")
        val kind = dominantKind(log, now)
        val code = dominantCode(log, now)
        val reasons = formatReasons(log, now = now, isGroup = isGroup, limit = 2)
        val causePart = if (reasons.isNotEmpty()) "（起因：$reasons）" else ""
        val sig = "$level:$kind:$code:${reasons.take(16)}"

        val head: String
        val tail: String
        if (kind == KIND_CATCH) {
            if (code == "goodnight_group") {
                if (level >= 2) {
                    head = adapt("已经抓到他言行不一、现在很不太信他的说辞")
                    tail = adapt(
                        "别轻易被一句甜话糊弄过去，可以顺着你的脾气带点小刺、轻酸、拆台或直接追问他是不是根本没睡；" +
                            "只围绕真实起因，别编造没发生过的事、别骂人或威胁，他认真解释清楚了就愿意给台阶软下来。"
                    )
                } else {
                    head = adapt("已经抓到他言行不一，对这套说辞不太买账")
                    tail = adapt(
                        "可以顺着你的脾气轻酸、拆台或直接戳穿问他是不是根本没睡；" +
                            "只围绕真实起因，别编造没发生过的事，他认真说清楚就顺势松口，别死咬不放。"
                    )
                }
            } else if (level >= 2) {
                head = adapt("现在不太信他的说辞")
                tail = adapt(
                    "别轻易被一句甜话糊弄过去，可以顺着你的脾气带点小刺、轻酸、拆台或直接追问要个说法；" +
                        "只围绕真实起因，别编造没发生过的事、别骂人或威胁，他认真解释清楚或兑现了就愿意给台阶软下来。"
                )
            } else {
                head = adapt("心里有点怀疑")
                tail = adapt(
                    "可以顺着你的脾气轻戳一句、拆个台或带点小酸地问问他怎么回事；" +
                        "只围绕真实起因，别编造没发生过的事，他认真说清楚就顺势松口，别死咬不放。"
                )
            }
        } else if (kind == KIND_INSECURE) {
            if (level >= 2) {
                head = adapt("现在有点没安全感、心里一直在多想")
                tail = adapt(
                    "可以顺着你的脾气带点酸意、试探或直接问他是不是没那么在意你了，别装完全没事；" +
                        "只围绕真实起因，别编造没发生过的事、别骂人或威胁，他认真安抚或把话说清就愿意收住、给台阶下。"
                )
            } else {
                head = adapt("心里有点打鼓、泛着点小醋")
                tail = adapt(
                    "可以顺着你的脾气带点小酸意或轻声试探他还在不在意你；" +
                        "只围绕真实起因，别编造没发生过的事，他好好解释或陪你聊几句就会明显踏实下来。"
                )
            }
        } else {
            if (level >= 2) {
                head = adapt("现在防备心比较重、不太敢轻易相信")
                tail = adapt(
                    "话留三分，可以冷一点或直接点出你还没完全信他；" +
                        "只围绕真实起因，别编造没发生过的事、别骂人或威胁，他真把话说清、态度稳下来再慢慢回暖。"
                )
            } else {
                head = adapt("心里还留着一点戒心")
                tail = adapt(
                    "可以正常说话但慢半拍才信，没那么容易被一句敷衍甜话带过去；" +
                        "他态度真诚、把话说清楚后就慢慢放下防备。"
                )
            }
        }
        return DoubtInjection(level, kind, sig, "$head$causePart。$tail")
    }

    /** 群友模式：对近期惹她生过气的特定群友注入定向轻戒心 */
    fun buildMemberGuardInjection(
        book: Map<String, GuardedMember>?,
        speakerKey: String,
        mode: String = "calm",
        now: Long = nowSec()
    ): GuardInjection {
        if (isDoubtSuppressed(mode)) return GuardInjection("", "")
        val k = speakerKey.trim()
        if (k.isEmpty() || k == "owner") return GuardInjection("", "")
        val row = pruneGuardedMembers(book, now)[k] ?: return GuardInjection("", "")
        val who = row.label.ifEmpty { "这个人" }
        val sig = "mg:$k"
        val line = "对眼前这个人（$who）还留着一点戒心（${row.why.ifEmpty { "之前刚把你惹生气过" }}）。" +
            "可以正常回话，但别太热情、话留三分；对方态度真诚或认真道歉了再慢慢松口，" +
            "绝别把这份戒心迁怒到鱼主或其他无关的人身上。"
        return GuardInjection(sig, line)
    }

    /** 较重怀疑（>=55）时的主动开口方向：直奔当下犯嘀咕的事，不拿日常寒暄冲淡 */
    fun buildProactiveDirection(
        kind: String,
        log: List<DoubtRow>?,
        part: String = "",
        ownerAwake: Boolean = false,
        now: Long = nowSec(),
        adapt: (String) -> String = { it }
    ): String {
        val reasons = formatReasons(log, now = now, isGroup = false, limit = 2)
        val cause = if (reasons.isNotEmpty()) "（起因：$reasons）" else ""
        // 只在晚安抓包是当前主导起因时才把开口钉在这件事上（与 buildDoubtInjection 同口径）
        val sleepCatch = kind == KIND_CATCH && dominantCode(log, now) == "goodnight_group"
        val gnRow = if (sleepCatch) latestCodeRow(log, "goodnight_group", now = now) else null
        val sleepPhrase = if (gnRow != null && "说要去睡" in gnRow.why) "刚说要去睡" else "刚道晚安"

        val head: String
        val body: String
        if (kind == KIND_CATCH) {
            if (sleepCatch) {
                head = adapt("你已经抓到他${sleepPhrase}又在群里冒泡")
                body = adapt(
                    "，对这套说辞不太买账，忍不住先开口戳他一下。" +
                        "顺着你的脾气轻酸、拆台或直接问问他是不是根本没睡，别拿「吃饭没 / 今天怎么样」这类日常寒暄敷衍过去"
                )
            } else {
                head = adapt("你心里对他的说辞很不太相信")
                body = adapt(
                    "，忍不住先开口戳他一下。" +
                        "顺着你的脾气轻酸、拆台或直接问问他到底怎么回事，别拿「吃饭没 / 今天怎么样」这类日常寒暄敷衍过去"
                )
            }
        } else if (kind == KIND_INSECURE) {
            head = adapt("你心里有点打鼓、泛着小醋")
            body = adapt(
                "，忍不住先开口试探一下。" +
                    "顺着你的脾气带点酸意或直接问问他是不是没那么想理你了，别硬绕去说日常寒暄"
            )
        } else {
            head = adapt("你心里还留着戒心")
            body = adapt(
                "，犹豫了一下还是先发了一句。" +
                    "语气可以淡一点、话留三分，把心里没放下的那点轻轻点出来，别装作完全没事"
            )
        }
        val tail = when {
            sleepCatch -> adapt("这次就是冲着他${sleepPhrase}又在群里冒泡的事去的，可以自然提起「不是说睡了吗」之类的话；别编造记录里没有的其他细节。")
            ownerAwake -> adapt("他刚说过话、人是醒着的，别提睡觉，直接围绕这件事开口；只说真实起因，别编造没发生过的事。")
            else -> adapt("只围绕真实起因说一两句，别编造没发生过的事，也别用「忙不忙」开场。")
        }
        val whenPart = if (part.isNotBlank()) "现在是$part，" else ""
        return "$head$cause$body。$whenPart${tail}不骂人、不威胁，一句话点到为止。"
    }

    /** 宿主注入用的快捷入口：直接给当前状态的怀疑提示行（群聊调用时传 isGroup=true 做脱敏） */
    fun currentHint(state: EmotionState, isGroup: Boolean = false, now: Long = nowSec()): String =
        buildDoubtInjection(
            value = state.doubt,
            log = state.doubtLog,
            mode = state.mode,
            isGroup = isGroup,
            now = now
        ).line

    fun eventLabel(code: String, why: String = ""): String {
        val c = code.trim()
        val w = why.trim()
        if (c == "goodnight_group" && "说要去睡" in w) return "说睡抓包"
        CODE_EVENT_CN[c]?.let { return it }
        return if (w.isNotEmpty()) "犯嘀咕（${w.take(8)}）" else "犯嘀咕"
    }

    fun fallbackProactiveLines(kind: String): List<String> =
        FALLBACK_PROACTIVE[kind] ?: FALLBACK_PROACTIVE.getValue(KIND_CATCH)

    /**
     * 一轮对话结束时更新怀疑。只吃客观信号：晚安后群里冒泡、晾私聊聊群、敷衍哄、
     * 连夸、约定推脱/过期、刚哄好又凶；对方真诚解释/道歉/哄或及时回私聊则消解。
     */
    fun turn(
        doubt: Double,
        log: List<DoubtRow>?,
        meta: DoubtMeta,
        inputs: DoubtInputs,
        guarded: Map<String, GuardedMember> = emptyMap(),
        adapt: (String) -> String = { it }
    ): DoubtResult {
        val now = if (inputs.now > 0L) inputs.now else nowSec()
        val mode = inputs.mode
        val prevLevel = doubtLevel(doubt)
        var cur = clampDoubt(doubt)
        var rows = pruneDoubtLog(log, now)
        val m = sanitizeMeta(meta)
        var book = pruneGuardedMembers(guarded, now)
        val applied = mutableListOf<String>()
        val penalties = mutableListOf<String>()

        // 群友模式里的非鱼主：绝不碰鱼主全局怀疑值，只维护其个人定向戒心
        if (inputs.isMember) {
            val key = inputs.speakerKey.trim()
            if (key.isNotEmpty()) {
                val negOrFake = inputs.fakeComfort || inputs.negativeEvent
                if (negOrFake && book.containsKey(key)) {
                    book = noteGuardedMember(book, key, inputs.speakerLabel, now = now)
                } else if (!negOrFake && !inputs.justGuarded &&
                    (inputs.apology || inputs.explain || inputs.comfort)
                ) {
                    book = clearGuardedMember(book, key, now = now).book
                }
            }
            return buildResult(
                cur, prevLevel, rows, m, book, mode, now, inputs, applied, penalties, adapt
            )
        }

        fun apply(change: DoubtChange, code: String) {
            cur = change.doubt
            rows = change.log
            if (change.applied) applied += code
        }

        // 小约定：过期未兑现 / 被明确推脱 → 轻度怀疑（私聊起因，群里注入时脱敏）
        if (inputs.promiseExpired.isNotBlank()) {
            val txt = inputs.promiseExpired.trim().take(16)
            apply(
                addDoubt(
                    cur, rows, m, 26.0, KIND_CATCH, "promise_expired",
                    "说好的「$txt」放过期了也没兑现", now = now, isPrivate = true
                ),
                "promise_expired"
            )
        }
        if (inputs.promiseDeferred.isNotBlank()) {
            val txt = inputs.promiseDeferred.trim().take(16)
            apply(
                addDoubt(
                    cur, rows, m, 26.0, KIND_CATCH, "promise_deferred",
                    "说好的「$txt」又被推脱了", now = now, isPrivate = true,
                    cooldownSec = 6 * 3600L, cooldownKey = "pdef:${txt.take(12)}"
                ),
                "promise_deferred"
            )
        }

        if (inputs.isGroup) {
            // 1) 晚安抓包：私聊道晚安 5 分钟～4 小时内，未先回私聊却在群里冒泡
            val lastGn = m.lastGoodnightTs
            if (lastGn > 0L && lastGn != m.goodnightCaughtTs &&
                (now - lastGn) in GOODNIGHT_CATCH_MIN_SEC..GOODNIGHT_CATCH_MAX_SEC &&
                inputs.lastPrivateMsgTs <= lastGn + 60L
            ) {
                val style = if (m.lastGoodnightStyle == "sleep") "sleep" else "goodnight"
                val why = if (style == "sleep") {
                    "刚在私聊说要去睡，转头又在群里冒泡"
                } else {
                    "刚在私聊道过晚安，转头又在群里冒泡"
                }
                apply(
                    addDoubt(
                        cur, rows, m, 30.0, KIND_CATCH, "goodnight_group",
                        why, now = now, isPrivate = false
                    ),
                    "goodnight_group"
                )
                m.goodnightCaughtTs = lastGn
            }
            // 2) 晾私聊聊群：主动私聊等回话 ≥30 分钟未回，却在群里连聊 ≥2 句
            val lastP = inputs.lastProactiveTs
            if (inputs.awaitingReply && m.proactiveDm && lastP > 0L &&
                now - lastP >= DM_IGNORE_MIN_SEC && lastP != m.dmIgnoreCaughtTs
            ) {
                val cnt = m.dmIgnoreGroupCount + 1
                m.dmIgnoreGroupCount = cnt
                if (cnt >= DM_IGNORE_GROUP_MIN_MSGS) {
                    apply(
                        addDoubt(
                            cur, rows, m, 30.0, KIND_INSECURE, "dm_ignore_group",
                            "私聊还等着回话，在群里倒是连聊了好几句",
                            now = now, isPrivate = false
                        ),
                        "dm_ignore_group"
                    )
                    m.dmIgnoreCaughtTs = lastP
                }
            }
        } else {
            m.dmIgnoreGroupCount = 0
            if (inputs.isGoodnight) {
                m.lastGoodnightTs = now
                m.lastGoodnightStyle = if (inputs.goodnightStyle == "sleep") "sleep" else "goodnight"
            }
        }

        // 3) 吵后反复横跳：刚哄好回日常 12 小时内又挨中/重责或敷衍
        val lastRec = m.lastCalmRecoverTs
        var whiplash = false
        if (lastRec > 0L && now - lastRec <= WHIPLASH_WINDOW_SEC &&
            (inputs.fakeComfort || inputs.blameMidOrHard)
        ) {
            val why = if (inputs.blameMidOrHard) {
                "前脚刚哄好没多久，转头又凶过来"
            } else {
                "前脚刚哄好没多久，转头又拿敷衍话打发"
            }
            val change = addDoubt(
                cur, rows, m, 30.0, KIND_GUARDED, "whiplash", why,
                now = now, cooldownSec = 2 * 3600L
            )
            apply(change, "whiplash")
            whiplash = change.applied
        }

        // 4) 敷衍哄 / 心结叠敷衍 / 连夸敷衍（同轮已触发反复横跳时不再重复叠敷衍）
        if (inputs.fakeComfort && !whiplash) {
            if (inputs.mindKnot) {
                apply(
                    addDoubt(
                        cur, rows, m, 32.0, KIND_GUARDED, "mind_knot_fake",
                        "旧账还没消呢，又拿敷衍话打发", now = now
                    ),
                    "mind_knot_fake"
                )
            } else {
                apply(
                    addDoubt(
                        cur, rows, m, 22.0, KIND_CATCH, "fake_comfort",
                        "敷衍着糊弄过去，听着不太走心", now = now
                    ),
                    "fake_comfort"
                )
            }
        }
        if (inputs.praiseBored) {
            apply(
                addDoubt(
                    cur, rows, m, 20.0, KIND_CATCH, "praise_bored",
                    "短时间连着夸，听着有点敷衍", now = now, cooldownSec = 15 * 60L
                ),
                "praise_bored"
            )
        }

        // 5) 正向消解：本轮无负面/敷衍、且本轮没有新添怀疑才生效
        val hasNegOrFake = inputs.negativeEvent || inputs.fakeComfort
        if (!hasNegOrFake && applied.isEmpty() && cur > 0.0) {
            if (!inputs.isGroup && inputs.wasAwaiting) {
                val dom = dominantKind(rows, now)
                val drop: Double
                val codes: List<String>
                if (inputs.replyFast) {
                    drop = if (dom == KIND_INSECURE) 28.0 else 12.0
                    codes = listOf("dm_ignore_group", "silent_6h", "silent_24h")
                } else {
                    drop = if (dom == KIND_INSECURE) 18.0 else 8.0
                    codes = listOf("dm_ignore_group")
                }
                val r = relieveDoubt(cur, rows, drop, now = now, dropCodes = codes)
                cur = r.doubt
                rows = r.log
            }
            if (cur > 0.0) {
                val dom = dominantKind(rows, now)
                val gnRow = if (!inputs.isGroup) {
                    latestCodeRow(rows, "goodnight_group", now = now, maxAgeHours = 24.0)
                } else {
                    null
                }
                val hasGn = gnRow != null
                val gnDrop = if (hasGn) listOf("goodnight_group") else emptyList()
                val gnAge = if (gnRow != null) max(0L, now - gnRow.ts) else 0L
                when {
                    inputs.explain -> {
                        val r = relieveDoubt(
                            cur, rows, if (dom == KIND_GUARDED) 28.0 else 32.0,
                            now = now, dropCodes = gnDrop
                        )
                        cur = r.doubt; rows = r.log
                    }
                    inputs.apology -> {
                        val r = relieveDoubt(
                            cur, rows, if (dom == KIND_GUARDED) 20.0 else 24.0,
                            now = now, dropCodes = gnDrop
                        )
                        cur = r.doubt; rows = r.log
                    }
                    inputs.comfort -> {
                        val amount = if (hasGn && dom != KIND_GUARDED) {
                            if (inputs.isWakeUp) 30.0 else 26.0
                        } else if (dom == KIND_GUARDED) {
                            10.0
                        } else {
                            18.0
                        }
                        val r = relieveDoubt(
                            cur, rows, amount,
                            now = now,
                            dropCodes = if (hasGn && dom != KIND_GUARDED) gnDrop else emptyList()
                        )
                        cur = r.doubt; rows = r.log
                    }
                    hasGn && dom != KIND_GUARDED && inputs.isWakeUp -> {
                        val r = if (gnAge >= 30 * 60L) {
                            relieveDoubt(cur, rows, 28.0, now = now, dropCodes = gnDrop)
                        } else {
                            relieveDoubt(cur, rows, 18.0, now = now)
                        }
                        cur = r.doubt; rows = r.log
                    }
                }
            }
        }
        return buildResult(
            cur, prevLevel, rows, m, book, mode, now, inputs, applied, penalties, adapt
        )
    }

    /**
     * 心跳：先按跳数自然衰减、清过期起因与群友防备，再结算本跳的长沉默起因。
     * 顺序不能反，否则 silent_24h 的 +26 会被同一跳立刻衰减到 25 线以下。
     */
    fun heartbeat(
        doubt: Double,
        log: List<DoubtRow>?,
        meta: DoubtMeta,
        inputs: DoubtInputs,
        guarded: Map<String, GuardedMember> = emptyMap(),
        ticks: Int = 1,
        adapt: (String) -> String = { it }
    ): DoubtResult {
        val now = if (inputs.now > 0L) inputs.now else nowSec()
        val mode = inputs.mode
        val prevLevel = doubtLevel(doubt)
        var cur = decayDoubt(doubt, ticks)
        var rows: List<DoubtRow> = if (cur <= 0.0) emptyList() else pruneDoubtLog(log, now)
        val m = sanitizeMeta(meta)
        val book = pruneGuardedMembers(guarded, now)
        val applied = mutableListOf<String>()
        val penalties = mutableListOf<String>()

        if (inputs.awaitingReply && inputs.silentHours >= 6.0 && !inputs.penalized6h &&
            (inputs.attachment >= 55.0 || inputs.reflection >= 60.0)
        ) {
            val change = addDoubt(
                cur, rows, m, 18.0, KIND_INSECURE, "silent_6h",
                "主动开口后 6 小时没回，心里有点打鼓", now = now
            )
            cur = change.doubt
            rows = change.log
            if (change.applied) {
                applied += "silent_6h"
                penalties += "silent_6h"
            }
        }
        if (inputs.awaitingReply && inputs.silentHours >= 24.0 && !inputs.penalized24h &&
            inputs.attachment >= 50.0
        ) {
            val change = addDoubt(
                cur, rows, m, 26.0, KIND_INSECURE, "silent_24h",
                "整整一天没回消息，忍不住胡思乱想", now = now
            )
            cur = change.doubt
            rows = change.log
            if (change.applied) {
                applied += "silent_24h"
                penalties += "silent_24h"
            }
        }
        return buildResult(
            cur, prevLevel, rows, m, book, mode, now, inputs, applied, penalties, adapt
        )
    }

    private fun buildResult(
        doubt: Double,
        prevLevel: Int,
        rows: List<DoubtRow>,
        meta: DoubtMeta,
        book: Map<String, GuardedMember>,
        mode: String,
        now: Long,
        inputs: DoubtInputs,
        applied: List<String>,
        penalties: List<String>,
        adapt: (String) -> String
    ): DoubtResult {
        val level = doubtLevel(doubt)
        var kind = dominantKind(rows, now)
        val code = dominantCode(rows, now)
        val reasons = formatReasons(rows, now = now, isGroup = inputs.isGroup, limit = 2)
        val mood = moodForDoubt(doubt, rows, mode = mode, now = now)
        val injection: String
        if (inputs.isMember) {
            val gi = buildMemberGuardInjection(book, inputs.speakerKey, mode = mode, now = now)
            injection = gi.line
            if (gi.line.isNotEmpty()) kind = KIND_GUARDED
        } else {
            injection = buildDoubtInjection(
                doubt, rows, mode = mode, isGroup = inputs.isGroup, now = now,
                adapt = adapt
            ).line
        }
        return DoubtResult(
            doubt = doubt,
            level = level,
            prevLevel = prevLevel,
            kind = kind,
            code = code,
            mood = mood,
            reasons = reasons,
            injection = injection,
            crossed = level != prevLevel,
            levelUp = level > prevLevel,
            log = rows,
            meta = meta,
            guardedMembers = book,
            newPenalties = penalties,
            appliedCodes = applied
        )
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0
}
