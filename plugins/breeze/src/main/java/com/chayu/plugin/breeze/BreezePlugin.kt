package com.chayu.plugin.breeze

import com.chayu.plugin.api.AinvPlugin
import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginRegistry
import com.chayu.plugin.api.PluginStatus
import com.chayu.plugin.api.SpeechSynthesizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Breeze 官网接入：用账号里的音色调用云端 Breeze TTS 2。
 * 认证走 xi-api-key，接口是 POST /v1/text-to-speech/{voice_id}，返回音频二进制。
 */
class BreezePlugin : AinvPlugin {

    private var host: PluginHost? = null

    override fun onCreate(host: PluginHost) {
        this.host = host
        // 优先级高于本地合成：两个语音插件都启用时用官网音色
        PluginRegistry.registerSynthesizer(ID, 10, BreezeSynthesizer(host))
        host.log("Breeze 官网插件已加载")
    }

    override fun onEnable() {
        val configured = host?.config?.getString("apiKey", "").orEmpty().isNotBlank() &&
            host?.config?.getString("voiceId", "").orEmpty().isNotBlank()
        host?.reportStatus(
            PluginStatus(
                state = if (configured) PluginStatus.STATE_CONNECTED else PluginStatus.STATE_ERROR,
                account = if (configured) "云端音色" else "",
                error = if (configured) "" else "还没填写 API Key 或音色 ID",
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    override fun onDisable() {
        host?.reportStatus(PluginStatus(state = PluginStatus.STATE_STOPPED))
    }

    override fun onDestroy() {
        PluginRegistry.unregisterSynthesizer(ID)
        host = null
    }

    private companion object {
        const val ID = "breeze"
    }
}

private class BreezeSynthesizer(private val host: PluginHost) : SpeechSynthesizer {

    override val displayName: String = "Breeze 官网"

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    override suspend fun synthesize(text: String): ByteArray = withContext(Dispatchers.IO) {
        val rawBase = host.config.getString("baseUrl", "https://api.breeze.blue").trim()
        val key = host.config.getString("apiKey", "").trim()
        val voice = host.config.getString("voiceId", "").trim()
        val model = host.config.getString("model", "breeze-tts-2").trim().ifBlank { "breeze-tts-2" }
        val speed = host.config.getDouble("speed", 1.0).coerceIn(0.5, 2.0)
        if (key.isEmpty()) throw IOException("请先填写 Breeze API Key")
        if (voice.isEmpty()) throw IOException("请先填写 Breeze 音色 ID")

        val base = rawBase.ifBlank { "https://api.breeze.blue" }.trimEnd('/')
        val root = if (base.endsWith("/v1")) base.removeSuffix("/v1") else base

        val payload: JsonObject = buildJsonObject {
            put("text", JsonPrimitive(text))
            put("model_id", JsonPrimitive(model))
            put("language_code", JsonPrimitive("zh"))
            put("voice_settings", buildJsonObject { put("speed", JsonPrimitive(speed)) })
        }

        val request = Request.Builder()
            .url("$root/v1/text-to-speech/$voice?output_format=wav")
            .header("xi-api-key", key)
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON))
            .build()

        client.newCall(request).execute().use { resp ->
            val bytes = resp.body?.bytes() ?: ByteArray(0)
            if (!resp.isSuccessful) {
                val detail = runCatching { String(bytes).take(200) }.getOrDefault("")
                if (resp.code == 404) {
                    throw IOException("Breeze 合成失败 HTTP 404：音色 $voice 不存在或无权访问。${voiceHint(root, key)}")
                }
                throw IOException("Breeze 合成失败 HTTP ${resp.code} ${detail}")
            }
            if (bytes.isEmpty()) throw IOException("Breeze 没有返回音频")
            bytes
        }
    }

    /** 404 时把账号下能用的音色列出来，省得靠猜 */
    private fun voiceHint(root: String, key: String): String {
        val request = Request.Builder()
            .url("$root/v1/voices")
            .header("xi-api-key", key)
            .get()
            .build()
        return runCatching {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val body = resp.body?.string().orEmpty()
                val voices = json.parseToJsonElement(body).jsonObject["voices"] as? JsonArray
                    ?: return@use ""
                val names = voices.mapNotNull { item ->
                    val obj = item as? JsonObject ?: return@mapNotNull null
                    val id = (obj["voice_id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                    val name = (obj["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                    if (id.isEmpty()) null else "$name($id)"
                }
                if (names.isEmpty()) "账号下没有可用音色，先去官网克隆或收藏一个。"
                else "账号可用音色：${names.take(8).joinToString("、")}"
            }
        }.getOrDefault("")
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
