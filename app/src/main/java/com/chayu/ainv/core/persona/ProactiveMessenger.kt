package com.chayu.ainv.core.persona

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.chayu.ainv.MainActivity
import com.chayu.ainv.core.llm.LlmClient
import com.chayu.ainv.data.ConversationRepository
import com.chayu.ainv.data.ProviderRepository
import com.chayu.ainv.data.SettingsRepository
import com.chayu.ainv.data.model.AIProvider
import com.chayu.ainv.data.model.AppSettings
import com.chayu.ainv.data.model.CONVERSATION_SOURCE_APP
import com.chayu.ainv.data.model.ChatMessage
import com.chayu.ainv.data.model.Conversation
import com.chayu.ainv.data.model.MESSAGE_KIND_AUDIO
import com.chayu.ainv.data.model.MESSAGE_KIND_TEXT
import com.chayu.ainv.data.model.Role
import com.chayu.ainv.data.persona.PersonaProfile
import com.chayu.ainv.data.persona.PersonaPrompt
import com.chayu.ainv.data.persona.PersonaRepository
import com.chayu.plugin.api.OutgoingMessage
import com.chayu.plugin.api.PluginRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * 她主动发消息：按时间窗与间隔挑时机，用正在使用的大模型生成一句，
 * 写进聊天会话并弹通知；装了 QQ 插件时同步发一份。
 */
object ProactiveMessenger {

    const val ACTION_TICK = "com.chayu.ainv.PROACTIVE_TICK"

    private const val REQUEST_CODE = 7311
    private const val CHANNEL_ID = "proactive_messages"
    private const val NOTIFICATION_ID = 3001

    private const val CHECK_INTERVAL_MS = 20 * 60 * 1000L
    private const val CHAT_IDLE_MS = 30 * 60 * 1000L
    // 计划点错过这么久就不再补发，免得半夜收到白天的消息
    private const val CATCH_UP_MINUTES = 40

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val running = java.util.concurrent.atomic.AtomicBoolean(false)

    fun start(context: Context) = scheduleNext(context)

