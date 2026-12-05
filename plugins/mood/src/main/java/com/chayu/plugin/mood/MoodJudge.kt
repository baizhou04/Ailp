package com.chayu.plugin.mood

import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 用一次很小的模型调用判断这一轮让心情和亲近度怎么变。
 * 判定结果从下一轮开始生效：当轮回复不等它，避免拖慢对话。
 */
class MoodJudge(private val host: PluginHost) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun refine(store: MoodStore, text: String, sessionKey: String) {
        val history = host.loadChat(sessionKey, 6)
            .filter { it.content.isNotBlank() }
            .map { PluginMessage(it.role, it.content) }
            .toMutableList()
        if (history.lastOrNull()?.content?.trim()?.endsWith(text) != true) {
            history += PluginMessage(PluginMessage.ROLE_USER, text)
        }
        val raw = host.complete(PROMPT, history.takeLast(7), MAX_TOKENS)
        val obj = runCatching { json.parseToJsonElement(extractJson(raw)).jsonObject }
            .getOrElse { throw IllegalStateException("判定结果不是 JSON：${raw.take(40)}") }
        fun int(key: String) = obj[key]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0
        val mood = int("mood").coerceIn(-8, 8)
        val bond = int("bond").coerceIn(-5, 5)
        val why = obj["why"]?.jsonPrimitive?.contentOrNull.orEmpty().trim().take(16)
        store.shift(mood, bond, why, System.currentTimeMillis())
    }

    private fun extractJson(raw: String): String {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return raw
        return raw.substring(start, end + 1)
    }

    private companion object {
        // 推理模型的思考过程也算进 max_tokens，预算给小了正文会是空的
        const val MAX_TOKENS = 4096

        const val PROMPT = "你在判断一段聊天里「她」的心情变化。只输出 JSON，不要任何解释：\n" +
            "{\"mood\":整数,\"bond\":整数,\"why\":\"不超过10字\"}\n" +
            "mood 范围 -8 到 8：这轮对话让她当下的感受，被夸、被关心、被逗笑为正，" +
            "被凶、被敷衍、被冷落为负，正常闲聊为 0。\n" +
            "bond 范围 -5 到 5：她对说话人的亲近感变化，被陪伴、被信任、被回应为正，" +
            "被忽视、被凶为负。\n" +
            "why 用不超过 10 个字说清原因，例如「被夸了」「被冷落」。"
    }
}
