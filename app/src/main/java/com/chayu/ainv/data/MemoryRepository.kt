package com.chayu.ainv.data

import android.content.Context
import android.util.Log
import com.chayu.ainv.core.llm.LlmClient
import com.chayu.ainv.data.memory.MemoryStore
import com.chayu.ainv.data.model.AppSettings
import com.chayu.ainv.data.model.ChatMessage
import com.chayu.ainv.data.model.LogItem
import com.chayu.ainv.data.model.MemoryEntry
import com.chayu.ainv.data.model.MemoryTurn
import com.chayu.ainv.data.model.ProfileItem
import com.chayu.ainv.data.model.Role
import com.chayu.ainv.data.model.RuleItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * 多层记忆：关于我 / 约定与偏好 / 往事日志（第四层是待总结队列）。
 *
 * 与原插件的偏离：插件的日志只能由模型主动调 /search 检索，App 侧没有工具调用能力，
 * 所以这里每轮用当前用户消息自动 bm25 检索一段往事拼进 systemPrompt。
 */
class MemoryRepository private constructor(context: Context) {

    private val appContext = context.applicationContext

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val memorySerializer = ListSerializer(MemoryEntry.serializer())

    private val turnSerializer = ListSerializer(MemoryTurn.serializer())

    private val mutex = Mutex()

    private val llm = LlmClient()

    private val providerRepo = ProviderRepository.get(appContext)

    private val store = MemoryStore.get(appContext)

    private val migratePrefs = appContext.getSharedPreferences("memory_migrate", Context.MODE_PRIVATE)

    // 抽取在独立作用域跑，不随聊天协程取消，也不阻塞主流程
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val pendingFile: File
        get() = File(appContext.filesDir, "memories_pending.json")

    suspend fun recall(settings: AppSettings, query: String): String = withContext(Dispatchers.IO) {
        if (!settings.memoryEnabled) return@withContext ""
        runCatching {
            mutex.withLock { ensureMigrated() }
            val profile = store.profile()
            val rules = store.rules()
            val logs = if (query.isBlank()) {
                emptyList()
            } else {
                store.search(query, settings.memoryTopK.coerceIn(MIN_TOP_K, MAX_TOP_K))
            }
            buildInjection(settings, profile, rules, logs)
        }.getOrElse { "" }
    }

    /** 一轮对话结束后调用：攒够间隔轮数就在后台抽取，失败不影响对话 */
    fun recordTurn(settings: AppSettings, conversationId: String, user: String, assistant: String) {
        if (!settings.memoryEnabled) return
        if (user.isBlank() || assistant.isBlank()) return
        scope.launch {
            runCatching { mutex.withLock { ensureMigrated() } }
            val due = runCatching {
                val turn = MemoryTurn(
                    id = UUID.randomUUID().toString(),
                    conversationId = conversationId,
                    user = user,
                    assistant = assistant
                )
                mutex.withLock {
                    val pending = loadPending().toMutableList()
                    val lastOfConversation = pending.lastOrNull { it.conversationId == conversationId }
                    // 长时间空闲后的第一轮立即补总结，不等攒满轮数
                    val idle = lastOfConversation != null &&
                        System.currentTimeMillis() - lastOfConversation.at > IDLE_SUMMARY_MS
                    pending += turn
                    val sameConversation = pending.filter { it.conversationId == conversationId }
                    val ready = idle || sameConversation.size >= settings.memoryTriggerRounds.coerceIn(MIN_TRIGGER, MAX_TRIGGER)
                    if (ready) pending.removeAll(sameConversation.toSet())
                    savePending(pending)
                    if (ready) sameConversation else emptyList()
                }
            }.getOrElse { emptyList() }
            if (due.isEmpty()) return@launch
            val failure = runCatching { extract(settings, due) }.getOrNull()
            if (failure != null) {
                Log.w(TAG, "抽取失败：$failure")
                // 抽取失败或输出不合格：把这些轮次放回队列末尾，下次继续
                runCatching {
                    mutex.withLock {
                        savePending((loadPending() + due).takeLast(MAX_PENDING_TURNS))
                    }
                }
            }
        }
    }

