package com.chayu.plugin.qqbot

import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginMessage
import com.chayu.plugin.api.PluginRegistry
import com.chayu.plugin.api.PromptContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * QQ 侧的一轮问答：人格、记忆与历史都来自宿主，两边共用同一份会话记录，
 * 其它插件（情绪引擎）可以通过 PromptRegistry 往这一轮追加提示词。
 */
class QqReplyEngine(private val host: PluginHost) {

    suspend fun reply(sessionKey: String, text: String, senderName: String = ""): Result<String> =
        runCatching {
            val profile = host.profile()
            val memory = runCatching { host.recall(text) }.getOrDefault("")
            val source = when {
                sessionKey.startsWith("qq:group:") || sessionKey.startsWith("group_") ->
                    PromptContext.SOURCE_QQ_GROUP
                else -> PromptContext.SOURCE_QQ_C2C
            }
            val pluginBlocks = runCatching {
                PluginRegistry.promptBlocks(
                    PromptContext(
                        source = source,
                        sessionKey = sessionKey,
                        userText = text,
                        characterName = profile.characterName
                    )
                )
            }.getOrDefault(emptyList())
            val systemPrompt = buildString {
                append(profile.persona)
                append("\n\n【当前时间】").append(currentTimeText())
                    .append("。用户问日期、星期、几点时以这个为准，不要凭记忆猜。")
                if (memory.isNotBlank()) append("\n\n").append(memory)
                pluginBlocks.forEach { append("\n\n").append(it) }
            }
            val limit = profile.historyLimit.coerceIn(2, 50)
            val stored = runCatching { host.loadChat(sessionKey, limit) }.getOrDefault(emptyList())
            val history = stored
                .filter { it.content.isNotBlank() }
                .map { PluginMessage(it.role, it.content) }
                .toMutableList()
            val userLine = if (senderName.isNotBlank()) "$senderName：$text" else text
            // 宿主的会话记录里可能已经写入这一条（重投或早期落库），避免重复
            val alreadyStored = history.lastOrNull()?.role == PluginMessage.ROLE_USER &&
                history.lastOrNull()?.content == userLine
            if (!alreadyStored) {
                history += PluginMessage(PluginMessage.ROLE_USER, "$userLine\n（现在：${shortTimeText()}）")
            }
            val content = withTimeoutOrNull(REPLY_TIMEOUT_MS) {
                host.complete(systemPrompt, history, REPLY_MAX_TOKENS)
            } ?: throw IOException("模型响应超时")
            if (content.isBlank()) throw IOException("模型没有返回内容")
            runCatching { host.remember(sessionKey, text, content) }
            content
        }

    /** QQ 回复的提示词不带工具，时间直接写进去 */
    private fun currentTimeText(): String {
        val now = java.time.ZonedDateTime.now()
        val text = now.format(
            java.time.format.DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE HH:mm", java.util.Locale.CHINA)
        )
        return "$text（时区 ${now.zone.id}）"
    }

    private fun shortTimeText(): String =
        java.time.ZonedDateTime.now().format(
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm EEEE", java.util.Locale.CHINA)
        )

    private companion object {
        const val REPLY_TIMEOUT_MS = 120_000L
        const val REPLY_MAX_TOKENS = 512
    }
}
