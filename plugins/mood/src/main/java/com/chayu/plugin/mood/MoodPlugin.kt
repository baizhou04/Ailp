package com.chayu.plugin.mood

import com.chayu.plugin.api.AinvPlugin
import com.chayu.plugin.api.PluginBus
import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginMessage
import com.chayu.plugin.api.PluginRegistry
import com.chayu.plugin.api.PluginStatus
import com.chayu.plugin.api.PluginTopics
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 心情插件：随聊天推进的心境 + 冷落一阵后主动开口。
 * 心境只以一句短提示附在本轮末尾，避免长段状态描述把人设带偏。
 */
class MoodPlugin : AinvPlugin {

    private var host: PluginHost? = null

    private var store: MoodStore? = null

    private var subscription: PluginBus.Subscription? = null

    private val json = Json { ignoreUnknownKeys = true }

    override fun onCreate(host: PluginHost) {
        this.host = host
        val store = MoodStore(host).also { this.store = it }
        PluginRegistry.registerPromptProvider(ID) { MoodPrompt.build(host, store) }
        PluginRegistry.registerPanelProvider(ID) { MoodPanel.build(host, store) }
        subscription = PluginBus.subscribe(PluginTopics.CHAT_MESSAGE) { payload ->
            runCatching { onChatMessage(host, store, payload) }
                .onFailure { host.log("处理对话事件失败：${it.message}") }
        }
        host.log("心情插件已加载（${MoodText.brief(store.now())}）")
    }

    override fun onEnable() {
        val host = host ?: return
        val store = store ?: return
        host.schedule(HEARTBEAT, HEARTBEAT_MS) { ProactiveWriter(host, store).tick() }
        report(host, store)
    }

    override fun onDisable() {
        host?.cancelSchedule(HEARTBEAT)
        host?.reportStatus(PluginStatus(state = PluginStatus.STATE_STOPPED))
    }

    override fun onDestroy() {
        PluginRegistry.unregisterPromptProvider(ID)
        PluginRegistry.unregisterPanelProvider(ID)
        subscription?.cancel()
        subscription = null
        host?.cancelSchedule(HEARTBEAT)
        host = null
        store = null
    }

    private fun onChatMessage(host: PluginHost, store: MoodStore, payload: String) {
        val obj = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return
        fun field(key: String) = obj[key]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (field("role") != PluginMessage.ROLE_USER) return
        val text = field("text").trim()
        if (text.isEmpty()) return
        val sessionKey = field("sessionKey")
        val now = System.currentTimeMillis()
        store.onUserMessage(field("source"), sessionKey, now)
        if (MoodSettings(host).judge) {
            host.scope.launch {
                runCatching { MoodJudge(host).refine(store, text, sessionKey) }
                    .onFailure { error ->
                        host.log("模型判断心情失败，改用关键词：${error.message}")
                        applyRules(store, text, now)
                    }
            }
        } else {
            applyRules(store, text, now)
        }
        report(host, store)
    }

    private fun applyRules(store: MoodStore, text: String, at: Long) {
        val hit = MoodRules.detect(text)
        store.shift(hit.mood, hit.bond, hit.why, at)
    }

    private fun report(host: PluginHost, store: MoodStore) {
        host.reportStatus(
            PluginStatus(
                state = PluginStatus.STATE_CONNECTED,
                account = MoodText.brief(store.now()),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private companion object {
        const val ID = "mood"
        const val HEARTBEAT = "proactive"
        const val HEARTBEAT_MS = 5 * 60 * 1000L
    }
}

/** 每轮把当下心境附在提示词末尾；关掉「把当下心情带进对话」时不注入。 */
object MoodPrompt {
    fun build(host: PluginHost, store: MoodStore): String? {
        if (!MoodSettings(host).inject) return null
        return MoodText.block(store.now())
    }
}