    /** 记忆页的「立即总结」：返回 null 表示成功，否则是给用户看的原因 */
    suspend fun summarizeNow(settings: AppSettings): String? = withContext(Dispatchers.IO) {
        if (!settings.memoryEnabled) return@withContext "记忆库没开启"
        val turns = runCatching {
            mutex.withLock {
                ensureMigrated()
                loadPending()
            }
        }.getOrDefault(emptyList())
        if (turns.isEmpty()) return@withContext "没有待总结的对话"
        val failure = runCatching { extract(settings, turns) }.getOrNull()
        if (failure == null) {
            runCatching {
                mutex.withLock {
                    val done = turns.map { it.id }.toSet()
                    savePending(loadPending().filterNot { it.id in done })
                }
            }
        } else {
            Log.w(TAG, "手动总结失败：$failure")
        }
        failure
    }

    private suspend fun extract(settings: AppSettings, turns: List<MemoryTurn>): String? {
        val conversation = turns.joinToString("\n") { turn ->
            val time = formatDateTime(turn.at)
            "[对方 | $time] ${turn.user}\n[Bot: 阿菱 | $time] ${turn.assistant}"
        }
        val prompt = EXTRACT_USER_PROMPT.replace("{conversation}", conversation)

        val request = settings.copy(
            systemPrompt = EXTRACT_SYSTEM_PROMPT,
            temperature = 0.3f,
            // 推理模型的思考内容也计入 max_tokens，800 经常被思考耗尽导致正文为空
            maxTokens = 4096,
            historyLimit = 1
        )
        // 抽取不经过会话选择层，直接用全局默认供应商
        val provider = providerRepo.resolve(settings, null, null)
        val outcome = runCatching {
            withTimeoutOrNull(EXTRACT_TIMEOUT_MS) {
                llm.completeText(provider, request, listOf(ChatMessage(role = Role.USER, content = prompt)))
            }
        }
        val failure = outcome.exceptionOrNull()
        if (failure != null) return "调用模型失败：${failure.message ?: failure.javaClass.simpleName}"
        val raw = outcome.getOrNull() ?: return "模型没有返回内容（超时或空回复）"
        if (raw.isBlank()) return "模型没有返回内容（超时或空回复）"
        val parsed = parseExtraction(raw) ?: return "模型返回的不是约定 JSON"
        if (parsed.profile.isEmpty() && parsed.rules.isEmpty() && parsed.logs.isEmpty()) {
            return "模型认为这段对话没什么可记的"
        }

        val write = runCatching {
            withContext(Dispatchers.IO) {
                mutex.withLock {
                    parsed.profile.forEach { store.insertProfile(it) }
                    parsed.rules.forEach { store.insertRule(it.text, it.kind, it.topic) }
                    parsed.logs.forEach { store.insertLog(it.topic, it.summary, it.keywords, it.text) }
                    store.pruneLogs(settings.memoryMaxEntries.coerceIn(MIN_MAX_ENTRIES, MAX_MAX_ENTRIES))
                }
            }
        }.exceptionOrNull()
        if (write != null) return "写入记忆库失败：${write.message ?: write.javaClass.simpleName}"
        return null
    }

    /** 旧的 JSON 记忆只迁一次，重复导入会把同一条记录翻倍 */
    private fun ensureMigrated() {
        if (migratePrefs.getBoolean(KEY_MIGRATED, false)) return
        val done = runCatching {
            val legacy = File(appContext.filesDir, "memories.json")
            if (legacy.exists()) {
                val entries = runCatching {
                    json.decodeFromString(memorySerializer, legacy.readText())
                }.getOrDefault(emptyList())
                store.importLegacy(entries)
                renameToMigrated(legacy)
            }
            // 旧 pending 的轮次按老提示词攒的，结构和新的三数组输出对不上，直接归档不再回放
            val pending = File(appContext.filesDir, "memories_pending.json")
            if (pending.exists()) renameToMigrated(pending)
        }.isSuccess
        if (done) migratePrefs.edit().putBoolean(KEY_MIGRATED, true).apply()
    }

