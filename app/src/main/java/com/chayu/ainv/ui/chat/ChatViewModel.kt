package com.chayu.ainv.ui.chat

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayu.ainv.core.chat.ReplySegmenter
import com.chayu.ainv.core.chat.replyTypingDelayMs
import com.chayu.ainv.data.persona.PersonaPrompt
import com.chayu.ainv.data.persona.PersonaRepository
import com.chayu.ainv.core.llm.LlmClient
import com.chayu.ainv.core.vision.VisionClient
import com.chayu.ainv.core.vision.VisionEvidence
import com.chayu.ainv.core.voice.AudioRecorder
import com.chayu.ainv.core.voice.VoiceClient
import com.chayu.ainv.data.ConversationRepository
import com.chayu.ainv.data.MemoryRepository
import com.chayu.ainv.data.ProviderRepository
import com.chayu.ainv.data.SettingsRepository
import com.chayu.ainv.data.model.AIProvider
import com.chayu.ainv.data.model.AppSettings
import com.chayu.ainv.data.model.ChatMessage
import com.chayu.ainv.data.model.CONVERSATION_SOURCE_QQ_USER
import com.chayu.ainv.data.model.Conversation
import com.chayu.ainv.data.model.MESSAGE_KIND_AUDIO
import com.chayu.ainv.data.model.MESSAGE_KIND_FILE
import com.chayu.ainv.data.model.MESSAGE_KIND_IMAGE
import com.chayu.ainv.data.model.ProviderType
import com.chayu.ainv.data.model.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.chayu.plugin.api.PluginBus
import com.chayu.plugin.api.PluginMessage
import com.chayu.plugin.api.PluginRegistry
import com.chayu.plugin.api.PluginTopics
import com.chayu.plugin.api.PromptContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID

/** 图片消息的识图状态：识图中，失败时换成「识图失败：<原因>」 */
internal const val VISION_PENDING_RUNNING = "识图中"
internal const val VISION_PENDING_FAILED = "识图失败："
private val VOICE_MARKS = listOf("[语音]", "【语音】")
private const val TAG_VOICE = "ChatVoice"
private val VOICE_REQUEST = Regex("语音|唱|说给我听|叫我|叫.{0,3}(哥哥|姐姐|老公|老婆|宝宝|亲爱的)")

data class ChatUiState(
    val conversations: List<Conversation> = emptyList(),
    val currentId: String? = null,
    val streaming: Boolean = false,
    val error: String? = null,
    /** 可选的供应商（启用且有 Key），模型选择弹层按它分组 */
    val providers: List<AIProvider> = emptyList(),
    val selectedProviderId: String = "",
    val selectedModel: String = ""
) {
    val current: Conversation?
        get() = conversations.firstOrNull { it.id == currentId }
}

data class PendingAttachment(val path: String, val name: String, val kind: String)

/** 输入框上方挂着的引用：只存摘要，发送时拼进请求文本 */
data class QuotedMessage(val messageId: String, val sender: String, val text: String)

