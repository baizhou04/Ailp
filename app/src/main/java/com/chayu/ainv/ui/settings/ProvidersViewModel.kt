package com.chayu.ainv.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayu.ainv.data.ProviderRepository
import com.chayu.ainv.data.SettingsRepository
import com.chayu.ainv.data.model.AIProvider
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ProvidersViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = ProviderRepository.get(app)
    private val settingsRepo = SettingsRepository(app)

    val providers: StateFlow<List<AIProvider>> = repo.providers

    init {
        viewModelScope.launch {
            val original = settingsRepo.settings.first()
            val migrated = repo.ensureLoaded(original)
            if (migrated != original) settingsRepo.save(migrated)
        }
    }

    fun delete(id: String) {
        viewModelScope.launch { repo.delete(id) }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { repo.setEnabled(id, enabled) }
    }

    fun setEnabledMany(ids: Set<String>, enabled: Boolean) {
        if (ids.isEmpty()) return
        viewModelScope.launch { repo.setEnabledMany(ids, enabled) }
    }

    fun deleteMany(ids: Set<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch { repo.deleteMany(ids) }
    }
}
