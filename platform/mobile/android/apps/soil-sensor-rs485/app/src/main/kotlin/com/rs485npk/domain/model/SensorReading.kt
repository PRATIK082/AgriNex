package com.rs485npk.domain.model

data class SensorReading(
    val id: Long = 0,
    val sensorId: String,
    val sensorName: String,
    val timestamp: Long = System.currentTimeMillis(),
    val values: Map<String, Float?>
) {
    fun getValue(key: String): Float? = values[key]

    fun getFormattedValue(key: String, defaultUnit: String = ""): String {
        val value = values[key] ?: return "N/A"
        val unit = defaultUnit.ifEmpty { "" }
        return if (unit.isNotEmpty()) "$value$unit" else "$value"
    }
}
