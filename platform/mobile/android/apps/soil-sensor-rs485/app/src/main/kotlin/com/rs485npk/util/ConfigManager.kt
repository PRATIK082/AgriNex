package com.rs485npk.util

import android.content.Context
import android.net.Uri
import com.rs485npk.domain.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

object ConfigManager {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun exportConfigToJson(
        profiles: List<SensorProfile>,
        serialSettings: SerialSettings
    ): String {
        val config = SensorConfig(
            version = 1,
            sensors = profiles,
            serialSettings = serialSettings
        )
        return json.encodeToString(config)
    }

    fun importConfigFromJson(jsonString: String): Result<SensorConfig> {
        return try {
            val config = json.decodeFromString<SensorConfig>(jsonString)
            Result.success(config)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun createDefaultProfile(name: String, slaveId: Int): SensorProfile {
        return SensorProfile(
            id = java.util.UUID.randomUUID().toString(),
            name = name,
            slaveId = slaveId,
            parameters = DefaultParameters.toConfigList(),
            pollingInterval = 5000
        )
    }

    fun saveConfigToFile(context: Context, configJson: String): Result<File> {
        return try {
            val fileName = "sensor_config_${System.currentTimeMillis()}.json"
            val file = File(context.filesDir, fileName)
            file.writeText(configJson)
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun readConfigFromUri(context: Context, uri: Uri): Result<String> {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri)
            val content = inputStream?.bufferedReader()?.readText() ?: ""
            inputStream?.close()
            Result.success(content)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun validateConfig(config: SensorConfig): List<String> {
        val errors = mutableListOf<String>()

        if (config.version != 1) {
            errors.add("Unsupported config version: ${config.version}")
        }

        config.sensors.forEach { sensor ->
            if (sensor.slaveId < 1 || sensor.slaveId > 247) {
                errors.add("Sensor '${sensor.name}' has invalid slave ID: ${sensor.slaveId}")
            }

            sensor.parameters.forEach { param ->
                if (param.enabled && param.registerAddress != null) {
                    if (param.registerAddress < 0 || param.registerAddress > 65535) {
                        errors.add("Sensor '${sensor.name}': Invalid register address for ${param.key}")
                    }
                }
            }
        }

        return errors
    }
}
