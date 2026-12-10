package com.agrinex.soil.core.net

import com.agrinex.soil.core.protocol.CalibrationInfo
import com.agrinex.soil.core.protocol.Device
import com.agrinex.soil.core.protocol.DeviceStatus
import com.agrinex.soil.core.protocol.Diagnostics
import com.agrinex.soil.core.protocol.ErrorResponse
import com.agrinex.soil.core.protocol.ProtocolJson
import com.agrinex.soil.core.protocol.Reference
import com.agrinex.soil.core.protocol.Scan
import com.agrinex.soil.core.protocol.ScanEnvelope
import com.agrinex.soil.core.protocol.ScanListResponse
import com.agrinex.soil.core.protocol.ScanRequest
import com.agrinex.soil.core.protocol.ScanStartResponse
import com.agrinex.soil.core.protocol.ScanSummary
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * REST v1 client for the device SoftAP. Every method returns a Result whose
 * failure carries a message fit for the UI; raw exceptions never leak values.
 */
class DeviceApi(
    private val client: OkHttpClient,
    baseUrl: String,
) {
    val baseUrlString: String = baseUrl.trimEnd('/')
    val host: String = baseUrlString.toHttpUrl().host

    suspend fun getDevice(): Result<Device> = get("device") { body ->
        ProtocolJson.decodeFromString(Device.serializer(), body)
    }

    suspend fun getStatus(): Result<DeviceStatus> = get("status") { body ->
        ProtocolJson.decodeFromString(DeviceStatus.serializer(), body)
    }

    suspend fun getCalibration(): Result<CalibrationInfo> = get("calibration") { body ->
        ProtocolJson.decodeFromString(CalibrationInfo.serializer(), body)
    }

    suspend fun getDiagnostics(): Result<Diagnostics> = get("diagnostics") { body ->
        ProtocolJson.decodeFromString(Diagnostics.serializer(), body)
    }

    suspend fun getScans(limit: Int? = null, before: String? = null): Result<List<ScanSummary>> {
        val query = buildList {
            if (limit != null) add("limit" to limit.toString())
            if (before != null) add("before" to before)
        }
        return get("scans", query) { body ->
            val element = ProtocolJson.parseToJsonElement(body)
            when (element) {
                is JsonArray -> ProtocolJson.decodeFromJsonElement(
                    kotlinx.serialization.builtins.ListSerializer(ScanSummary.serializer()),
                    element,
                )
                is JsonObject -> ProtocolJson.decodeFromString(ScanListResponse.serializer(), body).scans
                else -> throw ApiContractException("Scan list is not an object or array.")
            }
        }
    }

    suspend fun getScan(scanId: String): Result<ScanEnvelope> = get("scans/${pathSegment(scanId)}") { body ->
        val scan = ProtocolJson.decodeFromString(Scan.serializer(), body)
        ScanEnvelope(scan, body)
    }

    suspend fun startScan(request: ScanRequest): Result<ScanStartResponse> {
        val body = ProtocolJson.encodeToString(ScanRequest.serializer(), request)
        return postJson("scan", body) { responseBody ->
            ProtocolJson.decodeFromString(ScanStartResponse.serializer(), responseBody)
        }
    }

    suspend fun abortScan(scanId: String): Result<Unit> {
        return postUnit("scan/${pathSegment(scanId)}/abort")
    }

    suspend fun captureReference(kind: String): Result<Reference> {
        require(kind == "dark" || kind == "white")
        return postJson("reference/$kind", "{}") { body ->
            val element = ProtocolJson.parseToJsonElement(body)
            val referenceElement = (element as? JsonObject)?.get("reference") ?: element
            ProtocolJson.decodeFromJsonElement(Reference.serializer(), referenceElement)
        }
    }

    private suspend fun <T> get(
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        decode: (String) -> T,
    ): Result<T> {
        val url = buildUrl(path, query)
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .build()
        return execute(request, decode)
    }

    private suspend fun <T> postJson(
        path: String,
        jsonBody: String,
        decode: (String) -> T,
    ): Result<T> {
        val request = Request.Builder()
            .url(buildUrl(path))
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .build()
        return execute(request, decode)
    }

    private suspend fun postUnit(path: String): Result<Unit> {
        val request = Request.Builder()
            .url(buildUrl(path))
            .post(ByteArray(0).toRequestBody(null))
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .build()
        return execute(request) { Unit }
    }

    private suspend fun <T> execute(request: Request, decode: (String) -> T): Result<T> =
        withContext(Dispatchers.IO) {
            try {
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val apiError = runCatching {
                            ProtocolJson.decodeFromString(ErrorResponse.serializer(), body)
                        }.getOrNull()
                        return@withContext Result.failure(
                            ApiHttpException(
                                statusCode = response.code,
                                code = apiError?.code,
                                deviceMessage = apiError?.message,
                                detail = apiError?.detail,
                                rawBody = body,
                            ),
                        )
                    }
                    val decoded = try {
                        decode(body)
                    } catch (e: Exception) {
                        return@withContext Result.failure(
                            ApiContractException(
                                "Unexpected ${request.method} ${request.url.encodedPath} response from ${request.url.host}.",
                                e,
                            ),
                        )
                    }
                    Result.success(decoded)
                }
            } catch (e: IOException) {
                Result.failure(
                    ApiTransportException(
                        "Could not reach the device at ${request.url.host}. Check the SoftAP Wi-Fi connection.",
                        e,
                    ),
                )
            }
        }

    private fun buildUrl(path: String, query: List<Pair<String, String>> = emptyList()): HttpUrl {
        val url = "$baseUrlString/${path.removePrefix("/")}".toHttpUrl()
        if (query.isEmpty()) return url
        return url.newBuilder().apply {
            query.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
    }

    private fun pathSegment(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
