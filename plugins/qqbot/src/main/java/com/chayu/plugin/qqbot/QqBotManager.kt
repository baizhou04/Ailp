package com.chayu.plugin.qqbot

import com.chayu.plugin.api.CommandContext
import com.chayu.plugin.api.OutgoingMessage
import com.chayu.plugin.api.MessageSender
import com.chayu.plugin.api.PluginBus
import com.chayu.plugin.api.PluginChatMessage
import com.chayu.plugin.api.PluginChatSource
import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginMessage
import com.chayu.plugin.api.PluginRegistry
import com.chayu.plugin.api.PluginStatus
import com.chayu.plugin.api.PluginTopics
import com.chayu.plugin.api.PromptContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * QQ 官方机器人的连接：token 缓存 + 网关 WebSocket + 事件派发 + 指数退避重连。
 * 全部跑在插件里，宿主只负责保活通知与模型/记忆能力。
 */
class QqBotManager(private val host: PluginHost) : MessageSender {

    override val channel: String = CHANNEL_SENDER

    private val proactiveSeq = java.util.concurrent.atomic.AtomicLong(1)

    /** 供其它插件（如情绪引擎）主动发消息；target 形如 group:<openid> 或 user:<openid> */
    override suspend fun send(message: OutgoingMessage): Boolean = runCatching {
        val cfg = activeConfig ?: configOf() ?: return@runCatching false
        val parts = message.target.split(':', limit = 2)
        if (parts.size != 2) return@runCatching false
        val openId = parts[1].trim()
        if (openId.isEmpty()) return@runCatching false
        val groupOpenId = parts[0].takeIf { it == "group" }?.let { openId }
        val userOpenId = parts[0].takeIf { it == "user" || it == "c2c" }?.let { openId }
        if (groupOpenId == null && userOpenId == null) return@runCatching false
        val text = message.text.trim()
        if (text.isEmpty()) return@runCatching false
        sendReply(
            cfg = cfg,
            groupOpenId = groupOpenId,
            userOpenId = userOpenId,
            msgId = message.replyTo,
            content = text,
            seq = proactiveSeq.getAndIncrement()
        )
        log("已发送消息（${message.from}）")
        true
    }.getOrDefault(false)

    private val scope get() = host.scope

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val config get() = host.config

    private val engine by lazy { QqReplyEngine(host) }

    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val wsClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .build()

    private val tokenMutex = Mutex()

    @Volatile
    private var tokenValue = ""

    @Volatile
    private var tokenExpireAt = 0L

    private var connectionJob: Job? = null

    private var activeConfig: QqBotConfig? = null

