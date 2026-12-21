package com.svanamsofts.kiranichiti.voice

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/** Exact approved artifacts required by the optional Kannada CTC recognizer. */
data class KannadaModelPackSpec(
    val directory: File,
    val modelBytes: Long,
    val modelSha256: String,
    val tokensBytes: Long,
    val tokensSha256: String,
)

enum class KannadaModelPackFailure { MISSING_FILES, INVALID_MANIFEST, INCOMPLETE_FILE, CHECKSUM_MISMATCH, UNSUPPORTED_ABI, RUNTIME_UNAVAILABLE, INITIALIZATION_FAILED }

class KannadaModelPackException(
    val reason: KannadaModelPackFailure,
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

data class VerifiedKannadaModelFiles(val model: File, val tokens: File)

/** No downloads or extraction occur here; files must already be supplied locally. */
object KannadaModelPackValidator {
    fun validate(spec: KannadaModelPackSpec): VerifiedKannadaModelFiles {
        requireDigest(spec.modelSha256)
        requireDigest(spec.tokensSha256)
        if (spec.modelBytes <= 0 || spec.tokensBytes <= 0) {
            throw KannadaModelPackException(KannadaModelPackFailure.INVALID_MANIFEST, "Kannada model manifest has invalid file sizes.")
        }

        val root = spec.directory.canonicalFile
        val model = File(root, "model.int8.onnx").canonicalFile
        val tokens = File(root, "tokens.txt").canonicalFile
        if (model.parentFile != root || tokens.parentFile != root) {
            throw KannadaModelPackException(KannadaModelPackFailure.INVALID_MANIFEST, "Kannada model paths must stay inside the selected model directory.")
        }
        if (!root.isDirectory || !model.isFile || !tokens.isFile) {
            throw KannadaModelPackException(KannadaModelPackFailure.MISSING_FILES, "Kannada model files are missing. Keep Kannada recognition disabled until the verified model pack is supplied.")
        }
        if (model.length() != spec.modelBytes || tokens.length() != spec.tokensBytes || tokens.length() == 0L) {
            throw KannadaModelPackException(KannadaModelPackFailure.INCOMPLETE_FILE, "Kannada model files are incomplete or have unexpected sizes.")
        }
        if (sha256(model) != spec.modelSha256.lowercase() || sha256(tokens) != spec.tokensSha256.lowercase()) {
            throw KannadaModelPackException(KannadaModelPackFailure.CHECKSUM_MISMATCH, "Kannada model file checksum does not match its approved manifest.")
        }
        return VerifiedKannadaModelFiles(model, tokens)
    }

    private fun requireDigest(value: String) {
        if (!value.matches(Regex("[a-fA-F0-9]{64}"))) {
            throw KannadaModelPackException(KannadaModelPackFailure.INVALID_MANIFEST, "Kannada model manifest must provide SHA-256 for each file.")
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
