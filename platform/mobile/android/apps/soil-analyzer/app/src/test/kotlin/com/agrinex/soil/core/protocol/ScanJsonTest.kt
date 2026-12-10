package com.agrinex.soil.core.protocol

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanJsonTest {
    @Test
    fun parsesEighteenChannelsAndKeepsNullReflectance() {
        val scan = ProtocolJson.decodeFromString(Scan.serializer(), scanJson())

        assertEquals(18, scan.channels.size)
        assertEquals(SensorSpec.WAVELENGTHS_NM, scan.channels.map { it.wavelengthNm })
        assertNull(scan.channels[3].reflectance)
        assertEquals(listOf(0.1, null), scan.channels[0].reflectance)
        assertEquals(2, scan.channels[0].rawCounts.size)
        assertTrue(ProtocolValidation.scanProblems(scan).isEmpty())
    }

    @Test
    fun rejectsMissingRequiredChannelArray() {
        val broken = scanJson().replace("\"channels\"", "\"channelz\"")
        val error = runCatching {
            ProtocolJson.decodeFromString(Scan.serializer(), broken)
        }.exceptionOrNull()
        assertTrue(error != null)
    }

    private fun scanJson(): String {
        val channels = buildJsonArray {
            SensorSpec.WAVELENGTHS_NM.forEachIndexed { index, wavelength ->
                add(
                    buildJsonObject {
                        put("wavelength_nm", wavelength)
                        put(
                            "raw_counts",
                            buildJsonArray {
                                add(1000 + index)
                                add(1100 + index)
                            },
                        )
                        if (index == 3) {
                            put("reflectance", JsonNull)
                        } else {
                            put(
                                "reflectance",
                                buildJsonArray {
                                    add(0.1 + index / 100.0)
                                    if (index == 0) add(JsonNull) else add(0.2 + index / 100.0)
                                },
                            )
                        }
                        put("validity", "valid")
                        put("snr", 12.5 + index)
                    },
                )
            }
        }
        val root = buildJsonObject {
            put("scan_id", "scan-12345678")
            put("device_id", "AGX-SOIL-ABC123")
            put("sequence", 5L)
            put("mode", "sample")
            put("state", "complete")
            put("created_at_monotonic_ms", 123456L)
            put("received_at_utc", "2026-12-10T00:00:00Z")
            put("integration_ms", 27.8)
            put("gain", 16)
            put("replicates", 2)
            put("channels", channels)
            put(
                "qc",
                buildJsonObject {
                    put("valid_channels", 18)
                    put("saturated_channels", buildJsonArray { })
                    put("low_signal_channels", buildJsonArray { })
                    put("mean_snr", 20.0)
                    put("white_delta_min", 500.0)
                    put("passed", true)
                },
            )
            put("firmware_version", "1.2.3")
            put("calibration_revision", 2)
        }
        return root.toString()
    }
}
