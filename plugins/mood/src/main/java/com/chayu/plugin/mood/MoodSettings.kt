package com.chayu.plugin.mood

import com.chayu.plugin.api.PluginHost

/** 设置项按 key 现读宿主配置，改完设置不用重载插件。 */
class MoodSettings(private val host: PluginHost) {

    val inject: Boolean get() = host.config.getBoolean("inject", true)

    val judge: Boolean get() = host.config.getBoolean("judge", true)

    val proactive: Boolean get() = host.config.getBoolean("proactive_enabled", true)

    val gapMinutes: Long
        get() = (host.config.getDouble("proactive_gap_hours", 3.0).coerceIn(0.5, 24.0) * 60).toLong()

    val dailyMax: Int get() = host.config.getDouble("proactive_daily_max", 3.0).toInt().coerceIn(0, 10)

    val windowStart: String get() = host.config.getString("proactive_start", "09:00")

    val windowEnd: String get() = host.config.getString("proactive_end", "23:00")

    val target: String get() = host.config.getString("proactive_target", "").trim()
}
