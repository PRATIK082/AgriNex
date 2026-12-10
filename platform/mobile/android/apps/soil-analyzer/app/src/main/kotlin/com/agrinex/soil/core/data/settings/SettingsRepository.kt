package com.agrinex.soil.core.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.agrinex.soil.BuildConfig
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "agrinex_settings")

enum class UnitSystem(val wire: String) {
    METRIC("metric"),
    IMPERIAL("imperial");

    companion object {
        fun fromWire(value: String?): UnitSystem =
            entries.firstOrNull { it.wire == value } ?: METRIC
    }
}

data class AppSettings(
    val units: UnitSystem = UnitSystem.METRIC,
    val language: String = "en",
    val retentionDays: Int = 0,
    val baseUrl: String = BuildConfig.DEFAULT_BASE_URL,
    val replicateCount: Int = 3,
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val units = stringPreferencesKey("units")
        val language = stringPreferencesKey("language")
        val retentionDays = intPreferencesKey("retention_days")
        val baseUrl = stringPreferencesKey("base_url")
        val replicates = intPreferencesKey("replicate_count")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data
        .catch { error ->
            if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw error
        }
        .map { prefs ->
            AppSettings(
                units = UnitSystem.fromWire(prefs[Keys.units]),
                language = prefs[Keys.language]?.takeIf { it == "en" || it == "hi" } ?: "en",
                retentionDays = (prefs[Keys.retentionDays] ?: 0).coerceIn(0, 3650),
                baseUrl = prefs[Keys.baseUrl]?.takeIf { it.isNotBlank() } ?: BuildConfig.DEFAULT_BASE_URL,
                replicateCount = (prefs[Keys.replicates] ?: 3).coerceIn(1, 5),
            )
        }

    suspend fun setUnits(units: UnitSystem) {
        context.settingsDataStore.edit { it[Keys.units] = units.wire }
    }

    suspend fun setLanguage(language: String) {
        if (language == "en" || language == "hi") {
            context.settingsDataStore.edit { it[Keys.language] = language }
        }
    }

    suspend fun setRetentionDays(days: Int) {
        context.settingsDataStore.edit { it[Keys.retentionDays] = days.coerceIn(0, 3650) }
    }

    suspend fun setBaseUrl(url: String) {
        context.settingsDataStore.edit { it[Keys.baseUrl] = url.trim() }
    }

    suspend fun setReplicateCount(count: Int) {
        context.settingsDataStore.edit { it[Keys.replicates] = count.coerceIn(1, 5) }
    }

    companion object {
        val RETENTION_OPTIONS: List<Int> = listOf(0, 30, 90, 180, 365)
    }
}
