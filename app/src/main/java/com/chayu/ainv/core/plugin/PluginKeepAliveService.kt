package com.chayu.ainv.core.plugin

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.chayu.ainv.MainActivity
import com.chayu.ainv.R
import java.util.concurrent.ConcurrentHashMap

/**
 * 插件通用保活服务：插件自己跑逻辑，这里只负责前台通知与进程优先级。
 * 同一时间只展示一条通知，多个插件同时保活时以最后请求的为准。
 */
class PluginKeepAliveService : Service() {

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra(EXTRA_ID).orEmpty()
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty()
        val text = intent?.getStringExtra(EXTRA_TEXT).orEmpty()
        if (id.isNotBlank()) {
            active[id] = title.ifBlank { "插件运行中" } to text
        }
        startForegroundSafely()
        return START_STICKY
    }

    override fun onDestroy() {
        active.clear()
        super.onDestroy()
    }

    /** Android 15 起 dataSync 前台服务有总时长上限，到点主动退出，避免系统以超时崩溃处理 */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "插件保活服务到达前台时长上限，主动停止")
        active.clear()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundSafely() {
        val entry = active.entries.firstOrNull()
        val title = entry?.value?.first ?: "插件运行中"
        val text = entry?.value?.second.orEmpty()
        runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(title, text),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        }.onFailure { stopSelf() }
    }

    private fun buildNotification(title: String, text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "插件后台", NotificationManager.IMPORTANCE_LOW).apply {
                description = "插件运行时的常驻通知"
                setShowBadge(false)
            }
        )
    }

    companion object {
        private const val TAG = "PluginKeepAlive"
        private const val CHANNEL_ID = "plugin_keep_alive"
        private const val NOTIFICATION_ID = 2002
        private const val EXTRA_ID = "plugin_id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"

        private val active = ConcurrentHashMap<String, Pair<String, String>>()

        fun start(context: Context, pluginId: String, title: String, text: String) {
            val intent = Intent(context, PluginKeepAliveService::class.java).apply {
                putExtra(EXTRA_ID, pluginId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_TEXT, text)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context, pluginId: String) {
            active.remove(pluginId)
            if (active.isEmpty()) {
                context.stopService(Intent(context, PluginKeepAliveService::class.java))
            }
        }
    }
}
