package com.chayu.plugin.mood

import com.chayu.plugin.api.PanelItem
import com.chayu.plugin.api.PanelSection
import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginPanel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 插件详情页里的心境面板，数据由插件给、宿主渲染。 */
object MoodPanel {

    fun build(host: PluginHost, store: MoodStore): PluginPanel {
        val state = store.now()
        val settings = MoodSettings(host)
        val today = LocalDate.now().toString()
        val sentToday = if (state.proactiveDay == today) state.proactiveCount else 0
        val target = when {
            settings.target.isNotEmpty() -> settings.target
            state.privateSession.isNotEmpty() -> state.privateSession.removePrefix("qq:")
            else -> "还没有私聊记录"
        }
        return PluginPanel(
            title = "心情",
            subtitle = MoodText.brief(state),
            sections = listOf(
                PanelSection(
                    title = "此刻",
                    items = listOf(
                        PanelItem(
                            label = "心情",
                            value = MoodText.moodLabel(state.mood),
                            progress = state.mood / 100f,
                            hint = MoodText.tone(state.mood)
                        ),
                        PanelItem(
                            label = "亲近",
                            value = MoodText.bondLabel(state.bond),
                            progress = state.bond / 100f
                        ),
                        PanelItem(
                            label = "上一次变化",
                            value = state.why.ifBlank { "还没变化" },
                            hint = ago(state.changedAt)
                        )
                    )
                ),
                PanelSection(
                    title = "主动开口",
                    items = listOf(
                        PanelItem(label = "今天已发", value = "$sentToday / ${settings.dailyMax}"),
                        PanelItem(label = "上次主动", value = ago(state.lastProactiveAt)),
                        PanelItem(label = "发送对象", value = target)
                    ),
                    note = "主动消息只发 QQ 私聊；先私聊过一轮才能自动认出对象。"
                )
            )
        )
    }

    private fun ago(at: Long): String {
        if (at <= 0) return "还没"
        val minutes = (System.currentTimeMillis() - at) / 60_000
        return when {
            minutes < 1 -> "刚刚"
            minutes < 60 -> "$minutes 分钟前"
            minutes < 24 * 60 -> "${minutes / 60} 小时前"
            else -> Instant.ofEpochMilli(at)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("M月d日 HH:mm"))
        }
    }
}
