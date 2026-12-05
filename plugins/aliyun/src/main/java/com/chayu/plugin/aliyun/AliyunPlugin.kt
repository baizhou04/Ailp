package com.chayu.plugin.aliyun

import android.util.Base64
import com.chayu.plugin.api.AinvPlugin
import com.chayu.plugin.api.PluginActionProvider
import com.chayu.plugin.api.PluginChoice
import com.chayu.plugin.api.PluginChoiceProvider
import com.chayu.plugin.api.PluginHost
import com.chayu.plugin.api.PluginRegistry
import com.chayu.plugin.api.PluginStatus
import com.chayu.plugin.api.SpeechRecognizer
import com.chayu.plugin.api.SpeechSynthesizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 阿里云百炼接入：一个插件同时提供语音识别（qwen3-asr-flash）与语音合成
 * （qwen-audio-3.1-tts-flash），合成用复刻音色时把音色 ID 填进 voiceId。
 */
class AliyunPlugin : AinvPlugin {

    private var host: PluginHost? = null

    override fun onCreate(host: PluginHost) {
        this.host = host
        PluginRegistry.registerRecognizer(ID, 20, AliyunRecognizer(host))
        PluginRegistry.registerSynthesizer(ID, 20, AliyunSynthesizer(host))
        PluginRegistry.registerActionProvider(ID, AliyunActions(host))
        PluginRegistry.registerChoiceProvider(ID, AliyunChoices(host))
        host.log("阿里百炼插件已加载")
    }

