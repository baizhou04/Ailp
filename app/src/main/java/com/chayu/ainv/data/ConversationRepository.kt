package com.chayu.ainv.data

import android.content.Context
import com.chayu.ainv.data.model.CONVERSATION_SOURCE_APP
import com.chayu.ainv.data.model.CONVERSATION_SOURCE_QQ_USER
import com.chayu.ainv.data.model.ChatMessage
import com.chayu.ainv.data.model.Conversation
import com.chayu.ainv.data.model.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class ConversationRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val file: File
        get() = File(context.filesDir, "conversations.json")

    fun load(): List<Conversation> {
        if (!file.exists()) return emptyList()
        val raw = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        return try {
            json.decodeFromString<List<Conversation>>(raw)
        } catch (e: Exception) {
            // 解析失败说明文件损坏。先留副本：调用方会把它当空库并新建会话，
            // 不备份的话下一次写盘就把用户全部历史覆盖掉了
            val backup = File(context.filesDir, "conversations.corrupt-${System.currentTimeMillis()}.json")
            runCatching { file.copyTo(backup, overwrite = true) }
            emptyList()
        }
    }

    suspend fun saveAll(list: List<Conversation>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            writeAll(list)
            bumpRevisions()
        }
    }

    /** 单会话 upsert：存在则整体替换，不存在则插入。插件写入其它会话不会覆盖当前会话 */
    suspend fun saveConversation(conversation: Conversation) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = readAll().toMutableList()
            val index = list.indexOfFirst { it.id == conversation.id }
            if (index >= 0) list[index] = conversation else list.add(0, conversation)
            writeAll(list)
            bumpRevisions()
        }
    }

    suspend fun deleteConversation(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = readAll().toMutableList()
            if (list.removeAll { it.id == id }) {
                writeAll(list)
                bumpRevisions()
            }
        }
    }

    /**
     * 按消息 id 去重后追加；会话不存在时按 source 与 title 新建。
     * 外部渠道重投同一条消息（同一 msg_id）不会产生重复气泡。
     */
    suspend fun appendMessages(
        conversationId: String,
        source: String,
        title: String,
        messages: List<ChatMessage>
    ): Conversation? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = readAll().toMutableList()
            val index = list.indexOfFirst { it.id == conversationId }
            val now = System.currentTimeMillis()
            val base = if (index >= 0) {
                list[index]
            } else {
                Conversation(
                    id = conversationId,
                    title = title.ifBlank { "新对话" },
                    source = source,
                    externalId = conversationId,
                    createdAt = now,
                    updatedAt = now
                )
            }
            val existing = base.messages.mapNotNullTo(HashSet()) { it.id.takeIf { id -> id.isNotBlank() } }
            var stamp = now
            val appended = messages.mapNotNull { message ->
                if (message.content.isBlank()) return@mapNotNull null
                if (message.id.isNotBlank() && message.id in existing) return@mapNotNull null
                if (message.id.isNotBlank()) existing.add(message.id)
                stamp += 1
                message.copy(timestamp = if (message.timestamp > 0) message.timestamp else stamp)
            }
            if (appended.isEmpty()) return@withLock base
            val merged = base.copy(
                messages = base.messages + appended,
                updatedAt = now
            )
            if (index >= 0) list[index] = merged else list.add(0, merged)
            writeAll(list)
            bumpRevisions()
            merged
        }
    }

    suspend fun messages(conversationId: String, limit: Int = 20): List<ChatMessage> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val conversation = readAll().firstOrNull { it.id == conversationId } ?: return@withLock emptyList()
                if (limit <= 0) conversation.messages else conversation.messages.takeLast(limit)
            }
        }

    suspend fun conversation(conversationId: String): Conversation? = withContext(Dispatchers.IO) {
        mutex.withLock { readAll().firstOrNull { it.id == conversationId } }
    }

    /** App 主会话：本地会话里最近更新的那个 */
    suspend fun mainConversation(): Conversation? = withContext(Dispatchers.IO) {
        mutex.withLock {
            readAll()
                .filter { it.source == CONVERSATION_SOURCE_APP }
                .maxByOrNull { it.updatedAt }
        }
    }

    /** 把 QQ 私聊的历史并进主会话，让两边变成同一段对话；幂等，重复调用无副作用 */
    suspend fun mergeQqPrivateIntoMain(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = readAll().toMutableList()
            val mainIndex = list.indices
                .filter { list[it].source == CONVERSATION_SOURCE_APP }
                .maxByOrNull { list[it].updatedAt }
                ?: return@withLock false
            val main = list[mainIndex]
            val qq = list.filter { it.source == CONVERSATION_SOURCE_QQ_USER }
            if (qq.isEmpty()) return@withLock false
            val merged = (qq.flatMap { it.messages } + main.messages)
                .distinctBy { it.id.ifBlank { it.timestamp.toString() + it.content } }
                .sortedBy { it.timestamp }
            if (merged.size == main.messages.size) return@withLock false
            list[mainIndex] = main.copy(
                messages = merged,
                updatedAt = maxOf(main.updatedAt, qq.maxOf { it.updatedAt })
            )
            writeAll(list)
            bumpRevisions()
            true
        }
    }

    /** 旧数据里 QQ 写回的一整段带换行文本，按行拆成多个气泡；幂等 */
    suspend fun splitExternallyWrittenMessages(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = readAll().toMutableList()
            var changed = false
            list.indices.forEach { index ->
                val conversation = list[index]
                val rebuilt = mutableListOf<ChatMessage>()
                var conversationChanged = false
                conversation.messages.forEach { message ->
                    if (message.role == Role.ASSISTANT &&
                        message.externalId.startsWith("qq_") &&
                        message.content.contains('\n')
                    ) {
                        val parts = message.content.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(3)
                        if (parts.size > 1) {
                            conversationChanged = true
                            parts.forEachIndexed { partIndex, part ->
                                rebuilt += message.copy(
                                    id = if (partIndex == 0) message.id else "${message.id}-$partIndex",
                                    content = part,
                                    timestamp = message.timestamp + partIndex
                                )
                            }
                            return@forEach
                        }
                    }
                    rebuilt += message
                }
                if (conversationChanged) {
                    list[index] = conversation.copy(messages = rebuilt)
                    changed = true
                }
            }
            if (changed) {
                writeAll(list)
                bumpRevisions()
            }
            changed
        }
    }

    /** 清掉历史消息开头遗留的语音标记（早期版本没剥干净的） */
    suspend fun stripVoiceMarks(): Boolean = withContext(Dispatchers.IO) {
        val marks = listOf("[语音]", "【语音】")
        mutex.withLock {
            val list = readAll().toMutableList()
            var changed = false
            list.indices.forEach { index ->
                val conversation = list[index]
                val rebuilt = conversation.messages.map { message ->
                    if (message.role != Role.ASSISTANT) return@map message
                    val trimmed = message.content.trimStart()
                    val mark = marks.firstOrNull { trimmed.startsWith(it) } ?: return@map message
                    changed = true
                    message.copy(content = trimmed.substring(mark.length).trimStart())
                }
                if (rebuilt != conversation.messages) list[index] = conversation.copy(messages = rebuilt)
            }
            if (changed) {
                writeAll(list)
                bumpRevisions()
            }
            changed
        }
    }

    /** 每次写盘前自增，界面据此感知插件写入的外部会话 */
    val revisions: StateFlow<Long> get() = revisionsFlow.asStateFlow()

    private fun readAll(): List<Conversation> {
        if (!file.exists()) return emptyList()
        val raw = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        return runCatching { json.decodeFromString<List<Conversation>>(raw) }.getOrDefault(emptyList())
    }

    private fun writeAll(list: List<Conversation>) {
        val tmp = File(context.filesDir, "conversations.json.tmp")
        tmp.writeText(json.encodeToString(list))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    private fun bumpRevisions() {
        revisionsFlow.value = revisionsFlow.value + 1
    }

    companion object {
        // 新装用户的主会话固定 id，插件与 App 都往它写
        const val MAIN_CONVERSATION_ID = "local-main"
        // 进程级共享：ChatViewModel、通话页、插件宿主各自 new 出来的实例必须互斥，
        // 否则整表写会覆盖别人的新增
        private val mutex = Mutex()
        private val revisionsFlow = MutableStateFlow(0L)

        fun sourceLabel(source: String): String = when (source) {
            CONVERSATION_SOURCE_APP -> "本地"
            else -> "QQ"
        }
    }
}
