package com.chayu.ainv.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayu.ainv.data.ProviderRepository
import com.chayu.ainv.data.SettingsRepository
import com.chayu.ainv.data.model.AIProvider
import com.chayu.ainv.data.model.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable

class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SettingsRepository(app)

    private val providerRepo = ProviderRepository.get(app)

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val providers: StateFlow<List<AIProvider>> = providerRepo.providers

    init {
        viewModelScope.launch {
            val original = repo.settings.first()
            val migrated = providerRepo.ensureLoaded(original)
            if (migrated != original) repo.save(migrated)
            _settings.value = migrated
        }
    }

    /** 设置页改完即落盘，不再有单独的保存按钮 */
    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        // 选完马上退出页面时 viewModelScope 会被取消，写入不能跟着一起停
        viewModelScope.launch(NonCancellable) { repo.save(next) }
    }

    fun setDefaultModel(providerId: String, model: String) {
        update { it.copy(defaultProviderId = providerId, defaultModel = model) }
    }

    /** 视觉插件实际会用的供应商实例，给插件页列模型用；与请求层同一套解析 */
    fun visionProvider(settings: AppSettings): AIProvider? = providerRepo.resolveForVision(settings)
}
