package com.chayu.ainv.core.persona

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 闹钟到点：检查一次要不要主动发消息，并排下一次 */
class ProactiveAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ProactiveMessenger.ACTION_TICK) ProactiveMessenger.onAlarm(context)
    }
}

/** 开机后闹钟会丢，重新排上 */
class ProactiveBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) ProactiveMessenger.scheduleNext(context)
    }
}
