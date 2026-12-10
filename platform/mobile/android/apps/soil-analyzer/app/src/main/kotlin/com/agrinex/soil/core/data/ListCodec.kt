package com.agrinex.soil.core.data

import com.agrinex.soil.core.protocol.ProtocolJson
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Numeric arrays are stored as exact round-trip decimal strings. Double.toString
 * and toDouble are lossless for the values emitted by the device JSON. String
 * lists use JSON so notes and URIs containing commas cannot corrupt rows.
 */
object ListCodec {
    fun longs(values: List<Long>): String = values.joinToString(",")
    fun ints(values: List<Int>): String = values.joinToString(",")
    fun doubles(values: List<Double>): String = values.joinToString(",")
    fun nullableDoubles(values: List<Double?>): String =
        values.joinToString(",") { it?.toString() ?: "null" }

    fun parseLongs(raw: String): List<Long> =
        if (raw.isBlank()) emptyList() else raw.split(',').map { it.trim().toLong() }

    fun parseInts(raw: String): List<Int> =
        if (raw.isBlank()) emptyList() else raw.split(',').map { it.trim().toInt() }

    fun parseDoubles(raw: String): List<Double> =
        if (raw.isBlank()) emptyList() else raw.split(',').map { it.trim().toDouble() }

    fun parseNullableDoubles(raw: String): List<Double?> =
        if (raw.isBlank()) emptyList()
        else raw.split(',').map { token ->
            val value = token.trim()
            if (value == "null" || value.isEmpty()) null else value.toDouble()
        }

    fun strings(values: List<String>): String =
        ProtocolJson.encodeToString(ListSerializer(String.serializer()), values)

    fun parseStrings(raw: String): List<String> =
        if (raw.isBlank()) emptyList()
        else runCatching {
            ProtocolJson.decodeFromString(ListSerializer(String.serializer()), raw)
        }.getOrDefault(emptyList())
}
