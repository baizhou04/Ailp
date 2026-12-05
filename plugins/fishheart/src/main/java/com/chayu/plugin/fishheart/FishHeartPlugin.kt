package com.chayu.plugin.fishheart

import com.chayu.plugin.api.AinvPlugin
import com.chayu.plugin.api.PanelItem
import com.chayu.plugin.api.PanelSection
import com.chayu.plugin.api.PluginBus
import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginPanel
import com.chayu.plugin.api.PluginRegistry
import com.chayu.plugin.api.PluginStatus
import com.chayu.plugin.api.PluginTopics
import com.chayu.plugin.api.PromptContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * 鱼的心：给角色一颗会跳动的心。情绪状态由本地聊天与 QQ 对话共同推动，
 * 每轮生成前把心境注入提示词，并按情绪决定要不要主动开口。
 */
class FishHeartPlugin : AinvPlugin {

    private var host: PluginHost? = null

    private lateinit var store: EmotionStore

    private lateinit var engine: EmotionEngine

    private lateinit var state: EmotionState

    private lateinit var settings: FishHeartSettings

    private var proactive: ProactiveEngine? = null

    private var lifecycle: LifecycleEngine? = null

    private val subscriptions = mutableListOf<PluginBus.Subscription>()

    private var lastSaveAt = 0L

    private var lastReported = ""

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override fun onCreate(host: PluginHost) {
        this.host = host
        store = EmotionStore(host.dataDir())
        state = store.load()
        settings = FishHeartSettings(host.config)
        engine = EmotionEngine(state)
        host.log("鱼的心已加载，当前档位 ${EmotionConst.modeCn(state.mode)}")
    }

    override fun onEnable() {
        val h = host ?: return
        settings = FishHeartSettings(h.config)
        subscribeBus(h)
        PluginRegistry.registerPromptProvider(ID) { context -> buildInjection(context) }
        PluginRegistry.registerPanelProvider(ID) { buildPanel() }
        PluginRegistry.registerCommandHandler(ID) { context ->
            Commands.handle(state, engine, settings, store, context)
        }
        val life = LifecycleEngine(h, state, settings, store)
        lifecycle = life
        proactive = ProactiveEngine(h, state, engine, settings, store, life)
        h.keepAlive("鱼的心在跳", "情绪引擎正在跟随你们的对话")
        h.schedule(TAG_TICK, TICK_INTERVAL_MS) { onTick() }
        reportRunning(h)
        h.log("鱼的心开始运行")
    }

    override fun onDisable() {
        host?.cancelSchedule(TAG_TICK)
        subscriptions.forEach { it.cancel() }
        subscriptions.clear()
        PluginRegistry.unregisterPromptProvider(ID)
        PluginRegistry.unregisterPanelProvider(ID)
        PluginRegistry.unregisterCommandHandler(ID)
        proactive?.shutdown()
        proactive = null
        lifecycle = null
        store.save(state)
        host?.reportStatus(PluginStatus(state = PluginStatus.STATE_STOPPED))
        host?.stopKeepAlive()
        host?.log("鱼的心已停止，状态已保存")
    }

    override fun onDestroy() {
        runCatching { onDisable() }
        host = null
    }

    private fun buildPanel(): PluginPanel? {
        val drives = state.drives
        val mood = InjectionBuilder.moodLabel(state)
        val modeCn = EmotionConst.modeCn(state.mode)
        return PluginPanel(
            title = "此刻的她",
            subtitle = "责怪档：$modeCn｜心情：$mood".trimEnd('｜'),
            sections = listOf(
                PanelSection(
                    title = "九维",
                    items = EmotionConst.DRIVES.map { key ->
                        val value = drives[key] ?: 0.0
                        PanelItem(
                            label = EmotionConst.DRIVE_CN[key] ?: key,
                            value = "%.0f".format(value),
                            progress = (value / 100.0).toFloat().coerceIn(0f, 1f),
                            hint = "基线 ${"%.0f".format(EmotionConst.BASELINE[key] ?: 0.0)}",
                            highlight = value >= 70
                        )
                    }
                ),
                PanelSection(
                    title = "快变量",
                    items = listOf(
                        PanelItem("期待", "%.0f".format(state.expectation), (state.expectation / 100).toFloat()),
                        PanelItem("责怪压力", "%.0f".format(state.blamePressure), (state.blamePressure / 100).toFloat()),
                        PanelItem("怀疑", "%.0f".format(state.doubt), (state.doubt / 100).toFloat())
                    )
                ),
                PanelSection(
                    title = "念头",
                    items = ThoughtEngine.summarize(state.thoughts).map { line ->
                        PanelItem(label = line)
                    },
                    note = if (state.thoughts.isEmpty()) "这会儿心里没挂着什么" else ""
                ),
                PanelSection(
                    title = "最近",
                    items = state.recent.takeLast(5).reversed().map { line ->
                        PanelItem(
                            label = if (line.role == "user") "他" else "她",
                            value = line.text.take(40),
                            hint = fmtGap(now() - line.at)
                        )
                    }
                )
            )
        )
    }