data class VoiceState(
    val recording: Boolean = false,
    val recognizing: Boolean = false,
    val speaking: Boolean = false,
    val error: String? = null
)

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val settingsRepo = SettingsRepository(app)
    private val convRepo = ConversationRepository(app)
    private val memoryRepo = MemoryRepository.get(app)
    private val providerRepo = ProviderRepository.get(app)
    private val llm = LlmClient()
    private val visionClient = VisionClient()
    private val voice = VoiceClient()
    private val recorder = AudioRecorder()

    private var settings = AppSettings()
    private var providersReady = false
    private val persistMutex = Mutex()

    private val _voiceState = MutableStateFlow(VoiceState())
    val voiceState: StateFlow<VoiceState> = _voiceState.asStateFlow()

    private val _recordLevel = MutableStateFlow(0f)
    val recordLevel: StateFlow<Float> = _recordLevel.asStateFlow()
    private var levelJob: Job? = null

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    /** 消息 id → 识图状态；只在本次进程内有效，重启后按证据是否为空展示 */
    private val _visionPending = MutableStateFlow<Map<String, String>>(emptyMap())
    val visionPending: StateFlow<Map<String, String>> = _visionPending.asStateFlow()

    /** 选好但还没发送的附件：先进预选框，等用户配好文字再一起发 */
    private val _pendingAttachment = MutableStateFlow<PendingAttachment?>(null)
    val pendingAttachment: StateFlow<PendingAttachment?> = _pendingAttachment.asStateFlow()

    /** 长按消息「引用」后挂在输入框上方的消息 */
    private val _quotedMessage = MutableStateFlow<QuotedMessage?>(null)
    val quotedMessage: StateFlow<QuotedMessage?> = _quotedMessage.asStateFlow()

    /** 供聊天页读头像等外观设置，设置页改动后这里会跟着更新 */
    private val _appSettings = MutableStateFlow(AppSettings())
    val appSettings: StateFlow<AppSettings> = _appSettings.asStateFlow()

    private val _coldHint = MutableStateFlow<String?>(null)

    /** 冷落提示：她闹脾气时在聊天页顶部提醒，否则用户会以为是卡住了 */
    val coldHint: StateFlow<String?> = _coldHint.asStateFlow()

    private var coldSilenceStreak = 0

    init {
        val loaded = convRepo.load()
            .filter { it.source != CONVERSATION_SOURCE_QQ_USER }
            .sortedByDescending { it.updatedAt }
        if (loaded.isEmpty()) {
            val conv = Conversation(id = ConversationRepository.MAIN_CONVERSATION_ID)
            _uiState.value = ChatUiState(conversations = listOf(conv), currentId = conv.id)
            persist()
        } else {
            _uiState.value = ChatUiState(conversations = loaded, currentId = loaded.first().id)
        }
        viewModelScope.launch { initProviders() }
        refreshColdHint()
        // 插件（如 QQ）向会话库写入外部会话后，会话列表跟着刷新
        viewModelScope.launch {
            convRepo.revisions.drop(1).collect {
                if (!_uiState.value.streaming) reload()
            }
        }
        // 供应商或全局默认被设置页改动后，聊天页的选择与可用列表要跟着变
        viewModelScope.launch {
            providerRepo.providers.collect { if (providersReady) refreshBinding() }
        }
        viewModelScope.launch {
            settingsRepo.settings.collect { s ->
                val changed = s != settings
                settings = s
                _appSettings.value = s
                if (changed && providersReady) refreshBinding()
            }
        }
    }

    /** 首次启动完成旧配置迁移并载入供应商列表 */
    private suspend fun initProviders() {
        val original = settingsRepo.settings.first()
        val migrated = providerRepo.ensureLoaded(original)
        if (migrated != original) settingsRepo.save(migrated)
        settings = migrated
        _appSettings.value = migrated
        providersReady = true
        refreshBinding()
    }

    /** 按当前会话的绑定重算实际生效的供应商与模型，供顶部按钮与发送请求使用 */
    private fun refreshBinding() {
        val conv = _uiState.value.current
        val provider = providerRepo.resolve(settings, conv?.providerId, conv?.model)
        val usable = providerRepo.providers.value.filter { it.isUsable }
        _uiState.update {
            it.copy(
                providers = usable,
                selectedProviderId = provider.id,
                selectedModel = provider.effectiveModel
            )
        }
    }

    /**
     * 会话内切换模型：只改 providerId / model 两个字段，不动消息历史。
     * 空会话里选择视为「新会话默认」，同时写回设置里的全局默认。
     */
    fun selectModel(providerId: String, model: String) {
        if (_uiState.value.streaming) return
        val conv = _uiState.value.current ?: return
        replaceConv(conv.copy(providerId = providerId, model = model))
        if (conv.messages.isEmpty()) {
            settings = settings.copy(defaultProviderId = providerId, defaultModel = model)
            viewModelScope.launch { settingsRepo.save(settings) }
        }
        persist()
        refreshBinding()
    }

    fun newChat() {
        if (_uiState.value.streaming) return
        val conv = Conversation(id = UUID.randomUUID().toString())
        _uiState.update {
            it.copy(conversations = listOf(conv) + it.conversations, currentId = conv.id, error = null)
        }
        persist()
        refreshBinding()
    }

    fun switchChat(id: String) {
        if (_uiState.value.streaming) return
        _uiState.update { it.copy(currentId = id, error = null) }
        refreshBinding()
    }

    fun deleteChat(id: String) {
        if (_uiState.value.streaming) return
        val remain = _uiState.value.conversations.filterNot { it.id == id }
        val next = remain.ifEmpty { listOf(Conversation(id = UUID.randomUUID().toString())) }
        _uiState.update { it.copy(conversations = next, currentId = next.first().id) }
        viewModelScope.launch { convRepo.deleteConversation(id) }
        persist()
        refreshBinding()
    }

    fun clearError() = _uiState.update { it.copy(error = null) }

    /** 从文件重新载入，用于通话音结束后刷新当前会话 */
    fun reload() {
        viewModelScope.launch {
            persistMutex.withLock {
                val loaded = convRepo.load()
                    .filter { it.source != CONVERSATION_SOURCE_QQ_USER }
                    .sortedByDescending { it.updatedAt }
                if (loaded.isEmpty()) return@withLock
                _uiState.update { st ->
                    // 同 id 以文件为准：语音通话写回的问答只在文件里，
                    // 用内存快照反写会把它们盖掉。文件里缺的会话说明还没落盘，保留内存版本。
                    val missing = st.conversations.filter { m -> loaded.none { it.id == m.id } }
                    val merged = (loaded + missing).sortedByDescending { it.updatedAt }
                    val keep = merged.firstOrNull { it.id == st.currentId } ?: merged.first()
                    st.copy(conversations = merged, currentId = keep.id)
                }
            }
            refreshBinding()
        }
    }

    private fun refreshColdHint() {
        val profile = PersonaRepository.get(getApplication()).current()
        val level = PersonaPrompt.neglectAt(profile)
        val gap = gapText(profile.lastChatAt)
        _coldHint.value = when {
            level >= 80 -> "她还在生气：你已经 $gap 没好好陪她了，认真哄哄她才会理你。"
            level >= 45 -> "她有点不高兴：你已经 $gap 没好好聊了。"
            else -> null
        }
    }

    private fun gapText(lastChatAt: Long): String {
        if (lastChatAt <= 0L) return "好久"
        val hours = (System.currentTimeMillis() - lastChatAt) / 3_600_000L
        return if (hours >= 24) "${hours / 24} 天" else "${hours} 小时"
    }

    /** 冷落到家时不理人：连发三条只回最后一条；认真哄她则照常回 */
    private fun shouldStayColdSilent(text: String): Boolean {
        val profile = PersonaRepository.get(getApplication()).current()
        val level = PersonaPrompt.neglectAt(profile)
        if (level < 80 || PersonaPrompt.isSoothing(text)) {
            coldSilenceStreak = 0
            return false
        }
        coldSilenceStreak++
        return coldSilenceStreak % 3 != 0
    }

    fun send(text: String) {
        val content = text.trim()
        val attachment = _pendingAttachment.value
        val quote = _quotedMessage.value
        if (attachment != null) {
            _pendingAttachment.value = null
            _quotedMessage.value = null
            sendAttachment(attachment, content, quote)
            return
        }
        if (content.isEmpty()) return
        _quotedMessage.value = null
        val msg = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = Role.USER,
            content = content,
            quoteSender = quote?.sender.orEmpty(),
            quoteText = quote?.text.orEmpty()
        )
        deliver(msg, buildRequestText(content, quote))
    }

    /** 长按消息引用：图片和文件只引用占位摘要，文字消息引用原文 */
    fun quoteMessage(message: ChatMessage) {
        val sender = if (message.role == Role.USER) "我" else settings.characterName.ifBlank { "阿菱" }
        val text = when (message.kind) {
            MESSAGE_KIND_IMAGE -> "[图片]"
            MESSAGE_KIND_FILE -> "[文件] ${message.fileName}".trim()
            else -> message.content
        }.trim()
        if (text.isEmpty()) return
        _quotedMessage.value = QuotedMessage(message.id, sender, text)
    }

    fun clearQuote() {
        _quotedMessage.value = null
    }

    private fun buildRequestText(content: String, quote: QuotedMessage?): String =
        if (quote == null) content else "（引用${quote.sender}：${quote.text}）\n$content"

    /** 相册/拍照选完只放进预选框，不直接发送；等用户在输入框配好文字后一起发 */
    fun attachImage(uri: Uri) = attachMedia(uri, MESSAGE_KIND_IMAGE)

    fun attachImage(path: String) = attachMedia(Uri.fromFile(File(path)), MESSAGE_KIND_IMAGE)

    fun attachFile(uri: Uri, displayName: String = "") = attachMedia(uri, MESSAGE_KIND_FILE, displayName)

    fun clearPendingAttachment() {
        _pendingAttachment.value = null
    }

    private fun attachMedia(uri: Uri, kind: String, displayName: String = "") {
        viewModelScope.launch {
            val stored = withContext(Dispatchers.IO) {
                val name = displayName.ifBlank { queryDisplayName(uri) }
                copyIntoMedia(uri, kind, name)
            }
            if (stored == null) {
                _uiState.update { it.copy(error = "文件读取失败，请重新选择") }
                return@launch
            }
            _pendingAttachment.value = PendingAttachment(stored.first.absolutePath, stored.second, kind)
        }
    }

    /** 附件和文字合成一条用户消息发出；图片先识图再交给聊天模型 */
    private fun sendAttachment(attachment: PendingAttachment, caption: String, quote: QuotedMessage?) {
        if (_uiState.value.streaming) {
            _uiState.update { it.copy(error = "正在回复中，稍等一下再发") }
            return
        }
        viewModelScope.launch {
            val file = File(attachment.path)
            if (!file.exists()) {
                _uiState.update { it.copy(error = "附件读取失败，请重新选择") }
                return@launch
            }
            val placeholder = if (attachment.kind == MESSAGE_KIND_IMAGE) "[图片]" else "[文件: ${attachment.name}]"
            val userMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                role = Role.USER,
                content = caption.ifBlank { placeholder },
                kind = attachment.kind,
                mediaPath = file.absolutePath,
                fileName = attachment.name,
                quoteSender = quote?.sender.orEmpty(),
                quoteText = quote?.text.orEmpty()
            )
            val baseText = if (caption.isBlank()) placeholder else caption + "\n" + placeholder
            val requestText = if (quote == null) baseText else "（引用${quote.sender}：${quote.text}）\n$baseText"
            if (attachment.kind != MESSAGE_KIND_IMAGE || !settings.visionEnabled || !visionConfigured(settings)) {
                deliver(userMsg, requestText)
                return@launch
            }
            // 识图要几十秒，先把消息交给会话并落盘：识别失败或中途被杀时消息不会丢，气泡上也有地方标状态
            if (!appendUserMessage(userMsg)) return@launch
            _visionPending.update { it + (userMsg.id to VISION_PENDING_RUNNING) }
            val latest = runCatching { settingsRepo.settings.first() }.getOrDefault(settings)
            val attempt = runCatching { visionClient.describe(file.absolutePath, latest, providerRepo) }
            val raw = attempt.getOrNull()
            if (!raw.isNullOrBlank()) {
                updateEvidence(userMsg.id, raw)
                _visionPending.update { it - userMsg.id }
                persist()
                deliverAppended(userMsg.id, visionText(requestText, raw))
            } else {
                // 失败只标在气泡上，不弹全局错误，聊天退回占位文本照常进行
                val reason = attempt.exceptionOrNull()?.message ?: "识别失败"
                _visionPending.update { it + (userMsg.id to VISION_PENDING_FAILED + reason) }
                deliverAppended(userMsg.id, requestText)
            }
        }
    }

    /** 没选视觉供应商、没填模型也没填自定义端点时不去识图：默认供应商多半是纯文本模型，试了只会白白报错 */
    private fun visionConfigured(s: AppSettings): Boolean {
        if (s.visionBaseUrl.isNotBlank() || s.visionModel.isNotBlank()) return true
        val provider = providerRepo.resolveForVision(s) ?: return false
        // 没单独指定时由视觉客户端从该供应商的模型里自动挑可识图的，不再要求手动配置
        return provider.models.isNotEmpty() || provider.effectiveModel.isNotBlank()
    }

    /** 复制到 filesDir/chat_media/<uuid>.<ext>，返回落盘文件与显示名；失败返回 null */
    private fun copyIntoMedia(uri: Uri, kind: String, requestedName: String): Pair<File, String>? =
        runCatching {
            val app = getApplication<Application>()
            val name = requestedName.ifBlank { "未命名文件" }
            val ext = name.substringAfterLast('.', "").ifBlank {
                MimeTypeMap.getSingleton()
                    .getExtensionFromMimeType(app.contentResolver.getType(uri))
                    ?: if (kind == MESSAGE_KIND_IMAGE) "jpg" else "bin"
            }
            val dir = File(app.filesDir, "chat_media").apply { mkdirs() }
            val target = File(dir, "${UUID.randomUUID()}.$ext")
            val input = app.contentResolver.openInputStream(uri)
                ?: error("无法读取所选文件")
            input.use { src -> target.outputStream().use { dst -> src.copyTo(dst) } }
            target to name
        }.getOrNull()

    /** 文件选择器给的只是 Uri，显示名要从 OpenableColumns 取 */
    private fun queryDisplayName(uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment.orEmpty()
        val cursor = runCatching {
            getApplication<Application>().contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        }.getOrNull() ?: return uri.lastPathSegment.orEmpty()
        cursor.use { c ->
            if (c.moveToFirst()) {
                val index = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return c.getString(index).orEmpty()
            }
        }
        return uri.lastPathSegment.orEmpty()
    }

    /** 追加用户消息 + 空回复占位，然后照常流式请求模型 */
    private fun deliver(userMsg: ChatMessage, requestText: String) {
        val state = _uiState.value
        if (state.streaming) return

        val conv = state.current ?: return
        if (state.providers.isEmpty()) {
            _uiState.update { it.copy(error = "还没有可用的 AI 供应商，请先到 AI 供应商里添加一个并填好 Key") }
            return
        }
        if (state.selectedModel.isBlank()) {
            _uiState.update { it.copy(error = "当前供应商还没有选择模型，请先到 AI 供应商里拉取") }
            return
        }
        val replyId = UUID.randomUUID().toString()
        val replyMsg = ChatMessage(id = replyId, role = Role.ASSISTANT, content = "")

        refreshColdHint()
        if (shouldStayColdSilent(userMsg.content)) {
            // 只落用户消息、不发请求：她在赌气，不想出声
            val silent = conv.copy(
                title = if (conv.messages.isEmpty()) userMsg.content.take(18) else conv.title,
                messages = conv.messages + userMsg,
                updatedAt = System.currentTimeMillis()
            )
            replaceConv(silent)
            persist()
            publishPluginChat(silent, PluginMessage.ROLE_USER, userMsg.content, userMsg.timestamp)
            _coldHint.value = "她没有回你：你已经 ${gapText(PersonaRepository.get(getApplication()).current().lastChatAt)} 没好好陪她了，还在生气。认真哄哄她。"
            return
        }

        val updated = conv.copy(
            title = if (conv.messages.isEmpty()) userMsg.content.take(18) else conv.title,
            messages = conv.messages + userMsg + replyMsg,
            updatedAt = System.currentTimeMillis()
        )
        replaceConv(updated)
        _uiState.update { it.copy(streaming = true, error = null) }

        publishPluginChat(updated, PluginMessage.ROLE_USER, userMsg.content, userMsg.timestamp)
        streamReply(conv, replyId, withEvidence(conv.messages + userMsg), requestText)
    }

    /** 只追加用户消息并落盘，不发请求；识图前先调它，拿不到会话或没选模型时返回 false */
    private fun appendUserMessage(userMsg: ChatMessage): Boolean {
        val state = _uiState.value
        val conv = state.current ?: return false
        if (state.selectedModel.isBlank()) {
            _uiState.update { it.copy(error = "当前供应商还没有选择模型，请先到 AI 供应商里拉取") }
            return false
        }
        val updated = conv.copy(
            title = if (conv.messages.isEmpty()) userMsg.content.take(18) else conv.title,
            messages = conv.messages + userMsg,
            updatedAt = System.currentTimeMillis()
        )
        replaceConv(updated)
        persist()
        return true
    }

    /** 语义与 deliver 相同，但用户消息已经在会话里了：只补一条空回复占位再开流 */
    private fun deliverAppended(userMsgId: String, requestText: String) {
        val state = _uiState.value
        if (state.streaming) return
        val conv = state.conversations.firstOrNull { c -> c.messages.any { it.id == userMsgId } }
            ?: return
        if (state.selectedModel.isBlank()) {
            _uiState.update { it.copy(error = "当前供应商还没有选择模型，请先到 AI 供应商里拉取") }
            return
        }
        val replyId = UUID.randomUUID().toString()
        val replyMsg = ChatMessage(id = replyId, role = Role.ASSISTANT, content = "")
        val updated = conv.copy(
            // 新会话的第一条用户消息已经落盘，标题在这里补
            title = if (conv.messages.size == 1) conv.messages.first().content.take(18) else conv.title,
            messages = conv.messages + replyMsg,
            updatedAt = System.currentTimeMillis()
        )
        if (conv.id == state.currentId) {
            replaceConv(updated)
        } else {
            // 识图期间用户可能已经切到别的会话，回复只写进原会话，不把他拽回去
            _uiState.update { st ->
                st.copy(conversations = st.conversations.map { if (it.id == updated.id) updated else it })
            }
        }
        _uiState.update { it.copy(streaming = true, error = null) }

        streamReply(conv, replyId, withEvidence(conv.messages), requestText)
    }

    /** 真正发给聊天模型的文本：占位文本 + 证据块，记忆抽取因此也能记住图片内容 */
    private fun visionText(placeholder: String, raw: String): String {
        val block = VisionEvidence.parse(raw)?.toPromptBlock().orEmpty()
        return if (block.isEmpty()) placeholder else placeholder + "\n" + block
    }

    /** 图片消息进历史时把证据块接在占位文本后面，纯文本模型才能读到图里的内容 */
    private fun withEvidence(messages: List<ChatMessage>): List<ChatMessage> {
        // 关掉视觉开关后不再把已存证据喂给模型
        if (!settings.visionEnabled) return messages
        return messages.map { m ->
            if (m.kind != MESSAGE_KIND_IMAGE || m.evidence.isBlank()) {
                m
            } else {
                val block = VisionEvidence.parse(m.evidence)?.toPromptBlock().orEmpty()
                if (block.isEmpty()) m else m.copy(content = m.content + "\n" + block)
            }
        }
    }

    private fun updateEvidence(msgId: String, evidence: String) {
        _uiState.update { st ->
            st.copy(
                conversations = st.conversations.map { c ->
                    if (c.messages.none { it.id == msgId }) c
                    else c.copy(
                        messages = c.messages.map { m ->
                            if (m.id == msgId) m.copy(evidence = evidence) else m
                        },
                        updatedAt = System.currentTimeMillis()
                    )
                }
            )
        }
    }

    /** 气泡上的重试：重新识别并把证据写回同一消息，不重发请求 */
    fun retryVision(messageId: String) {
        val msg = _uiState.value.conversations
            .asSequence()
            .flatMap { it.messages.asSequence() }
            .firstOrNull { it.id == messageId } ?: return
        if (msg.kind != MESSAGE_KIND_IMAGE || msg.mediaPath.isBlank()) return
        if (msg.evidence.isNotBlank()) return
        if (_visionPending.value[messageId] == VISION_PENDING_RUNNING) return
        viewModelScope.launch {
            _visionPending.update { it + (messageId to VISION_PENDING_RUNNING) }
            val latest = runCatching { settingsRepo.settings.first() }.getOrDefault(settings)
            val attempt = runCatching { visionClient.describe(msg.mediaPath, latest, providerRepo) }
            val raw = attempt.getOrNull()
            if (!raw.isNullOrBlank()) {
                updateEvidence(messageId, raw)
                _visionPending.update { it - messageId }
                persist()
            } else {
                val reason = attempt.exceptionOrNull()?.message ?: "识别失败"
                _visionPending.update { it + (messageId to VISION_PENDING_FAILED + reason) }
            }
        }
    }

    private fun streamReply(
        conv: Conversation,
        replyId: String,
        historyForLlm: List<ChatMessage>,
        requestText: String
    ) {
        viewModelScope.launch {
            if (!providersReady) initProviders()
            val latest = runCatching { settingsRepo.settings.first() }.getOrDefault(settings)
            settings = latest
            val memoryBlock = runCatching {
                memoryRepo.recall(settings, requestText)
            }.getOrElse { "" }
            // 插件（如情绪引擎）可以在本轮对话里追加一段提示词
            val pluginBlocks = runCatching {
                PluginRegistry.promptBlocks(
                    PromptContext(
                        source = PromptContext.SOURCE_APP,
                        sessionKey = conv.id,
                        userText = requestText,
                        characterName = settings.characterName
                    )
                )
            }.getOrDefault(emptyList())
            val extraBlocks = buildString {
                // 每轮重新生成，时间才不会停在会话开头
                append("\n\n【当前时间】").append(currentTimeText())
                    .append("。用户问日期、星期、几点时以这个为准，不要凭记忆猜。")
                if (memoryBlock.isNotEmpty()) append("\n\n").append(memoryBlock)
                pluginBlocks.forEach { append("\n\n").append(it) }
                append("\n\n【语音回复】有些话更适合用语音说：叫对方的爱称（哥哥、老公、宝宝之类）、撒娇、唱歌、很重地抱怨或告白。")
                    .append("对方明确要你发语音、要你叫某个称呼、唱歌时，一定要用语音回复。")
                    .append("这种时候在回复最前面写 [语音]，后面紧跟要说的话；其他情况不要写这个标记，也不要输出任何方括号标记。")
            }
            val personaText = PersonaPrompt.render(
                PersonaRepository.get(getApplication()).current(),
                settings.characterName
            )
            val chatSettings = settings.copy(systemPrompt = personaText + extraBlocks)
            val provider = providerRepo.resolve(settings, conv.providerId, conv.model)
            val buffer = StringBuilder()
            // 只有 OpenAI 兼容协议有统一的工具格式；其它协议退回普通纯文本对话
            val tools = if (provider.type == ProviderType.OPENAI) listOf(SET_AVATAR_TOOL, GET_TIME_TOOL) else emptyList()
            val toolSettings = if (tools.isEmpty()) chatSettings else chatSettings.copy(
                systemPrompt = chatSettings.systemPrompt + TOOL_PROMPT
            )
            var toolOutcome: String? = null
            var toolUsed: String? = null
            // 一条回复拆成多个气泡：模型按约定换行分条，条与条之间停一下像在打字
            val segmenter = ReplySegmenter()
            var bubbleId: String? = replyId
            // 模型想用语音时会在最前面写 [语音]，这里剥掉标记再显示
            var voiceState = 0
            var voiceReply = false
            val voiceBuffer = StringBuilder()
            // 语音模式先汇着不显示文字，合成好再一次性弹出语音条
            var silent = VOICE_REQUEST.containsMatchIn(requestText)
            if (silent) patchMessage(conv.id, replyId, "…")
            suspend fun renderText(delta: String) {
                for (segment in segmenter.feed(delta)) {
                    val target = bubbleId ?: appendAssistantBubble(conv.id).also { bubbleId = it }
                    patchMessage(conv.id, target, segment)
                    bubbleId = null
                    delay(replyTypingDelayMs(segment))
                }
                val live = segmenter.pending()
                if (live.isNotEmpty()) {
                    val target = bubbleId ?: appendAssistantBubble(conv.id).also { bubbleId = it }
                    patchMessage(conv.id, target, live)
                }
            }
            suspend fun emitContent(delta: String) {
                buffer.append(delta)
                if (silent) return
                renderText(delta)
            }
            suspend fun emit(delta: String) {
                if (voiceState != 0) {
                    emitContent(delta)
                    return
                }
                voiceBuffer.append(delta)
                val candidate = voiceBuffer.toString()
                val trimmed = candidate.trimStart()
                val mark = VOICE_MARKS.firstOrNull { trimmed.startsWith(it) }
                when {
                    trimmed.isEmpty() -> Unit
                    mark != null -> {
                        voiceState = 1
                        voiceReply = true
                        silent = true
                        voiceBuffer.clear()
                        val rest = trimmed.substring(mark.length).trimStart()
                        if (rest.isNotEmpty()) emitContent(rest)
                    }
                    VOICE_MARKS.any { it.startsWith(trimmed) } -> Unit
                    else -> {
                        voiceState = 2
                        emitContent(candidate)
                        voiceBuffer.clear()
                    }
                }
            }
            try {
                llm.streamChatWithTools(provider, toolSettings, historyForLlm, tools).collect { event ->
                    when (event) {
                        is LlmClient.LlmEvent.Text -> emit(event.delta)
                        is LlmClient.LlmEvent.ToolCall -> {
                            when (event.name) {
                                SET_AVATAR_TOOL_NAME -> {
                                    val target = toolArg(event.arguments, "target") ?: "other"
                                    val source = toolArg(event.arguments, "source") ?: "last_user_image"
                                    toolOutcome = applyAvatar(target, source)
                                    toolUsed = SET_AVATAR_TOOL_NAME
                                }
                                GET_TIME_TOOL_NAME -> {
                                    toolOutcome = currentTimeText()
                                    toolUsed = GET_TIME_TOOL_NAME
                                }
                            }
                        }
                    }
                }
                val outcome = toolOutcome
                if (outcome != null) {
                    // 工具真的执行完了再让模型收尾，避免它只口头声称自己换了头像
                    if (buffer.isNotEmpty()) emit("\n\n")
                    val followUp = historyForLlm + ChatMessage(
                        id = UUID.randomUUID().toString(),
                        role = Role.USER,
                        content = "（系统：${toolUsed ?: "工具"} 已执行，结果：$outcome。请用一两句口语化的话回应用户，不要提到工具、系统或这段提示。）"
                    )
                    llm.streamChat(provider, chatSettings, followUp).collect { delta -> emit(delta) }
                }
                if (buffer.isEmpty() && outcome != null) {
                    emit(if (outcome.startsWith("成功")) "换好啦。" else outcome)
                }
                // 整段只写了标记前缀时把残留吐出来，避免吞字
                if (voiceState == 0 && voiceBuffer.isNotEmpty()) {
                    emitContent(voiceBuffer.toString())
                    voiceBuffer.clear()
                }
                var voiced = false
                if ((voiceReply || silent) && settings.voiceEnabled) {
                    val path = runCatching { synthesizeVoice(buffer.toString()) }.getOrNull()
                    if (path != null) {
                        patchMessageAudio(conv.id, replyId, path, buffer.toString())
                        voiced = true
                    }
                }
                if (!voiced && silent) {
                    renderText(buffer.toString())
                }
                val rest = segmenter.flush()
                if (rest.isNotEmpty()) {
                    val target = bubbleId ?: appendAssistantBubble(conv.id).also { bubbleId = it }
                    patchMessage(conv.id, target, rest)
                    bubbleId = null
                }
            } catch (e: Exception) {
                val message = e.message ?: "请求失败"
                bubbleId?.let { target ->
                    val partial = segmenter.pending()
                    patchMessage(
                        conv.id,
                        target,
                        if (partial.isEmpty()) "" else "$partial\n\n（中断：$message）"
                    )
                }
                _uiState.update { it.copy(error = message) }
            } finally {
                _uiState.update { it.copy(streaming = false) }
                persist()
                publishPluginChat(conv, PluginMessage.ROLE_ASSISTANT, buffer.toString(), System.currentTimeMillis())
                memoryRepo.recordTurn(settings, conv.id, requestText, buffer.toString())
                refreshColdHint()
            }
        }
    }

    private fun replaceConv(conv: Conversation) {
        _uiState.update { st ->
            st.copy(
                conversations = st.conversations.map { if (it.id == conv.id) conv else it },
                currentId = conv.id
            )
        }
    }

    /** 追加一条空的助手消息，用来把回复拆成多个气泡 */
    private fun appendAssistantBubble(convId: String): String {
        val id = UUID.randomUUID().toString()
        val message = ChatMessage(id = id, role = Role.ASSISTANT, content = "")
        _uiState.update { st ->
            st.copy(
                conversations = st.conversations.map { c ->
                    if (c.id != convId) c
                    else c.copy(messages = c.messages + message, updatedAt = System.currentTimeMillis())
                }
            )
        }
        return id
    }

    private fun patchMessage(convId: String, msgId: String, content: String) {
        _uiState.update { st ->
            st.copy(
                conversations = st.conversations.map { c ->
                    if (c.id != convId) c
                    else c.copy(
                        messages = c.messages.map { m ->
                            if (m.id == msgId) m.copy(content = content) else m
                        },
                        updatedAt = System.currentTimeMillis()
                    )
                }
            )
        }
    }

    /** 把本轮第一条气泡标成语音消息 */
    private fun patchMessageAudio(convId: String, msgId: String, path: String, content: String) {
        _uiState.update { st ->
            st.copy(
                conversations = st.conversations.map { c ->
                    if (c.id != convId) c
                    else c.copy(
                        messages = c.messages.map { m ->
                            if (m.id == msgId) {
                                m.copy(content = content, kind = MESSAGE_KIND_AUDIO, mediaPath = path)
                            } else {
                                m
                            }
                        },
                        updatedAt = System.currentTimeMillis()
                    )
                }
            )
        }
    }

    /** 用已安装的语音插件合成这一轮回复，返回落盘的 wav 路径 */
    private suspend fun synthesizeVoice(text: String): String? {
        val synthesizer = PluginRegistry.synthesizer()
        if (synthesizer == null) {
            Log.w(TAG_VOICE, "没有可用的语音合成插件")
            return null
        }
        val spoken = VOICE_MARKS.fold(text) { acc, mark -> acc.replace(mark, "") }.trim().take(200)
        if (spoken.isEmpty()) return null
        val bytes = runCatching { synthesizer.synthesize(spoken) }.getOrElse {
            Log.w(TAG_VOICE, "语音合成失败：${it.message ?: it.javaClass.simpleName}")
            return null
        }
        if (bytes.isEmpty()) {
            Log.w(TAG_VOICE, "语音合成返回空音频")
            return null
        }
        val dir = File(getApplication<Application>().filesDir, "chat_media").apply { mkdirs() }
        val file = File(dir, "${UUID.randomUUID()}.wav")
        withContext(Dispatchers.IO) { file.writeBytes(bytes) }
        return file.absolutePath
    }

    private val _playingAudio = MutableStateFlow<String?>(null)

    /** 正在播放的语音消息路径，气泡据此显示播放状态 */
    val playingAudio: StateFlow<String?> = _playingAudio.asStateFlow()

    fun playAudio(path: String) {
        if (path.isBlank()) return
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { File(path).readBytes() }.getOrNull()
            } ?: return@launch
            voice.stopPlayback()
            _playingAudio.value = path
            try {
                voice.play(bytes)
            } finally {
                _playingAudio.value = null
            }
        }
    }

    /** 把本地会话的新消息广播给插件（如情绪引擎） */
    private fun publishPluginChat(conv: Conversation, role: String, text: String, at: Long) {
        if (text.isBlank()) return
        runCatching {
            PluginBus.publish(
                PluginTopics.CHAT_MESSAGE,
                buildJsonObject {
                    put("source", PromptContext.SOURCE_APP)
                    put("sessionKey", conv.id)
                    put("role", role)
                    put("text", text)
                    put("at", if (at > 0) at else System.currentTimeMillis())
                }.toString()
            )
        }
    }

    /**
     * 只保存当前会话。早期版本把整个内存列表写给 saveAll，
     * 插件（QQ）往其它会话追加的消息会在下一次保存时被整段覆盖。
     */    private fun persist() {
        val state = _uiState.value
        val current = state.conversations.firstOrNull { it.id == state.currentId } ?: return
        viewModelScope.launch {
            persistMutex.withLock {
                convRepo.saveConversation(current)
            }
        }
    }

    // ---- 语音 ----

    fun startRecord() {
        if (_voiceState.value.recording || _uiState.value.streaming) return
        // 正在放她的语音时先停掉，否则会把外放录进去
        voice.stopPlayback()
        if (!settings.voiceEnabled) {
            _voiceState.value = VoiceState(error = "语音插件已关闭，可在插件页打开")
            return
        }
        if (recorder.start()) {
            _voiceState.value = VoiceState(recording = true)
            levelJob?.cancel()
            levelJob = viewModelScope.launch {
                while (true) {
                    _recordLevel.value = recorder.level
                    kotlinx.coroutines.delay(50)
                }
            }
        } else {
            _voiceState.value = VoiceState(error = "无法开始录音，请检查麦克风权限")
        }
    }

    fun cancelRecord() {
        levelJob?.cancel()
        levelJob = null
        _recordLevel.value = 0f
        recorder.cancel()
        _voiceState.value = VoiceState()
    }

    fun stopRecordAndSend() {
        if (!_voiceState.value.recording) return
        levelJob?.cancel()
        levelJob = null
        _recordLevel.value = 0f
        val wav = recorder.stop()
        if (wav == null) {
            _voiceState.value = VoiceState(error = "录音太短")
            return
        }
        _voiceState.value = VoiceState(recognizing = true)
        viewModelScope.launch {
            try {
                val text = voice.transcribe(wav)
                if (text.isBlank()) {
                    _voiceState.value = VoiceState(error = "没听清，再说一次")
                } else {
                    _voiceState.value = VoiceState()
                    send(text)
                }
            } catch (e: Exception) {
                _voiceState.value = VoiceState(error = e.message ?: "识别失败")
            }
        }
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        if (_voiceState.value.speaking) return
        viewModelScope.launch {
            _voiceState.value = _voiceState.value.copy(speaking = true)
            try {
                val wav = voice.synthesize(text.take(300))
                voice.play(wav)
            } catch (e: Exception) {
                _voiceState.value = _voiceState.value.copy(error = "朗读失败：${e.message}")
            } finally {
                _voiceState.value = _voiceState.value.copy(speaking = false)
            }
        }
    }

    fun clearVoiceError() {
        _voiceState.value = _voiceState.value.copy(error = null)
    }

    override fun onCleared() {
        recorder.cancel()
        voice.stopPlayback()
        super.onCleared()
    }

    /** set_avatar 工具：target=other 换阿菱的头像，self 换用户的头像；source 决定用哪张图 */
    private suspend fun applyAvatar(target: String, source: String): String {
        val self = target == "self"
        val who = if (self) "你的头像" else "阿菱的头像"
        val current = if (self) settings.avatarSelfPath else settings.avatarOtherPath
        val history = if (self) settings.avatarSelfHistory else settings.avatarOtherHistory

        if (source == "previous") {
            // 旧数据没有历史记录时，从头像目录里找回最近一张，避免升级后第一次换不回去
            val prev = history.lastOrNull() ?: latestAvatarOnDisk(self, current)
            if (prev == null) {
                return if (current.isBlank()) "${who}现在就是默认头像" else "没有记下${who}的上一张，换不回去"
            }
            if (!File(prev).exists()) return "上一张头像的图片找不到了"
            updateAvatar(self, prev, (history.dropLast(1) + current).filter { it.isNotBlank() })
            return "成功，已把${who}换回上一张"
        }
        if (source == "default") {
            updateAvatar(self, "", (history + current).filter { it.isNotBlank() })
            return "成功，已把${who}恢复成默认头像"
        }

        val image = _uiState.value.current?.messages?.lastOrNull {
            it.role == Role.USER && it.kind == MESSAGE_KIND_IMAGE && it.mediaPath.isNotBlank()
        } ?: return "没有找到你发来的图片"
        val sourceFile = File(image.mediaPath)
        if (!sourceFile.exists()) return "图片文件不存在了"
        val stored = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(getApplication<Application>().filesDir, "avatars").apply { mkdirs() }
                val prefix = if (self) "self" else "other"
                val ext = sourceFile.extension.ifBlank { "jpg" }
                val target = File(dir, "${prefix}_${System.currentTimeMillis()}.$ext")
                sourceFile.copyTo(target, overwrite = true)
                target.absolutePath
            }.getOrNull()
        } ?: return "头像保存失败"
        updateAvatar(self, stored, (history + current).filter { it.isNotBlank() })
        return "成功，已把${who}换成用户刚发的那张图"
    }

    private suspend fun updateAvatar(self: Boolean, path: String, history: List<String>) {
        settings = if (self) {
            settings.copy(avatarSelfPath = path, avatarSelfHistory = history)
        } else {
            settings.copy(avatarOtherPath = path, avatarOtherHistory = history)
        }
        settingsRepo.save(settings)
        _appSettings.value = settings
    }

    private fun toolArg(arguments: String, key: String): String? =
        runCatching {
            Json.parseToJsonElement(arguments).jsonObject[key]?.jsonPrimitive?.contentOrNull
        }.getOrNull()

    /** 设备本地时间，供 get_current_time 工具返回 */
    private fun currentTimeText(): String {
        val now = java.time.ZonedDateTime.now()
        val text = now.format(
            java.time.format.DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE HH:mm", java.util.Locale.CHINA)
        )
        return "$text（时区 ${now.zone.id}）"
    }

    private fun latestAvatarOnDisk(self: Boolean, current: String): String? = runCatching {        val prefix = if (self) "self_" else "other_"
        File(getApplication<Application>().filesDir, "avatars").listFiles()
            ?.filter { it.name.startsWith(prefix) && it.absolutePath != current }
            ?.maxByOrNull { it.lastModified() }
            ?.absolutePath
        }.getOrNull()

    private companion object {
        const val SET_AVATAR_TOOL_NAME = "set_avatar"

        const val GET_TIME_TOOL_NAME = "get_current_time"

        val GET_TIME_TOOL = LlmClient.LlmTool(
            name = GET_TIME_TOOL_NAME,
            description = "获取当前的本地日期、星期和时间。用户问现在几点、今天几号、今天星期几时调用。",
            parametersJson = """{"type":"object","properties":{}}"""
        )

        val SET_AVATAR_TOOL = LlmClient.LlmTool(
            name = SET_AVATAR_TOOL_NAME,
            description = "更换头像。target=other 换阿菱自己的头像，target=self 换用户的头像；" +
                "source=last_user_image 用用户最近发来的图片，source=previous 换回上一张，source=default 恢复默认头像。",
            parametersJson = """{"type":"object","properties":{"target":{"type":"string","enum":["other","self"],"description":"other 换阿菱自己的头像，self 换用户的头像"},"source":{"type":"string","enum":["last_user_image","previous","default"],"description":"last_user_image 用用户最近发来的图片；previous 换回上一张；default 恢复默认头像"}},"required":["target","source"]}"""
        )

        const val TOOL_PROMPT =
            "\n\n【工具】你可以调用 set_avatar 换头像：" +
                "target=other 换你自己的头像，target=self 换用户（我）的头像；" +
                "source=last_user_image 用用户最近发来的图片，source=previous 换回上一张，source=default 恢复默认头像。" +
                "用户让你换头像、换回原头像、或把他的头像换成某张图时，必须调用 set_avatar，" +
                "不要只口头答应或假装已经换好；只有工具返回成功后才能说已经换好了。" +
                "\n\n【时间】你不知道当前的日期和时间，也不要不靠工具硬猜。" +
                "用户问今天几号、星期几、现在几点，或需要知道当前时间（比如“几点该睡了”）时，" +
                "必先调用 get_current_time 拿准确时间再回答。"
    }
}
