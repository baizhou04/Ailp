package com.chayu.ainv.core.plugin

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.chayu.ainv.MainActivity
import com.chayu.ainv.core.llm.LlmClient
import com.chayu.ainv.data.persona.PersonaProfile
import com.chayu.ainv.data.persona.PersonaPrompt
import com.chayu.ainv.data.persona.PersonaRepository
import com.chayu.ainv.data.ConversationRepository
import com.chayu.ainv.data.MemoryRepository
import com.chayu.ainv.data.ProviderRepository
import com.chayu.ainv.data.SettingsRepository
import com.chayu.ainv.data.model.ChatMessage
import com.chayu.ainv.data.model.CONVERSATION_SOURCE_APP
import com.chayu.ainv.data.model.Role
import com.chayu.plugin.api.OutgoingMessage
import com.chayu.plugin.api.PluginChatMessage
import com.chayu.plugin.api.PluginConfig
import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginMessage
import com.chayu.plugin.api.PluginProfile
import com.chayu.plugin.api.PluginRegistry
import com.chayu.plugin.api.PluginStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * 插件宿主 API 的宿主侧实现：把插件与 App 内部（供应商、记忆、保活、通知）隔开，
 * 插件只依赖 plugin-api 里的接口。
 */
class PluginHostImpl(
    context: Context,
    private val pluginId: String,
    private val pluginName: String
) : PluginHost {

    override val context: Context = context.applicationContext

    override val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val llm = LlmClient()

    private val providerRepo = ProviderRepository.get(this.context)

    private val memoryRepo = MemoryRepository.get(this.context)

    private val conversationRepo = ConversationRepository(this.context)

    private val settingsRepo = SettingsRepository(this.context)

    private var providersReady = false

    override val config: PluginConfig = PluginConfigImpl(
        this.context.getSharedPreferences("plugin_config_$pluginId", Context.MODE_PRIVATE)
    )

    override fun log(message: String) {
        PluginRuntime.log("[$pluginName] $message")
        PluginStatusStore.appendLog(pluginId, message)
    }

    override fun reportStatus(status: PluginStatus) {
        PluginStatusStore.updateStatus(pluginId, status)
    }

    override fun profile(): PluginProfile {
        val settings = settingsCache
            ?: return PluginProfile("阿菱", PersonaPrompt.render(PersonaProfile(), "阿菱"), 20)
        return PluginProfile(
            characterName = settings.characterName,
            persona = PersonaPrompt.render(
                PersonaRepository.get(context).current(),
                settings.characterName
            ),
            historyLimit = settings.historyLimit
        )
    }

    @Volatile
    private var settingsCache: com.chayu.ainv.data.model.AppSettings? = null

    init {
        warmUp()
    }

    @Volatile
    private var watchingSettings = false

    /** 插件拿到的永远是当前设置：改完人格或主动性档位，下一条消息就生效 */
    fun warmUp() {
        if (watchingSettings) return
        watchingSettings = true
        scope.launch {
            runCatching {
                settingsRepo.settings.collect { settings ->
                    settingsCache = settings
                    if (!providersReady) {
                        providerRepo.ensureLoaded(settings)
                        providersReady = true
                    }
                }
            }
        }
    }

    override suspend fun complete(
        systemPrompt: String,
        messages: List<PluginMessage>,
        maxTokens: Int
    ): String {
        val settings = settingsRepo.settings.first()
        settingsCache = settings
        if (!providersReady) {
            providerRepo.ensureLoaded(settings)
            providersReady = true
        }
        val provider = providerRepo.resolve(settings, null, null)
        val chatSettings = settings.copy(
            systemPrompt = systemPrompt,
            maxTokens = maxTokens,
            historyLimit = messages.size.coerceAtLeast(1)
        )
        val history = messages.map { message ->
            ChatMessage(
                role = if (message.role == PluginMessage.ROLE_USER) Role.USER else Role.ASSISTANT,
                content = message.content
            )
        }
        val buffer = StringBuilder()
        llm.streamChat(provider, chatSettings, history).collect { buffer.append(it) }
        return buffer.toString().trim()
    }

    override suspend fun recall(query: String): String = runCatching {
        memoryRepo.recall(settingsRepo.settings.first(), query)
    }.getOrDefault("")

    override suspend fun remember(sessionKey: String, user: String, assistant: String) {
        runCatching {
            memoryRepo.recordTurn(settingsRepo.settings.first(), sessionKey, user, assistant)
        }
    }

    override fun keepAlive(title: String, text: String) {
        PluginKeepAliveService.start(context, pluginId, title, text)
    }

    override fun stopKeepAlive() {
        PluginKeepAliveService.stop(context, pluginId)
    }

    override fun notify(title: String, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (manager.getNotificationChannel(NOTIFY_CHANNEL) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(NOTIFY_CHANNEL, "插件通知", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
        }
        val notification: Notification = NotificationCompat.Builder(context, NOTIFY_CHANNEL)
            .setSmallIcon(com.chayu.ainv.R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(pluginId.hashCode(), notification) }
    }

    override fun openApp() {
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
            )
        }
    }

    private val schedules = java.util.concurrent.ConcurrentHashMap<String, Job>()

    override fun dataDir(): java.io.File {
        val dir = java.io.File(context.filesDir, "plugin-data/$pluginId")
        dir.mkdirs()
        return dir
    }

    override fun schedule(tag: String, intervalMs: Long, action: suspend () -> Unit) {
        cancelSchedule(tag)
        schedules[tag] = scope.launch {
            while (isActive) {
                delay(intervalMs.coerceAtLeast(1000L))
                runCatching { action() }
                    .onFailure { PluginRuntime.log("[$pluginName] 定时任务 $tag 失败: ${it.message}") }
            }
        }
    }

    override fun cancelSchedule(tag: String) {
        schedules.remove(tag)?.cancel()
    }

    override suspend fun sendMessage(
        channel: String,
        target: String,
        text: String,
        replyTo: String
    ): Boolean = PluginRegistry.send(OutgoingMessage(channel, target, text, replyTo, pluginId))

    override suspend fun appendChat(
        sessionKey: String,
        source: String,
        title: String,
        messages: List<PluginChatMessage>
    ): Boolean = runCatching {
        val chatMessages = messages.flatMap { message ->
            val role = if (message.role == PluginMessage.ROLE_USER) Role.USER else Role.ASSISTANT
            val baseId = message.id.ifBlank { java.util.UUID.randomUUID().toString() }
            val baseTime = if (message.at > 0) message.at else System.currentTimeMillis()
            val parts = if (role == Role.ASSISTANT && source.startsWith("qq")) {
                splitBubbles(message.content)
            } else {
                listOf(message.content)
            }
            parts.mapIndexed { index, part ->
                ChatMessage(
                    id = if (index == 0) baseId else "$baseId-$index",
                    role = role,
                    content = part,
                    timestamp = baseTime + index,
                    senderName = message.senderName,
                    externalId = if (index == 0) message.id else ""
                )
            }
        }
        val targetId = chatSessionId(sessionKey)
        val targetSource = if (targetId == sessionKey) source else CONVERSATION_SOURCE_APP
        conversationRepo.appendMessages(targetId, targetSource, title, chatMessages) != null
    }.getOrDefault(false)

    override suspend fun loadChat(sessionKey: String, limit: Int): List<PluginChatMessage> = runCatching {
        conversationRepo.messages(chatSessionId(sessionKey), limit).map { message ->
            PluginChatMessage(
                role = if (message.role == Role.USER) PluginMessage.ROLE_USER else PluginMessage.ROLE_ASSISTANT,
                content = message.content,
                id = message.externalId.ifBlank { message.id },
                at = message.timestamp,
                senderName = message.senderName
            )
        }
    }.getOrDefault(emptyList())

    /** QQ 那边分条发的内容写回会话时也拆成多个气泡，跟 App 内的观感一致 */
    private fun splitBubbles(content: String): List<String> {
        val parts = content.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(3)
        return parts.ifEmpty { listOf(content) }
    }

    /** QQ 私聊与 App 共用主会话，群聊仍各自独立 */
    private suspend fun chatSessionId(sessionKey: String): String {
        if (!sessionKey.startsWith("qq:user:")) return sessionKey
        return conversationRepo.mainConversation()?.id ?: ConversationRepository.MAIN_CONVERSATION_ID
    }

    fun destroy() {
        schedules.values.forEach { it.cancel() }
        schedules.clear()
        runCatching { scope.cancel() }
        runCatching { PluginKeepAliveService.stop(context, pluginId) }
        PluginStatusStore.updateStatus(
            pluginId,
            PluginStatus(state = PluginStatus.STATE_STOPPED)
        )
    }

    private class PluginConfigImpl(
        private val prefs: android.content.SharedPreferences
    ) : PluginConfig {

        override fun getString(key: String, fallback: String): String =
            prefs.getString(key, fallback) ?: fallback

        override fun putString(key: String, value: String) {
            prefs.edit().putString(key, value).apply()
        }

        override fun getBoolean(key: String, fallback: Boolean): Boolean =
            prefs.getBoolean(key, fallback)

        override fun putBoolean(key: String, value: Boolean) {
            prefs.edit().putBoolean(key, value).apply()
        }

        override fun getLong(key: String, fallback: Long): Long = prefs.getLong(key, fallback)

        override fun putLong(key: String, value: Long) {
            prefs.edit().putLong(key, value).apply()
        }

        override fun getDouble(key: String, fallback: Double): Double {
            val raw = prefs.getString(key, null) ?: return fallback
            return raw.toDoubleOrNull() ?: fallback
        }

        override fun putDouble(key: String, value: Double) {
            prefs.edit().putString(key, value.toString()).apply()
        }

        override fun getStringList(key: String): List<String> {
            val raw = prefs.getString(key, null).orEmpty().trim()
            if (raw.isEmpty()) return emptyList()
            return runCatching {
                Json.parseToJsonElement(raw).jsonArray
                    .mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
                    .filter { it.isNotEmpty() }
            }.getOrDefault(raw.split(',', '\n', ' ').map { it.trim() }.filter { it.isNotEmpty() })
        }

        override fun putStringList(key: String, value: List<String>) {
            val array = buildJsonArray { value.forEach { add(JsonPrimitive(it)) } }
            prefs.edit().putString(key, array.toString()).apply()
        }

        override fun clear() {
            prefs.edit().clear().apply()
        }
    }

    private companion object {
        const val NOTIFY_CHANNEL = "plugin_notify"
    }
}
