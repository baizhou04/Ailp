package com.chayu.plugin.mood

import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PromptContext
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

data class MoodState(
    val mood: Int = 50,
    val bond: Int = 60,
    val why: String = "",
    val changedAt: Long = 0L,
    val lastUserAt: Long = 0L,
    val lastProactiveAt: Long = 0L,
    val proactiveDay: String = "",
    val proactiveCount: Int = 0,
    /** 最近一次私聊的会话标识，形如 qq:user:<openid> */
    val privateSession: String = ""
)

/** 心情与亲近度：落在插件自己的数据目录里，升级插件包不清空。 */
class MoodStore(host: PluginHost) {

    private val file = File(host.dataDir(), STATE_FILE)

    private var state: MoodState = read()

    @Synchronized
    fun now(): MoodState = state

    /** 收到用户消息：记下时间，心情慢慢回落到基线，顺手记住最近私聊的会话 */
    @Synchronized
    fun onUserMessage(source: String, sessionKey: String, at: Long) {
        val drift = when {
            state.mood > BASELINE -> -1
            state.mood < BASELINE -> 1
            else -> 0
        }
        state = state.copy(
            mood = (state.mood + drift).coerceIn(0, 100),
            lastUserAt = at,
            privateSession = if (source == PromptContext.SOURCE_QQ_C2C && sessionKey.startsWith(QQ_PREFIX)) {
                sessionKey
            } else {
                state.privateSession
            }
        )
        write()
    }

    @Synchronized
    fun shift(moodDelta: Int, bondDelta: Int, why: String, at: Long) {
        if (moodDelta == 0 && bondDelta == 0) return
        state = state.copy(
            mood = (state.mood + moodDelta).coerceIn(0, 100),
            bond = (state.bond + bondDelta).coerceIn(0, 100),
            why = why.ifBlank { state.why },
            changedAt = at
        )
        write()
    }

    @Synchronized
    fun markProactive(at: Long) {
        val day = LocalDate.now().toString()
        state = state.copy(
            lastProactiveAt = at,
            proactiveDay = day,
            proactiveCount = if (state.proactiveDay == day) state.proactiveCount + 1 else 1
        )
        write()
    }

    private fun read(): MoodState = runCatching {
        val obj = JSONObject(file.readText())
        MoodState(
            mood = obj.optInt("mood", 50).coerceIn(0, 100),
            bond = obj.optInt("bond", 60).coerceIn(0, 100),
            why = obj.optString("why"),
            changedAt = obj.optLong("changedAt"),
            lastUserAt = obj.optLong("lastUserAt"),
            lastProactiveAt = obj.optLong("lastProactiveAt"),
            proactiveDay = obj.optString("proactiveDay"),
            proactiveCount = obj.optInt("proactiveCount"),
            privateSession = obj.optString("privateSession")
        )
    }.getOrDefault(MoodState())

    private fun write() {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(
                JSONObject()
                    .put("mood", state.mood)
                    .put("bond", state.bond)
                    .put("why", state.why)
                    .put("changedAt", state.changedAt)
                    .put("lastUserAt", state.lastUserAt)
                    .put("lastProactiveAt", state.lastProactiveAt)
                    .put("proactiveDay", state.proactiveDay)
                    .put("proactiveCount", state.proactiveCount)
                    .put("privateSession", state.privateSession)
                    .toString(2)
            )
        }
    }

    companion object {
        private const val STATE_FILE = "state.json"
        private const val BASELINE = 50
        private const val QQ_PREFIX = "qq:"
    }
}
