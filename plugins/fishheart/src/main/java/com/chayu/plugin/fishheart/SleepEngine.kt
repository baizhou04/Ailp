package com.chayu.plugin.fishheart

import java.util.Calendar
import java.util.TimeZone

/**
 * 作息：只做「现在是不是睡着的」与「今天算哪一天」这类判断，
 * 熬夜、早睡、午睡等状态由 EmotionState 里的字段承载。
 */
object SleepEngine {

    fun calendarOf(at: Long, settings: FishHeartSettings): Calendar {
        val zone = runCatching { TimeZone.getTimeZone(settings.timezone) }
            .getOrDefault(TimeZone.getDefault())
        return Calendar.getInstance(zone).apply { timeInMillis = at * 1000 }
    }

    fun minuteOfDay(at: Long, settings: FishHeartSettings): Int {
        val calendar = calendarOf(at, settings)
        return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
    }

    fun dayKey(at: Long, settings: FishHeartSettings): String {
        val calendar = calendarOf(at, settings)
        return "%04d-%02d-%02d".format(
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun parseClock(text: String): Int? {
        val parts = text.trim().split(':')
        if (parts.size != 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour * 60 + minute
    }

    fun isAsleep(state: EmotionState, settings: FishHeartSettings, now: Long): Boolean {
        if (!settings.sleepEnabled) return false
        val bedtime = parseClock(settings.bedtime) ?: return false
        val wake = parseClock(settings.wake) ?: return false
        var bed = bedtime
        if (state.sleepStayUp && state.sleepStayUpMinutes > 0) {
            bed += state.sleepStayUpMinutes
        }
        if (state.sleepEarlySleep && state.sleepEarlyMinutes > 0) {
            bed -= state.sleepEarlyMinutes
        }
        bed = ((bed % (24 * 60)) + 24 * 60) % (24 * 60)
        var wakeMinute = wake
        if (state.sleepEarlySleep && state.sleepEarlyWakeShift != 0) {
            wakeMinute += state.sleepEarlyWakeShift
        }
        if (state.sleepWakeShiftMinutes != 0) {
            wakeMinute += state.sleepWakeShiftMinutes
        }
        wakeMinute = ((wakeMinute % (24 * 60)) + 24 * 60) % (24 * 60)

        val minute = minuteOfDay(now, settings)
        if (bed == wakeMinute) return false
        return if (bed < wakeMinute) {
            minute >= bed && minute < wakeMinute
        } else {
            minute >= bed || minute < wakeMinute
        }
    }

    fun statusHint(state: EmotionState, settings: FishHeartSettings, now: Long): String {
        if (!settings.sleepEnabled) return ""
        if (isAsleep(state, settings, now)) {
            return "作息：她这会儿已经睡了，除非被叫醒，不要主动发消息；被吵醒时带点困意"
        }
        if (state.sleepInsomnia) {
            return "作息：她今晚有点睡不着，${state.sleepInsomniaReason.ifBlank { "心里翻来覆去" }}"
        }
        if (state.sleepEarlySleep) {
            return "作息：她今天比平时早睡，${state.sleepEarlyReason.ifBlank { "有点犯困" }}"
        }
        return ""
    }
}
