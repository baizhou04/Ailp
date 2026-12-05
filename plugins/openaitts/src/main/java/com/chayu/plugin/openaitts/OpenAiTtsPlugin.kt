package com.chayu.plugin.openaitts

import com.chayu.plugin.api.AinvPlugin
import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginRegistry
import com.chayu.plugin.api.PluginStatus
import com.chayu.plugin.api.SpeechSynthesizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 通用语音合成：走 OpenAI 兼容的 POST /v1/audio/speech，
 * 硅基流动、智谱、OpenAI 官方与各类中转都能用同一套配置。
 */
class OpenAiTtsPlugin : AinvPlugin {

    private var host: PluginHost? = null

    override fun onCreate(host: PluginHost) {
        this.host = host
        // 高于腾讯云与 Breeze：填了通用地址就以这里为准
        PluginRegistry.registerSynthesizer(ID, 30, OpenAiSynthesizer(host))
        host.log("通用语音合成插件已加载")
    }

    override fun onEnable() {
        val configured = host?.config?.getString("apiKey", "").orEmpty().isNotBlank()
        host?.reportStatus(
            PluginStatus(
                state = if (configured) PluginStatus.STATE_CONNECTED else PluginStatus.STATE_ERROR,
                account = if (configured) "OpenAI 兼容音色" else "",
                error = if (configured) "" else "还没填写 API Key",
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
        const val ID = "openaitts"
    }
}

// 与 package.json 的 default 保持同步：设置页没手动改过的项不会写进 prefs，插件侧只能拿到这里的默认值
private const val DEFAULT_BASE = "https://open.bigmodel.cn/api/paas/v4"
private const val DEFAULT_MODEL = "glm-tts"
private const val DEFAULT_VOICE = "tongtong"
private const val JSON_TYPE = "application/json; charset=utf-8"
private const val SEGMENT_LIMIT = 600

private class OpenAiSynthesizer(private val host: PluginHost) : SpeechSynthesizer {

    override val displayName: String = "通用语音合成"

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    override suspend fun synthesize(text: String): ByteArray = withContext(Dispatchers.IO) {
        val key = host.config.getString("apiKey", "").trim()
        if (key.isEmpty()) throw IOException("请先在插件设置里填写合成 API Key")
        val base = host.config.getString("baseUrl", DEFAULT_BASE).trim().ifBlank { DEFAULT_BASE }
        val segments = splitText(text)
        if (segments.isEmpty()) throw IOException("没有可合成的内容")

        val pcm = ByteArrayOutputStream()
        var rate = 24000
        segments.forEach { segment ->
            val wav = requestSpeech(endpoint(base), key, segment)
            rate = wavSampleRate(wav) ?: rate
            pcm.write(wavPcm(wav))
        }
        wrapPcm(pcm.toByteArray(), rate)
    }

    private fun requestSpeech(url: String, key: String, text: String): ByteArray {
        val payload = buildJsonObject {
            put("model", host.config.getString("model", DEFAULT_MODEL).trim().ifBlank { DEFAULT_MODEL })
            put("input", text)
            put("voice", host.config.getString("voice", DEFAULT_VOICE).trim().ifBlank { DEFAULT_VOICE })
            put("response_format", "wav")
            put("speed", host.config.getDouble("speed", 1.0).coerceIn(0.25, 4.0))
        }.toString()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .post(payload.toRequestBody(JSON_TYPE.toMediaType()))
            .build()

        return client.newCall(request).execute().use { resp ->
            val bytes = resp.body?.bytes() ?: ByteArray(0)
            if (!resp.isSuccessful) {
                throw IOException("合成失败 HTTP ${resp.code} ${errorText(bytes)}")
            }
            if (bytes.isEmpty()) throw IOException("服务没有返回音频")
            if (bytes.size < 12 || String(bytes, 0, 4) != "RIFF") {
                throw IOException("服务返回的不是 WAV（Content-Type: ${resp.header("Content-Type").orEmpty()}），请确认该厂商支持 response_format=wav")
            }
            bytes
        }
    }

    /** 各家错误体不统一：优先取 error.message，兜底取原文前 160 字 */
    private fun errorText(bytes: ByteArray): String {
        val raw = String(bytes).trim()
        if (raw.startsWith("{")) {
            val message = runCatching {
                val obj = json.parseToJsonElement(raw).jsonObject
                val error = obj["error"]
                if (error is JsonObject) (error["message"] as? JsonPrimitive)?.contentOrNull
                else (obj["message"] as? JsonPrimitive)?.contentOrNull
            }.getOrNull()
            if (!message.isNullOrBlank()) return message
        }
        return raw.take(160)
    }

    /** 基址可能填到 /v1、/paas/v4 或域名，统一拼成 .../audio/speech */
    private fun endpoint(base: String): String {
        val clean = base.trimEnd('/')
        val versioned = clean.endsWith("/v1") || clean.endsWith("/v4")
        return if (versioned) "$clean/audio/speech" else "$clean/v1/audio/speech"
    }

    /** 部分厂商单次上限 1024 字，按句末标点切段后拼接 */
    private fun splitText(text: String): List<String> {
        val cleaned = text.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return emptyList()
        val segments = ArrayList<String>()
        val buffer = StringBuilder()
        fun flush() {
            val piece = buffer.toString().trim()
            if (piece.isNotEmpty()) segments += piece
            buffer.clear()
        }
        cleaned.forEach { ch ->
            buffer.append(ch)
            if (ch in "。！？；!?;\n" || buffer.length >= SEGMENT_LIMIT) flush()
        }
        flush()
        return segments
    }

    private fun wavPcm(wav: ByteArray): ByteArray {
        val idx = wav.indexOf("data".toByteArray())
        if (idx < 0 || idx + 8 >= wav.size) return ByteArray(0)
        return wav.copyOfRange(idx + 8, wav.size)
    }

    private fun wavSampleRate(wav: ByteArray): Int? {
        if (wav.size < 28) return null
        val rate = (wav[24].toInt() and 0xFF) or
            ((wav[25].toInt() and 0xFF) shl 8) or
            ((wav[26].toInt() and 0xFF) shl 16) or
            ((wav[27].toInt() and 0xFF) shl 24)
        return rate.takeIf { it in 8000..192000 }
    }

    private fun ByteArray.indexOf(needle: ByteArray): Int {
        if (needle.isEmpty() || size < needle.size) return -1
        outer@ for (i in 0..size - needle.size) {
            for (j in needle.indices) {
                if (this[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun wrapPcm(pcm: ByteArray, sampleRate: Int): ByteArray {
        val out = ByteArrayOutputStream(44 + pcm.size)
        out.write("RIFF".toByteArray())
        out.write(intLE(36 + pcm.size))
        out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray())
        out.write(intLE(16))
        out.write(shortLE(1))
        out.write(shortLE(1))
        out.write(intLE(sampleRate))
        out.write(intLE(sampleRate * 2))
        out.write(shortLE(2))
        out.write(shortLE(16))
        out.write("data".toByteArray())
        out.write(intLE(pcm.size))
        out.write(pcm)
        return out.toByteArray()
    }

    private fun intLE(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 24) and 0xFF).toByte()
    )

    private fun shortLE(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte()
    )
}
