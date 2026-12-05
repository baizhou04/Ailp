package com.chayu.ainv.ui.memory

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayu.ainv.data.MemoryRepository
import com.chayu.ainv.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class MemoryTab(val label: String) {
    PROFILE("关于我"),
    RULES("约定与偏好"),
    LOGS("记忆中"),
    PENDING("待总结")
}

enum class MemoryViewMode { STAR, LIST }

data class MemoryCardItem(
    val id: Long,
    val time: Long,
    val topic: String,
    val tag: String,
    val body: String,
    val detail: String
)

data class MemoryUiState(
    val tab: MemoryTab = MemoryTab.PROFILE,
    val items: List<MemoryCardItem> = emptyList(),
    val pending: Int = 0,
    val query: String = "",
    val loading: Boolean = true,
    val summarizing: Boolean = false,
    val message: String = ""
) {
    val count: Int
        get() = if (tab == MemoryTab.PENDING) pending else items.size
}

data class StarUiState(
    val layout: StarLayout? = null,
    val selected: StarKey? = null,
    val filterKinds: Set<StarKind> = StarKind.entries.toSet(),
    val building: Boolean = true,
    val viewMode: MemoryViewMode = MemoryViewMode.STAR,
    val colorMode: StarColorMode = StarColorMode.LAYER,
    val legendFocus: String? = null,
    val query: String = "",
    val hits: BooleanArray = BooleanArray(0),
    val hitCount: Int = 0,
    val stats: StarStats = StarStats(),
    val rebuilding: Boolean = false
)

class MemoryViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = MemoryRepository.get(app)

    private val settingsRepo = SettingsRepository(app)

    private val _state = MutableStateFlow(MemoryUiState())
    val state: StateFlow<MemoryUiState> = _state.asStateFlow()

    private val _star = MutableStateFlow(StarUiState())
    val star: StateFlow<StarUiState> = _star.asStateFlow()

    private var cachedFingerprint: Int? = null

    private var starsDirty = false

    private var hitsJob: Job? = null

    init {
        load()
    }

    fun selectTab(tab: MemoryTab) {
        if (_state.value.tab == tab) return
        _state.value = _state.value.copy(tab = tab, query = "", items = emptyList(), loading = true)
        load()
    }

    fun setQuery(text: String) {
        _state.value = _state.value.copy(query = text)
        load()
    }

    fun setViewMode(mode: MemoryViewMode) {
        if (_star.value.viewMode == mode) return
        _star.value = _star.value.copy(viewMode = mode)
        if (mode == MemoryViewMode.STAR && starsDirty) buildStars()
    }

    fun selectStar(key: StarKey?) {
        _star.value = _star.value.copy(selected = key)
    }

    fun setFilter(kinds: Set<StarKind>) {
        if (_star.value.filterKinds == kinds) return
        _star.value = _star.value.copy(filterKinds = kinds)
    }

    fun setStarQuery(text: String) {
        if (_star.value.query == text) return
        _star.value = _star.value.copy(query = text)
        refreshHits()
    }

    fun setColorMode(mode: StarColorMode) {
        if (_star.value.colorMode == mode) return
        _star.value = _star.value.copy(colorMode = mode, legendFocus = null)
    }

    fun toggleLegendFocus(key: String) {
        _star.value = _star.value.copy(legendFocus = if (_star.value.legendFocus == key) null else key)
    }

    fun relayoutStars() {
        val layout = _star.value.layout ?: return
        if (_star.value.rebuilding) return
        _star.value = _star.value.copy(rebuilding = true)
        viewModelScope.launch {
            val next = withContext(Dispatchers.Default) { repositionStars(layout, System.nanoTime()) }
            _star.value = _star.value.copy(layout = next, rebuilding = false)
            refreshHits()
        }
    }

    private fun refreshHits() {
        val layout = _star.value.layout
        val query = _star.value.query
        hitsJob?.cancel()
        if (layout == null || query.isBlank()) {
            _star.value = _star.value.copy(hits = BooleanArray(0), hitCount = 0)
            return
        }
        hitsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.Default) { searchStars(layout, query) }
            if (_star.value.query != query || _star.value.layout !== layout) return@launch
            _star.value = _star.value.copy(hits = result.first, hitCount = result.second)
        }
    }

    fun load() {
        val tab = _state.value.tab
        val query = _state.value.query
        viewModelScope.launch {
            val items = when (tab) {
                MemoryTab.PROFILE -> repo.profile().map { item ->
                    MemoryCardItem(
                        id = item.id,
                        time = item.ts,
                        topic = item.topic,
                        tag = "",
                        body = item.text,
                        detail = ""
                    )
                }
                MemoryTab.RULES -> repo.rules().map { item ->
                    MemoryCardItem(
                        id = item.id,
                        time = item.ts,
                        topic = item.topic,
                        tag = kindLabel(item.kind),
                        body = item.text,
                        detail = ""
                    )
                }
                MemoryTab.LOGS -> repo.logs(query).map { item ->
                    MemoryCardItem(
                        id = item.id,
                        time = item.ts,
                        topic = item.topic,
                        tag = "",
                        body = item.summary,
                        detail = if (item.text != item.summary) item.text else ""
                    )
                }
                MemoryTab.PENDING -> emptyList()
            }
            val pending = repo.pendingCount()
            _state.value = _state.value.copy(items = items, pending = pending, loading = false)
        }
        buildStars()
    }

    private fun buildStars() {
        // 列表模式下搜索会反复触发 load()，此时先记账，回到星图再补算
        if (_star.value.viewMode == MemoryViewMode.LIST && _star.value.layout != null) {
            starsDirty = true
            return
        }
        viewModelScope.launch {
            val loaded = coroutineScope {
                val profile = async { repo.profile() }
                val rules = async { repo.rules() }
                val logs = async { repo.logs() }
                Triple(profile.await(), rules.await(), logs.await())
            }
            val fingerprint = starFingerprint(loaded.first, loaded.second, loaded.third)
            if (fingerprint == cachedFingerprint && _star.value.layout != null) {
                starsDirty = false
                return@launch
            }
            _star.value = _star.value.copy(building = true)
            val layout = withContext(Dispatchers.Default) {
                buildStarLayout(loaded.first, loaded.second, loaded.third, System.currentTimeMillis())
            }
            val stats = withContext(Dispatchers.Default) { statsOf(layout) }
            cachedFingerprint = fingerprint
            starsDirty = false
            _star.value = _star.value.copy(layout = layout, selected = null, building = false, stats = stats)
            refreshHits()
        }
    }

    fun delete(item: MemoryCardItem) {
        viewModelScope.launch {
            when (_state.value.tab) {
                MemoryTab.PROFILE -> repo.deleteProfile(item.id)
                MemoryTab.RULES -> repo.deleteRule(item.id)
                MemoryTab.LOGS -> repo.deleteLog(item.id)
                MemoryTab.PENDING -> Unit
            }
            load()
        }
    }

    fun deleteStar(key: StarKey) {
        viewModelScope.launch {
            when (key.kind) {
                StarKind.PROFILE -> repo.deleteProfile(key.id)
                StarKind.RULE -> repo.deleteRule(key.id)
                StarKind.LOG -> repo.deleteLog(key.id)
            }
            load()
        }
    }

    fun clearCurrent() {
        viewModelScope.launch {
            when (_state.value.tab) {
                MemoryTab.PROFILE -> repo.clearProfile()
                MemoryTab.RULES -> repo.clearRules()
                MemoryTab.LOGS -> repo.clearLogs()
                MemoryTab.PENDING -> repo.clearPending()
            }
            _state.value = _state.value.copy(message = "")
            load()
        }
    }

    fun summarizeNow() {
        if (_state.value.summarizing) return
        viewModelScope.launch {
            _state.value = _state.value.copy(summarizing = true, message = "")
            val settings = settingsRepo.settings.first()
            val reason = repo.summarizeNow(settings)
            _state.value = _state.value.copy(
                summarizing = false,
                message = reason ?: "总结完成"
            )
            load()
        }
    }

    fun dismissMessage() {
        _state.value = _state.value.copy(message = "")
    }

    private fun kindLabel(kind: String): String = when (kind) {
        "redline" -> "红线"
        "pref" -> "偏好"
        "state" -> "状态"
        else -> "事实"
    }
}