    private fun renameToMigrated(file: File) {
        val target = File(file.parentFile, file.name + ".migrated")
        if (target.exists()) target.delete()
        file.renameTo(target)
    }

    private fun buildInjection(
        settings: AppSettings,
        profile: List<ProfileItem>,
        rules: List<RuleItem>,
        logs: List<LogItem>
    ): String {
        val sections = listOfNotNull(
            section("关于我", profile.map { "- ${it.text}" }, settings.memoryProfileChars),
            section("约定与偏好", rules.map { "- ${it.text}" }, settings.memoryRulesChars),
            section("相关往事", logs.map { "- ${formatDate(it.ts)} · ${it.topic} · ${it.summary}" }, settings.memoryLogsChars)
        )
        if (sections.isEmpty()) return ""
        return buildString {
            append("# 记忆")
            sections.forEach { append("\n").append(it) }
        }
    }

    /**
     * 每段独立预算。超预算时保留头 40% 与尾 60% 的条数，中间标出省略数量；
     * 一条都放不下就把第一条按字符边界截断，保证该段还在。
     */
    private fun section(title: String, lines: List<String>, budget: Int): String? {
        if (lines.isEmpty()) return null
        val limit = budget.coerceIn(MIN_SECTION_CHARS, MAX_SECTION_CHARS)
        val heading = "## $title"
        val full = buildString {
            append(heading)
            lines.forEach { append("\n").append(it) }
        }
        if (full.length <= limit) return full

        for (keep in lines.size - 1 downTo 1) {
            val headCount = (keep * 2 + 4) / 5
            val tailCount = keep - headCount
            val candidate = buildString {
                append(heading)
                for (i in 0 until headCount) append("\n").append(lines[i])
                append("\n- …（省略 ").append(lines.size - keep).append(" 条）…")
                for (i in lines.size - tailCount until lines.size) append("\n").append(lines[i])
            }
            if (candidate.length <= limit) return candidate
        }
        val room = limit - heading.length - 2
        if (room <= 8) return heading
        return heading + "\n" + hardCut(lines.first(), room)
    }

    private fun hardCut(text: String, max: Int): String {
        if (text.length <= max) return text
        var end = max
        // 别把 emoji 的代理对截成半个字符
        if (text[end - 1].isHighSurrogate()) end--
        return text.substring(0, end).trimEnd() + "…"
    }

