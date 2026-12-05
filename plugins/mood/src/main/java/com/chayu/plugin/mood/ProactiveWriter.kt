package com.chayu.plugin.mood

import com.chayu.plugin.api.PluginChatMessage
import com.chayu.plugin.api.PluginChatSource
import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginMessage
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 主动开口：只在 QQ 私聊里，满足时间窗口、冷落时长、冷却与每日上限时，
 * 读最近几句对话让宿主生成一条消息，再交给 QQ 插件发出去。
 */
class ProactiveWriter(private val host: PluginHost, private val store: MoodStore) {

    private val settings = MoodSettings(host)

    suspend fun tick() {
        if (!settings.proactive) return
        if (settings.dailyMax <= 0) return
        val now = System.currentTimeMillis()
        if (!inWindow(now)) return
        val state = store.now()
        if (state.lastUserAt > 0 && now - state.lastUserAt < settings.gapMinutes * 60_000L) return
        if (state.lastProactiveAt > 0 && now - state.lastProactiveAt < COOLDOWN_MS) return
        val day = LocalDate.now().toString()
        val sentToday = if (state.proactiveDay == day) state.proactiveCount else 0
        if (sentToday >= settings.dailyMax) return
        val sessionKey = state.privateSession.takeIf { it.startsWith(QQ_PREFIX) } ?: return
        val target = targetOf(sessionKey) ?: return
        val profile = host.profile()
        val history = host.loadChat(sessionKey, 8)
            .filter { it.content.isNotBlank() }
            .map { PluginMessage(it.role, it.content) }
        if (history.isEmpty()) return
        val text = clean(host.complete(prompt(profile.persona, state), history, MAX_TOKENS))
        if (text.isEmpty()) return
        if (!host.sendMessage("qq", target, text)) {
            host.log("主动消息没发出去：QQ 机器人未连接或目标无效")
            return
        }
        host.appendChat(
            sessionKey,
            PluginChatSource.QQ_USER,
            profile.characterName,
            listOf(
                PluginChatMessage(
                    role = PluginMessage.ROLE_ASSISTANT,
                    content = text,
                    at = now
                )
            )
        )
        store.markProactive(now)
        host.log("主动发了一句：${text.take(20)}")
    }

    private fun prompt(persona: String, state: MoodState): String = buildString {
        append(persona)
        append("\n\n【此刻心情】").append(MoodText.brief(state)).append("。")
        append("\n\n对方有一阵没说话了，你现在主动给他发一条消息。")
        append("\n只写要发出去的内容：一到两句，像平时发消息那样。")
        append("不要解释自己在主动找他，不要提 AI、插件或状态，不要用引号包裹，不要写旁白。")
    }

    private fun targetOf(sessionKey: String): String? {
        val manual = settings.target
        if (manual.isNotEmpty()) return if (manual.contains(':')) manual else "user:$manual"
        return sessionKey.removePrefix(QQ_PREFIX)
    }

    private fun inWindow(now: Long): Boolean {
        val time = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalTime()
        val start = parseTime(settings.windowStart) ?: return true
        val end = parseTime(settings.windowEnd) ?: return true
        return if (start <= end) time >= start && time < end else time >= start || time < end
    }

    private fun parseTime(raw: String): LocalTime? =
        runCatching { LocalTime.parse(raw.trim()) }.getOrNull()

    private fun clean(raw: String): String {
        var text = raw.trim()
        listOf("\"", "'", "“", "”", "「", "」").forEach { text = text.trim(it[0]) }
        listOf("她：", "我：", "阿菱：").forEach { prefix ->
            if (text.startsWith(prefix)) text = text.removePrefix(prefix).trim()
        }
        return text.replace("\n", " ").trim().take(MAX_CHARS)
    }

    private companion object {
        const val QQ_PREFIX = "qq:"
        const val MAX_TOKENS = 2048
        const val MAX_CHARS = 120
        const val COOLDOWN_MS = 90 * 60 * 1000L
    }
}
