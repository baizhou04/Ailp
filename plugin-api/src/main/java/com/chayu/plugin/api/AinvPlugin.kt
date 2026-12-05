package com.chayu.plugin.api

import android.content.Context
import kotlinx.coroutines.CoroutineScope

/**
 * 插件入口。插件包里的 classes.dex 实现该接口，由宿主动态加载后按生命周期调用。
 * 卸载插件包后代码不再加载，功能随之消失。
 */
interface AinvPlugin {

    /** 加载后调用一次；此时可以做初始化，但不要开始耗资源的常驻任务 */
    fun onCreate(host: PluginHost)

    /** 用户在插件页打开开关时调用 */
    fun onEnable()

    /** 用户关闭开关或卸载前调用，必须停止所有常驻任务 */
    fun onDisable()

    /** 宿主退出或被卸载时调用 */
    fun onDestroy()
}

/** 插件能读到的宿主身份与人格 */
data class PluginProfile(
    val characterName: String,
    val persona: String,
    val historyLimit: Int
)

data class PluginMessage(val role: String, val content: String) {
    companion object {
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"
    }
}

/** 与 App 会话库统一的会话来源 */
object PluginChatSource {
    const val APP = "app"
    const val QQ_USER = "qq_user"
    const val QQ_GROUP = "qq_group"
}

data class PluginChatMessage(
    val role: String,
    val content: String,
    /** 平台消息 id，用于去重；留空由宿主生成 */
    val id: String = "",
    val at: Long = 0L,
    val senderName: String = ""
)

/** 插件上报给宿主的运行状态，插件页直接展示 */
data class PluginStatus(
    val state: String = STATE_STOPPED,
    /** 连接成功后的账号标识，如 QQ 昵称；没有账号的插件可以放一句运行简述 */
    val account: String = "",
    val error: String = "",
    val updatedAt: Long = 0L
) {
    companion object {
        const val STATE_STOPPED = "stopped"
        const val STATE_CONNECTING = "connecting"
        const val STATE_CONNECTED = "connected"
        const val STATE_ERROR = "error"
    }
}

/**
 * 宿主提供给插件的能力。插件不直接引用宿主内部类，只通过这里拿到聊天、记忆、保活与配置。
 */
interface PluginHost {

    val context: Context

    /** 与插件生命周期绑定的协程作用域，onDisable 后取消 */
    val scope: CoroutineScope

    fun log(message: String)

    /** 上报运行状态，宿主在插件页展示 */
    fun reportStatus(status: PluginStatus)

    fun profile(): PluginProfile

    val config: PluginConfig

    /** 一次完整对话：系统提示词 + 历史，返回正文 */
    suspend fun complete(
        systemPrompt: String,
        messages: List<PluginMessage>,
        maxTokens: Int = 512
    ): String

    /** 按当前话题检索记忆，返回可直接拼进提示词的文本块 */
    suspend fun recall(query: String): String

    /** 记录一轮对话，交给宿主的记忆抽取 */
    suspend fun remember(sessionKey: String, user: String, assistant: String)

    /** 用宿主的前台服务保活；插件逻辑仍在插件自己的协程里 */
    fun keepAlive(title: String, text: String)

    fun stopKeepAlive()

    fun notify(title: String, text: String)

    fun openApp()

    /** 插件专属数据目录，升级插件包不会清空；卸载时按用户选择删除 */
    fun dataDir(): java.io.File

    /** 按固定间隔跑一段工作，宿主负责取消；App 进程活着时生效 */
    fun schedule(tag: String, intervalMs: Long, action: suspend () -> Unit)

    fun cancelSchedule(tag: String)

    /** 通过其它插件发送消息（如 QQ），目标通道没有插件提供时返回 false */
    suspend fun sendMessage(
        channel: String,
        target: String,
        text: String,
        replyTo: String = ""
    ): Boolean

    /** 向 App 会话库追加消息；会话不存在时按 sessionKey 创建，返回是否写入 */
    suspend fun appendChat(
        sessionKey: String,
        source: String,
        title: String,
        messages: List<PluginChatMessage>
    ): Boolean

    /** 读 App 会话库的最近 limit 条消息（时间正序） */
    suspend fun loadChat(sessionKey: String, limit: Int = 20): List<PluginChatMessage>
}

/** 插件自己的键值配置，存在宿主的私有目录里，卸载时按用户选择保留或清除 */
interface PluginConfig {

    fun getString(key: String, fallback: String = ""): String

    fun putString(key: String, value: String)

    fun getBoolean(key: String, fallback: Boolean = false): Boolean

    fun putBoolean(key: String, value: Boolean)

    fun getLong(key: String, fallback: Long = 0L): Long

    fun putLong(key: String, value: Long)

    fun getDouble(key: String, fallback: Double = 0.0): Double

    fun putDouble(key: String, value: Double)

    /** 列表型配置，如白名单 QQ 号，按 JSON 数组字符串存储 */
    fun getStringList(key: String): List<String>

    fun putStringList(key: String, value: List<String>)

    fun clear()
}
