package com.chayu.plugin.api

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
/**
 * 插件间通信。宿主与所有插件共用一个 ClassLoader，这里的静态注册表就是进程内总线。
 * 载荷统一用 JSON 字符串，避免跨插件直接传递数据类实例。
 */
object PluginBus {

    private val listeners = ConcurrentHashMap<String, CopyOnWriteArrayList<(String) -> Unit>>()

    fun subscribe(topic: String, listener: (String) -> Unit): Subscription {
        val list = listeners.getOrPut(topic) { CopyOnWriteArrayList() }
        list.add(listener)
        return Subscription { list.remove(listener) }
    }

    fun publish(topic: String, payload: String) {
        listeners[topic]?.forEach { listener ->
            runCatching { listener(payload) }
        }
    }

    fun interface Subscription {
        fun cancel()
    }
}

/** 插件间约定的主题名 */
object PluginTopics {

    /** 任一会话的新消息（含 App 本地与 QQ），载荷是 JSON */
    const val CHAT_MESSAGE = "chat.message"

    /** QQ 机器人的连接状态变化 */
    const val QQ_STATUS = "qq.status"
}

/** 对话上下文：宿主在组装提示词时告知来源会话与本轮用户输入 */
data class PromptContext(
    val source: String,
    val sessionKey: String,
    val userText: String,
    val characterName: String = ""
) {
    companion object {
        /** App 内聊天面板 */
        const val SOURCE_APP = "app"

        /** QQ 私聊 */
        const val SOURCE_QQ_C2C = "qq_c2c"

        /** QQ 群聊 */
        const val SOURCE_QQ_GROUP = "qq_group"
    }
}

/** 插件可以往对话里追加一段提示词，宿主把它附加在本轮用户消息末尾 */
fun interface PromptBlockProvider {
    suspend fun block(context: PromptContext): String?
}

/** 消息指令上下文：插件可以接管以 / 开头的指令，返回要回复的文本 */
data class CommandContext(
    val sessionKey: String,
    val source: String,
    val text: String,
    val senderName: String = "",
    val senderId: String = ""
)

fun interface MessageCommandHandler {
    suspend fun handle(context: CommandContext): String?
}

/** 插件对外提供的能力，用于让别的插件给它发消息 */
interface MessageSender {

    val channel: String

    suspend fun send(message: OutgoingMessage): Boolean
}

data class OutgoingMessage(
    val channel: String,
    val target: String,
    val text: String,
    /** 被动回复时带上收到消息的 msg_id；主动消息留空 */
    val replyTo: String = "",
    /** 发送者标识，仅用于日志 */
    val from: String = ""
)

/** 面板数据由插件产出、宿主渲染，插件不直接依赖 Compose */
data class PluginPanel(
    val title: String,
    val subtitle: String = "",
    val sections: List<PanelSection> = emptyList()
)

data class PanelSection(
    val title: String,
    val items: List<PanelItem> = emptyList(),
    val note: String = ""
)

data class PanelItem(
    val label: String,
    val value: String = "",
    /** 0..1 的进度条，null 表示不画 */
    val progress: Float? = null,
    val hint: String = "",
    val highlight: Boolean = false
)

/**
 * 插件动作：宿主按插件清单里的 actions 声明渲染成按钮。
 * 需要录音的动作由宿主录好后以 16k 单声道 WAV 传入；不需要音频的传 null。
 */
interface PluginActionProvider {

    /** 返回展示给用户的结果文本，失败时抛异常 */
    suspend fun run(actionId: String, audio: ByteArray?): String
}

/** 远程可选项：宿主在渲染“可拉取”的 select 字段时向插件索取 */
data class PluginChoice(val value: String, val label: String = "")

interface PluginChoiceProvider {

    /** key 为设置项的 key，返回该字段可选的候选项 */
    suspend fun choices(key: String): List<PluginChoice>
}

object PluginRegistry {

    private val senders = ConcurrentHashMap<String, MessageSender>()