    override fun onEnable() {
        val configured = host?.config?.getString("apiKey", "").orEmpty().isNotBlank()
        host?.reportStatus(
            PluginStatus(
                state = if (configured) PluginStatus.STATE_CONNECTED else PluginStatus.STATE_ERROR,
                account = if (configured) "百炼语音" else "",
                error = if (configured) "" else "还没填写百炼 API Key",
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    override fun onDisable() {
        host?.reportStatus(PluginStatus(state = PluginStatus.STATE_STOPPED))
    }

    override fun onDestroy() {
        PluginRegistry.unregisterRecognizer(ID)
        PluginRegistry.unregisterSynthesizer(ID)
        PluginRegistry.unregisterActionProvider(ID)
        PluginRegistry.unregisterChoiceProvider(ID)
        host = null
    }

    private companion object {
        const val ID = "aliyun"
    }
}

// 与 package.json 的 default 保持同步：设置页没手动改过的项不会写进 prefs
private const val DEFAULT_BASE = "https://dashscope.aliyuncs.com"
private const val DEFAULT_ASR_MODEL = "qwen3-asr-flash"
private const val DEFAULT_TTS_MODEL = "qwen-audio-3.1-tts-flash"
private const val DEFAULT_VOICE = "longanhuan_v3.1"
private const val JSON_TYPE = "application/json; charset=utf-8"
private const val SEGMENT_LIMIT = 300
private const val ASR_MAX_BYTES = 10 * 1024 * 1024

private object AliyunHttp {

    val json = Json { ignoreUnknownKeys = true }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun base(host: PluginHost): String =
        host.config.getString("baseUrl", DEFAULT_BASE).trim().ifBlank { DEFAULT_BASE }.trimEnd('/')

    fun key(host: PluginHost): String {
        val key = host.config.getString("apiKey", "").trim()
        if (key.isEmpty()) throw IOException("请先在插件设置里填写百炼 API Key")
        return key
    }

    fun post(url: String, key: String, payload: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .post(payload.toRequestBody(JSON_TYPE.toMediaType()))
            .build()
        return client.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} ${errorText(body)}")
            body
        }
    }

    fun getText(url: String, key: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .get()
            .build()
        return client.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} ${errorText(body)}")
            body
        }
    }

    fun get(url: String): ByteArray {
        val request = Request.Builder().url(url).get().build()
        return client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("音频下载失败 HTTP ${resp.code}")
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    /** 百炼错误体是 {"code":"...","message":"..."}，识别接口偶尔包在 error 里 */
    fun errorText(body: String): String {
        if (body.trim().startsWith("{")) {
            val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            if (obj != null) {
                val code = (obj["code"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val message = (obj["message"] as? JsonPrimitive)?.contentOrNull
                    ?: ((obj["error"] as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrNull
                if (!message.isNullOrBlank()) return "$code $message".trim()
            }
        }
        return body.take(160)
    }

    fun text(obj: JsonObject?, key: String): String =
        (obj?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
}

private class AliyunChoices(private val host: PluginHost) : PluginChoiceProvider {

    override suspend fun choices(key: String): List<PluginChoice> = withContext(Dispatchers.IO) {
        when (key) {
            "asrModel" -> withSystem(fetchModels("asr"), SYSTEM_ASR)
            "ttsModel" -> withSystem(fetchModels("tts"), SYSTEM_TTS)
            "voiceId" -> voices()
            else -> emptyList()
        }
    }

    private fun withSystem(fetched: List<PluginChoice>, system: List<PluginChoice>): List<PluginChoice> {
        val result = ArrayList(fetched)
        system.forEach { item -> if (result.none { it.value == item.value }) result += item }
        return result
    }

    /** 百炼模型列表，按名字过滤出语音识别 / 语音合成两类；总数超过一页时自动翻页 */
    private fun fetchModels(keyword: String): List<PluginChoice> {
        val base = AliyunHttp.base(host)
        val key = AliyunHttp.key(host)
        val result = ArrayList<PluginChoice>()
        var page = 1
        while (page <= 5) {
            val body = AliyunHttp.getText("$base/api/v1/models?page_no=$page&page_size=200", key)
            val root = runCatching { AliyunHttp.json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: break
            val output = root["output"] as? JsonObject ?: break
            val models = output["models"] as? JsonArray ?: break
            if (models.isEmpty()) break
            models.forEach { item ->
                val obj = item as? JsonObject ?: return@forEach
                val id = AliyunHttp.text(obj, "model")
                val name = AliyunHttp.text(obj, "name")
                if (id.isEmpty() || !id.contains(keyword, ignoreCase = true)) return@forEach
                if (result.any { it.value == id }) return@forEach
                val price = priceText(obj)
                val base = if (name.isBlank()) id else "$name（$id）"
                result += PluginChoice(id, if (price.isBlank()) base else "$base｜$price")
            }
            val total = AliyunHttp.text(output, "total").toIntOrNull() ?: 0
            if (total <= page * 200) break
            page++
        }
        return result.sortedBy { it.value }
    }

    /** 模型列表里的参考价，形如「输入 1.5元/百万tokens · 输出 12元/百万tokens」 */
    private fun priceText(model: JsonObject): String {
        val tiers = model["prices"] as? JsonArray ?: return ""
        val entries = (tiers.firstOrNull() as? JsonObject)?.get("prices") as? JsonArray ?: return ""
        return entries.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val price = AliyunHttp.text(obj, "price")
            if (price.isBlank()) return@mapNotNull null
            val unit = AliyunHttp.text(obj, "price_unit").replaceFirst("每", "/")
            val name = AliyunHttp.text(obj, "price_name")
            "${name.ifBlank { "价格" }} ${price}元$unit"
        }.joinToString(" · ")
    }

    /** 账号下已复刻的音色 + 常用系统音色 */
    private fun voices(): List<PluginChoice> {
        val labels = readVoiceLabels()
        val result = ArrayList<PluginChoice>()
        runCatching {
            val payload = buildJsonObject {
                put("model", "voice-enrollment")
                put("input", buildJsonObject { put("action", "list_voice") })
            }.toString()
            val body = AliyunHttp.post(
                "${AliyunHttp.base(host)}/api/v1/services/audio/tts/customization",
                AliyunHttp.key(host),
                payload
            )
            val root = AliyunHttp.json.parseToJsonElement(body).jsonObject
            val output = root["output"] as? JsonObject ?: return@runCatching
            val list = output["voice_list"] as? JsonArray ?: return@runCatching
            list.forEach { item ->
                val obj = item as? JsonObject ?: return@forEach
                val id = AliyunHttp.text(obj, "voice_id")
                val model = AliyunHttp.text(obj, "target_model")
                if (id.isNotEmpty()) {
                    val label = labels[id] ?: "复刻音色"
                    val tail = if (id.length > 8) id.takeLast(8) else id
                    result += PluginChoice(id, "$label（$tail · $model）")
                }
            }
        }
        SYSTEM_VOICES.forEach { item -> if (result.none { it.value == item.value }) result += item }
        return result
    }

    /** 复刻接口不提供音色名，本地记一份 voice_id → 备注 的映射 */
    private fun readVoiceLabels(): Map<String, String> {
        val raw = host.config.getString("voiceLabels", "").trim()
        if (raw.isEmpty()) return emptyMap()
        return runCatching {
            AliyunHttp.json.parseToJsonElement(raw).jsonObject.entries.associate { (key, value) ->
                key to ((value as? JsonPrimitive)?.contentOrNull.orEmpty())
            }
        }.getOrDefault(emptyMap())
    }

    private companion object {
        val SYSTEM_ASR = listOf(
            PluginChoice("qwen3-asr-flash", "qwen3-asr-flash（默认）"),
            PluginChoice("qwen-audio-3.1-asr-flash", "qwen-audio-3.1-asr-flash（方言更多）")
        )
        val SYSTEM_TTS = listOf(
            PluginChoice("qwen-audio-3.1-tts-flash", "qwen-audio-3.1-tts-flash（默认，支持复刻）"),
            PluginChoice("qwen-audio-3.1-tts-plus", "qwen-audio-3.1-tts-plus（音质更好）"),
            PluginChoice("cosyvoice-v3.5-flash", "cosyvoice-v3.5-flash（CosyVoice）")
        )
        val SYSTEM_VOICES = listOf(
            PluginChoice("longanhuan_v3.1", "longanhuan_v3.1（系统音色）")
        )
    }
}

private class AliyunActions(private val host: PluginHost) : PluginActionProvider {

    override suspend fun run(actionId: String, audio: ByteArray?): String = withContext(Dispatchers.IO) {
        when (actionId) {
            "clone" -> cloneVoice(audio ?: throw IOException("没有收到音频文件"))
            else -> throw IOException("不认识的动作：$actionId")
        }
    }

    /** 宿主录好的 16k 样本直接 base64 提交，拿到 voice_id 后写进自己的配置 */
    private fun cloneVoice(wav: ByteArray): String {
        val key = AliyunHttp.key(host)
        val targetModel = host.config.getString("ttsModel", DEFAULT_TTS_MODEL).trim().ifBlank { DEFAULT_TTS_MODEL }
        val dataUri = "data:audio/wav;base64," + Base64.encodeToString(wav, Base64.NO_WRAP)
        val payload = buildJsonObject {
            put("model", "voice-enrollment")
            put(
                "input",
                buildJsonObject {
                    put("action", "create_voice")
                    put("target_model", targetModel)
                    put("prefix", "chayu")
                    put("audio", dataUri)
                    put("language_hints", buildJsonArray { add(JsonPrimitive("zh")) })
                    put("enable_preprocess", true)
                }
            )
        }.toString()
        val body = AliyunHttp.post(
            "${AliyunHttp.base(host)}/api/v1/services/audio/tts/customization",
            key,
            payload
        )
        val root = runCatching { AliyunHttp.json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: throw IOException("复刻返回不是 JSON：${body.take(160)}")
        val voiceId = AliyunHttp.text(root["output"] as? JsonObject, "voice_id")
        if (voiceId.isEmpty()) throw IOException("复刻没有返回音色 ID：${body.take(160)}")
        host.config.putString("voiceId", voiceId)
        rememberVoiceLabel(voiceId)
        host.log("已用新样本复刻音色：$voiceId")
        return "已生成并启用音色：$voiceId"
    }

    /** 记下音色备注，避免音色多了列表里全是 id */
    private fun rememberVoiceLabel(voiceId: String) {
        val label = host.config.getString("voiceLabel", "").trim()
            .ifBlank { "音色 " + SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date()) }
        val labels = runCatching {
            val raw = host.config.getString("voiceLabels", "").trim()
            if (raw.isEmpty()) mutableMapOf() else AliyunHttp.json.parseToJsonElement(raw).jsonObject.entries
                .associate { (key, value) -> key to (value as? JsonPrimitive)?.contentOrNull.orEmpty() }
                .toMutableMap()
        }.getOrDefault(mutableMapOf())
        labels[voiceId] = label
        host.config.putString(
            "voiceLabels",
            buildJsonObject { labels.forEach { (key, value) -> put(key, value) } }.toString()
        )
    }
}

private class AliyunRecognizer(private val host: PluginHost) : SpeechRecognizer {

    override val displayName: String = "百炼语音识别"

    override suspend fun transcribe(wav: ByteArray): String = withContext(Dispatchers.IO) {
        if (wav.size > ASR_MAX_BYTES) throw IOException("这段录音超过 10MB，百炼识别单次上限 10MB / 5 分钟")
        val key = AliyunHttp.key(host)
        val model = host.config.getString("asrModel", DEFAULT_ASR_MODEL).trim().ifBlank { DEFAULT_ASR_MODEL }
        val dataUri = "data:audio/wav;base64," + Base64.encodeToString(wav, Base64.NO_WRAP)
        val payload = buildJsonObject {
            put("model", model)
            put("stream", false)
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put(
                                "content",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("type", "input_audio")
                                            put("input_audio", buildJsonObject { put("data", dataUri) })
                                        }
                                    )
                                }
                            )
                        }
                    )
                }
            )
            put("asr_options", buildJsonObject { put("enable_itn", true) })
        }.toString()
        val body = AliyunHttp.post(
            "${AliyunHttp.base(host)}/compatible-mode/v1/chat/completions",
            key,
            payload
        )
        val root = runCatching { AliyunHttp.json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: throw IOException("识别返回不是 JSON：${body.take(160)}")
        val choices = root["choices"] as? JsonArray
        val message = (choices?.firstOrNull() as? JsonObject)?.get("message") as? JsonObject
            ?: throw IOException("识别返回缺少内容：${body.take(160)}")
        AliyunHttp.text(message, "content")
    }
}

