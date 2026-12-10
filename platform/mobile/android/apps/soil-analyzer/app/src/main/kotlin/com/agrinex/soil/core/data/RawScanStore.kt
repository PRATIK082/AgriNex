package com.agrinex.soil.core.data

import android.content.Context
import java.io.File
import java.security.MessageDigest

data class StoredRawFile(
    val relativePath: String,
    val sha256: String,
)

/**
 * Content-addressed raw scan store. A file is written once; an existing file is
 * never rewritten. Different bytes for the same path are an error, not a
 * silent overwrite.
 */
class RawScanStore(context: Context) {
    private val root = File(context.filesDir, "scans")

    fun store(rawJson: String): StoredRawFile {
        if (!root.exists() && !root.mkdirs()) {
            throw IllegalStateException("Could not create the raw scan directory.")
        }
        val bytes = rawJson.toByteArray(Charsets.UTF_8)
        val sha = sha256Hex(bytes)
        val file = File(root, "$sha.json")
        val relative = "scans/$sha.json"
        if (file.exists()) {
            val existing = file.readBytes()
            if (!existing.contentEquals(bytes)) {
                throw IllegalStateException(
                    "Raw scan hash collision or tampering: $relative already exists with different bytes.",
                )
            }
            return StoredRawFile(relative, sha)
        }
        val temp = File(root, "$sha.json.part")
        temp.writeBytes(bytes)
        if (!temp.renameTo(file)) {
            temp.delete()
            if (!file.exists()) {
                throw IllegalStateException("Could not commit raw scan file $relative.")
            }
        }
        return StoredRawFile(relative, sha)
    }

    fun delete(relativePath: String) {
        val file = resolve(relativePath)
        if (file.exists()) file.delete()
    }

    fun resolve(relativePath: String): File {
        val normalized = relativePath.replace('\\', '/').removePrefix("/")
        require(!normalized.contains("..")) { "Invalid raw scan path" }
        return File(root.parentFile ?: root, normalized)
    }

    companion object {
        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        }
    }
}
