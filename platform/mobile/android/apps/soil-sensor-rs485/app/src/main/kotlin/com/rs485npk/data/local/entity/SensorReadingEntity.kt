package com.rs485npk.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sensor_readings")
data class SensorReadingEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val sensorId: String,
    val sensorName: String,
    val timestamp: Long,
    val valuesJson: String
)
