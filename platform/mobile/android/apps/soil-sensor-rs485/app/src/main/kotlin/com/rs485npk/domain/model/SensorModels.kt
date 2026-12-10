package com.rs485npk.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class SerialConfig(
    val baudRate: Int = 9600,
    val dataBits: Int = 8,
    val stopBits: Int = 1,
    val parity: String = "NONE"
)

@Serializable
data class Parameter(
    val key: String,
    val label: String,
    val registerAddress: Int,
    val dataType: DataType,
    val scale: Float,
    val unit: String
)

@Serializable
data class ParameterConfig(
    val key: String,
    val label: String,
    val registerAddress: Int?,
    val dataType: DataType,
    val scale: Float,
    val unit: String,
    val enabled: Boolean = true,
    val minValue: Float? = null,
    val maxValue: Float? = null,
    val warningMin: Float? = null,
    val warningMax: Float? = null
) {
    fun isValueInWarningRange(value: Float?): Boolean {
        if (value == null) return false
        return warningMin != null && value < warningMin ||
               warningMax != null && value > warningMax
    }
    
    fun isValueCritical(value: Float?): Boolean {
        if (value == null) return false
        return minValue != null && value < minValue ||
               maxValue != null && value > maxValue
    }
}

@Serializable
data class SensorProfile(
    val id: String,
    val name: String,
    val slaveId: Int,
    val parameters: List<ParameterConfig>,
    val pollingInterval: Int = 5000,
    val serialConfig: SerialConfig = SerialConfig(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class SensorConfig(
    val version: Int = 1,
    val sensors: List<SensorProfile>,
    val serialSettings: SerialSettings
)

@Serializable
data class SerialSettings(
    val baudRate: Int = 9600,
    val dataBits: Int = 8,
    val stopBits: Int = 1,
    val parity: String = "NONE",
    val pollingMode: PollingMode = PollingMode.SEQUENTIAL
)

@Serializable
data class AppSettings(
    val pollingInterval: Int = 5000,
    val autoStartPolling: Boolean = false,
    val loggingEnabled: Boolean = true,
    val maxLogEntries: Int = 100,
    val autoSaveReadings: Boolean = true
)

object DefaultParameters {
    val list = listOf(
        Parameter("moisture", "Moisture", 0x0000, DataType.INTEGER, 0.1f, "%"),
        Parameter("temperature", "Temperature", 0x0001, DataType.INTEGER, 0.1f, "°C"),
        Parameter("conductivity", "Conductivity", 0x0002, DataType.INTEGER, 1.0f, "µS/cm"),
        Parameter("ph", "pH Value", 0x0003, DataType.INTEGER, 0.1f, "pH"),
        Parameter("salinity", "Salinity", 0x0007, DataType.INTEGER, 0.1f, "%"),
        Parameter("tds", "TDS", 0x0008, DataType.INTEGER, 1.0f, "mg/L"),
        Parameter("nitrogen", "Nitrogen", 0x04E8, DataType.FLOAT_IEEE754, 1.0f, "mg/kg"),
        Parameter("phosphorus", "Phosphorus", 0x04F2, DataType.FLOAT_IEEE754, 1.0f, "mg/kg"),
        Parameter("potassium", "Potassium", 0x04FC, DataType.FLOAT_IEEE754, 1.0f, "mg/kg")
    )

    fun toConfigList() = list.map { param ->
        ParameterConfig(
            key = param.key,
            label = param.label,
            registerAddress = param.registerAddress,
            dataType = param.dataType,
            scale = param.scale,
            unit = param.unit,
            enabled = true
        )
    }
}
