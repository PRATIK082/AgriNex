package com.agrinex.soil.core.analysis

import com.agrinex.soil.core.protocol.ChannelValidity
import com.agrinex.soil.core.protocol.Illumination
import com.agrinex.soil.core.protocol.Qc
import com.agrinex.soil.core.protocol.Scan
import com.agrinex.soil.core.protocol.ScanChannel
import com.agrinex.soil.core.protocol.ScanMode
import com.agrinex.soil.core.protocol.ScanState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrixFingerprintTest {

    private fun scan(
        illumination: Illumination,
        sequence: Long,
        rawOffset: Long = 0,
    ): Scan = Scan(
        scanId = "scan-${illumination.wire}-$sequence",
        deviceId = "AGX-SOIL-TEST01",
        sequence = sequence,
        mode = ScanMode.SAMPLE,
        state = ScanState.COMPLETE,
        createdAtMonotonicMs = sequence * 1000,
        integrationMs = 27.8,
        gain = 16,
        replicates = 1,
        illumination = illumination,
        channels = MatrixFingerprint.WAVELENGTHS_NM.map { wavelength ->
            ScanChannel(
                wavelengthNm = wavelength,
                rawCounts = listOf(wavelength.toLong() + rawOffset),
                reflectance = listOf(0.25),
                validity = ChannelValidity.VALID,
            )
        },
        qc = Qc(validChannels = 18, passed = true),
        firmwareVersion = "0.1.0",
        calibrationRevision = 1,
    )

    private fun completeMatrix(): List<Scan> =
        MatrixFingerprint.ILLUMINATION_ORDER.mapIndexed { index, illumination ->
            scan(illumination, sequence = index + 1L, rawOffset = index * 1000L)
        }

    @Test
    fun `complete eight state set produces every cell`() {
        val fingerprint = MatrixFingerprintBuilder.build("sample-1", completeMatrix())

        assertTrue(fingerprint.isComplete())
        assertEquals(8, fingerprint.cells.size)
        assertEquals(18, fingerprint.cells.getValue(Illumination.ALL).size)
        assertEquals(2940.0, fingerprint.cells.getValue(Illumination.WHITE).getValue(940).meanRawCounts!!, 0.0001)
        assertTrue(fingerprint.warnings.isEmpty())
    }

    @Test
    fun `missing states are absent not zero and are warned about`() {
        val scans = completeMatrix().filter {
            it.illumination == Illumination.WHITE || it.illumination == Illumination.AMBIENT
        }

        val fingerprint = MatrixFingerprintBuilder.build("sample-2", scans)

        assertFalse(fingerprint.isComplete())
        assertEquals(2, fingerprint.cells.size)
        assertNull(fingerprint.cells[Illumination.UV])
        assertTrue(fingerprint.warnings.any { it.contains("uv") })
    }

    @Test
    fun `latest complete scan wins for a repeated state`() {
        val scans = completeMatrix() + scan(Illumination.WHITE, sequence = 99, rawOffset = 5000)

        val fingerprint = MatrixFingerprintBuilder.build("sample-3", scans)

        assertEquals(940.0 + 5000, fingerprint.cells.getValue(Illumination.WHITE).getValue(940).meanRawCounts!!, 0.0001)
    }

    @Test
    fun `derived features never invent a soil property`() {
        val fingerprint = MatrixFingerprintBuilder.build("sample-4", completeMatrix())

        assertTrue(fingerprint.features.isNotEmpty())
        fingerprint.features.forEach { feature ->
            if (feature.value != null) {
                assertNotNull(feature.reason)
                assertTrue(feature.reason!!.contains("not a soil-property measurement"))
            }
        }
        assertFalse(fingerprint.features.any { it.id.contains("ph") || it.id.contains("nitrogen") })
    }
}