    private val sessionLocks = object : LinkedHashMap<String, Mutex>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Mutex>?): Boolean =
            size > MAX_SESSION_LOCKS
    }

    private fun log(message: String) = host.log(message)

    @Synchronized
    fun start() {
        val cfg = configOf()
        if (cfg == null) {
            log("QQ 机器人未连接：请先填写 AppID 与 AppSecret")
            host.reportStatus(
                PluginStatus(state = PluginStatus.STATE_ERROR, error = "未填写 AppID 或 AppSecret")
            )
            return
        }
        host.keepAlive("阿菱在 QQ 上值班中", "点一下回到聊天")
        connectionJob?.cancel()
        invalidateToken()
        activeConfig = cfg
        host.reportStatus(PluginStatus(state = PluginStatus.STATE_CONNECTING, account = cfg.appId))
        log("启动 QQ 机器人（AppID ${cfg.appId}）")
        connectionJob = scope.launch {
            try {
                runLoop(cfg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("连接异常退出：${reasonOf(e)}")
            }
        }
    }

    @Synchronized
    fun stop(reason: String = "") {
        connectionJob?.cancel()
        connectionJob = null
        activeConfig = null
        invalidateToken()
        host.stopKeepAlive()
        host.reportStatus(PluginStatus(state = PluginStatus.STATE_STOPPED))
        if (reason.isNotEmpty()) log(reason)
    }

    private fun configOf(): QqBotConfig? {
        val appId = config.getString("appId").trim()
        val secret = config.getString("appSecret").trim()
        if (appId.isEmpty() || secret.isEmpty()) return null
        return QqBotConfig(appId, secret)
    }

    private suspend fun runLoop(cfg: QqBotConfig) {
        var attempt = 0
        var forceRefresh = false
        while (currentCoroutineContext().isActive) {
            val startedAt = System.currentTimeMillis()
            var refreshNext = false
            try {
                val token = accessToken(cfg, force = forceRefresh)
                val gateway = fetchGateway(token)
                log("网关已就绪，开始建立 WebSocket")
                refreshNext = openSocket(cfg, gateway)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("连接失败：${reasonOf(e)}")
            }
            forceRefresh = refreshNext
            if (!currentCoroutineContext().isActive) break
            val lived = System.currentTimeMillis() - startedAt
            attempt = if (lived > STABLE_CONNECTION_MS) 1 else attempt + 1
            val waitMs = backoffMs(attempt)
            val hint = if (forceRefresh) "（token 将刷新）" else ""
            log("${waitMs / 1000} 秒后重连，第 $attempt 次$hint")
            delay(waitMs)
        }
    }

    private fun backoffMs(attempt: Int): Long {
        if (attempt <= 1) return MIN_BACKOFF_MS
        val factor = 1L shl (attempt - 1).coerceAtMost(5)
        return (MIN_BACKOFF_MS * factor).coerceAtMost(MAX_BACKOFF_MS)
    }

    /** 返回 true 表示下次重连前要先刷新 token */
    private suspend fun openSocket(cfg: QqBotConfig, gatewayUrl: String): Boolean {
        val finished = CompletableDeferred<Boolean>()
        val socketRef = AtomicReference<WebSocket?>(null)
        val needRefresh = AtomicBoolean(false)
        val lastSeq = AtomicReference<Int?>(null)
        var heartbeatJob: Job? = null

        return coroutineScope {
            val jobScope = this

            fun send(payload: JsonObject): Boolean = socketRef.get()?.send(payload.toString()) == true

            fun startHeartbeat(intervalMs: Long) {
                heartbeatJob?.cancel()
                heartbeatJob = jobScope.launch {
                    delay(intervalMs)
                    var announced = false
                    while (isActive) {
                        val payload = buildJsonObject {
                            put("op", OP_HEARTBEAT)
                            put("d", lastSeq.get()?.let { JsonPrimitive(it) } ?: JsonNull)
                        }
                        if (!send(payload)) return@launch
                        if (!announced) {
                            announced = true
                            log("心跳已启动（${intervalMs / 1000} 秒一次）")
                        }
                        delay(intervalMs)
                    }
                }
            }

            fun startIdentify(token: String) {
                val payload = buildJsonObject {
                    put("op", OP_IDENTIFY)
                    put("d", buildJsonObject {
                        put("token", "QQBot $token")
                        put("intents", INTENTS)
                        put("shard", buildJsonArray {
                            add(JsonPrimitive(0))
                            add(JsonPrimitive(1))
                        })
                        put("properties", buildJsonObject {})
                    })
                }
                if (send(payload)) {
                    log("已发送 identify（intents=$INTENTS）")
                } else {
                    log("identify 发送失败，准备重连")
                    socketRef.get()?.cancel()
                }
            }

            val listener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    log("WebSocket 已连接，等待 hello")
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                    if (root == null) {
                        log("收到无法解析的下行数据，已忽略")
                        return
                    }
                    when (root["op"]?.jsonPrimitive?.intOrNull) {
                        OP_HELLO -> {
                            val interval = root["d"]?.jsonObject
                                ?.get("heartbeat_interval")?.jsonPrimitive?.longOrNull
                                ?: DEFAULT_HEARTBEAT_MS
                            log("收到 hello，心跳间隔 ${interval / 1000} 秒")
                            startHeartbeat(interval)
                            scope.launch {
                                val token = try {
                                    accessToken(cfg)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    log("identify 前取 token 失败：${reasonOf(e)}")
                                    needRefresh.set(true)
                                    webSocket.close(4001, "token failed")
                                    return@launch
                                }
                                startIdentify(token)
                            }
                        }
                        OP_HEARTBEAT_ACK -> Unit
                        OP_DISPATCH -> {
                            root["s"]?.jsonPrimitive?.intOrNull?.let { lastSeq.set(it) }
                            val type = root["t"]?.jsonPrimitive?.contentOrNull
                            val data = root["d"]?.jsonObject ?: JsonObject(emptyMap())
                            scope.launch { handleDispatch(cfg, type, data) }
                        }
                        OP_RECONNECT -> {
                            log("服务端要求重连（op 7）")
                            webSocket.close(4000, "reconnect")
                        }
                        OP_INVALID_SESSION -> {
                            log("会话失效（op 9），刷新 token 后重连")
                            needRefresh.set(true)
                            webSocket.close(4000, "invalid session")
                        }
                        else -> Unit
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (code == 4004 || code == 4006 || code == 4008 || code == 4009) {
                        needRefresh.set(true)
                    }
                    val extra = if (reason.isBlank()) "" else "，$reason"
                    log("WebSocket 已关闭（code=$code$extra）")
                    host.reportStatus(
                        PluginStatus(
                            state = PluginStatus.STATE_ERROR,
                            error = "连接已断开（code=$code${if (reason.isBlank()) "" else "，$reason"}）"
                        )
                    )
                    finished.complete(needRefresh.get())
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    log("WebSocket 断开：${reasonOf(t)}")
                    host.reportStatus(
                        PluginStatus(state = PluginStatus.STATE_ERROR, error = reasonOf(t))
                    )
                    finished.complete(needRefresh.get())
                }
            }

            val socket = wsClient.newWebSocket(Request.Builder().url(gatewayUrl).build(), listener)
            socketRef.set(socket)
            try {
                finished.await()
            } finally {
                heartbeatJob?.cancel()
                heartbeatJob = null
                socketRef.get()?.cancel()
            }
        }
    }

    private suspend fun handleDispatch(cfg: QqBotConfig, type: String?, data: JsonObject) {
        when (type) {
            EVENT_READY -> {
                val name = data["user"]?.jsonObject?.get("username")?.jsonPrimitive
                    ?.contentOrNull?.takeIf { it.isNotBlank() } ?: cfg.appId
                host.reportStatus(
                    PluginStatus(state = PluginStatus.STATE_CONNECTED, account = name)
                )
                log("上线成功：$name")
            }
            EVENT_GROUP_AT -> handleGroupMessage(cfg, data)
            EVENT_C2C -> handleC2cMessage(cfg, data)
            else -> Unit
        }
    }

    private suspend fun handleGroupMessage(cfg: QqBotConfig, data: JsonObject) {
        val author = data["author"]?.jsonObject
        if (author?.isBot() == true) return
        val group = data.str("group_openid")?.takeIf { it.isNotBlank() } ?: return
        val member = author?.str("member_openid").orEmpty()
        val msgId = data.str("id").orEmpty()
        val text = data.str("content").orEmpty().trim()

        if (text.isEmpty() || data.hasAttachments()) {
            replyMediaHint(cfg, group, null, msgId, "群 ${shortId(group)}")
            return
        }
        val who = buildString {
            append("群 ${shortId(group)}")
            if (member.isNotBlank()) append(" 的 ${shortId(member)}")
        }
        log(if (config.getBoolean("replyAll", false)) "收到群消息（$who）" else "收到群里 @（$who）")
        answer(cfg, "qq:group:$group", group, null, msgId, text, shortId(member), member)
    }

    private suspend fun handleC2cMessage(cfg: QqBotConfig, data: JsonObject) {
        val author = data["author"]?.jsonObject
        if (author?.isBot() == true) return
        val openId = author?.str("user_openid")?.takeIf { it.isNotBlank() }
            ?: author?.str("id")?.takeIf { it.isNotBlank() }
            ?: return
        val msgId = data.str("id").orEmpty()
        val text = data.str("content").orEmpty().trim()

        if (text.isEmpty() || data.hasAttachments()) {
            replyMediaHint(cfg, null, openId, msgId, "用户 ${shortId(openId)}")
            return
        }
        log("收到私聊（用户 ${shortId(openId)}）")
        answer(cfg, "qq:user:$openId", null, openId, msgId, text, "", openId)
    }

    private suspend fun replyMediaHint(
        cfg: QqBotConfig,
        groupOpenId: String?,
        userOpenId: String?,
        msgId: String,
        from: String
    ) {
        log("$from 发来非文本消息，回提示")
        try {
            sendReply(cfg, groupOpenId, userOpenId, msgId, MEDIA_HINT)
            log("已回复提示（$from）")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("发送提示失败：${reasonOf(e)}")
        }
    }

    private suspend fun answer(
        cfg: QqBotConfig,
        sessionKey: String,
        groupOpenId: String?,
        userOpenId: String?,
        msgId: String,
        text: String,
        senderName: String = "",
        senderId: String = ""
    ) {
        // 先问各插件的指令处理器（/心 之类），接管后不再走模型回复
        val source = if (groupOpenId != null) PluginChatSource.QQ_GROUP else PluginChatSource.QQ_USER
        val command = runCatching {
            PluginRegistry.handleCommand(
                CommandContext(
                    sessionKey = sessionKey,
                    source = if (groupOpenId != null) PromptContext.SOURCE_QQ_GROUP else PromptContext.SOURCE_QQ_C2C,
                    text = text,
                    senderName = senderName,
                    senderId = senderId
                )
            )
        }.getOrNull()
        if (command != null) {
            sessionLock(sessionKey).withLock {
                runCatching { sendReply(cfg, groupOpenId, userOpenId, msgId, command) }
                    .onFailure { log("指令回复失败（$sessionKey）：${reasonOf(it)}") }
                persistChat(sessionKey, groupOpenId, userOpenId, msgId, text, senderName, senderId, command)
            }
            return
        }
        sessionLock(sessionKey).withLock {
            val result = engine.reply(sessionKey, text, senderName)
            val content = result.getOrElse { e ->
                val reason = reasonOf(e)
                log("生成回复失败（$sessionKey）：$reason")
                val short = if (reason.length > MAX_ERROR_CHARS) {
                    reason.take(MAX_ERROR_CHARS) + "…"
                } else {
                    reason
                }
                "阿菱暂时没回上：$short"
            }
            try {
                sendSegmented(cfg, groupOpenId, userOpenId, msgId, content, sessionKey)
                log("已回复（$sessionKey）")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("发送回复失败（$sessionKey）：${reasonOf(e)}")
            }
            persistChat(sessionKey, groupOpenId, userOpenId, msgId, text, senderName, senderId, content)
        }
    }

    /** 把这一轮写进 App 会话库并广播给其它插件（如情绪引擎） */
    private suspend fun persistChat(
        sessionKey: String,
        groupOpenId: String?,
        userOpenId: String?,
        msgId: String,
        text: String,
        senderName: String,
        senderId: String,
        reply: String
    ) {
        val isGroup = groupOpenId != null
        val source = if (isGroup) PluginChatSource.QQ_GROUP else PluginChatSource.QQ_USER
        val title = if (isGroup) {
            "QQ 群 ${shortId(groupOpenId.orEmpty())}"
        } else {
            "QQ 用户 ${shortId(userOpenId.orEmpty())}"
        }
        val at = System.currentTimeMillis()
        val userMessage = PluginChatMessage(
            role = PluginMessage.ROLE_USER,
            content = text,
            id = if (msgId.isBlank()) "" else "qq_$msgId",
            at = at,
            senderName = senderName
        )
        val replyMessage = PluginChatMessage(
            role = PluginMessage.ROLE_ASSISTANT,
            content = reply,
            id = if (msgId.isBlank()) "" else "qq_r_$msgId",
            at = at + 1
        )
        runCatching { host.appendChat(sessionKey, source, title, listOf(userMessage, replyMessage)) }
            .onFailure { log("写入会话库失败：${it.message}") }
        publishChat(source, sessionKey, PluginMessage.ROLE_USER, text, at, senderName, senderId)
        publishChat(source, sessionKey, PluginMessage.ROLE_ASSISTANT, reply, at + 1, "", "")
    }

    private fun publishChat(
        source: String,
        sessionKey: String,
        role: String,
        text: String,
        at: Long,
        senderName: String,
        senderId: String
    ) {
        if (text.isBlank()) return
        runCatching {
            PluginBus.publish(
                PluginTopics.CHAT_MESSAGE,
                buildJsonObject {
                    put("source", source)
                    put("sessionKey", sessionKey)
                    put("role", role)
                    put("text", text)
                    put("at", at)
                    put("senderName", senderName)
                    put("senderId", senderId)
                }.toString()
            )
        }
    }

    private fun sessionLock(key: String): Mutex = synchronized(sessionLocks) {
        sessionLocks.getOrPut(key) { Mutex() }
    }

    /** 一条回复拆成 1~3 条连着发，条间停顿像人在打字 */
    private suspend fun sendSegmented(
        cfg: QqBotConfig,
        groupOpenId: String?,
        userOpenId: String?,
        msgId: String,
        content: String,
        sessionKey: String
    ) {
        val segments = ReplySplitter.split(content).ifEmpty { listOf(content) }
        segments.forEachIndexed { index, segment ->
            if (index > 0) delay(ReplySplitter.typingDelayMs(segment))
            sendReply(cfg, groupOpenId, userOpenId, msgId, segment, seq = (index + 1).toLong())
        }
        if (segments.size > 1) log("拆成 ${segments.size} 条发出（$sessionKey）")
    }

    private suspend fun sendReply(
        cfg: QqBotConfig,
        groupOpenId: String?,
        userOpenId: String?,
        msgId: String,
        content: String,
        seq: Long = 1
    ) {
        val path = when {
            groupOpenId != null -> "/v2/groups/$groupOpenId/messages"
            userOpenId != null -> "/v2/users/$userOpenId/messages"
            else -> throw IOException("没有可回复的目标")
        }
        val token = accessToken(cfg)
        val payload = buildJsonObject {
            put("content", clip(content))
            put("msg_type", 0)
            if (msgId.isNotBlank()) put("msg_id", msgId)
            put("msg_seq", seq)
        }
        val request = Request.Builder()
            .url(API_BASE + path)
            .header("Authorization", "QQBot $token")
            .header("Content-Type", "application/json")
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON))
            .build()
        withContext(Dispatchers.IO) {
            apiClient.newCall(request).execute().use { resp ->
                val raw = runCatching { resp.body?.string() }.getOrNull().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code} ${raw.take(200)}")
                }
            }
        }
    }

    private suspend fun accessToken(cfg: QqBotConfig, force: Boolean = false): String =
        tokenMutex.withLock {
            val remain = tokenExpireAt - System.currentTimeMillis()
            if (!force && tokenValue.isNotEmpty() && remain > TOKEN_REFRESH_AHEAD_MS) {
                return tokenValue
            }
            val (fresh, expiresIn) = fetchToken(cfg)
            tokenValue = fresh
            tokenExpireAt = System.currentTimeMillis() + expiresIn * 1000L
            fresh
        }

    private fun invalidateToken() {
        tokenValue = ""
        tokenExpireAt = 0L
    }

    private suspend fun fetchToken(cfg: QqBotConfig): Pair<String, Long> = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("appId", cfg.appId)
            put("clientSecret", cfg.secret)
        }
        val request = Request.Builder()
            .url(BOTS_API + "/getAppAccessToken")
            .header("Content-Type", "application/json")
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON))
            .build()
        apiClient.newCall(request).execute().use { resp ->
            val raw = runCatching { resp.body?.string() }.getOrNull().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("获取 token 失败 HTTP ${resp.code} ${raw.take(200)}")
            }
            val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrElse {
                throw IOException("token 响应无法解析")
            }
            val token = root.str("access_token")?.takeIf { it.isNotBlank() }
                ?: throw IOException("token 响应里没有 access_token")
            val expires = root["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                ?.takeIf { it > 0 } ?: DEFAULT_TOKEN_SECONDS
            log("access_token 已就绪，有效期约 $expires 秒")
            token to expires
        }
    }

    private suspend fun fetchGateway(token: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(API_BASE + "/gateway")
            .header("Authorization", "QQBot $token")
            .get()
            .build()
        apiClient.newCall(request).execute().use { resp ->
            val raw = runCatching { resp.body?.string() }.getOrNull().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("获取网关失败 HTTP ${resp.code} ${raw.take(200)}")
            }
            val url = runCatching { json.parseToJsonElement(raw).jsonObject.str("url") }.getOrNull()
            url?.takeIf { it.isNotBlank() } ?: throw IOException("网关响应里没有 url")
        }
    }

    private fun clip(text: String): String {
        val clean = text.trim()
        if (clean.length <= MAX_CONTENT_CHARS) return clean
        var end = MAX_CONTENT_CHARS - 1
        if (clean[end - 1].isHighSurrogate()) end--
        return clean.substring(0, end).trimEnd() + "…"
    }

    private fun reasonOf(e: Throwable): String =
        e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName

    private fun shortId(value: String): String =
        if (value.length <= 10) value else value.take(4) + "…" + value.takeLast(4)

    private val JSON = "application/json; charset=utf-8".toMediaType()

    private companion object {
        const val API_BASE = "https://api.sgroup.qq.com"
        const val CHANNEL_SENDER = "qq"
        const val BOTS_API = "https://bots.qq.com/app"
        const val INTENTS = 33554432
        const val TOKEN_REFRESH_AHEAD_MS = 60_000L
        const val DEFAULT_TOKEN_SECONDS = 7200L
        const val DEFAULT_HEARTBEAT_MS = 30_000L
        const val MAX_CONTENT_CHARS = 1800
        const val MAX_SESSION_LOCKS = 100
        const val MAX_ERROR_CHARS = 60
        const val MIN_BACKOFF_MS = 3_000L
        const val MAX_BACKOFF_MS = 60_000L
        const val STABLE_CONNECTION_MS = 60_000L
        const val MEDIA_HINT = "暂时只能看文字"
        const val OP_DISPATCH = 0
        const val OP_HEARTBEAT = 1
        const val OP_IDENTIFY = 2
        const val OP_RECONNECT = 7
        const val OP_INVALID_SESSION = 9
        const val OP_HELLO = 10
        const val OP_HEARTBEAT_ACK = 11
        const val EVENT_READY = "READY"
        const val EVENT_GROUP_AT = "GROUP_AT_MESSAGE_CREATE"
        const val EVENT_C2C = "C2C_MESSAGE_CREATE"
    }
}

private data class QqBotConfig(val appId: String, val secret: String)

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.isBot(): Boolean =
    (this["bot"] as? JsonPrimitive)?.contentOrNull?.toBoolean() == true

private fun JsonObject.hasAttachments(): Boolean =
    (this["attachments"] as? JsonArray)?.isNotEmpty() == true