    private fun subscribeBus(h: PluginHost) {
        subscriptions += PluginBus.subscribe(PluginTopics.CHAT_MESSAGE) { payload ->
            runCatching { onChatMessage(payload) }
                .onFailure { h.log("处理对话事件失败：${it.message}") }
        }
        subscriptions += PluginBus.subscribe(PluginTopics.QQ_STATUS) { payload ->
            runCatching {
                val obj = json.parseToJsonElement(payload).jsonObject
                val stateText = obj["state"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (stateText == "connected") {
                    state.lastUserMsg = state.lastUserMsg.coerceAtLeast(now() - 60)
                }
            }
        }
    }

    private fun onChatMessage(payload: String) {
        val obj = json.parseToJsonElement(payload).jsonObject
        val role = obj["role"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        if (text.isEmpty()) return
        val source = obj["source"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val sessionKey = obj["sessionKey"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val sender = obj["senderName"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val senderId = obj["senderId"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val at = obj["at"]?.jsonPrimitive?.longOrNull ?: now()
        val now = now()

        state.recent += RecentLine(
            role = role,
            text = text.take(200),
            at = at,
            sender = sender,
            sessionKey = sessionKey,
            source = source
        )
        if (state.recent.size > RECENT_LIMIT) {
            state.recent = state.recent.takeLast(RECENT_LIMIT).toMutableList()
        }

        if (role == "user") {
            state.lastUserMsg = now
            if (source == PromptContext.SOURCE_APP || source == PromptContext.SOURCE_QQ_C2C) {
                state.lastPrivateMsg = now
                if (sessionKey.startsWith("qq:user:")) state.lastOwnerDmUmo = sessionKey
            }
            if (source == PromptContext.SOURCE_QQ_GROUP) state.lastOwnerGroupMsg = now
            val isGroup = source == PromptContext.SOURCE_QQ_GROUP
            val isOwner = when {
                !isGroup -> true
                settings.ownerIds.isNotEmpty() ->
                    senderId.isNotBlank() && settings.ownerIds.any { it == senderId }
                else -> false
            }
            val hits = EventDetector.detect(
                text,
                EventDetector.Options(
                    praiseSoft = settings.praiseSoft,
                    groupMode = settings.groupMode,
                    isOwner = isOwner,
                    speakerKey = if (isOwner) "owner" else "member:${senderId.ifBlank { sender }}",
                    mode = state.mode,
                    blamePressure = state.blamePressure
                )
            )
            engine.applyHits(hits, now)
            updateThoughtsOnUser(hits, text, now)
            lifecycle?.onUserText(text, now)
        } else {
            state.lastAssistantMsg = now
            // 她真的把梦讲出来了，之后就不再复读
            if (state.dream.hasDream && !state.dream.shared && DreamEngine.mentionsDream(text)) {
                DreamEngine.markShared(state.dream, "chat", now)
            }
        }
        markDirty()
    }

    private suspend fun buildInjection(context: PromptContext): String? {
        val now = now()
        val lastAt = state.injectState[context.sessionKey] ?: 0L
        val crossed = state.mode != state.lastInjectionMode
        if (!crossed && now - lastAt < INJECT_MIN_GAP_SEC) return null
        val mood = InjectionBuilder.moodLabel(state)
        val hint = ThoughtEngine.pendingHint(state.thoughts)
        val extras = extraHintsFor(now, isGroup = context.source == PromptContext.SOURCE_QQ_GROUP).toMutableList()
        if (settings.memoryRecall && context.userText.isNotBlank()) {
            // 记忆里是她长期记得的事，只当补充，不参与情绪判定
            val memory = runCatching { host?.recall(context.userText) }.getOrNull().orEmpty().trim()
            if (memory.isNotEmpty()) {
                extras += "## 她记得的事（长期记忆，供语气参考）\n" + memory.take(MEMORY_CHARS)
            }
        }
        val text = InjectionBuilder.build(state, mood, hint, extras)
        state.injectState[context.sessionKey] = now
        state.lastInjectionMode = state.mode
        state.lastInjection = now
        markDirty()
        return text
    }

    private fun extraHintsFor(now: Long, isGroup: Boolean): List<String> {
        val hints = mutableListOf<String>()
        val doubt = DoubtEngine.buildDoubtInjection(
            value = state.doubt,
            log = state.doubtLog,
            mode = state.mode,
            isGroup = isGroup,
            now = now
        ).line
        if (doubt.isNotBlank()) hints += doubt
        lifecycle?.injectionExtras(now, isGroup)?.let { hints += it }
        return hints
    }

    private suspend fun onTick() {
        val h = host ?: return
        val now = now()
        val elapsed = now - state.lastTick
        val missed = (elapsed / TICK_SECONDS).toInt().coerceIn(0, EmotionConst.MAX_CATCHUP_TICKS)
        if (missed > 0) engine.tick(missed, now)
        state.lastTick = now
        runCatching { lifecycle?.tick(now) }
            .onFailure { h.log("作息与日常结算失败：${it.message}") }
        runCatching { proactive?.tick(now) }
            .onFailure { h.log("主动开口失败：${it.message}") }
        reportRunning(h)
        if (now - lastSaveAt >= SAVE_INTERVAL_SEC) {
            store.save(state)
            lastSaveAt = now
        }
    }

    private fun updateThoughtsOnUser(hits: List<EventDetector.Hit>, text: String, now: Long) {
        val settled = ThoughtEngine.settle(
            thoughts = state.thoughts,
            events = hits.map { it.event },
            text = text,
            mode = state.mode,
            now = now
        )
        if (settled != null) {
            state.thoughts = settled.thoughts.toMutableList()
            settled.reward.forEach { (key, value) ->
                engine.applyEvent("thought_${settled.kind}", value, "owner", true, now)
            }
            state.recentRewards += RewardLog(kind = settled.kind, text = settled.mood, at = now)
            if (state.recentRewards.size > 5) {
                state.recentRewards = state.recentRewards.takeLast(5).toMutableList()
            }
            state.lastSettleTs = now
        }
        val spawn = ThoughtEngine.spawn(
            drives = state.drives,
            thoughts = state.thoughts,
            expectation = state.expectation,
            awaitingReply = state.awaitingReply,
            now = now
        )
        if (spawn.thought != null) {
            state.thoughts = spawn.thoughts.toMutableList()
        }
    }

    /** 上报运行状态；「账号」位置用来显示当前的档位与心情 */
    private fun reportRunning(h: PluginHost) {
        val mood = InjectionBuilder.moodLabel(state)
        val text = "${EmotionConst.modeCn(state.mode)} · $mood"
        if (text == lastReported) return
        lastReported = text
        h.reportStatus(
            PluginStatus(
                state = PluginStatus.STATE_CONNECTED,
                account = text,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun markDirty() {        val now = now()
        if (now - lastSaveAt >= SAVE_INTERVAL_SEC) {
            store.save(state)
            lastSaveAt = now
        }
    }

    private fun now(): Long = System.currentTimeMillis() / 1000

    private fun fmtGap(seconds: Long): String {
        val minutes = (seconds.coerceAtLeast(0) / 60).toInt()
        return when {
            minutes < 1 -> "刚刚"
            minutes < 60 -> "$minutes 分钟前"
            minutes < 24 * 60 -> "${minutes / 60} 小时前"
            else -> "${minutes / (24 * 60)} 天前"
        }
    }

    private companion object {
        const val ID = "fishheart"
        const val TAG_TICK = "fishheart-tick"
        const val TICK_INTERVAL_MS = 30_000L
        const val TICK_SECONDS = 30
        const val SAVE_INTERVAL_SEC = 60L
        const val RECENT_LIMIT = 40
        const val INJECT_MIN_GAP_SEC = 20 * 60L
        const val MEMORY_CHARS = 1200
    }
}
