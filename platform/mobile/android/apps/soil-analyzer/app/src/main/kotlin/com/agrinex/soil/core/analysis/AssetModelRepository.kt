package com.agrinex.soil.core.analysis

import android.content.Context
import com.agrinex.soil.core.data.RawScanStore
import com.agrinex.soil.core.protocol.CoefficientPayload
import com.agrinex.soil.core.protocol.LoadedModel
import com.agrinex.soil.core.protocol.ModelManifest
import com.agrinex.soil.core.protocol.ProtocolJson
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ModelBundle(
    val models: List<LoadedModel>,
    val issues: List<String>,
)

/**
 * Loads manifests and coefficient artefacts from assets. The artefact SHA-256
 * is verified byte-for-byte before a model can run.
 */
class AssetModelRepository(private val context: Context) {
    @Volatile
    private var cache: ModelBundle? = null

    suspend fun load(): ModelBundle {
        cache?.let { return it }
        val loaded = withContext(Dispatchers.IO) { loadFromAssets() }
        cache = loaded
        return loaded
    }

    private fun loadFromAssets(): ModelBundle {
        val models = mutableListOf<LoadedModel>()
        val issues = mutableListOf<String>()
        val files = try {
            context.assets.list(MODEL_DIR).orEmpty()
                .filter { it.endsWith(".manifest.json") }
                .sorted()
        } catch (e: IOException) {
            return ModelBundle(emptyList(), listOf("Model assets could not be listed: ${e.message}"))
        }
        if (files.isEmpty()) {
            return ModelBundle(emptyList(), listOf("No model manifests are installed in assets/$MODEL_DIR."))
        }
        for (file in files) {
            try {
                val manifestText = context.assets.open("$MODEL_DIR/$file").bufferedReader().use { it.readText() }
                val manifest = ProtocolJson.decodeFromString(ModelManifest.serializer(), manifestText)
                val artifactName = manifest.artifacts.coefficients
                val artifactBytes = context.assets.open("$MODEL_DIR/$artifactName").use { it.readBytes() }
                val actualSha = RawScanStore.sha256Hex(artifactBytes)
                if (!actualSha.equals(manifest.artifacts.sha256, ignoreCase = true)) {
                    issues += "${manifest.modelId}: coefficient SHA-256 mismatch (manifest ${manifest.artifacts.sha256}, file $actualSha)."
                    continue
                }
                val artifact = ProtocolJson.decodeFromString(
                    CoefficientPayload.serializer(),
                    artifactBytes.toString(Charsets.UTF_8),
                )
                val problem = ModelValidator.validate(manifest, artifact)
                if (problem != null) {
                    issues += "${manifest.modelId}: $problem"
                    continue
                }
                models += LoadedModel(manifest, artifact)
            } catch (e: Exception) {
                issues += "$file: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        return ModelBundle(models.sortedBy { it.manifest.modelId }, issues)
    }

    private companion object {
        const val MODEL_DIR = "models"
    }
}
