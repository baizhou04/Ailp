package com.chayu.plugin.fishheart

import com.chayu.plugin.api.PluginConfig

/**
 * 插件配置的读取入口。键名与 package.json 里 chayu.settings 的 key 一一对应，
 * 默认值取自原插件 _conf_schema.json。
 */
class FishHeartSettings(private val config: PluginConfig) {

    val enabled: Boolean get() = config.getBoolean("enabled", true)

    val fishGender: String get() = config.getString("identity_fish_gender", "female")

    val ownerGender: String get() = config.getString("identity_owner_gender", "male")

    val ownerIds: List<String>
        get() = config.getStringList("perception_owner_ids").map { it.trim() }.filter { it.isNotEmpty() }

    val praiseSoft: Boolean get() = config.getBoolean("perception_praise_soft", true)

    val praiseFatigue: Boolean get() = config.getBoolean("perception_praise_fatigue", true)

    val blameJudge: Boolean get() = config.getBoolean("perception_blame_judge", false)

    val proactiveEnabled: Boolean get() = config.getBoolean("proactive_enabled", true)

    val proactiveCooldownHours: Double get() = num("proactive_cooldown_hours", 6.0)

    val proactiveDailyLimit: Int get() = num("proactive_daily_limit", 3.0).toInt()

    val proactiveMinIdleMinutes: Int get() = num("proactive_min_idle_minutes", 30.0).toInt()

    val proactiveScheduleMode: String get() = config.getString("proactive_schedule_mode", "anytime")

    val proactiveWindowStart: String get() = config.getString("proactive_window_start", "09:00")

    val proactiveWindowEnd: String get() = config.getString("proactive_window_end", "23:00")

    val proactiveCatchUp: Boolean get() = config.getBoolean("proactive_catch_up_on_start", true)

    val chatCheckinEnabled: Boolean get() = config.getBoolean("proactive_chat_checkin_enabled", true)

    val chatCheckinMinMinutes: Int get() = num("proactive_chat_checkin_min_minutes", 5.0).toInt()

    val chatCheckinMaxMinutes: Int get() = num("proactive_chat_checkin_max_minutes", 30.0).toInt()

    val chatCheckinDailyLimit: Int get() = num("proactive_chat_checkin_daily_limit", 2.0).toInt()

    val topicVariety: Boolean get() = config.getBoolean("proactive_topic_variety", true)

    val missDailyMax: Int get() = num("proactive_miss_daily_max", 1.0).toInt()

    val allowCompany: Boolean get() = config.getBoolean("proactive_company", true)

    val allowDeep: Boolean get() = config.getBoolean("proactive_deep", true)

    val segmentReply: Boolean get() = config.getBoolean("proactive_segment_reply", true)

    val sleepEnabled: Boolean get() = config.getBoolean("sleep_enabled", true)

    val timezone: String get() = config.getString("sleep_timezone", "Asia/Shanghai")

    val bedtime: String get() = config.getString("sleep_bedtime", "23:30")

    val wake: String get() = config.getString("sleep_wake", "07:30")

    val goodnightEnabled: Boolean get() = config.getBoolean("sleep_goodnight_enabled", true)

    val dreamEnabled: Boolean get() = config.getBoolean("sleep_dream_enabled", true)

    val dreamChance: Double get() = num("sleep_dream_chance", 0.35)

    val dreamForgetHours: Double get() = num("sleep_dream_forget_hours", 6.0)

    val groupMode: Boolean get() = config.getBoolean("group_mode_enabled", false)

    val specialDaysEnabled: Boolean get() = config.getBoolean("special_days_enabled", true)

    val ownerBirthday: String get() = config.getString("special_days_owner_birthday", "")

    val fishBirthday: String get() = config.getString("special_days_fish_birthday", "")

    val metDate: String get() = config.getString("special_days_met_date", "")

    val shutEnabled: Boolean get() = config.getBoolean("shut_enabled", true)

    /** 每轮注入与主动开口前是否参考长期记忆 */
    val memoryRecall: Boolean get() = config.getBoolean("memory_recall", true)

    val desireEnabled: Boolean get() = config.getBoolean("desire_enabled", false)

    /** 主动消息发往哪个会话；留空时用最近一次 QQ 私聊 */
    val proactiveTargetSession: String get() = config.getString("proactive_target_umo", "").trim()

    private fun num(key: String, fallback: Double): Double {
        val raw = config.getString(key, "").trim()
        if (raw.isEmpty()) return fallback
        return raw.toDoubleOrNull() ?: fallback
    }
}
