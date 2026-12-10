package com.rs485npk.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.rs485npk.domain.model.AppSettings
import com.rs485npk.domain.model.PollingMode
import com.rs485npk.domain.model.SerialSettings
import com.rs485npk.domain.model.ThemeType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class PreferencesManager @Inject constructor(
    private val context: Context
) {
    private object PreferencesKeys {
        val THEME = stringPreferencesKey("theme")
        val BAUD_RATE = intPreferencesKey("baud_rate")
        val DATA_BITS = intPreferencesKey("data_bits")
        val STOP_BITS = intPreferencesKey("stop_bits")
        val PARITY = stringPreferencesKey("parity")
        val POLLING_MODE = stringPreferencesKey("polling_mode")
        val POLLING_INTERVAL = intPreferencesKey("polling_interval")
        val AUTO_START_POLLING = booleanPreferencesKey("auto_start_polling")
        val LOGGING_ENABLED = booleanPreferencesKey("logging_enabled")
        val AUTO_SAVE_READINGS = booleanPreferencesKey("auto_save_readings")
    }

    val theme: Flow<ThemeType> = context.dataStore.data.map { preferences ->
        val themeName = preferences[PreferencesKeys.THEME] ?: ThemeType.MODERN.name
        try {
            ThemeType.valueOf(themeName)
        } catch (e: Exception) {
            ThemeType.MODERN
        }
    }

    suspend fun saveTheme(theme: ThemeType) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.THEME] = theme.name
        }
    }

    val serialSettings: Flow<SerialSettings> = context.dataStore.data.map { preferences ->
        SerialSettings(
            baudRate = preferences[PreferencesKeys.BAUD_RATE] ?: 9600,
            dataBits = preferences[PreferencesKeys.DATA_BITS] ?: 8,
            stopBits = preferences[PreferencesKeys.STOP_BITS] ?: 1,
            parity = preferences[PreferencesKeys.PARITY] ?: "NONE",
            pollingMode = try {
                PollingMode.valueOf(preferences[PreferencesKeys.POLLING_MODE] ?: PollingMode.SEQUENTIAL.name)
            } catch (e: Exception) {
                PollingMode.SEQUENTIAL
            }
        )
    }

    suspend fun saveSerialSettings(settings: SerialSettings) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.BAUD_RATE] = settings.baudRate
            preferences[PreferencesKeys.DATA_BITS] = settings.dataBits
            preferences[PreferencesKeys.STOP_BITS] = settings.stopBits
            preferences[PreferencesKeys.PARITY] = settings.parity
            preferences[PreferencesKeys.POLLING_MODE] = settings.pollingMode.name
        }
    }

    val pollingMode: Flow<PollingMode> = context.dataStore.data.map { preferences ->
        try {
            PollingMode.valueOf(preferences[PreferencesKeys.POLLING_MODE] ?: PollingMode.SEQUENTIAL.name)
        } catch (e: Exception) {
            PollingMode.SEQUENTIAL
        }
    }

    suspend fun savePollingMode(mode: PollingMode) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.POLLING_MODE] = mode.name
        }
    }

    val appSettings: Flow<AppSettings> = context.dataStore.data.map { preferences ->
        AppSettings(
            pollingInterval = preferences[PreferencesKeys.POLLING_INTERVAL] ?: 5000,
            autoStartPolling = preferences[PreferencesKeys.AUTO_START_POLLING] ?: false,
            loggingEnabled = preferences[PreferencesKeys.LOGGING_ENABLED] ?: true,
            autoSaveReadings = preferences[PreferencesKeys.AUTO_SAVE_READINGS] ?: true
        )
    }

    suspend fun saveAppSettings(settings: AppSettings) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.POLLING_INTERVAL] = settings.pollingInterval
            preferences[PreferencesKeys.AUTO_START_POLLING] = settings.autoStartPolling
            preferences[PreferencesKeys.LOGGING_ENABLED] = settings.loggingEnabled
            preferences[PreferencesKeys.AUTO_SAVE_READINGS] = settings.autoSaveReadings
        }
    }
}
