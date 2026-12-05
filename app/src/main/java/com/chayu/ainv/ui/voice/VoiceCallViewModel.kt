package com.chayu.ainv.ui.voice

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayu.ainv.core.llm.LlmClient
import com.chayu.ainv.data.persona.PersonaPrompt
import com.chayu.ainv.data.persona.PersonaRepository
import com.chayu.ainv.core.voice.VadRecorder
import com.chayu.ainv.core.voice.VoiceClient
import com.chayu.ainv.data.ConversationRepository
import com.chayu.ainv.data.MemoryRepository
import com.chayu.ainv.data.ProviderRepository
import com.chayu.ainv.data.SettingsRepository
import com.chayu.ainv.data.model.AIProvider
import com.chayu.ainv.data.model.ChatMessage
import com.chayu.ainv.data.model.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

enum class CallPhase { IDLE, LISTENING, THINKING, SPEAKING }

data class CallState(
    val phase: CallPhase = CallPhase.IDLE,
    val level: Float = 0f,
    val userText: String = "",
    val replyText: String = "",
    val error: String? = null,
    val history: List<Pair<String, String>> = emptyList()
)

class VoiceCallViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SettingsRepository(app)
    private val convRepo = ConversationRepository(app)
    private val memoryRepo = MemoryRepository.get(app)
    private val providerRepo = ProviderRepository.get(app)
    private val voice = VoiceClient()
    private val llm = LlmClient()

    private val _state = MutableStateFlow(CallState())
    val state: StateFlow<CallState> = _state.asStateFlow()

    private var vad: VadRecorder? = null
    private var llmJob: Job? = null
    private var playerJob: Job? = null
    private var sentenceQueue = Channel<String>(Channel.UNLIMITED)

    private val history = mutableListOf<ChatMessage>()
    private var pendingSentences = 0
    private var conversationId: String? = null

    fun startCall(convId: String) {
        if (vad?.isRunning == true) return
        conversationId = convId.ifBlank { null }
        history.clear()
        // 接上当前会话的历史，让通话与文字聊天是同一个人格记忆
        conversationId?.let { id ->
            convRepo.load().firstOrNull { it.id == id }?.messages
                ?.filter { it.role != Role.SYSTEM && it.content.isNotBlank() }
                ?.takeLast(HISTORY_PREFETCH)
                ?.let { history.addAll(it) }
        }
        _state.value = CallState(phase = CallPhase.LISTENING)
        sentenceQueue = Channel(Channel.UNLIMITED)
        pendingSentences = 0

        vad = VadRecorder(
            onSpeechStart = { onUserStartedSpeaking() },
            onSpeechEnd = { wav -> onUserFinished(wav) },
            onLevel = { lv -> _state.value = _state.value.copy(level = lv) }
        ).also { r ->
            if (!r.start()) {
                _state.value = _state.value.copy(error = "无法启动麦克风，请检查权限")
            }
        }
        startPlayerLoop()
    }

    fun endCall() {
        interruptAll()
        vad?.stop()
        vad = null
        voice.stopPlayback()
        sentenceQueue.close()
        _state.value = CallState(phase = CallPhase.IDLE)
    }

    /** 用户开口：若正在播报则立即打断 */
    private fun onUserStartedSpeaking() {
        if (_state.value.phase == CallPhase.SPEAKING || _state.value.phase == CallPhase.THINKING) {
            interruptAll()
            _state.value = _state.value.copy(phase = CallPhase.LISTENING, replyText = "")
        }
    }

    private fun interruptAll() {
        llmJob?.cancel()
        llmJob = null
        voice.stopPlayback()
        drainQueue()
        vad?.speakingMode = false
    }

    private fun drainQueue() {
        while (true) {
            val r = sentenceQueue.tryReceive()
            if (r.isSuccess) continue
            break
        }
        pendingSentences = 0
    }

    private fun onUserFinished(wav: ByteArray) {
        viewModelScope.launch {
            if (_state.value.phase == CallPhase.SPEAKING) interruptAll()
            _state.value = _state.value.copy(phase = CallPhase.THINKING, level = 0f, error = null)

            val settings = repo.settings.first()
            val text = try {
                voice.transcribe(wav)
            } catch (e: Exception) {
                _state.value = _state.value.copy(phase = CallPhase.LISTENING, error = "识别失败：${e.message}")
                return@launch
            }
            if (text.isBlank()) {
                _state.value = _state.value.copy(phase = CallPhase.LISTENING)
                return@launch
            }

            _state.value = _state.value.copy(userText = text, replyText = "")
            val userMsg = ChatMessage(id = UUID.randomUUID().toString(), role = Role.USER, content = text)
            history += userMsg
            appendToConversation(userMsg)

            val memoryBlock = runCatching {
                memoryRepo.recall(settings, text)
            }.getOrElse { "" }
            // 通话也跟随会话绑定的供应商；首次进入时顺便完成旧配置迁移
            var effective = settings
            val migrated = providerRepo.ensureLoaded(settings)
            if (migrated != settings) {
                repo.save(migrated)
                effective = migrated
            }
            val conv = convRepo.load().firstOrNull { it.id == conversationId }
            val provider = providerRepo.resolve(effective, conv?.providerId, conv?.model)
            val personaText = PersonaPrompt.render(
                PersonaRepository.get(getApplication()).current(),
                effective.characterName
            )
            llmJob = launch { runLlm(personaText, history, effective, provider, memoryBlock) }
        }
    }

    private fun buildCallPrompt(userPrompt: String): String {
        val persona = userPrompt.trim()
        // 通话链路不带工具，时间直接写进提示，避免模型猜日期
        val now = java.time.ZonedDateTime.now()
        val timeText = now.format(
            java.time.format.DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE HH:mm", java.util.Locale.CHINA)
        )
        return persona + CALL_CONSTRAINT +
            "\n\n【当前时间】$timeText（时区 ${now.zone.id}）。回答时间类问题以这个为准。"
    }

    private suspend fun runLlm(
        systemPrompt: String,
        msgs: List<ChatMessage>,
        settings: com.chayu.ainv.data.model.AppSettings,
        provider: AIProvider,
        memoryBlock: String
    ) {
        val buffer = StringBuilder()
        vad?.speakingMode = true
        val basePrompt = buildCallPrompt(systemPrompt)
        val callSettings = settings.copy(
            systemPrompt = if (memoryBlock.isBlank()) basePrompt else basePrompt + "\n\n" + memoryBlock,
            maxTokens = minOf(settings.maxTokens, CALL_MAX_TOKENS),
            historyLimit = minOf(settings.historyLimit, 10)
        )
        try {
            llm.streamChat(provider, callSettings, msgs).collect { delta ->
                buffer.append(delta)
                _state.value = _state.value.copy(replyText = buffer.toString())
            }

            // 整段一次合成：和 QQ 机器人一致，句间语气连贯，逐句拆开会显得生硬
            val full = buffer.toString().trim()
            if (full.isNotEmpty()) {
                pendingSentences++
                sentenceQueue.trySend(full)
                val replyMsg = ChatMessage(id = UUID.randomUUID().toString(), role = Role.ASSISTANT, content = full)
                history += replyMsg
                appendToConversation(replyMsg)
                memoryRepo.recordTurn(settings, conversationId.orEmpty(), msgs.lastOrNull { it.role == Role.USER }?.content.orEmpty(), full)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = _state.value.copy(error = "模型失败：${e.message}")
        }
    }

    /** 把一通一答写回当前会话，聊天页能看到完整记录 */
    private suspend fun appendToConversation(msg: ChatMessage) {
        val id = conversationId ?: return
        val list = convRepo.load()
        val conv = list.firstOrNull { it.id == id } ?: return
        val updated = conv.copy(
            title = if (conv.messages.isEmpty()) msg.content.take(18) else conv.title,
            messages = conv.messages + msg,
            updatedAt = System.currentTimeMillis()
        )
        convRepo.saveAll(list.map { if (it.id == id) updated else it })
    }

    private fun startPlayerLoop() {        playerJob?.cancel()
        playerJob = viewModelScope.launch {
            try {
                for (piece in sentenceQueue) {
                    try {
                        _state.value = _state.value.copy(phase = CallPhase.SPEAKING)
                        voice.synthesizeAndPlay(piece)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _state.value = _state.value.copy(error = "朗读失败：${e.message}")
                    }
                    // 队列空了说明说完了，恢复收音阈值，否则再也听不到用户
                    pendingSentences = (pendingSentences - 1).coerceAtLeast(0)
                    if (pendingSentences == 0) {
                        vad?.speakingMode = false
                        _state.value = _state.value.copy(phase = CallPhase.LISTENING)
                    }
                }
            } finally {
                vad?.speakingMode = false
            }
        }
    }

    override fun onCleared() {
        vad?.stop()
        voice.stopPlayback()
        super.onCleared()
    }

    private companion object {
        const val CALL_MAX_TOKENS = 160
        const val HISTORY_PREFETCH = 20

        const val CALL_CONSTRAINT =
            "\n\n【通话模式】你的话会被直接朗读出来。必须口语化，每次只说一到两句话，" +
            "不要分点、不要列步骤、不要用 markdown、列表或表情符号。想多说就等对方追问。"
    }
}
