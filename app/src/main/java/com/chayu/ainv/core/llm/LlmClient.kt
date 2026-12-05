package com.chayu.ainv.core.llm

import com.chayu.ainv.data.model.AIProvider
import com.chayu.ainv.data.model.AppSettings
import com.chayu.ainv.data.model.ChatMessage
import com.chayu.ainv.data.model.ProviderType
import com.chayu.ainv.data.model.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

class LlmClient {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /** 连通性探测单独的超时：不拖住设置页的测试按钮 */
    private val probeClient = client.newBuilder()
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    /** 流式增量：正文与推理内容分开，聊天只显示正文。 */
    private sealed interface Delta {
        data class Text(val value: String) : Delta
        data class Reasoning(val value: String) : Delta
    }

    /**
     * 用解析出的供应商实例发起流式请求；settings 只提供人格、温度、历史条数等会话参数，
     * 协议 / 地址 / Key / 模型全部来自 provider。
     */
    fun streamChat(
        provider: AIProvider,
        settings: AppSettings,
        history: List<ChatMessage>
    ): Flow<String> = streamDeltas(provider, settings, history)
        .filterIsInstance<Delta.Text>()
        .map { it.value }

    /**
     * 内部工具调用（记忆抽取、连通性测试）用：推理模型的正文可能整段落在
     * reasoning_content / thinking 里，正文为空时用推理内容兜底，否则会误报「没有返回内容」。
     */
    suspend fun completeText(
        provider: AIProvider,
        settings: AppSettings,
        history: List<ChatMessage>
    ): String = withContext(Dispatchers.IO) {
        val text = StringBuilder()
        val reasoning = StringBuilder()
        streamDeltas(provider, settings, history).collect { delta ->
            when (delta) {
                is Delta.Text -> text.append(delta.value)
                is Delta.Reasoning -> reasoning.append(delta.value)
            }
        }
        text.toString().ifBlank { reasoning.toString() }
    }

