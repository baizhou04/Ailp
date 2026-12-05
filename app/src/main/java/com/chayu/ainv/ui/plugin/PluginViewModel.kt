package com.chayu.ainv.ui.plugin

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayu.ainv.core.plugin.InstalledPlugin
import com.chayu.ainv.core.plugin.PluginStore
import com.chayu.ainv.data.MemoryRepository
import com.chayu.ainv.data.SettingsRepository
import com.chayu.ainv.data.model.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException

data class PluginUiState(
    val memoryCount: Int = 0,
    val settings: AppSettings = AppSettings(),
    val installed: List<InstalledPlugin> = emptyList()
)

class PluginViewModel(app: Application) : AndroidViewModel(app) {

    private val memoryRepo = MemoryRepository.get(app)
    private val settingsRepo = SettingsRepository(app)

    private val store = PluginStore.get(app)

    private val _state = MutableStateFlow(PluginUiState())
    val state: StateFlow<PluginUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val settings = settingsRepo.settings.first()
            val installed = withContext(Dispatchers.IO) { store.listInstalled() }
            _state.value = PluginUiState(
                memoryCount = memoryRepo.logTotalCount(),
                settings = settings,
                installed = installed
            )
        }
    }

    /** 导入插件包（zip）；成功后默认启用 */
    suspend fun install(uri: Uri): Result<InstalledPlugin> = withContext(Dispatchers.IO) {
        val input = runCatching {
            getApplication<Application>().contentResolver.openInputStream(uri)
        }.getOrNull() ?: return@withContext Result.failure(IOException("无法读取所选文件"))
        input.use { store.install(it) }.also { refresh() }
    }

    /** 卸载插件包；[clearData] 为 true 时一并清除配置 */
    suspend fun uninstall(id: String, clearData: Boolean): Result<Unit> =
        store.uninstall(id, clearData).also { refresh() }

    suspend fun clearData(id: String): Result<Unit> =
        store.clearData(id).also { refresh() }

    fun setInstalledEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            store.setEnabled(id, enabled)
            refresh()
        }
    }

    /** 插件列表上的开关：每个插件一个持久化开关，默认开 */
    fun setPluginEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            val s = settingsRepo.settings.first()
            val next = when (id) {
                "livingmemory" -> s.copy(memoryEnabled = enabled)
                "modlens" -> s.copy(visionEnabled = enabled)
                else -> return@launch
            }
            settingsRepo.save(next)
            _state.value = _state.value.copy(settings = next)
        }
    }

    /** 导出选中插件的配置，格式与导入一致 */
    suspend fun exportJson(ids: Set<String>): String = withContext(Dispatchers.IO) {
        val s = settingsRepo.settings.first()
        val plugins = buildJsonArray {
            if ("livingmemory" in ids) {
                add(
                    buildJsonObject {
                        put("id", "livingmemory")
                        put(
                            "config",
                            buildJsonObject {
                                put("enabled", s.memoryEnabled)
                                put("topK", s.memoryTopK)
                                put("maxEntries", s.memoryMaxEntries)
                                put("triggerRounds", s.memoryTriggerRounds)
                                put("profileChars", s.memoryProfileChars)
                                put("rulesChars", s.memoryRulesChars)
                                put("logsChars", s.memoryLogsChars)
                            }
                        )
                    }
                )
            }
            if ("qqbot" in ids) {
                add(
                    buildJsonObject {
                        put("id", "qqbot")
                        put(
                            "config",
                            buildJsonObject {
                                put("enabled", s.qqBotEnabled)
                                put("appId", s.qqBotAppId)
                                // AppSecret 只在本机，导出文件里绝不带
                                put("replyAll", s.qqBotReplyAll)
                            }
                        )
                    }
                )
            }
            if ("modlens" in ids) {
                add(
                    buildJsonObject {
                        put("id", "modlens")
                        put(
                            "config",
                            buildJsonObject {
                                put("enabled", s.visionEnabled)
                                put("providerId", s.visionProviderId)
                                put("model", s.visionModel)
                                put("baseUrl", s.visionBaseUrl)
                                put("timeoutSec", s.visionTimeoutSec)
                                put("maxEdge", s.visionMaxEdge)
                            }
                        )
                    }
                )
            }
        }
        buildJsonObject {
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("plugins", plugins)
        }.toString()
    }

    /** 一次导入文件里的全部插件配置，返回实际应用的插件数 */
    suspend fun importJson(raw: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val root = Json.parseToJsonElement(raw).jsonObject
            val array = root["plugins"]?.jsonArray
                ?: throw IllegalArgumentException("文件里没有 plugins 字段")
            var applied = 0
            var s = settingsRepo.settings.first()
            for (element in array) {
                val obj = element.jsonObject
                val config = obj["config"]?.jsonObject ?: continue
                when (obj["id"]?.jsonPrimitive?.contentOrNull) {
                    "livingmemory" -> {
                        s = s.copy(
                            memoryEnabled = config["enabled"]?.jsonPrimitive?.booleanOrNull ?: s.memoryEnabled,
                            memoryTopK = config["topK"]?.jsonPrimitive?.intOrNull?.coerceIn(1, 10) ?: s.memoryTopK,
                            memoryMaxEntries = config["maxEntries"]?.jsonPrimitive?.intOrNull?.coerceIn(50, 2000)
                                ?: s.memoryMaxEntries,
                            memoryTriggerRounds = config["triggerRounds"]?.jsonPrimitive?.intOrNull?.coerceIn(1, 20)
                                ?: s.memoryTriggerRounds,
                            memoryProfileChars = config["profileChars"]?.jsonPrimitive?.intOrNull?.coerceIn(200, 4000)
                                ?: s.memoryProfileChars,
                            memoryRulesChars = config["rulesChars"]?.jsonPrimitive?.intOrNull?.coerceIn(200, 4000)
                                ?: s.memoryRulesChars,
                            memoryLogsChars = config["logsChars"]?.jsonPrimitive?.intOrNull?.coerceIn(200, 4000)
                                ?: s.memoryLogsChars
                        )
                        applied++
                    }
                    "qqbot" -> {
                        // 不读 secret：配置文件里没有这一项，只能本机填
                        s = s.copy(
                            qqBotEnabled = config["enabled"]?.jsonPrimitive?.booleanOrNull ?: s.qqBotEnabled,
                            qqBotAppId = config["appId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                                .ifBlank { s.qqBotAppId },
                            qqBotReplyAll = config["replyAll"]?.jsonPrimitive?.booleanOrNull ?: s.qqBotReplyAll
                        )
                        applied++
                    }
                    "modlens" -> {
                        s = s.copy(
                            visionEnabled = config["enabled"]?.jsonPrimitive?.booleanOrNull ?: s.visionEnabled,
                            visionProviderId = config["providerId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                                .ifBlank { s.visionProviderId },
                            visionModel = config["model"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                                .ifBlank { s.visionModel },
                            visionBaseUrl = config["baseUrl"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                                .ifBlank { s.visionBaseUrl },
                            visionTimeoutSec = config["timeoutSec"]?.jsonPrimitive?.intOrNull?.coerceIn(10, 180)
                                ?: s.visionTimeoutSec,
                            visionMaxEdge = config["maxEdge"]?.jsonPrimitive?.intOrNull?.coerceIn(720, 2048)
                                ?: s.visionMaxEdge
                        )
                        applied++
                    }
                }
            }
            if (applied > 0) settingsRepo.save(s)
            _state.value = _state.value.copy(settings = s)
            applied
        }
    }
}
