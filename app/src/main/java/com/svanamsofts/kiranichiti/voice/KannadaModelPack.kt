package com.svanamsofts.kiranichiti.voice

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.io.InputStream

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

/** Installs a pre-verified local pack transactionally under app-private storage. */
object KannadaModelPackInstaller {
    private val lock = Any()

    fun install(source: KannadaModelPackSpec, appFilesDirectory: File): KannadaModelPackSpec {
        // Validate before copying so an untrusted/incomplete source never replaces a good pack.
        KannadaModelPackValidator.validate(source)
        return installFromStreams(
            source,
            appFilesDirectory,
            { FileInputStream(File(source.directory, "model.int8.onnx")) },
            { FileInputStream(File(source.directory, "tokens.txt")) },
        )
    }

    fun installFromStreams(
        expected: KannadaModelPackSpec,
        appFilesDirectory: File,
        openModel: () -> InputStream,
        openTokens: () -> InputStream,
    ): KannadaModelPackSpec = synchronized(lock) {
        val appRoot = appFilesDirectory.canonicalFile
        require(appFilesDirectory.isDirectory) { "App-private files directory is unavailable." }
        val parent = File(appRoot, "offline-speech").canonicalFile
        require(parent.parentFile == appRoot) { "Kannada model destination must be app-private." }
        check(parent.isDirectory || parent.mkdirs()) { "Could not prepare Kannada model storage." }

        val destination = File(parent, "indicconformer-kn").canonicalFile
        val stage = File(parent, "indicconformer-kn.installing").canonicalFile
        val backup = File(parent, "indicconformer-kn.previous").canonicalFile
        require(destination.parentFile == parent && stage.parentFile == parent && backup.parentFile == parent)
        if (!destination.exists() && backup.isDirectory) move(backup, destination)
        stage.deleteRecursively()
        backup.deleteRecursively()
        check(stage.mkdirs()) { "Could not prepare Kannada model installation." }
        val installedSpec = expected.copy(directory = stage)
        try {
            openModel().use { input -> File(stage, "model.int8.onnx").outputStream().use { output -> input.copyTo(output) } }
            openTokens().use { input -> File(stage, "tokens.txt").outputStream().use { output -> input.copyTo(output) } }
            KannadaModelPackValidator.validate(installedSpec)

            var movedOld = false
            if (destination.exists()) {
                move(destination, backup)
                movedOld = true
            }
            try {
                move(stage, destination)
            } catch (error: Exception) {
                if (movedOld && !destination.exists()) move(backup, destination)
                throw error
            }
            backup.deleteRecursively()
            expected.copy(directory = destination)
        } catch (error: Exception) {
            stage.deleteRecursively()
            if (!destination.exists() && backup.exists()) runCatching { move(backup, destination) }
            throw error
        }
    }

    private fun move(from: File, to: File) {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(from.toPath(), to.toPath())
        }
    }
}
