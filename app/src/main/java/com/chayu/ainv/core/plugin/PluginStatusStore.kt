package com.chayu.ainv.core.plugin

import com.chayu.plugin.api.PluginStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 插件运行状态与最近日志的进程内缓存，供插件页展示。
 * 只在内存里，App 重启后由插件重新上报。
 */
object PluginStatusStore {

    private const val MAX_LOGS = 120

    private val _statuses = MutableStateFlow<Map<String, PluginStatus>>(emptyMap())
    val statuses: StateFlow<Map<String, PluginStatus>> = _statuses

    private val _logs = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val logs: StateFlow<Map<String, List<String>>> = _logs

    fun updateStatus(pluginId: String, status: PluginStatus) {
        _statuses.update { it + (pluginId to status.copy(updatedAt = System.currentTimeMillis())) }
    }

    fun appendLog(pluginId: String, message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        _logs.update { current ->
            val list = current[pluginId].orEmpty()
            current + (pluginId to (list + "$time $message").takeLast(MAX_LOGS))
        }
    }

    fun clear(pluginId: String) {
        _statuses.update { it - pluginId }
        _logs.update { it - pluginId }
    }

    fun clearLogs(pluginId: String) {
        _logs.update { it - pluginId }
    }
}
