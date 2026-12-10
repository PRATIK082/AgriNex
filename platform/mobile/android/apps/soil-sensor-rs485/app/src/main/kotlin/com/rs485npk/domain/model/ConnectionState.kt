package com.rs485npk.domain.model

data class ConnectionState(
    val isConnected: Boolean = false,
    val isPolling: Boolean = false,
    val lastError: String? = null,
    val connectedDevice: String? = null
)