    fun scheduleNext(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ProactiveAlarmReceiver::class.java).setAction(ACTION_TICK)
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            manager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + CHECK_INTERVAL_MS,
                pending
            )
        }
    }

    fun onAlarm(context: Context) {
        val app = context.applicationContext
        scheduleNext(app)
        if (!running.compareAndSet(false, true)) return
        scope.launch {
            try {
                tick(app)
            } catch (_: Exception) {
            } finally {
                running.set(false)
            }
        }
    }

    private suspend fun tick(context: Context) {
        val repo = PersonaRepository.get(context)
        val profile = repo.current()
        if (!profile.onboardingDone) return
        val settings = SettingsRepository(context).settings.first()
        if (!settings.proactiveEnabled) return

        val now = System.currentTimeMillis()
        val minute = minuteOfDay(now)
        val windows = listOf(
            settings.proactiveStartMinute to settings.proactiveEndMinute,
            settings.proactiveStartMinute2 to settings.proactiveEndMinute2
        ).map { it.first.coerceIn(0, 1439) to it.second.coerceIn(0, 1439) }
            .filter { it.second - it.first >= 5 }
        if (windows.isEmpty()) return
        if (windows.none { minute in it.first..it.second }) return
        if (profile.quietHours.any { it.contains(minute) }) return

        val today = LocalDate.now().toString()
        var plan = profile.proactivePlan
        var index = profile.proactivePlanIndex
        val inside = plan.all { p -> windows.any { p in it.first..it.second } }
        if (profile.proactivePlanDate != today || !inside) {
            plan = planFor(windows, settings.proactiveDailyCount)
            index = 0
            repo.setProactivePlan(today, plan)
        }
        if (plan.isEmpty()) return
        if (index >= settings.proactiveDailyCount.coerceIn(1, 20)) return

        var target = -1
        while (index < plan.size) {
            val point = plan[index]
            if (point > minute) break
            if (minute - point > CATCH_UP_MINUTES) {
                index++
                continue
            }
            target = index
            break
        }
        if (target < 0) {
            if (index != profile.proactivePlanIndex) repo.setProactiveIndex(index)
            return
        }
        if (profile.lastChatAt > 0L && now - profile.lastChatAt < CHAT_IDLE_MS) return

        val providerRepo = ProviderRepository.get(context)
        providerRepo.ensureLoaded(settings)
        val provider = providerRepo.resolve(settings, null, null)
        if (provider.baseUrl.isBlank() || provider.effectiveModel.isBlank()) return

        val convRepo = ConversationRepository(context)
        val conversation = pickConversation(convRepo)
        val history = (conversation?.messages ?: emptyList())
            .filter { (it.kind == MESSAGE_KIND_TEXT || it.kind == MESSAGE_KIND_AUDIO) && it.content.isNotBlank() }
            .takeLast(8)
        val text = generate(settings, provider, profile, history) ?: return

        val message = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = Role.ASSISTANT,
            content = text,
            timestamp = now,
            senderName = profile.name
        )
        val conversationId = conversation?.id ?: UUID.randomUUID().toString()
        convRepo.appendMessages(
            conversationId = conversationId,
            source = CONVERSATION_SOURCE_APP,
            title = conversation?.title ?: "新对话",
            messages = listOf(message)
        )
        repo.recordProactive(target + 1, now)
        notify(context, profile, text)
        sendToQq(context, convRepo, profile, text)
    }

    private fun pickConversation(repo: ConversationRepository): Conversation? =
        repo.load()
            .filter { it.source == CONVERSATION_SOURCE_APP }
            .maxByOrNull { it.updatedAt }

    /** 把每天的条数按两段时长比例分配，再在各自段内随机铺开 */
    private fun planFor(windows: List<Pair<Int, Int>>, count: Int): List<Int> {
        if (windows.isEmpty()) return emptyList()
        val totalSpan = windows.sumOf { it.second - it.first }
        val wanted = count.coerceIn(1, 20)
        val result = mutableListOf<Int>()
        var left = wanted
        windows.forEachIndexed { index, window ->
            if (left <= 0) return@forEachIndexed
            val span = window.second - window.first
            val share = if (index == windows.lastIndex) left
            else (wanted.toDouble() * span / totalSpan).roundToInt().coerceAtLeast(1)
            val take = share.coerceIn(1, left)
            result += planForWindow(window.first, window.second, take)
            left -= take
        }
        return result.distinct().sorted()
    }

    private fun planForWindow(start: Int, end: Int, count: Int): List<Int> {
        val span = end - start
        if (span < 5) return emptyList()
        val slots = count.coerceIn(1, 20).coerceAtMost((span / 5).coerceAtLeast(1))
        val slot = span / slots
        return (0 until slots)
            .map { i ->
                val base = start + slot * i + slot / 2
                val jitter = if (slot >= 12) Random.nextInt(-slot / 3, slot / 3 + 1) else 0
                (base + jitter).coerceIn(start + 1, end - 1)
            }
            .distinct()
            .sorted()
    }
    private suspend fun generate(
        settings: AppSettings,
        provider: AIProvider,
        profile: PersonaProfile,
        history: List<ChatMessage>
    ): String? {
        val chatSettings = settings.copy(
            systemPrompt = PersonaPrompt.render(profile) + "\n\n【当前时间】" + timeText(),
            maxTokens = 1024,
            historyLimit = 8
        )
        val directive = ChatMessage(
            role = Role.USER,
            content = "（你现在想主动找他说话。直接写要发出去的一两句话，像平时发消息那样；" +
                "可以是想他、问他在干嘛、分享刚想到的小事、提醒吃饭睡觉，或者提一提前面没说开的小情绪。" +
                "不要解释自己在主动找他，不要提 AI 或设定，不要用引号，不要写旁白。）"
        )
        val buffer = StringBuilder()
        LlmClient().streamChat(provider, chatSettings, history + directive)
            .collect { buffer.append(it) }
        return clean(buffer.toString())
    }

    private fun clean(raw: String): String? {
        var text = raw.trim()
        if (text.isEmpty()) return null
        text = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(2).joinToString(" ")
        text = text.trim().trim('"', '“', '”', '「', '」', '\'', ' ')
        text = text.removePrefix("她：").removePrefix("我：").trim()
        if (text.isEmpty()) return null
        return text.take(80)
    }

    private fun notify(context: Context, profile: PersonaProfile, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            ensureChannel(context)
            val name = profile.name.ifBlank { "她" }
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_OPEN_CHAT, true)
            }
            val pending = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(name)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, "她的消息", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "她主动发来的消息"
        }
        manager.createNotificationChannel(channel)
    }

    private suspend fun sendToQq(
        context: Context,
        repo: ConversationRepository,
        profile: PersonaProfile,
        text: String
    ) {
        if (PluginRegistry.sender("qq") == null) return
        val qqConversation = repo.load()
            .filter { it.source == "qq_user" && it.externalId.isNotBlank() }
            .maxByOrNull { it.updatedAt } ?: return
        val target = qqConversation.externalId.removePrefix("qq:")
        if (target.isBlank()) return
        val sent = PluginRegistry.send(
            OutgoingMessage(channel = "qq", target = target, text = text, from = "proactive")
        )
        if (!sent) return
        repo.appendMessages(
            conversationId = qqConversation.id,
            source = qqConversation.source,
            title = qqConversation.title,
            messages = listOf(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = Role.ASSISTANT,
                    content = text,
                    timestamp = System.currentTimeMillis(),
                    senderName = profile.name
                )
            )
        )
    }

    private fun minuteOfDay(now: Long): Int {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = now
        return cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
    }

    private fun timeText(): String {
        val now = LocalDateTime.now()
        val week = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[now.dayOfWeek.value - 1]
        return "%d月%d日 %s %02d:%02d".format(now.monthValue, now.dayOfMonth, week, now.hour, now.minute)
    }
}
