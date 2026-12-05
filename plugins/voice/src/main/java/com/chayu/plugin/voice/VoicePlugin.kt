package com.chayu.plugin.voice

import android.util.Base64
import com.chayu.plugin.api.AinvPlugin
import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginRegistry
import com.chayu.plugin.api.PluginStatus
import com.chayu.plugin.api.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 语音识别插件：支持腾讯云一句话识别与 OpenAI Whisper 兼容接口。
 * 录音与播放由宿主负责，语音合成交给专门的合成插件。
 */
class VoicePlugin : AinvPlugin {

    private var host: PluginHost? = null

    override fun onCreate(host: PluginHost) {
        this.host = host
        PluginRegistry.registerRecognizer(ID, 0, VoiceRecognizer(host))
        host.log("语音识别插件已加载")
    }

    override fun onEnable() {
        host?.reportStatus(
            PluginStatus(
                state = PluginStatus.STATE_CONNECTED,
                account = "语音识别",
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    override fun onDisable() {
        host?.reportStatus(PluginStatus(state = PluginStatus.STATE_STOPPED))
    }

    override fun onDestroy() {
        PluginRegistry.unregisterRecognizer(ID)
        host = null
    }

    private companion object {
        const val ID = "voice"
    }
}

private const val PROVIDER_TENCENT = "tencent"
private const val PROVIDER_WHISPER = "whisper"

private const val TENCENT_HOST = "asr.tencentcloudapi.com"
private const val TENCENT_SERVICE = "asr"
private const val TENCENT_CONTENT_TYPE = "application/json; charset=utf-8"
private const val TENCENT_MAX_BYTES = 3 * 1024 * 1024

private object VoiceHttp {

    val json = Json { ignoreUnknownKeys = true }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    val wavType = "audio/wav".toMediaType()

    val jsonType = TENCENT_CONTENT_TYPE.toMediaType()
}

private class VoiceRecognizer(private val host: PluginHost) : SpeechRecognizer {

    override val displayName: String = "语音识别"

    override suspend fun transcribe(wav: ByteArray): String = withContext(Dispatchers.IO) {
        when (host.config.getString("asrProvider", PROVIDER_TENCENT)) {
            PROVIDER_WHISPER -> whisper(wav)
            else -> tencent(wav)
        }
    }

    private fun whisper(wav: ByteArray): String {
        val base = host.config.getString("asrBase", DEFAULT_BASE).trim().ifBlank { DEFAULT_BASE }
        val key = host.config.getString("asrKey", "").trim()
        if (key.isEmpty()) throw IOException("请先在插件设置里填写识别 API Key")
        val model = host.config.getString("asrModel", "whisper-1").trim().ifBlank { "whisper-1" }
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", "speech.wav", wav.toRequestBody(VoiceHttp.wavType))
            .addFormDataPart("model", model)
            .addFormDataPart("language", "zh")
            .addFormDataPart("response_format", "json")
            .build()
        val request = Request.Builder()
            .url(endpoint(base))
            .header("Authorization", "Bearer $key")
            .post(body)
            .build()
        return VoiceHttp.client.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("识别失败 HTTP ${resp.code} ${raw.take(160)}")
            }
            val trimmed = raw.trim()
            if (trimmed.startsWith("{")) {
                runCatching {
                    VoiceHttp.json.parseToJsonElement(trimmed).jsonObject["text"]?.jsonPrimitive?.content
                }.getOrNull().orEmpty()
            } else {
                trimmed
            }
        }
    }

    private fun endpoint(base: String): String {
        val clean = base.trimEnd('/')
        return if (clean.endsWith("/v1")) "$clean/audio/transcriptions" else "$clean/v1/audio/transcriptions"
    }

    /** 一句话识别：host 录到的就是 16k PCM16 单声道 WAV，直接 base64 上传 */
    private fun tencent(wav: ByteArray): String {
        val secretId = host.config.getString("tcSecretId", "").trim()
        val secretKey = host.config.getString("tcSecretKey", "").trim()
        if (secretId.isEmpty() || secretKey.isEmpty()) {
            throw IOException("请先在插件设置里填写腾讯云 SecretId 和 SecretKey")
        }
        if (wav.size > TENCENT_MAX_BYTES) {
            throw IOException("这段录音超过 3MB，腾讯云一句话识别只支持 60 秒内的音频")
        }
        val engine = host.config.getString("tcEngine", "16k_zh").trim().ifBlank { "16k_zh" }
        val payload = buildJsonObject {
            put("EngSerViceType", engine)
            put("SourceType", 1)
            put("VoiceFormat", "wav")
            put("Data", Base64.encodeToString(wav, Base64.NO_WRAP))
            put("DataLen", wav.size)
        }.toString()
        val timestamp = System.currentTimeMillis() / 1000
        val request = Request.Builder()
            .url("https://$TENCENT_HOST/")
            .header("Authorization", tc3Authorization(secretId, secretKey, payload, timestamp))
            .header("X-TC-Action", "SentenceRecognition")
            .header("X-TC-Version", "2019-06-14")
            .header("X-TC-Timestamp", timestamp.toString())
            .post(payload.toRequestBody(VoiceHttp.jsonType))
            .build()
        return VoiceHttp.client.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val response = runCatching {
                VoiceHttp.json.parseToJsonElement(raw).jsonObject["Response"] as? JsonObject
            }.getOrNull()
            if (response == null) {
                throw IOException("识别失败 HTTP ${resp.code} ${raw.take(160)}")
            }
            val error = response["Error"] as? JsonObject
            if (error != null) {
                throw IOException("识别失败 ${error.text("Code")} ${error.text("Message")}".trim())
            }
            if (!resp.isSuccessful) {
                throw IOException("识别失败 HTTP ${resp.code} ${raw.take(160)}")
            }
            response.text("Result")
        }
    }

    /** 腾讯云 API 3.0 签名：TC3-HMAC-SHA256，只签 content-type 与 host */
    private fun tc3Authorization(secretId: String, secretKey: String, payload: String, timestamp: Long): String {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(timestamp * 1000))
        val scope = "$date/$TENCENT_SERVICE/tc3_request"
        val canonicalRequest = buildString {
            append("POST\n/\n\n")
            append("content-type:$TENCENT_CONTENT_TYPE\nhost:$TENCENT_HOST\n\n")
            append("content-type;host\n")
            append(payload.sha256Hex())
        }
        val stringToSign = "TC3-HMAC-SHA256\n$timestamp\n$scope\n${canonicalRequest.sha256Hex()}"
        val secretDate = hmacSha256("TC3$secretKey".toByteArray(), date)
        val secretService = hmacSha256(secretDate, TENCENT_SERVICE)
        val secretSigning = hmacSha256(secretService, "tc3_request")
        val signature = hmacSha256(secretSigning, stringToSign).toHex()
        return "TC3-HMAC-SHA256 Credential=$secretId/$scope, " +
            "SignedHeaders=content-type;host, Signature=$signature"
    }

    private fun JsonObject.text(key: String): String =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull.orEmpty()

    private fun hmacSha256(key: ByteArray, data: String): ByteArray =
        Mac.getInstance("HmacSHA256")
            .apply { init(SecretKeySpec(key, "HmacSHA256")) }
            .doFinal(data.toByteArray())

    private fun String.sha256Hex(): String =
        MessageDigest.getInstance("SHA-256").digest(toByteArray()).toHex()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private companion object {
        const val DEFAULT_BASE = "https://api.openai.com"
    }
}