    private fun streamDeltas(
        provider: AIProvider,
        settings: AppSettings,
        history: List<ChatMessage>
    ): Flow<Delta> = callbackFlow {
        val recent = history.takeLast(settings.historyLimit)
        val request = when (provider.type) {
            ProviderType.OPENAI -> openAiRequest(provider, settings, recent)
            ProviderType.ANTHROPIC -> anthropicRequest(provider, settings, recent)
            ProviderType.GEMINI -> geminiRequest(provider, settings, recent)
        }
        val parseDelta: (String) -> List<Delta> = when (provider.type) {
            ProviderType.OPENAI -> ::parseOpenAiDeltas
            ProviderType.ANTHROPIC -> ::parseAnthropicDeltas
            ProviderType.GEMINI -> ::parseGeminiDeltas
        }

        val call = client.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        val detail = runCatching { resp.body?.string() }.getOrNull()
                        close(IOException("HTTP ${resp.code} ${detail.orEmpty().take(200)}"))
                        return
                    }
                    val body = resp.body ?: run {
                        close(IOException("响应体为空"))
                        return
                    }
                    val source = body.source()
                    try {
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data.isEmpty()) continue
                            if (data == "[DONE]") break
                            parseDelta(data).forEach { delta -> trySend(delta) }
                        }
                        close()
                    } catch (e: Exception) {
                        close(e)
                    }
                }
            }
        })

        awaitClose { call.cancel() }
    }

    /** OpenAI 兼容工具定义 */
    data class LlmTool(val name: String, val description: String, val parametersJson: String)

    /** 流式事件：文本增量，或一次参数已完整的工具调用 */
    sealed interface LlmEvent {
        data class Text(val delta: String) : LlmEvent
        data class ToolCall(val id: String, val name: String, val arguments: String) : LlmEvent
    }

    /**
     * 带工具的流式对话。非 OpenAI 兼容协议没有统一的工具格式，退回纯文本流。
     * 工具参数是分片到达的，所以在流结束后统一发出。
     */
    fun streamChatWithTools(
        provider: AIProvider,
        settings: AppSettings,
        history: List<ChatMessage>,
        tools: List<LlmTool>
    ): Flow<LlmEvent> = callbackFlow {
        if (provider.type != ProviderType.OPENAI || tools.isEmpty()) {
            val job = launch {
                streamChat(provider, settings, history).collect { trySend(LlmEvent.Text(it)) }
                close()
            }
            awaitClose { job.cancel() }
            return@callbackFlow
        }
        val recent = history.takeLast(settings.historyLimit)
        val call = client.newCall(openAiToolRequest(provider, settings, recent, tools))
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        val detail = runCatching { resp.body?.string() }.getOrNull()
                        close(IOException("HTTP ${resp.code} ${detail.orEmpty().take(200)}"))
                        return
                    }
                    val body = resp.body ?: run {
                        close(IOException("响应体为空"))
                        return
                    }
                    val pending = LinkedHashMap<Int, PendingToolCall>()
                    try {
                        val source = body.source()
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data.isEmpty()) continue
                            if (data == "[DONE]") break
                            readOpenAiChunk(data, pending)?.let { piece ->
                                if (piece.isNotEmpty()) trySend(LlmEvent.Text(piece))
                            }
                        }
                        pending.values.forEach { c ->
                            if (c.name.isNotBlank()) {
                                trySend(LlmEvent.ToolCall(c.id.ifBlank { c.name }, c.name, c.arguments.toString()))
                            }
                        }
                        close()
                    } catch (e: Exception) {
                        close(e)
                    }
                }
            }
        })
        awaitClose { call.cancel() }
    }

    private class PendingToolCall {
        var id = ""
        var name = ""
        val arguments = StringBuilder()
    }

    private fun readOpenAiChunk(data: String, pending: MutableMap<Int, PendingToolCall>): String? {
        val root = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return null
        val delta = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("delta")?.jsonObject ?: return null
        delta["tool_calls"]?.jsonArray?.forEach { element ->
            val obj = element.jsonObject
            val index = obj["index"]?.jsonPrimitive?.intOrNull ?: 0
            val acc = pending.getOrPut(index) { PendingToolCall() }
            obj["id"]?.jsonPrimitive?.contentOrNull?.let { id -> if (id.isNotBlank()) acc.id = id }
            val fn = obj["function"]?.jsonObject ?: return@forEach
            fn["name"]?.jsonPrimitive?.contentOrNull?.let { name -> acc.name += name }
            fn["arguments"]?.jsonPrimitive?.contentOrNull?.let { args -> acc.arguments.append(args) }
        }
        return delta["content"]?.jsonPrimitive?.contentOrNull
    }

    private fun openAiToolRequest(
        provider: AIProvider,
        settings: AppSettings,
        history: List<ChatMessage>,
        tools: List<LlmTool>
    ): Request {
        val messages = buildList {
            val prompt = systemPrompt(settings)
            if (prompt.isNotEmpty()) {
                add(JsonObjectBuilder.message("system", prompt))
            }
            history.forEach { m -> add(JsonObjectBuilder.message(m.role.name.lowercase(), m.content)) }
        }
        val payload = JsonObjectBuilder.chatRequest(
            model = provider.effectiveModel,
            messages = messages,
            temperature = settings.temperature.toDouble(),
            maxTokens = settings.maxTokens
        )
        val toolsJson = buildJsonArray {
            tools.forEach { tool ->
                add(buildJsonObject {
                    put("type", "function")
                    put("function", buildJsonObject {
                        put("name", tool.name)
                        put("description", tool.description)
                        put("parameters", json.parseToJsonElement(tool.parametersJson))
                    })
                })
            }
        }
        val body = JsonObject(payload + ("tools" to toolsJson))
        return Request.Builder()
            .url(endpoint(provider, "v1/chat/completions"))
            .applyAuth(provider)
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .post(json.encodeToString(JsonObject.serializer(), body).toRequestBody(JSON))
            .build()
    }

    /**
     * 测某个模型的连通性：照 CyCodex 的做法发一个非流式最小请求（1 token），
     * 网关返回 2xx 即算通，计时到响应头到达为止。
     * 不依赖流式正文，推理模型也能测出结果。
     */
    suspend fun testModel(provider: AIProvider, model: String): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val started = System.nanoTime()
            val probe = provider.copy(selectedModel = model, defaultModel = model)
            val (url, payload) = probeRequest(probe)
            val request = Request.Builder()
                .url(url)
                .applyAuth(probe)
                .addHeader("Content-Type", "application/json")
                .post(payload.toRequestBody(JSON))
                .build()
            probeClient.newCall(request).execute().use { resp ->
                val latency = (System.nanoTime() - started) / 1_000_000
                if (!resp.isSuccessful) {
                    val detail = runCatching { resp.body?.string() }.getOrNull().orEmpty()
                    throw IOException("HTTP ${resp.code} ${detail.take(160)}")
                }
                latency
            }
        }
    }

    /** 连通性探测的请求地址与请求体：最短请求，不流式，不写历史 */
    private fun probeRequest(provider: AIProvider): Pair<String, String> {
        val model = provider.effectiveModel
        val (url, payload) = when (provider.type) {
            ProviderType.ANTHROPIC -> endpoint(provider, "v1/messages") to buildJsonObject {
                put("model", JsonPrimitive(model))
                put("max_tokens", JsonPrimitive(1))
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", "hi")
                    })
                })
            }
            ProviderType.GEMINI -> endpoint(provider, "v1beta/models/$model:generateContent") to buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray { add(buildJsonObject { put("text", "hi") }) })
                    })
                })
            }
            ProviderType.OPENAI -> endpoint(provider, "v1/chat/completions") to buildJsonObject {
                put("model", JsonPrimitive(model))
                put("max_tokens", JsonPrimitive(1))
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", "hi")
                    })
                })
            }
        }
        return url to json.encodeToString(JsonObject.serializer(), payload)
    }

    /**
     * 按供应商协议拉取可用模型。
     * OpenAI 兼容与 Anthropic 都走 GET {base}/v1/models，Gemini 走 GET {base}/v1beta/models。
     */
    suspend fun fetchModels(provider: AIProvider): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = when (provider.type) {
                ProviderType.OPENAI, ProviderType.ANTHROPIC -> fetchOpenAiModels(provider)
                ProviderType.GEMINI -> fetchGeminiModels(provider)
            }
            // 接口返回顺序不可靠（按厂商、按发布时间各不相同），统一按字典序，和 CyCodex 一致
            raw.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        }
    }

    private fun openAiRequest(
        provider: AIProvider,
        settings: AppSettings,
        history: List<ChatMessage>
    ): Request {
        val messages = buildList {
            val prompt = systemPrompt(settings)
            if (prompt.isNotEmpty()) {
                add(JsonObjectBuilder.message("system", prompt))
            }
            history.forEach { m -> add(JsonObjectBuilder.message(m.role.name.lowercase(), m.content)) }
        }
        val payload = JsonObjectBuilder.chatRequest(
            model = provider.effectiveModel,
            messages = messages,
            temperature = settings.temperature.toDouble(),
            maxTokens = settings.maxTokens
        )
        return Request.Builder()
            .url(endpoint(provider, "v1/chat/completions"))
            .applyAuth(provider)
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON))
            .build()
    }

    private fun anthropicRequest(
        provider: AIProvider,
        settings: AppSettings,
        history: List<ChatMessage>
    ): Request {
        // system prompt 必须走顶层 system 字段，放进 messages 会被 Anthropic 拒绝
        val payload = buildJsonObject {
            put("model", JsonPrimitive(provider.effectiveModel))
            put("max_tokens", JsonPrimitive(settings.maxTokens))
            put("system", JsonPrimitive(systemPrompt(settings)))
            put(
                "messages",
                JsonArray(
                    history.mapNotNull { m ->
                        val role = when (m.role) {
                            Role.USER -> "user"
                            Role.ASSISTANT -> "assistant"
                            Role.SYSTEM -> return@mapNotNull null
                        }
                        if (m.content.isBlank()) return@mapNotNull null
                        JsonObjectBuilder.message(role, m.content)
                    }
                )
            )
            put("temperature", JsonPrimitive(settings.temperature.toDouble()))
            put("stream", JsonPrimitive(true))
        }
        return Request.Builder()
            .url(endpoint(provider, "v1/messages"))
            .applyAuth(provider)
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON))
            .build()
    }

    private fun geminiRequest(
        provider: AIProvider,
        settings: AppSettings,
        history: List<ChatMessage>
    ): Request {
        val payload = buildJsonObject {
            put(
                "system_instruction",
                buildJsonObject {
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", JsonPrimitive(systemPrompt(settings))) }) })
                }
            )
            put(
                "contents",
                buildJsonArray {
                    history.forEach { m ->
                        val role = when (m.role) {
                            Role.USER -> "user"
                            Role.ASSISTANT -> "model"
                            Role.SYSTEM -> null
                        }
                        if (role == null || m.content.isBlank()) return@forEach
                        add(
                            buildJsonObject {
                                put("role", JsonPrimitive(role))
                                put("parts", buildJsonArray { add(buildJsonObject { put("text", JsonPrimitive(m.content)) }) })
                            }
                        )
                    }
                }
            )
            put(
                "generationConfig",
                buildJsonObject {
                    put("temperature", JsonPrimitive(settings.temperature.toDouble()))
                    put("maxOutputTokens", JsonPrimitive(settings.maxTokens))
                }
            )
        }
        return Request.Builder()
            .url(
                endpoint(
                    provider,
                    "v1beta/models/" + provider.effectiveModel + ":streamGenerateContent?alt=sse"
                )
            )
            .applyAuth(provider)
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON))
            .build()
    }

    /** 「完整 URL」开启时 Base URL 就是请求地址，不再拼接默认路径，也不追加 URL 参数 */
    private fun endpoint(provider: AIProvider, path: String): String =
        if (provider.fullUrl) provider.baseUrl.trim() else joinUrl(provider.baseUrl, path)

    private fun Request.Builder.applyAuth(provider: AIProvider): Request.Builder = apply {
        when (provider.type) {
            ProviderType.ANTHROPIC -> {
                addHeader("x-api-key", provider.apiKey)
                addHeader("anthropic-version", "2023-06-01")
            }
            ProviderType.GEMINI -> addHeader("x-goog-api-key", provider.apiKey)
            ProviderType.OPENAI ->
                if (provider.apiKey.isNotBlank()) addHeader("Authorization", "Bearer " + provider.apiKey)
        }
    }

    private fun systemPrompt(settings: AppSettings): String = settings.systemPrompt.trim()

    private fun parseOpenAiDeltas(raw: String): List<Delta> = runCatching {
        val root = json.parseToJsonElement(raw).jsonObject
        val first = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject ?: return emptyList()
        val delta = first["delta"]?.jsonObject
        val content = delta?.get("content")?.jsonPrimitive?.contentOrNull
            ?: first["message"]?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
        val reasoning = delta?.get("reasoning_content")?.jsonPrimitive?.contentOrNull
            ?: delta?.get("reasoning")?.jsonPrimitive?.contentOrNull
        buildList {
            if (!content.isNullOrEmpty()) add(Delta.Text(content))
            if (!reasoning.isNullOrEmpty()) add(Delta.Reasoning(reasoning))
        }
    }.getOrDefault(emptyList())

    private fun parseAnthropicDeltas(raw: String): List<Delta> = runCatching {
        val root = json.parseToJsonElement(raw).jsonObject
        if (root["type"]?.jsonPrimitive?.contentOrNull != "content_block_delta") return emptyList()
        val delta = root["delta"]?.jsonObject ?: return emptyList()
        if (delta["type"]?.jsonPrimitive?.contentOrNull == "thinking_delta") {
            val thinking = delta["thinking"]?.jsonPrimitive?.contentOrNull
            if (thinking.isNullOrEmpty()) emptyList() else listOf(Delta.Reasoning(thinking))
        } else {
            val text = delta["text"]?.jsonPrimitive?.contentOrNull
            if (text.isNullOrEmpty()) emptyList() else listOf(Delta.Text(text))
        }
    }.getOrDefault(emptyList())

    private fun parseGeminiDeltas(raw: String): List<Delta> = runCatching {
        val root = json.parseToJsonElement(raw).jsonObject
        val candidate = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject ?: return emptyList()
        val parts = candidate["content"]?.jsonObject?.get("parts")?.jsonArray ?: return emptyList()
        parts.mapNotNull { p ->
            val obj = p.jsonObject
            val text = obj["text"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (text.isEmpty()) return@mapNotNull null
            if (obj["thought"]?.jsonPrimitive?.contentOrNull == "true") Delta.Reasoning(text) else Delta.Text(text)
        }
    }.getOrDefault(emptyList())

    private fun fetchOpenAiModels(provider: AIProvider): List<String> {
        val request = Request.Builder()
            .url(joinUrl(provider.baseUrl, "v1/models"))
            .applyAuth(provider)
            .get()
            .build()
        client.newCall(request).execute().use { resp ->
            val body = runCatching { resp.body?.string() }.getOrNull().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} ${body.take(200)}")
            }
            val root = json.parseToJsonElement(body).jsonObject
            return root["data"]?.jsonArray
                ?.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
                .orEmpty()
        }
    }

    private fun fetchGeminiModels(provider: AIProvider): List<String> {
        val request = Request.Builder()
            .url(joinUrl(provider.baseUrl, "v1beta/models"))
            .applyAuth(provider)
            .get()
            .build()
        client.newCall(request).execute().use { resp ->
            val body = runCatching { resp.body?.string() }.getOrNull().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} ${body.take(200)}")
            }
            val root = json.parseToJsonElement(body).jsonObject
            return root["models"]?.jsonArray
                ?.filter { m ->
                    val methods = m.jsonObject["supportedGenerationMethods"]?.jsonArray
                    methods == null || methods.any { it.jsonPrimitive.contentOrNull == "generateContent" }
                }
                ?.mapNotNull { m ->
                    m.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/")
                }
                .orEmpty()
        }
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()

        val VERSION_SEGMENT = Regex("""^v\d+.*$""", RegexOption.IGNORE_CASE)

        /**
         * 兼容三种 baseUrl 形态：末尾无版本段（OpenAI 系）、已带版本段（内网 /v1、智谱 /v4）、
         * 以及 base 末尾与待拼路径版本段相同的情况，避免拼出 /v1/v1/models。
         */
        fun joinUrl(baseUrl: String, path: String): String {
            val base = baseUrl.trim().trimEnd('/')
            val cleanPath = path.trimStart('/')
            val lastSegment = base.substringAfterLast('/', "")
            if (lastSegment.isNotEmpty() && cleanPath.startsWith("$lastSegment/", ignoreCase = true)) {
                return "$base/${cleanPath.substring(lastSegment.length + 1)}"
            }
            if (lastSegment.matches(VERSION_SEGMENT)) {
                val pathFirst = cleanPath.substringBefore('/')
                if (pathFirst.matches(VERSION_SEGMENT)) {
                    val remaining = cleanPath.substringAfter('/', "")
                    return if (remaining.isNotEmpty()) "$base/$remaining" else base
                }
            }
            return "$base/$cleanPath"
        }
    }
}

internal object JsonObjectBuilder {

    fun message(role: String, content: String): JsonObject = buildJsonObject {
        put("role", JsonPrimitive(role))
        put("content", JsonPrimitive(content))
    }

    fun chatRequest(
        model: String,
        messages: List<JsonObject>,
        temperature: Double,
        maxTokens: Int
    ): JsonObject = buildJsonObject {
        put("model", JsonPrimitive(model))
        put("messages", JsonArray(messages))
        put("temperature", JsonPrimitive(temperature))
        put("max_tokens", JsonPrimitive(maxTokens))
        put("stream", JsonPrimitive(true))
    }
}
