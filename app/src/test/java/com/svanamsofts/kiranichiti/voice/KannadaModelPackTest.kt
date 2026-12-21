package com.svanamsofts.kiranichiti.voice

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class KannadaModelPackTest {
    @Test fun validatesLocallySuppliedModelAndTokens() {
        val root = Files.createTempDirectory("kn-model").toFile()
        val model = File(root, "model.int8.onnx").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val tokens = File(root, "tokens.txt").apply { writeText("<blk>\nಅಕ್ಕಿ\n") }
        val verified = KannadaModelPackValidator.validate(spec(root, model, tokens))
        assertEquals(model.canonicalFile, verified.model)
        assertEquals(tokens.canonicalFile, verified.tokens)
    }

    @Test fun reportsMissingFiles() {
        val root = Files.createTempDirectory("kn-missing").toFile()
        val error = assertThrows(KannadaModelPackException::class.java) {
            KannadaModelPackValidator.validate(KannadaModelPackSpec(root, 1, "0".repeat(64), 1, "0".repeat(64)))
        }
        assertEquals(KannadaModelPackFailure.MISSING_FILES, error.reason)
    }

    @Test fun reportsIncompleteAndChecksumMismatch() {
        val root = Files.createTempDirectory("kn-invalid").toFile()
        val model = File(root, "model.int8.onnx").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val tokens = File(root, "tokens.txt").apply { writeText("tok\n") }
        val error = assertThrows(KannadaModelPackException::class.java) {
            KannadaModelPackValidator.validate(KannadaModelPackSpec(root, 4, hash(model), 4, hash(tokens)))
        }
        assertEquals(KannadaModelPackFailure.INCOMPLETE_FILE, error.reason)
        val mismatch = assertThrows(KannadaModelPackException::class.java) {
            KannadaModelPackValidator.validate(KannadaModelPackSpec(root, 3, "0".repeat(64), tokens.length(), hash(tokens)))
        }
        assertEquals(KannadaModelPackFailure.CHECKSUM_MISMATCH, mismatch.reason)
    }

    @Test fun rejectsMalformedManifest() {
        val root = Files.createTempDirectory("kn-manifest").toFile()
        val error = assertThrows(KannadaModelPackException::class.java) {
            KannadaModelPackValidator.validate(KannadaModelPackSpec(root, 0, "bad", 1, "0".repeat(64)))
        }
        assertEquals(KannadaModelPackFailure.INVALID_MANIFEST, error.reason)
    }

    @Test fun rejectsUnsupportedAbiAndReportsRuntimeAndInitializationFailures() {
        val unsupported = KannadaAsrEngineLoader(abis = { arrayOf("mips") }, runtimeProbe = {}, engineFactory = KannadaAsrEngineFactory { error("must not load") })
        assertEquals(KannadaModelPackFailure.UNSUPPORTED_ABI, assertThrows(KannadaModelPackException::class.java) { unsupported.validateRuntime() }.reason)

        val noRuntime = KannadaAsrEngineLoader(abis = { arrayOf("arm64-v8a") }, runtimeProbe = { throw UnsatisfiedLinkError("missing") }, engineFactory = KannadaAsrEngineFactory { error("must not load") })
        assertEquals(KannadaModelPackFailure.RUNTIME_UNAVAILABLE, assertThrows(KannadaModelPackException::class.java) { noRuntime.validateRuntime() }.reason)

        val root = Files.createTempDirectory("kn-init").toFile()
        val model = File(root, "model.int8.onnx").apply { writeText("local fixture") }
        val tokens = File(root, "tokens.txt").apply { writeText("tok\n") }
        val failsToInitialize = KannadaAsrEngineLoader(abis = { arrayOf("arm64-v8a") }, runtimeProbe = {}, engineFactory = KannadaAsrEngineFactory { error("bad model") })
        assertEquals(KannadaModelPackFailure.INITIALIZATION_FAILED, assertThrows(KannadaModelPackException::class.java) { failsToInitialize.load(spec(root, model, tokens)) }.reason)
    }

    @Test fun keepsHindiDefaultAndRequiresExplicitKannadaSelection() {
        assertEquals(OfflineSpeechBackend.HINDI_VOSK, OfflineSpeechModelSelector.select(OfflineSpeechModels.HINDI_VOSK_ID))
        assertThrows(IllegalStateException::class.java) { OfflineSpeechModelSelector.select(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID) }
        assertEquals(OfflineSpeechBackend.KANNADA_SHERPA, OfflineSpeechModelSelector.select(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID, enableKannada = true))
    }

    private fun spec(root: File, model: File, tokens: File) = KannadaModelPackSpec(root, model.length(), hash(model), tokens.length(), hash(tokens))
    private fun hash(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
}
