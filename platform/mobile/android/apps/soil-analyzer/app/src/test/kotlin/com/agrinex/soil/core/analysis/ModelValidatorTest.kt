package com.agrinex.soil.core.analysis

import com.agrinex.soil.core.protocol.CoefficientDomain
import com.agrinex.soil.core.protocol.CoefficientPayload
import com.agrinex.soil.core.protocol.ModelArtifacts
import com.agrinex.soil.core.protocol.ModelDataset
import com.agrinex.soil.core.protocol.ModelDomain
import com.agrinex.soil.core.protocol.ModelManifest
import com.agrinex.soil.core.protocol.ModelMetrics
import com.agrinex.soil.core.protocol.ModelSensor
import com.agrinex.soil.core.protocol.ModelTarget
import com.agrinex.soil.core.protocol.ModelTraining
import com.agrinex.soil.core.protocol.SensorSpec
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelValidatorTest {
    @Test
    fun acceptsConsistentManifestAndArtifact() {
        assertNull(ModelValidator.validate(validManifest(), validArtifact()))
    }

    @Test
    fun rejectsWrongChannelCountAndWavelengths() {
        val wrongChannels = validManifest().copy(
            sensor = ModelSensor("AS7265x", 17, SensorSpec.WAVELENGTHS_NM.take(17)),
        )
        assertTrue(ModelValidator.validate(wrongChannels, validArtifact()) != null)

        val wrongWavelengths = validManifest().copy(
            sensor = ModelSensor(
                "AS7265x",
                18,
                SensorSpec.WAVELENGTHS_NM.map { it + 1 },
            ),
        )
        assertTrue(ModelValidator.validate(wrongWavelengths, validArtifact()) != null)
    }

    @Test
    fun rejectsArtifactManifestDisagreement() {
        val wrongId = validArtifact().copy(modelId = "other-model-v1")
        assertTrue(ModelValidator.validate(validManifest(), wrongId) != null)

        val wrongThreshold = validArtifact().copy(
            domain = validArtifact().domain.copy(threshold = 9.0),
        )
        assertTrue(ModelValidator.validate(validManifest(), wrongThreshold) != null)

        val wrongCoefficientCount = validArtifact().copy(
            coefficients = List(17) { 0.1 },
        )
        assertTrue(ModelValidator.validate(validManifest(), wrongCoefficientCount) != null)
    }

    @Test
    fun rejectsUnsafeArtifactPathAndUnsupportedAlgorithm() {
        val unsafe = validManifest().copy(
            artifacts = ModelArtifacts(
                coefficients = "../secret.json",
                sha256 = "a".repeat(64),
            ),
        )
        assertTrue(ModelValidator.validate(unsafe, validArtifact()) != null)

        val unsupported = validManifest().copy(algorithm = "neural_network")
        assertTrue(ModelValidator.validate(unsupported, validArtifact()) != null)
    }

    @Test
    fun rejectsMissingProvenanceAndLimitations() {
        val noDatasets = validManifest().copy(
            training = validManifest().training.copy(datasets = emptyList()),
        )
        assertTrue(ModelValidator.validate(noDatasets, validArtifact()) != null)

        val noLimitations = validManifest().copy(limitations = emptyList())
        assertTrue(ModelValidator.validate(noLimitations, validArtifact()) != null)

        val badSha = validManifest().copy(
            artifacts = validManifest().artifacts.copy(sha256 = "not-a-sha"),
        )
        assertTrue(ModelValidator.validate(badSha, validArtifact()) != null)
    }

    private fun validManifest(): ModelManifest = ModelManifest(
        manifestVersion = "1.0.0",
        modelId = "soc-test-v1",
        modelVersion = "0.1.0",
        target = ModelTarget("soil_organic_carbon", "%", "dry_weight"),
        sensor = ModelSensor("AS7265x", 18, SensorSpec.WAVELENGTHS_NM),
        preprocessing = listOf("reflectance"),
        algorithm = "plsr",
        training = ModelTraining(
            datasets = listOf(ModelDataset("fixture", "CC0-1.0", "1.0")),
            simulation = "unit-test-fixture",
            nSamples = 120,
            split = "holdout",
        ),
        metrics = ModelMetrics(0.5, 0.2, 0.0, 2.0, 30),
        domain = ModelDomain("range", 0.5, 0.9),
        artifacts = ModelArtifacts("coeff.json", "a".repeat(64)),
        limitations = listOf("Fixture only."),
        createdAtUtc = "2026-01-01T00:00:00Z",
    )

    private fun validArtifact(): CoefficientPayload = CoefficientPayload(
        modelId = "soc-test-v1",
        wavelengthsNm = SensorSpec.WAVELENGTHS_NM,
        coefficients = List(18) { 0.01 },
        intercept = 0.5,
        domain = CoefficientDomain(
            method = "range",
            threshold = 0.5,
            min = List(18) { 0.0 },
            max = List(18) { 1.0 },
        ),
        validRange = null,
    )
}