private class AliyunSynthesizer(private val host: PluginHost) : SpeechSynthesizer {

    override val displayName: String = "百炼语音合成"

    override suspend fun synthesize(text: String): ByteArray = withContext(Dispatchers.IO) {
        val key = AliyunHttp.key(host)
        val segments = splitText(text)
        if (segments.isEmpty()) throw IOException("没有可合成的内容")
        val pcm = ByteArrayOutputStream()
        var rate = 24000
        segments.forEach { segment ->
            val wav = requestSpeech(key, segment)
            rate = wavSampleRate(wav) ?: rate
            pcm.write(wavPcm(wav))
        }
        wrapPcm(pcm.toByteArray(), rate)
    }

    /** 百炼非实时合成返回音频 URL，需要再下载一次拿到字节 */
    private fun requestSpeech(key: String, text: String): ByteArray {
        val model = host.config.getString("ttsModel", DEFAULT_TTS_MODEL).trim().ifBlank { DEFAULT_TTS_MODEL }
        val voice = host.config.getString("voiceId", DEFAULT_VOICE).trim().ifBlank { DEFAULT_VOICE }
        val payload = buildJsonObject {
            put("model", model)
            put(
                "input",
                buildJsonObject {
                    put("text", text)
                    put("voice", voice)
                    put("format", "wav")
                    put("sample_rate", 24000)
                }
            )
        }.toString()
        val body = AliyunHttp.post(
            "${AliyunHttp.base(host)}/api/v1/services/audio/tts/SpeechSynthesizer",
            key,
            payload
        )
        val root = runCatching { AliyunHttp.json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: throw IOException("合成返回不是 JSON：${body.take(160)}")
        val audio = root["output"] as? JsonObject
        val url = AliyunHttp.text(audio?.get("audio") as? JsonObject, "url")
        if (url.isEmpty()) throw IOException("合成没有返回音频地址：${body.take(160)}")
        return AliyunHttp.get(url)
    }

    /** 单次上限约 1024 字，按句末标点切段后拼接 */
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