    private fun parseExtraction(raw: String): Extraction? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching {
            val obj = json.parseToJsonElement(raw.substring(start, end + 1)) as JsonObject
            val profile = (obj["profile"] as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.str("text") }
                ?.filter { it.isNotEmpty() }
                ?.map { clip(it, MAX_PROFILE_CHARS) }
                .orEmpty()
                .distinct()
            val rules = (obj["rules"] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                ?.mapNotNull { element ->
                    val text = element.str("text") ?: return@mapNotNull null
                    if (text.isEmpty()) return@mapNotNull null
                    ExtractedRule(
                        text = clip(text, MAX_RULE_CHARS),
                        kind = normalizeKind(element.str("kind")),
                        topic = normalizeTopic(element.str("topic"), "约定与偏好")
                    )
                }
                .orEmpty()
                .distinctBy { it.text }
            val logs = (obj["logs"] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                ?.mapNotNull { element ->
                    val summary = element.str("summary").orEmpty()
                    val body = element.str("text").orEmpty()
                    if (summary.isEmpty() && body.isEmpty()) return@mapNotNull null
                    ExtractedLog(
                        topic = normalizeTopic(element.str("topic"), "闲聊"),
                        summary = clip(summary.ifEmpty { body }, MAX_SUMMARY_CHARS),
                        keywords = clip(element.str("keywords").orEmpty().replace("|", "｜"), MAX_KEYWORDS_CHARS),
                        text = clip(body.ifEmpty { summary }, MAX_LOG_CHARS)
                    )
                }
                .orEmpty()
            Extraction(profile, rules, logs)
        }.getOrNull()
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()

    private fun normalizeTopic(raw: String?, fallback: String): String {
        val value = raw.orEmpty()
        if (value.isEmpty()) return fallback
        return TOPICS.firstOrNull { it == value } ?: fallback
    }

    private fun normalizeKind(raw: String?): String {
        val value = raw.orEmpty()
        return KINDS.firstOrNull { it == value } ?: "fact"
    }

    /** 超长按字符数截断，保留一个省略号 */
    private fun clip(text: String, max: Int): String {
        val cleaned = text.filterNot { it.isISOControl() }.trim()
        if (cleaned.length <= max) return cleaned
        var end = max
        if (cleaned[end - 1].isHighSurrogate()) end--
        return cleaned.substring(0, end).trimEnd() + "…"
    }

    suspend fun pendingCount(): Int = withContext(Dispatchers.IO) {
        runCatching { mutex.withLock { ensureMigrated(); loadPending().size } }.getOrElse {
            Log.w(TAG, "读取待总结队列失败：${it.message ?: it.javaClass.simpleName}")
            0
        }
    }

    suspend fun profile(): List<ProfileItem> = withContext(Dispatchers.IO) {
        runCatching { mutex.withLock { ensureMigrated() }; store.profile() }.getOrElse {
            Log.w(TAG, "读取画像失败：${it.message ?: it.javaClass.simpleName}")
            emptyList()
        }
    }

    suspend fun rules(): List<RuleItem> = withContext(Dispatchers.IO) {
        runCatching { mutex.withLock { ensureMigrated() }; store.rules() }.getOrElse {
            Log.w(TAG, "读取约定失败：${it.message ?: it.javaClass.simpleName}")
            emptyList()
        }
    }

    suspend fun logs(query: String = "", limit: Int = 500): List<LogItem> = withContext(Dispatchers.IO) {
        runCatching {
            mutex.withLock { ensureMigrated() }
            if (query.isBlank()) store.logs(limit) else store.search(query, limit)
        }.getOrElse {
            Log.w(TAG, "读取往事失败：${it.message ?: it.javaClass.simpleName}")
            emptyList()
        }
    }

    suspend fun logTotalCount(): Int = withContext(Dispatchers.IO) {
        runCatching { mutex.withLock { ensureMigrated() }; store.logsTotal() }.getOrElse {
            Log.w(TAG, "统计往事失败：${it.message ?: it.javaClass.simpleName}")
            0
        }
    }

    suspend fun deleteProfile(id: Long) = withContext(Dispatchers.IO) {
        runCatching { store.deleteProfile(id) }
    }

    suspend fun deleteRule(id: Long) = withContext(Dispatchers.IO) {
        runCatching { store.deleteRule(id) }
    }

    suspend fun deleteLog(id: Long) = withContext(Dispatchers.IO) {
        runCatching { store.deleteLog(id) }
    }

    suspend fun clearProfile() = withContext(Dispatchers.IO) {
        runCatching { store.clearProfile() }
    }

    suspend fun clearRules() = withContext(Dispatchers.IO) {
        runCatching { store.clearRules() }
    }

    suspend fun clearLogs() = withContext(Dispatchers.IO) {
        runCatching { store.clearLogs() }
    }

    suspend fun clearPending() = withContext(Dispatchers.IO) {
        runCatching { mutex.withLock { savePending(emptyList()) } }
    }

    suspend fun renameEntity(oldName: String, newName: String) = withContext(Dispatchers.IO) {
        runCatching {
            mutex.withLock { ensureMigrated() }
            store.renameEntity(oldName, newName)
        }.onFailure {
            Log.w(TAG, "记忆改名失败：${it.message ?: it.javaClass.simpleName}")
        }
    }

    private fun loadPending(): List<MemoryTurn> {
        if (!pendingFile.exists()) return emptyList()
        return runCatching { json.decodeFromString(turnSerializer, pendingFile.readText()) }.getOrElse { emptyList() }
    }

    private fun savePending(value: List<MemoryTurn>) {
        val file = pendingFile
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(turnSerializer, value))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    private fun formatDate(epochMillis: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(epochMillis))

    private fun formatDateTime(epochMillis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMillis))

    private data class Extraction(
        val profile: List<String>,
        val rules: List<ExtractedRule>,
        val logs: List<ExtractedLog>
    )

    private data class ExtractedRule(val text: String, val kind: String, val topic: String)

    private data class ExtractedLog(
        val topic: String,
        val summary: String,
        val keywords: String,
        val text: String
    )

    companion object {
        @Volatile
        private var instance: MemoryRepository? = null

        fun get(context: Context): MemoryRepository =
            instance ?: synchronized(this) {
                instance ?: MemoryRepository(context).also { instance = it }
            }

        private const val KEY_MIGRATED = "legacy_json_migrated"
        private const val IDLE_SUMMARY_MS = 60 * 60 * 1000L
        private const val MAX_PENDING_TURNS = 40
        private const val TAG = "MemoryRepo"
        private const val EXTRACT_TIMEOUT_MS = 90_000L

        private const val MIN_TOP_K = 1
        private const val MAX_TOP_K = 10
        private const val MIN_TRIGGER = 1
        private const val MAX_TRIGGER = 20
        private const val MIN_MAX_ENTRIES = 50
        private const val MAX_MAX_ENTRIES = 2000
        private const val MIN_SECTION_CHARS = 200
        private const val MAX_SECTION_CHARS = 4000

        private const val MAX_PROFILE_CHARS = 120
        private const val MAX_RULE_CHARS = 120
        private const val MAX_SUMMARY_CHARS = 35
        private const val MAX_KEYWORDS_CHARS = 60
        private const val MAX_LOG_CHARS = 150

        private val TOPICS = listOf(
            "开发日志", "技术讨论", "构建/编译", "注入/预算", "插件/装载", "路径/沙箱",
            "格式/编码", "文档/行号", "情绪判据", "用户画像", "数据清理", "GUI/界面",
            "Git", "闲聊"
        )

        private val KINDS = listOf("redline", "pref", "state", "fact")

        private const val EXTRACT_SYSTEM_PROMPT =
            "你是长期记忆整理器。只输出一个 JSON 对象，不要 Markdown 代码块，不要任何解释。"

        private const val EXTRACT_USER_PROMPT = """# 任务
读下面的对话记录，抽成三部分记忆。

# 规则
1. profile：关于对方的长期事实与偏好（称呼、身份、设备、习惯、忌讳等），一句话一条。
2. rules：以后要遵守的约定或红线，topic 固定为「约定与偏好」；kind 只能取 redline（红线）/pref（偏好）/state（当前状态）/fact（事实）。
3. logs：这一段发生了什么。summary 不超过 35 字，text 不超过 150 字，keywords 用 ｜ 分隔；topic 只能取：开发日志、技术讨论、构建/编译、注入/预算、插件/装载、路径/沙箱、格式/编码、文档/行号、情绪判据、用户画像、数据清理、GUI/界面、Git、闲聊。
4. 三个数组都可以为空；没有值得长期保留的内容就返回空数组，不要凑数。
5. 相对时间按该条消息的时间换算成具体日期。

# 输出格式
{"profile":[{"text":"一句话画像"}],"rules":[{"text":"一句话约定","kind":"pref","topic":"约定与偏好"}],"logs":[{"topic":"闲聊","summary":"不超过35字的概述","keywords":"词A｜词B","text":"不超过150字的正文"}]}

# 对话记录
{conversation}
"""
    }
}
