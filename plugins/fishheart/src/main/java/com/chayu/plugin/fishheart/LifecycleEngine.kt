package com.chayu.plugin.fishheart

import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginMessage
import kotlinx.coroutines.withTimeoutOrNull
import java.util.TimeZone
import kotlin.random.Random

/**
 * 把作息、做梦、小约定、特殊日子、每日气象接进主循环。
 * 这些模块本身是纯函数，什么时候调用、调用后写回哪些字段都在这里决定。
 */
class LifecycleEngine(
    private val host: PluginHost,
    private val state: EmotionState,
    private val settings: FishHeartSettings,
    private val store: EmotionStore,
    private val random: Random = Random.Default
) {

    private var lastDay: String = SleepEngine.dayKey(now(), settings)

    private var lastAsleep: Boolean = SleepEngine.isAsleep(state, settings, now())

    private var specialDayKey: String = ""

    private var specialSnapshot: SpecialDaySnapshot? = null

    suspend fun tick(now: Long) {
        val day = SleepEngine.dayKey(now, settings)
        if (day != lastDay) {
            lastDay = day
            rollDailyVibe(day)
            state.dailyGain.clear()
            state.dailyGainDay = day
            state.proactiveDay = day
            state.proactiveCount = 0
            specialDayKey = ""
            specialSnapshot = null
        }

        val asleep = SleepEngine.isAsleep(state, settings, now)
        if (lastAsleep && !asleep) onWake(now)
        lastAsleep = asleep

        val pruned = PromiseEngine.prunePromises(state.promises, now)
        if (pruned.size != state.promises.size) {
            state.promises = pruned.toMutableList()
        }
        store.save(state)
    }

    fun onUserText(text: String, now: Long) {
        if (text.isBlank()) return
        val completed = PromiseEngine.matchCompletedPromise(text, state.promises)
        if (completed != null) {
            PromiseEngine.completePromise(state.promises, completed)
            state.recentRewards += RewardLog(kind = "promise", text = "兑现了「${completed.text}」", at = now)
            if (state.recentRewards.size > 5) {
                state.recentRewards = state.recentRewards.takeLast(5).toMutableList()
            }
            return
        }
        if (PromiseEngine.matchDeferredPromise(text, state.promises) == null) {
            val promise = PromiseEngine.extractPromise(text)
            if (promise.isNotBlank()) {
                PromiseEngine.addPromise(state.promises, promise, nowTs = now)
            }
        }
    }

    fun injectionExtras(now: Long, isGroup: Boolean = false): List<String> {
        val out = mutableListOf<String>()
        val sleep = SleepEngine.statusHint(state, settings, now)
        if (sleep.isNotBlank()) out += adapt(sleep)

        // hint 内部按 hintCount/lastHintTs 节流，避免同一个梦每条消息都注入
        if (DreamEngine.hint(state.dream, now, settings.dreamEnabled).isNotBlank()) {
            val dream = DreamEngine.buildChatInjection(
                dream = state.dream,
                nowTs = now,
                forGroup = isGroup,
                adaptFn = { adapt(it) }
            )
            if (dream.isNotBlank()) {
                out += dream
                DreamEngine.noteNaturalHint(state.dream, now)
            }
        }

        val promise = PromiseEngine.hint(
            rows = state.promises,
            nowTs = now,
            mode = state.mode,
            ownerPronoun = ownerPronoun()
        )
        if (promise.isNotBlank()) out += adapt(promise)

        val special = SpecialDays.buildInjectionLine(
            snap = specialSnapshot(now),
            hourOfDay = SleepEngine.minuteOfDay(now, settings) / 60,
            ownerPronoun = ownerPronoun()
        ).first
        if (special.isNotBlank()) out += adapt(special)

        val vibe = DailyVibe.buildVibeInjection(
            vibeKey = state.dailyVibe.key,
            mode = state.mode,
            drives = state.drives,
            speakerRole = "owner",
            ownerWoken = state.dailyVibe.ownerWoken,
            outsiderWoken = state.dailyVibe.outsiderWoken,
            wokenScope = state.dailyVibe.wokenScope
        ).second
        if (vibe.isNotBlank()) out += adapt(vibe)
        return out
    }

    fun proactiveExtras(now: Long): String {
        if (state.dream.hasDream && !state.dream.shared && state.dream.expiresTs > now) {
            val clarity = DreamEngine.dreamClarity(state.dream, now)
            return "你刚醒来不久，还记得昨晚做的梦（$clarity），可以自然提起，但只说一次。"
        }
        val snap = specialSnapshot(now)
        val today = snap.todayItems.firstOrNull()
        if (today != null) {
            return "今天是「${today.name}」，可以顺着这件事说一句。"
        }
        return ""
    }

    fun resetDaily(now: Long) {
        lastDay = SleepEngine.dayKey(now, settings)
        specialDayKey = ""
        specialSnapshot = null
    }

    private suspend fun onWake(now: Long) {
        state.sleepLastWakeTs = now
        state.dream = DreamEngine.normalizeDream(state.dream)
        if (!settings.dreamEnabled) return
        if (state.dream.hasDream && state.dream.expiresTs > now) return
        weaveDream(now)
    }

    private suspend fun weaveDream(now: Long) {
        val snapshot = DreamSnapshot(
            mode = state.mode,
            drives = state.drives.toMap(),
            blame = state.blamePressure,
            expectation = state.expectation,
            doubt = state.doubt,
            thoughts = state.thoughts.filter { it.pending }.map { it.text },
            promises = state.promises.map { it.text },
            recent = state.recent.takeLast(4).map { it.text },
            nap = false
        )
        val woken = state.prevWokenNight.owner + state.prevWokenNight.outsider
        val chance = DreamEngine.computeDreamChance(settings.dreamChance, snapshot, prevWokenTotal = woken)
        if (random.nextDouble() >= chance) return

        val tone = DreamEngine.pickDreamTone(
            snapshot = snapshot,
            prevWokenTotal = woken,
            lastTone = state.dream.lastTone,
            rng = random
        )
        val prompt = DreamEngine.buildDreamWeavePrompt(
            tone = tone,
            snapshot = snapshot,
            prevWokenTotal = woken,
            adaptFn = { adapt(it) }
        )
        val raw = withTimeoutOrNull(45_000L) {
            host.complete(
                systemPrompt = prompt,
                messages = listOf(PluginMessage(PluginMessage.ROLE_USER, "（刚睡醒）")),
                maxTokens = 220
            )
        }
        val cleaned = DreamEngine.sanitizeDreamOutput(raw.orEmpty())
        val text = if (cleaned.isBlank()) {
            DreamEngine.pickFallbackDream(tone, state.dream.text, { adapt(it) }, random)
        } else {
            cleaned
        }
        val label = DreamEngine.toneMeta(tone).label
        state.dream = state.dream.copy(
            day = SleepEngine.dayKey(now, settings),
            wakeToken = "wake_$now",
            hasDream = true,
            tone = tone,
            label = label,
            text = text,
            src = if (cleaned.isBlank()) "fallback" else "llm",
            generatedTs = now,
            expiresTs = DreamEngine.computeExpiresTs(now, now, settings.dreamForgetHours),
            shared = false,
            sharedTs = 0L,
            sharedVia = "",
            hintCount = 0,
            lastHintTs = 0L,
            effectApplied = false,
            lastTone = tone,
            lastTryTs = now,
            snapshot = snapshot.toMap(),
            snapshotDay = SleepEngine.dayKey(now, settings),
            snapshotTs = now
        )
        host.log("她醒来，织了一个「$label」的梦")
    }

    private fun rollDailyVibe(day: String) {
        val woken = state.prevWokenNight.owner + state.prevWokenNight.outsider
        val level = when {
            woken >= 5 -> "heavy"
            woken >= 3 -> "mild"
            else -> ""
        }
        val vibe = DailyVibe.pickDailyVibe(
            drives = state.drives,
            prevKey = state.dailyVibe.key,
            wokenLevel = level,
            rng = random
        )
        state.dailyVibe.day = day
        state.dailyVibe.key = vibe.key
        state.dailyVibe.ownerWoken = state.prevWokenNight.owner
        state.dailyVibe.outsiderWoken = state.prevWokenNight.outsider
        state.dailyVibe.wokenScope = "night"
    }

    private fun specialSnapshot(now: Long): SpecialDaySnapshot {
        val day = SleepEngine.dayKey(now, settings)
        if (specialDayKey == day) {
            specialSnapshot?.let { return it }
        }
        val snap = SpecialDays.evaluateSpecialDays(
            ownerBirthday = settings.ownerBirthday,
            fishBirthday = settings.fishBirthday,
            metDate = settings.metDate,
            today = SpecialDays.today(now, zone())
        )
        specialDayKey = day
        specialSnapshot = snap
        return snap
    }

    private fun adapt(text: String): String =
        PronounAdapter.adaptPrompt(text, settings.fishGender, settings.ownerGender)

    private fun ownerPronoun(): String = when (settings.ownerGender) {
        "female" -> "她"
        "male" -> "他"
        else -> "TA"
    }

    private fun zone(): TimeZone =
        runCatching { TimeZone.getTimeZone(settings.timezone) }.getOrDefault(TimeZone.getDefault())

    private fun now(): Long = System.currentTimeMillis() / 1000
}
