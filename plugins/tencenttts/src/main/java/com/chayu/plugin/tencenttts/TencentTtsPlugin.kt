package com.chayu.plugin.tencenttts

import android.util.Base64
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
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 腾讯云语音合成接入：TextToVoice 接口，TC3-HMAC-SHA256 签名。
 * 单次最多 150 个汉字，长文本按标点切段合成后拼接成一段 WAV。
 */
class TencentTtsPlugin : AinvPlugin {

    private var host: PluginHost? = null

    override fun onCreate(host: PluginHost) {
        this.host = host
        // 比 Breeze 官网高：两个合成插件同时启用时用腾讯云
        PluginRegistry.registerSynthesizer(ID, 20, TencentSynthesizer(host))
        host.log("腾讯云语音合成插件已加载")
    }

    override fun onEnable() {
        val configured = host?.config?.getString("secretId", "").orEmpty().isNotBlank() &&
            host?.config?.getString("secretKey", "").orEmpty().isNotBlank()
        host?.reportStatus(
            PluginStatus(
                state = if (configured) PluginStatus.STATE_CONNECTED else PluginStatus.STATE_ERROR,
                account = if (configured) "腾讯云音色" else "",
                error = if (configured) "" else "还没填写 SecretId 或 SecretKey",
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
        const val ID = "tencenttts"
    }
}

private const val TTS_HOST = "tts.tencentcloudapi.com"
private const val TTS_SERVICE = "tts"
private const val TTS_CONTENT_TYPE = "application/json; charset=utf-8"
private const val SEGMENT_LIMIT = 120

private class TencentSynthesizer(private val host: PluginHost) : SpeechSynthesizer {

    override val displayName: String = "腾讯云语音合成"

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    override suspend fun synthesize(text: String): ByteArray = withContext(Dispatchers.IO) {
        val secretId = host.config.getString("secretId", "").trim()
        val secretKey = host.config.getString("secretKey", "").trim()
        if (secretId.isEmpty() || secretKey.isEmpty()) {
            throw IOException("请先在插件设置里填写腾讯云 SecretId 和 SecretKey")
        }
        val segments = splitText(text)
        if (segments.isEmpty()) throw IOException("没有可合成的内容")

        val pcm = ByteArrayOutputStream()
        var rate = 16000
        segments.forEach { segment ->
            val wav = requestSegment(segment, secretId, secretKey)
            rate = wavSampleRate(wav) ?: rate
            pcm.write(wavPcm(wav))
        }
        wrapPcm(pcm.toByteArray(), rate)
    }

    private fun requestSegment(text: String, secretId: String, secretKey: String): ByteArray {
        val payload = buildJsonObject {
            put("Text", text)
            put("SessionId", UUID.randomUUID().toString())
            put("VoiceType", host.config.getString("voiceType", "101001").trim().toIntOrNull() ?: 101001)
            put("ModelType", 1)
            put("PrimaryLanguage", 1)
            put("SampleRate", 16000)
            put("Codec", "wav")
            put("Speed", host.config.getDouble("speed", 0.0))
            put("Volume", host.config.getDouble("volume", 0.0))
        }.toString()
        val timestamp = System.currentTimeMillis() / 1000
        val request = Request.Builder()
            .url("https://$TTS_HOST/")
            .header("Authorization", tc3Authorization(secretId, secretKey, payload, timestamp))
            .header("X-TC-Action", "TextToVoice")
            .header("X-TC-Version", "2019-08-23")
            .header("X-TC-Timestamp", timestamp.toString())
            .post(payload.toRequestBody(TTS_CONTENT_TYPE.toMediaType()))
            .build()

        return client.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val response = runCatching {
                json.parseToJsonElement(raw).jsonObject["Response"] as? JsonObject
            }.getOrNull()
            if (response == null) {
                throw IOException("腾讯云合成失败 HTTP ${resp.code} ${raw.take(160)}")
            }
            val error = response["Error"] as? JsonObject
            if (error != null) {
                throw IOException("腾讯云合成失败 ${error.text("Code")} ${error.text("Message")}".trim())
            }
            if (!resp.isSuccessful) {
                throw IOException("腾讯云合成失败 HTTP ${resp.code} ${raw.take(160)}")
            }
            val audio = response.text("Audio")
            if (audio.isEmpty()) throw IOException("腾讯云没有返回音频")
            Base64.decode(audio, Base64.DEFAULT)
        }
    }

    /**
     * TextToVoice 单次只收 150 个汉字，按句末标点切；单句过长时再按长度硬切。
     */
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

    /** 腾讯云 API 3.0 签名：TC3-HMAC-SHA256，只签 content-type 与 host */
    private fun tc3Authorization(secretId: String, secretKey: String, payload: String, timestamp: Long): String {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(timestamp * 1000))
        val scope = "$date/$TTS_SERVICE/tc3_request"
        val canonicalRequest = buildString {
            append("POST\n/\n\n")
            append("content-type:$TTS_CONTENT_TYPE\nhost:$TTS_HOST\n\n")
            append("content-type;host\n")
            append(payload.sha256Hex())
        }
        val stringToSign = "TC3-HMAC-SHA256\n$timestamp\n$scope\n${canonicalRequest.sha256Hex()}"
        val secretDate = hmacSha256("TC3$secretKey".toByteArray(), date)
        val secretService = hmacSha256(secretDate, TTS_SERVICE)
        val secretSigning = hmacSha256(secretService, "tc3_request")
        val signature = hmacSha256(secretSigning, stringToSign).toHex()
        return "TC3-HMAC-SHA256 Credential=$secretId/$scope, " +
            "SignedHeaders=content-type;host, Signature=$signature"
    }

    private fun JsonObject.text(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun hmacSha256(key: ByteArray, data: String): ByteArray =
        Mac.getInstance("HmacSHA256")
            .apply { init(SecretKeySpec(key, "HmacSHA256")) }
            .doFinal(data.toByteArray())

    private fun String.sha256Hex(): String =
        MessageDigest.getInstance("SHA-256").digest(toByteArray()).toHex()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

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

    /** 给裸 PCM16 单声道加标准 WAV 头，宿主按它播放 */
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
