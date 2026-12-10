package com.rs485npk.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sensor_profiles")
data class SensorProfileEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val slaveId: Int,
    val parametersJson: String,
    val pollingInterval: Int,
    val createdAt: Long,
    val updatedAt: Long
)
