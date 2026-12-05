package com.chayu.ainv.data

import android.content.Context
import com.chayu.ainv.data.model.AIProvider
import com.chayu.ainv.data.model.AppSettings
import com.chayu.ainv.data.model.PRESET_PROVIDERS
import com.chayu.ainv.data.model.sanitized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 多供应商实例的持久化：filesDir/providers.json + Mutex + 临时文件 rename 原子写。
 * 写法与 ConversationRepository / MemoryRepository 保持一致，不引入 Room。
 */
class ProviderRepository private constructor(context: Context) {

    private val appContext = context.applicationContext

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val mutex = Mutex()

    private val _providers = MutableStateFlow<List<AIProvider>>(emptyList())
    val providers: StateFlow<List<AIProvider>> = _providers.asStateFlow()

    private val file: File
        get() = File(appContext.filesDir, "providers.json")

    /**
     * 启动时调用一次：文件不存在时，设置里有旧的单供应商配置就迁成一条实例并落盘，
     * 同时把它的 id / 模型写成全局默认；没有就保持空列表，返回可能更新过的设置交给调用方保存。
     */
    suspend fun ensureLoaded(settings: AppSettings): AppSettings = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.exists()) {
                if (settings.apiBase.isBlank() && settings.apiKey.isBlank()) {
                    writeLocked(emptyList())
                    _providers.value = emptyList()
                    settings
                } else {
                    val legacy = settings.toLegacyProvider()
                    writeLocked(listOf(legacy))
                    _providers.value = listOf(legacy)
                    settings.copy(
                        defaultProviderId = legacy.id,
                        defaultModel = legacy.effectiveModel
                    )
                }
            } else {
                val list = readLocked()
                _providers.value = list
                // 默认供应商被删掉或从未指定时落到第一条，避免选择层没有起点
                if (list.isNotEmpty() && list.none { it.id == settings.defaultProviderId }) {
                    settings.copy(
                        defaultProviderId = list.first().id,
                        defaultModel = settings.defaultModel.ifBlank { list.first().effectiveModel }
                    )
                } else {
                    settings
                }
            }
        }
    }

    suspend fun findById(id: String): AIProvider? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cached = _providers.value.firstOrNull { it.id == id }
            cached ?: readLocked().firstOrNull { it.id == id }
        }
    }

    /** 新增或按 id 覆盖；新建时排到末尾。 */
    suspend fun save(provider: AIProvider): AIProvider = withContext(Dispatchers.IO) {
        mutex.withLock {
            val list = readLocked().toMutableList()
            val index = list.indexOfFirst { it.id == provider.id }
            val clean = provider.sanitized()
            val next = if (index >= 0) {
                list[index] = clean.copy(sortOrder = list[index].sortOrder)
                list
            } else {
                val order = (list.maxOfOrNull { it.sortOrder } ?: -1) + 1
                list + clean.copy(sortOrder = order)
            }
            writeLocked(next)
            _providers.value = next
            next.first { it.id == provider.id }
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = readLocked().filterNot { it.id == id }
            writeLocked(next)
            _providers.value = next
        }
    }

    suspend fun setEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = readLocked().map { if (it.id == id) it.copy(isEnabled = enabled) else it }
            writeLocked(next)
            _providers.value = next
        }
    }

    /** 批量启用/停用：一次落盘，避免逐个写文件 */
    suspend fun setEnabledMany(ids: Set<String>, enabled: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = readLocked().map { if (it.id in ids) it.copy(isEnabled = enabled) else it }
            writeLocked(next)
            _providers.value = next
        }
    }

    suspend fun deleteMany(ids: Set<String>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = readLocked().filterNot { it.id in ids }
            writeLocked(next)
            _providers.value = next
        }
    }

    /**
     * 解析本轮请求实际使用的供应商：
     * 1. 会话绑定的实例存在、启用且有 Key，且模型在该实例列表里（列表为空时允许任意模型）；
     * 2. 否则回退全局默认供应商（同样要模型匹配，否则用它的当前模型）；
     * 3. 都没有就用排序最靠前的可用实例；
     * 4. 一条实例都没有时用旧设置拼一个临时配置，保证升级后还能聊。
     */
    fun resolve(settings: AppSettings, providerId: String?, model: String?): AIProvider {
        val list = _providers.value
        val wanted = model?.takeIf { it.isNotBlank() }
        val bound = list.firstOrNull { it.id == providerId }?.takeIf { it.isUsable }
        if (bound != null && (wanted == null || bound.models.isEmpty() || wanted in bound.models)) {
            return bound.copy(selectedModel = wanted ?: bound.effectiveModel)
        }

        val fallback = list.firstOrNull { it.id == settings.defaultProviderId && it.isUsable }
            ?: list.filter { it.isUsable }.minByOrNull { it.sortOrder }
        if (fallback != null) {
            val defaultModel = settings.defaultModel.takeIf {
                it.isNotBlank() && (fallback.models.isEmpty() || it in fallback.models)
            }
            return fallback.copy(selectedModel = defaultModel ?: fallback.effectiveModel)
        }
        return settings.toLegacyProvider()
    }

    /**
     * 视觉插件专用的解析：指定了实例就严格返回它，不静默回退。
     * 走 resolve 会在实例没 Key 时换成别的供应商的 Key 与 Base URL，模型名却还留在原处。
     */
    fun resolveForVision(settings: AppSettings): AIProvider? {
        val id = settings.visionProviderId.takeIf { it.isNotBlank() }
        if (id != null) return _providers.value.firstOrNull { it.id == id }
        return resolve(settings, null, null)
    }

    private fun AppSettings.toLegacyProvider(): AIProvider {
        val preset = PRESET_PROVIDERS.firstOrNull { it.id == providerId }
        val legacyModel = model.trim()
        return AIProvider(
            id = System.currentTimeMillis().toString(),
            name = preset?.name ?: "默认",
            type = providerType,
            apiKey = apiKey,
            baseUrl = apiBase,
            defaultModel = legacyModel,
            models = if (legacyModel.isBlank()) emptyList() else listOf(legacyModel),
            selectedModel = legacyModel,
            isEnabled = true
        ).sanitized()
    }

    private fun readLocked(): List<AIProvider> {
        if (!file.exists()) return emptyList()
        return try {
            json.decodeFromString<List<AIProvider>>(file.readText())
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun writeLocked(list: List<AIProvider>) {
        val tmp = File(appContext.filesDir, "providers.json.tmp")
        tmp.writeText(json.encodeToString(list))
        tmp.renameTo(file)
    }

    companion object {
        @Volatile
        private var instance: ProviderRepository? = null

        fun get(context: Context): ProviderRepository =
            instance ?: synchronized(this) {
                instance ?: ProviderRepository(context).also { instance = it }
            }
    }
}
