package com.agrinex.soil.core.net

import com.agrinex.soil.core.protocol.ProtocolViolation
import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The device API is cleartext. Release builds are limited to the SoftAP by the
 * network security config; this policy additionally prevents the app from ever
 * targeting a public internet host.
 */
object LocalHostPolicy {
    fun normalizeBaseUrl(input: String, allowDebugHosts: Boolean): Result<String> {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Enter a device address."))
        if (trimmed.contains("@")) return Result.failure(IllegalArgumentException("Address must not contain credentials."))
        val candidate = if (trimmed.contains("://")) trimmed else "http://$trimmed"
        val url = candidate.toHttpUrlOrNull()
            ?: return Result.failure(IllegalArgumentException("Not a valid device address: $trimmed"))
        if (url.scheme != "http") {
            return Result.failure(IllegalArgumentException("The device SoftAP only serves plain HTTP."))
        }
        if (url.query != null || url.fragment != null) {
            return Result.failure(IllegalArgumentException("Device address must not contain a query or fragment."))
        }
        val host = url.host.lowercase().trimEnd('.')
        if (!isAllowedHost(host, allowDebugHosts)) {
            return Result.failure(
                IllegalArgumentException("Only local SoftAP addresses are allowed, not $host."),
            )
        }
        val rawPath = url.encodedPath.trimEnd('/')
        val apiPath = when {
            rawPath.isEmpty() || rawPath == "/" -> "/api/v1"
            rawPath == "/api/v1" -> rawPath
            else -> return Result.failure(
                IllegalArgumentException("Base URL must point at /api/v1 (for example http://agrinex-soil.local/api/v1)."),
            )
        }
        val normalized = url.newBuilder()
            .encodedPath("$apiPath/")
            .query(null)
            .fragment(null)
            .build()
        return Result.success(normalized.toString())
    }

    fun isAllowedHost(host: String, allowDebugHosts: Boolean): Boolean {
        if (host.equals("localhost", ignoreCase = true) ||
            host == "127.0.0.1" ||
            host == "10.0.2.2"
        ) {
            return allowDebugHosts
        }
        if (host.endsWith(".local", ignoreCase = true)) return true
        if (host.contains(':')) return false // IPv6 is not part of protocol v1 discovery.
        return isPrivateIpv4(host)
    }

    fun isPrivateIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val a = octets[0]
        val b = octets[1]
        return when {
            a == 10 -> true
            a == 127 -> true
            a == 169 && b == 254 -> true
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            else -> false
        }
    }

    fun websocketUrl(baseUrl: String): String {
        val url = baseUrl.toHttpUrlOrNull() ?: error("invalid base URL")
        return url.newBuilder()
            .scheme(if (url.scheme == "https") "wss" else "ws")
            .encodedPath("/ws/v1")
            .query(null)
            .build()
            .toString()
    }
}

class ApiTransportException(message: String, cause: Throwable? = null) : IOException(message, cause)

class ApiContractException(message: String, cause: Throwable? = null) : Exception(message, cause)

class ApiHttpException(
    val statusCode: Int,
    val code: String?,
    val deviceMessage: String?,
    val detail: String?,
    rawBody: String,
) : Exception(
    buildString {
        append("HTTP $statusCode")
        if (!code.isNullOrBlank()) append(" $code")
        if (!deviceMessage.isNullOrBlank()) append(": $deviceMessage")
        if (!detail.isNullOrBlank()) append(" ($detail)")
        if (code.isNullOrBlank() && deviceMessage.isNullOrBlank() && rawBody.isNotBlank()) {
            append(": ${rawBody.take(160)}")
        }
    },
)