    private val actionProviders = ConcurrentHashMap<String, PluginActionProvider>()
    private val choiceProviders = ConcurrentHashMap<String, PluginChoiceProvider>()
    private val promptProviders = ConcurrentHashMap<String, PromptBlockProvider>()
    private val panelProviders = ConcurrentHashMap<String, () -> PluginPanel?>()
    private val commandHandlers = ConcurrentHashMap<String, MessageCommandHandler>()
    private val synthesizers = ConcurrentHashMap<String, Pair<Int, SpeechSynthesizer>>()
    private val recognizers = ConcurrentHashMap<String, Pair<Int, SpeechRecognizer>>()

    fun registerSender(sender: MessageSender) {
        senders[sender.channel] = sender
    }

    fun unregisterSender(channel: String) {
        senders.remove(channel)
    }

    fun sender(channel: String): MessageSender? = senders[channel]

    suspend fun send(message: OutgoingMessage): Boolean {
        val sender = senders[message.channel] ?: return false
        return runCatching { sender.send(message) }.getOrDefault(false)
    }

    fun registerPromptProvider(id: String, provider: PromptBlockProvider) {
        promptProviders[id] = provider
    }

    fun unregisterPromptProvider(id: String) {
        promptProviders.remove(id)
    }

    suspend fun promptBlocks(context: PromptContext): List<String> {
        if (promptProviders.isEmpty()) return emptyList()
        return promptProviders.entries
            .sortedBy { it.key }
            .mapNotNull { entry ->
                runCatching { entry.value.block(context) }.getOrNull()?.takeIf { it.isNotBlank() }
            }
    }

    fun registerPanelProvider(id: String, provider: () -> PluginPanel?) {
        panelProviders[id] = provider
    }

    fun unregisterPanelProvider(id: String) {
        panelProviders.remove(id)
    }

    fun panel(id: String): PluginPanel? = runCatching { panelProviders[id]?.invoke() }.getOrNull()

    /** 注册语音合成；priority 大的优先，多个插件同时启用时由使用者挑一个 */
    fun registerSynthesizer(id: String, priority: Int = 0, synthesizer: SpeechSynthesizer) {
        synthesizers[id] = priority to synthesizer
    }

    fun unregisterSynthesizer(id: String) {
        synthesizers.remove(id)
    }

    fun synthesizer(): SpeechSynthesizer? =
        synthesizers.entries.maxByOrNull { it.value.first }?.value?.second

    fun registerRecognizer(id: String, priority: Int = 0, recognizer: SpeechRecognizer) {
        recognizers[id] = priority to recognizer
    }

    fun unregisterRecognizer(id: String) {
        recognizers.remove(id)
    }

    fun recognizer(): SpeechRecognizer? =
        recognizers.entries.maxByOrNull { it.value.first }?.value?.second

    fun registerActionProvider(id: String, provider: PluginActionProvider) {
        actionProviders[id] = provider
    }

    fun unregisterActionProvider(id: String) {
        actionProviders.remove(id)
    }

    fun actionProvider(id: String): PluginActionProvider? = actionProviders[id]

    fun registerChoiceProvider(id: String, provider: PluginChoiceProvider) {
        choiceProviders[id] = provider
    }

    fun unregisterChoiceProvider(id: String) {
        choiceProviders.remove(id)
    }

    fun choiceProvider(id: String): PluginChoiceProvider? = choiceProviders[id]

    fun registerCommandHandler(id: String, handler: MessageCommandHandler) {
        commandHandlers[id] = handler
    }

    fun unregisterCommandHandler(id: String) {
        commandHandlers.remove(id)
    }

    /** 依次问每个插件能否处理这条指令，第一个返回非空的接管，不再走模型回复 */
    suspend fun handleCommand(context: CommandContext): String? {
        if (commandHandlers.isEmpty()) return null
        return commandHandlers.entries
            .sortedBy { it.key }
            .firstNotNullOfOrNull { entry ->
                runCatching { entry.value.handle(context) }.getOrNull()
            }
    }
}
