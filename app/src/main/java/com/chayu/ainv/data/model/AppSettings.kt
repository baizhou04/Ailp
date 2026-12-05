package com.chayu.ainv.data.model

import kotlinx.serialization.Serializable

@Serializable
data class AppSettings(
    val providerType: ProviderType = ProviderType.OPENAI,
    val providerId: String = "",
    val apiBase: String = "",
    val apiKey: String = "",
    val model: String = "deepseek-v4.1-flash",
    // 多供应商体系的全局默认；旧的三项仅供升级迁移与快速配置，请求不再直接读它们
    val defaultProviderId: String = "",
    val defaultModel: String = "",
    val systemPrompt: String = "",
    val historyLimit: Int = 20,
    val temperature: Float = 0.8f,
    val maxTokens: Int = 1024,
    val memoryEnabled: Boolean = true,    // 插件开关，默认全开
    val voiceEnabled: Boolean = true,
    val memoryTopK: Int = 5,
    val memoryMaxEntries: Int = 500,
    val memoryTriggerRounds: Int = 8,
    // 每轮注入的三段字符预算，按字符数算，不是字节
    val memoryProfileChars: Int = 1200,
    val memoryRulesChars: Int = 900,
    val memoryLogsChars: Int = 800,
    // 聊天页头像，指向 filesDir/avatars 下的本地文件；空串表示用占位头像
    val avatarSelfPath: String = "",
    val avatarOtherPath: String = "",
    // 之前用过的头像，供「换回上一张」使用；旧图片文件不删
    val avatarSelfHistory: List<String> = emptyList(),
    val avatarOtherHistory: List<String> = emptyList(),
    // 对方在聊天页顶部显示的名字
    val characterName: String = "阿菱",
    // 聊天主动性档位已废弃，性格由人格档案自己长出来
    // 视觉桥接：先把图片转成 JSON 证据，再把证据文本喂给纯文本模型
    val visionEnabled: Boolean = true,
    // 空 = 默认供应商
    val visionProviderId: String = "",
    // 空 = 供应商默认模型
    val visionModel: String = "",
    // 非空则优先，走自定义端点
    val visionBaseUrl: String = "",
    val visionApiKey: String = "",
    val visionTimeoutSec: Int = 60,
    val visionMaxEdge: Int = 1440,
    // QQ 官方机器人：AppID + AppSecret，后台常驻连接
    val qqBotEnabled: Boolean = false,
    val qqBotAppId: String = "",
    val qqBotAppSecret: String = "",
    // 群里是否回所有消息；默认只在 @ 机器人时回
    val qqBotReplyAll: Boolean = false,
    // 她主动发消息：总开关、两段允许打扰的时段与每天条数
    val proactiveEnabled: Boolean = true,
    val proactiveStartMinute: Int = 8 * 60,
    val proactiveEndMinute: Int = 12 * 60,
    val proactiveStartMinute2: Int = 14 * 60,
    val proactiveEndMinute2: Int = 20 * 60,
    val proactiveDailyCount: Int = 8
)

/** 默认人格已废弃：人格由 data/persona 下的档案自动生长 */
