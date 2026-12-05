package com.chayu.plugin.fishheart

import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 主动开口：由情绪驱动而不是定时打卡。读最近的真实对话再决定说什么，
 * 说得像人打字（多句拆分、条间停顿），说不出来就不说。
 */
class ProactiveEngine(
    private val host: PluginHost,
    private val state: EmotionState,
    private val engine: EmotionEngine,
    private val settings: FishHeartSettings,
    private val store: EmotionStore,
    private val lifecycle: LifecycleEngine?
) {

    private var busy = false

    fun shutdown() {
        busy = false
    }

    suspend fun tick(now: Long) {
        if (busy) return
        if (!settings.enabled || !settings.proactiveEnabled) return
        if (state.mode == EmotionConst.MODE_SHUT) return
        if (SleepEngine.isAsleep(state, settings, now)) return
        if (!withinWindow(now)) return
        if (state.lastUserMsg > 0 && now - state.lastUserMsg < settings.proactiveMinIdleMinutes * 60L) return
        if (state.lastProactive > 0 && now - state.lastProactive < (settings.proactiveCooldownHours * 3600).toLong()) return
        resetDaily(now)
        if (state.proactiveCount >= settings.proactiveDailyLimit) return

        val motive = pickMotive(now) ?: return
        busy = true
        try {
            val target = resolveTarget() ?: run {
                host.log("主动开口跳过：还没有可以发送的 QQ 会话")
                return
            }
            val text = generate(motive, now) ?: return
            send(target, text, now)
        } finally {
            busy = false
        }
    }

    private fun resetDaily(now: Long) {
        val today = SleepEngine.dayKey(now, settings)
        if (state.proactiveDay != today) {
            state.proactiveDay = today
            state.proactiveCount = 0
            state.proactiveTopics.clear()
        }
    }

    private fun withinWindow(now: Long): Boolean {
        if (settings.proactiveScheduleMode != "fixed_window") return true
        val start = parseClock(settings.proactiveWindowStart) ?: return true
        val end = parseClock(settings.proactiveWindowEnd) ?: return true
        val minute = SleepEngine.minuteOfDay(now, settings)
        return if (start <= end) minute in start..end else minute >= start || minute <= end
    }

    private fun parseClock(text: String): Int? {
        val parts = text.split(':')
        if (parts.size != 2) return null
        val hour = parts[0].trim().toIntOrNull() ?: return null
        val minute = parts[1].trim().toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour * 60 + minute
    }

    private fun pickMotive(now: Long): String? {
        val drives = state.drives
        val attachment = drives["attachment"] ?: 45.0
        val intimacy = drives["intimacy"] ?: 40.0
        val social = drives["social"] ?: 45.0
        val fatigue = drives["fatigue"] ?: 20.0
        val reflection = drives["reflection"] ?: 50.0
        if (state.mode == EmotionConst.MODE_ANGRY) {
            if (now - state.blameNoticedTs > 12 * 3600L) return "angry"
            return if (Math.random() < 0.45) "angry" else null
        }
        if (fatigue >= EmotionConst.TIRED_PROACTIVE_FROM && attachment < 70) return null
        val candidates = mutableListOf<Pair<String, Double>>()
        candidates += "longing" to (attachment - 40).coerceAtLeast(1.0) * 0.9
        candidates += "waiting" to (state.expectation / 100.0) * 40.0
        candidates += "whim" to 12.0
        candidates += "social" to (social - 45).coerceAtLeast(0.5) * 0.6
        if (settings.allowCompany && attachment >= 66 && intimacy >= 66 && state.expectation >= 30) {
            candidates += "company" to 18.0
        }
        if (settings.allowDeep && reflection >= 55 && attachment >= 55) {
            candidates += "deep" to 14.0
        }
        val total = candidates.sumOf { it.second }
        if (total <= 0.0) return null
        var roll = Math.random() * total
        for ((name, weight) in candidates) {
            roll -= weight
            if (roll <= 0.0) return name
        }
        return candidates.last().first
    }

    private fun resolveTarget(): String? {
        val configured = settings.proactiveTargetSession
        val session = when {
            configured.startsWith("qq:") -> configured
            state.lastOwnerDmUmo.startsWith("qq:user:") -> state.lastOwnerDmUmo
            else -> state.recent.lastOrNull { it.sessionKey.startsWith("qq:user:") }?.sessionKey
                ?: state.recent.lastOrNull { it.sessionKey.startsWith("qq:group:") }?.sessionKey
        } ?: return null
        return when {
            session.startsWith("qq:user:") -> "user:" + session.removePrefix("qq:user:")
            session.startsWith("qq:group:") -> "group:" + session.removePrefix("qq:group:")
            else -> null
        }
    }

    private suspend fun generate(motive: String, now: Long): String? {
        val persona = host.profile().persona
        val mood = InjectionBuilder.moodLabel(state)
        val lines = state.recent.takeLast(8).map { line ->
            val who = if (line.role == "user") "他" else "她"
            "[${clockOf(line.at)}] $who：${line.text}"
        }.joinToString("\n")
        val motiveHint = when (motive) {
            "longing" -> "你很想他，忍不住先开口；想他就直接说，不要加「突然」"
            "waiting" -> "你等了很久，想知道他还在不在；先看看他最后一句透露的状态，别问「睡了吗」「在忙吗」"
            "whim" -> "你想起一件小事，想跟他说说"
            "company" -> "你想让他陪你一会儿，可以撒个娇"
            "deep" -> "你想聊一件关于你们俩的事"
            "angry" -> "你还在生气，冷着问一句，别撒娇别讨好"
            else -> "顺着他最后一句说点什么"
        }
        val topic = pickTopic(motive)
        val extra = runCatching { lifecycle?.proactiveExtras(now) }.getOrNull().orEmpty()
        val memory = if (settings.memoryRecall) {
            val query = state.recent.lastOrNull { it.role == "user" }?.text.orEmpty()
            if (query.isBlank()) "" else runCatching { host.recall(query) }.getOrNull().orEmpty().trim()
        } else {
            ""
        }
        val system = buildString {
            append(persona)
            append("\n\n")
            append("现在你要主动给他发一条消息。")
            append(motiveHint)
            append("。话题线：$topic。")
            append("只输出你要发给他的话，不要解释、不要加引号、不要写旁白。")
            append("1 到 3 句，每句一小段。")
            append("不要编造聊天记录里没有的第一人称近况。")
            append("如果他已说要睡或在忙，不要再问他在干嘛。")
            append("\n\n最近对话：\n")
            append(lines.ifBlank { "（还没有对话）" })
            if (memory.isNotBlank()) {
                append("\n\n她记得的事（长期记忆，可当话题或背景，不要逐条复述）：\n")
                append(memory.take(900))
            }
            if (extra.isNotBlank()) append("\n\n").append(extra)
        }
        val messages = listOf(PluginMessage(PluginMessage.ROLE_USER, "（现在主动发消息）"))
        val raw = withTimeoutOrNull(GENERATE_TIMEOUT_MS) {
            host.complete(system, messages, 220)
        } ?: return null
        val text = raw.trim().trim('"', '“', '”').trim()
        if (text.isEmpty()) return null
        if (isDuplicate(text)) return null
        return text
    }

    private fun pickTopic(motive: String): String {
        val topics = mutableListOf("问他今天", "关心他", "撒个娇", "说件小事", "说你们俩", "说想你")
        if (motive == "deep") return "说你们俩"
        if (motive == "company") return "撒个娇"
        if (motive == "angry") return "把刚才的事挑明"
        if (settings.topicVariety) {
            val recent = state.proactiveTopics.takeLast(2)
            val fresh = topics.filterNot { it in recent }
            if (fresh.isNotEmpty()) return fresh.random()
        }
        return topics.random()
    }

    private fun isDuplicate(text: String): Boolean {
        val last = state.lastProactiveText
        if (last.isBlank()) return false
        if (text == last) return true
        if (text.take(4) == last.take(4)) return true
        if (text.contains("忙不忙") && last.contains("忙不忙")) return true
        return false
    }

    private suspend fun send(target: String, text: String, now: Long) {
        val parts = splitSentences(text)
        for ((index, part) in parts.withIndex()) {
            val ok = host.sendMessage("qq", target, part)
            if (!ok) {
                host.log("主动消息没有发出去（通道不可用或 QQ 拒绝）")
                return
            }
            if (index < parts.lastIndex) delay((800..3500).random().toLong())
        }
        state.lastProactive = now
        state.lastProactiveText = text
        state.proactiveCount += 1
        state.proactiveTopics = (state.proactiveTopics + text.take(12)).takeLast(6).toMutableList()
        state.awaitingReply = true
        state.recent += RecentLine(
            role = "assistant",
            text = text,
            at = now,
            sessionKey = target.replace("user:", "qq:user:").replace("group:", "qq:group:"),
            source = if (target.startsWith("group:")) "qq_group" else "qq_c2c"
        )
        if (state.recent.size > 40) state.recent = state.recent.takeLast(40).toMutableList()
        runCatching {
            host.appendChat(
                sessionKey = target.replace("user:", "qq:user:").replace("group:", "qq:group:"),
                source = if (target.startsWith("group:")) "qq_group" else "qq_c2c",
                title = if (target.startsWith("group:")) "QQ 群" else "QQ 用户",
                messages = listOf(com.chayu.plugin.api.PluginChatMessage(role = "assistant", content = text, at = now))
            )
        }
        store.save(state)
        host.log("主动开口（$text）")
    }

    private fun splitSentences(text: String): List<String> {
        if (!settings.segmentReply) return listOf(text)
        val parts = text.split(Regex("(?<=[。！？!?~～…])"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (parts.size <= 1) return listOf(text)
        return parts.take(4)
    }

    private fun clockOf(at: Long): String {
        val calendar = SleepEngine.calendarOf(at, settings)
        return "%02d:%02d".format(
            calendar.get(java.util.Calendar.HOUR_OF_DAY),
            calendar.get(java.util.Calendar.MINUTE)
        )
    }

    private companion object {
        const val GENERATE_TIMEOUT_MS = 60_000L
    }
}
