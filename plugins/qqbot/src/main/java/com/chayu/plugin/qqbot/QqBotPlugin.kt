package com.chayu.plugin.qqbot

import com.chayu.plugin.api.AinvPlugin
import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginRegistry

/**
 * QQ 机器人插件入口。连接、鉴权、消息处理都在本插件包里，
 * 宿主只提供人格、模型调用、记忆与保活。
 */
class QqBotPlugin : AinvPlugin {

    private var host: PluginHost? = null

    private var manager: QqBotManager? = null

    override fun onCreate(host: PluginHost) {
        this.host = host
        val m = QqBotManager(host).also { manager = it }
        // 把发送能力开放给其它插件（如情绪引擎的主动开口）
        PluginRegistry.registerSender(m)
        host.log("QQ 机器人插件已加载")
    }

    override fun onEnable() {
        val m = manager ?: return
        m.start()
    }

    override fun onDisable() {
        manager?.stop("插件已停用")
    }

    override fun onDestroy() {
        manager?.stop("插件已销毁")
        PluginRegistry.unregisterSender("qq")
        manager = null
    }
}
