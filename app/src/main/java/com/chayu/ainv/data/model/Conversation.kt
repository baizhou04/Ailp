package com.chayu.ainv.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class Role {
    SYSTEM, USER, ASSISTANT
}

/** 消息类型：图片与文件只存本地路径，content 放占位文本 */
const val MESSAGE_KIND_TEXT = "text"
const val MESSAGE_KIND_IMAGE = "image"
const val MESSAGE_KIND_FILE = "file"
const val MESSAGE_KIND_AUDIO = "audio"

@Serializable
data class ChatMessage(
    val id: String = "",
    val role: Role,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    // 旧版本 JSON 没有这三个字段，靠默认值反序列化成纯文本消息
    val kind: String = MESSAGE_KIND_TEXT,
    val mediaPath: String = "",
    val fileName: String = "",
    // 视觉模型返回的证据 JSON 原文；旧版本 JSON 没有这个字段，默认空串
    val evidence: String = "",
    // 引用的消息摘要：发送时一起带给模型，气泡里也显示引用块
    val quoteSender: String = "",
    val quoteText: String = "",
    // 外部渠道消息的发送者显示名（如 QQ 群成员短码）与平台消息 id（用于去重）
    val senderName: String = "",
    val externalId: String = ""
)

/** 会话来源：App 内聊天、QQ 私聊、QQ 群聊 */
const val CONVERSATION_SOURCE_APP = "app"
const val CONVERSATION_SOURCE_QQ_USER = "qq_user"
const val CONVERSATION_SOURCE_QQ_GROUP = "qq_group"

@Serializable
data class Conversation(
    val id: String,
    val title: String = "新对话",
    val messages: List<ChatMessage> = emptyList(),
    // 会话级绑定的供应商与模型；旧 JSON 没有这两个字段，默认 null 走全局默认
    val providerId: String? = null,
    val model: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    // 外部渠道会话的来源标记；旧 JSON 没有该字段，默认当本地会话
    val source: String = CONVERSATION_SOURCE_APP,
    val externalId: String = ""
)
