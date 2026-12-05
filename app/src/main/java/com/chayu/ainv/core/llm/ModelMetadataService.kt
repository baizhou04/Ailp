package com.chayu.ainv.core.llm

import android.content.Context
import com.chayu.ainv.data.model.ProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 从随包的 models.dev 快照里查模型能力与上下文上限，匹配规则照搬 CyCodex 的 ModelMetadataService：
 * 精确名 → 去 vendor 前缀（z-ai/glm-5 → glm-5）→ 剥常见后缀（-thinking/-preview/…），
 * 每次查找先偏好该协议的自有厂商，再退到全目录。
 */
class ModelMetadataService private constructor(context: Context) {

    private val appContext = context.applicationContext

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val loadLock = Mutex()

    @Volatile
    private var catalog: Catalog? = null

    /** 一次解析多个模型，返回「模型名 → 元数据」；查不到的模型不出现在结果里 */
    suspend fun resolveAll(type: ProviderType, models: List<String>): Map<String, ModelMetadata> =
        withContext(Dispatchers.IO) {
            val loaded = loadCatalog()
            models.mapNotNull { model ->
                findMetadata(loaded, type, model)?.let { model to it }
            }.toMap()
        }

    private suspend fun loadCatalog(): Catalog = loadLock.withLock {
        catalog ?: parseCatalog().also { catalog = it }
    }

    private fun parseCatalog(): Catalog {
        val root = runCatching {
            val body = appContext.assets.open(ASSET_FILE_NAME).bufferedReader().use { it.readText() }
            json.parseToJsonElement(body)
        }.getOrNull() ?: return Catalog(emptyMap(), emptyMap())

        val byProvider = root.jsonObject.mapValues { (_, providerEl) ->
            val models = providerEl.jsonObject["models"]?.jsonObject.orEmpty()
            models.mapValues { (_, modelEl) ->
                parseModel(modelEl.jsonObject)
            }
        }
        return Catalog(
            byProvider = byProvider,
            lowerByProvider = byProvider.mapValues { (_, models) ->
                models.mapKeys { (id, _) -> id.lowercase() }
            }
        )
    }

    private fun parseModel(model: JsonObject): ModelMetadata {
        val limit = model["limit"]?.jsonObject
        val inputModalities = model["modalities"]?.jsonObject?.get("input")?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            .orEmpty()
        val outputModalities = model["modalities"]?.jsonObject?.get("output")?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            .orEmpty()
        return ModelMetadata(
            contextTokens = limit?.get("context")?.jsonPrimitive?.intOrNull ?: 0,
            inputTokens = limit?.get("input")?.jsonPrimitive?.intOrNull,
            outputTokens = limit?.get("output")?.jsonPrimitive?.intOrNull,
            supportsTools = model["tool_call"]?.jsonPrimitive?.booleanOrNull == true,
            supportsVision = "image" in inputModalities || "video" in inputModalities || "pdf" in inputModalities,
            supportsImageOutput = "image" in outputModalities ||
                model["id"]?.jsonPrimitive?.contentOrNull.orEmpty().endsWith("-image")
        )
    }

    private fun findMetadata(catalog: Catalog, type: ProviderType, modelId: String): ModelMetadata? {
        val preferred = preferredProviders(type)
        val normalized = if (modelId.startsWith(MODELS_PREFIX, ignoreCase = true)) {
            modelId.substring(MODELS_PREFIX.length)
        } else {
            modelId
        }
        val names = listOf(normalized) + vendorStrippedCandidates(normalized)
        for (name in names) {
            lookup(catalog.byProvider, preferred, listOf(name))?.let { return it }
            lookup(catalog.lowerByProvider, preferred, listOf(name.lowercase()))?.let { return it }
            lookup(catalog.byProvider, preferred, strippedCandidates(name).drop(1))?.let { return it }
            lookup(catalog.lowerByProvider, preferred, strippedCandidates(name.lowercase()).drop(1))?.let { return it }
        }
        for (name in names) {
            val lastDash = name.lastIndexOf('-')
            if (lastDash <= name.lastIndexOf('/') + 1) continue
            val candidate = name.substring(0, lastDash)
            lookup(catalog.byProvider, preferred, listOf(candidate))?.let { return it }
            lookup(catalog.lowerByProvider, preferred, listOf(candidate.lowercase()))?.let { return it }
        }
        return null
    }

    private fun preferredProviders(type: ProviderType): List<String> = when (type) {
        ProviderType.OPENAI -> listOf(
            "openai", "openrouter", "deepseek", "groq", "xai", "mistral",
            "togetherai", "alibaba", "moonshotai", "github-copilot"
        )
        ProviderType.ANTHROPIC -> listOf("anthropic", "google-vertex-anthropic")
        ProviderType.GEMINI -> listOf("google", "google-vertex")
    }

    private fun lookup(
        catalog: Map<String, Map<String, ModelMetadata>>,
        preferred: List<String>,
        candidates: List<String>
    ): ModelMetadata? {
        for (candidate in candidates) {
            for (provider in preferred) {
                catalog[provider]?.get(candidate)?.let { return it }
            }
            catalog.values.firstNotNullOfOrNull { models -> models[candidate] }?.let { return it }
        }
        return null
    }

    /** `@cf/zai-org/glm-5` → `zai-org/glm-5` → `glm-5` */
    private fun vendorStrippedCandidates(modelId: String): List<String> {
        val candidates = mutableListOf<String>()
        var current = modelId
        while (true) {
            val slash = current.indexOf('/')
            if (slash < 0 || slash == current.lastIndex) break
            current = current.substring(slash + 1)
            candidates.add(current)
        }
        return candidates
    }

    /** 迭代剥离常见后缀（-thinking/-preview/…），可连续剥离多层 */
    private fun strippedCandidates(modelId: String): List<String> {
        val candidates = mutableListOf(modelId)
        var current = modelId
        var changed: Boolean
        do {
            changed = false
            for (suffix in MODEL_SUFFIXES) {
                if (current.length > suffix.length && current.endsWith(suffix)) {
                    current = current.dropLast(suffix.length)
                    candidates.add(current)
                    changed = true
                    break
                }
            }
        } while (changed)
        return candidates
    }

    private data class Catalog(
        val byProvider: Map<String, Map<String, ModelMetadata>>,
        val lowerByProvider: Map<String, Map<String, ModelMetadata>>
    )

    companion object {
        private const val ASSET_FILE_NAME = "models.json"

        private const val MODELS_PREFIX = "models/"

        private val MODEL_SUFFIXES = listOf(
            "-thinking", "-preview", "-high", "-low",
            "(thinking)", "(xhigh)", "(high)", "(low)"
        )

        @Volatile
        private var instance: ModelMetadataService? = null

        fun get(context: Context): ModelMetadataService =
            instance ?: synchronized(this) {
                instance ?: ModelMetadataService(context).also { instance = it }
            }
    }
}
