package com.chayu.ainv.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.chayu.ainv.data.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.settingsStore by preferencesDataStore(name = "ainv_settings")

class SettingsRepository(private val context: Context) {

    // encodeDefaults 必须开：providerType/providerId 等字段取默认值时也要落盘，否则只选过协议又用默认值的情况会丢失选择
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    private val key = stringPreferencesKey("app_settings")

    val settings: Flow<AppSettings> = context.settingsStore.data.map { prefs ->
        val raw = prefs[key] ?: return@map AppSettings()
        runCatching { json.decodeFromString<AppSettings>(raw) }.getOrElse { AppSettings() }
    }

    suspend fun save(value: AppSettings) {
        context.settingsStore.edit { prefs ->
            prefs[key] = json.encodeToString(value)
        }
    }
}
