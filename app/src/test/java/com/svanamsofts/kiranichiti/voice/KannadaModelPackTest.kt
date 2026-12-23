package com.svanamsofts.kiranichiti.voice

import java.io.File
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

class KannadaModelPackTest {
    @Test fun packagedKannadaAssetsMatchPinnedManifest() {
        val assetDirectory = File("src/main/assets/kannada-indicconformer")
        KannadaModelPackValidator.validate(KannadaIndicConformerArtifact.modelPack(assetDirectory))
    }

    @Test fun validatesLocallySuppliedModelAndTokens() {
        val root = Files.createTempDirectory("kn-model").toFile()
        val model = File(root, "model.int8.onnx").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val tokens = File(root, "tokens.txt").apply { writeText("<blk>\nಅಕ್ಕಿ\n") }
        val verified = KannadaModelPackValidator.validate(spec(root, model, tokens))
        assertEquals(model.canonicalFile, verified.model)
        assertEquals(tokens.canonicalFile, verified.tokens)
    }

    @Test fun installsVerifiedPackIntoAppPrivateStorageAndCanRepeat() {
        val root = Files.createTempDirectory("kn-install").toFile()
        val appFiles = File(root, "app-files").apply { mkdirs() }
        val source = File(root, "source").apply { mkdirs() }
        val model = File(source, "model.int8.onnx").apply { writeBytes(byteArrayOf(8, 7, 6, 5)) }
        val tokens = File(source, "tokens.txt").apply { writeText("<blk>\nಅಕ್ಕಿ\n") }
        val spec = spec(source, model, tokens)

        val first = KannadaModelPackInstaller.install(spec, appFiles)
        val second = KannadaModelPackInstaller.install(spec, appFiles)
        assertEquals(File(appFiles, "offline-speech/indicconformer-kn").canonicalFile, first.directory.canonicalFile)
        assertEquals(first.directory.canonicalFile, second.directory.canonicalFile)
        KannadaModelPackValidator.validate(second)
    }

    @Test fun failedReplacementLeavesPreviouslyInstalledPackUsable() {
        val root = Files.createTempDirectory("kn-recovery").toFile()
        val appFiles = File(root, "app-files").apply { mkdirs() }
        val source = File(root, "source").apply { mkdirs() }
        val model = File(source, "model.int8.onnx").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val tokens = File(source, "tokens.txt").apply { writeText("token\n") }
        val valid = spec(source, model, tokens)
        val installed = KannadaModelPackInstaller.install(valid, appFiles)

        model.writeBytes(byteArrayOf(9, 9, 9))
        assertThrows(KannadaModelPackException::class.java) { KannadaModelPackInstaller.install(valid, appFiles) }
        KannadaModelPackValidator.validate(installed)
    }

    @Test fun recoversPreviousPackAfterInterruptedDirectorySwap() {
        val root = Files.createTempDirectory("kn-interrupted").toFile()
        val appFiles = File(root, "app-files").apply { mkdirs() }
        val parent = File(appFiles, "offline-speech").apply { mkdirs() }
        val backup = File(parent, "indicconformer-kn.previous").apply { mkdirs() }
        val source = File(root, "source").apply { mkdirs() }
        File(backup, "model.int8.onnx").writeBytes(byteArrayOf(1, 2, 3))
        File(backup, "tokens.txt").writeText("old\n")
        val model = File(source, "model.int8.onnx").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val tokens = File(source, "tokens.txt").apply { writeText("new\n") }

        val installed = KannadaModelPackInstaller.install(spec(source, model, tokens), appFiles)
        KannadaModelPackValidator.validate(installed)
        assertEquals(byteArrayOf(4, 5, 6).toList(), File(installed.directory, "model.int8.onnx").readBytes().toList())
        assertFalse(backup.exists())
    }

    @Test fun streamedPackIsValidatedBeforeTransactionalInstall() {
        val root = Files.createTempDirectory("kn-stream-install").toFile()
        val appFiles = File(root, "app-files").apply { mkdirs() }
        val modelBytes = byteArrayOf(11, 12, 13)
        val tokenBytes = "<blk>\nಅಕ್ಕಿ\n".toByteArray()
        val manifest = KannadaModelPackSpec(
            directory = File(root, "unused"),
            modelBytes = modelBytes.size.toLong(),
            modelSha256 = hash(modelBytes),
            tokensBytes = tokenBytes.size.toLong(),
            tokensSha256 = hash(tokenBytes),
        )
        val installed = KannadaModelPackInstaller.installFromStreams(
            manifest, appFiles,
            { ByteArrayInputStream(modelBytes) },
            { ByteArrayInputStream(tokenBytes) },
        )
        KannadaModelPackValidator.validate(installed)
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

    @Test fun closingPreparedKannadaRecognizerReleasesEngine() = runBlocking {
        val root = Files.createTempDirectory("kn-engine-close").toFile()
        val model = File(root, "model.int8.onnx").apply { writeText("fixture") }
        val tokens = File(root, "tokens.txt").apply { writeText("token\n") }
        var released = false
        val fakeEngine = object : KannadaAsrEngine {
            override fun recognize(samples: FloatArray) = "ಅಕ್ಕಿ"
            override fun close() { released = true }
        }
        val loader = KannadaAsrEngineLoader(
            abis = { arrayOf("arm64-v8a") },
            runtimeProbe = {},
            engineFactory = KannadaAsrEngineFactory { fakeEngine },
        )
        val listener = object : OfflineSpeechRecognizer.Listener {
            override fun onPartialTranscript(text: String) = Unit
            override fun onFinalTranscript(text: String) = Unit
            override fun onRecognitionError(message: String) = Unit
        }
        val recognizer = OfflineKannadaSpeechRecognizer(spec(root, model, tokens), listener, loader)

        recognizer.prepare()
        recognizer.close()
        assertTrue(released)
    }

    @Test fun keepsKannadaAsNewInstallDefaultAndHindiAsAlternate() {
        assertEquals(OfflineSpeechBackend.KANNADA_SHERPA, OfflineSpeechModelSelector.select(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID))
        assertEquals(OfflineSpeechBackend.HINDI_VOSK, OfflineSpeechModelSelector.select(OfflineSpeechModels.HINDI_VOSK_ID))
        assertThrows(IllegalStateException::class.java) { OfflineSpeechModelSelector.select(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID, enableKannada = false) }
    }

    @Test fun captureLimitRejectsRatherThanTranscribingTruncatedAudio() {
        assertFalse(KannadaCapturePolicy.rejects(KannadaCapturePolicy.MAX_SAMPLES - 1))
        assertTrue(KannadaCapturePolicy.rejects(KannadaCapturePolicy.MAX_SAMPLES))
        assertTrue(KannadaCapturePolicy.rejects(KannadaCapturePolicy.MAX_SAMPLES + 1))
        assertEquals(20, KannadaCapturePolicy.MAX_SECONDS)
    }

    @Test fun usesExplicitSherpaNemoCtcModelFamily() {
        assertEquals("nemo_ctc", KannadaCapturePolicy.NEMO_CTC_MODEL_TYPE)
    }

    @Test fun distinguishesSilentMicrophoneFromAudibleSpeech() {
        val silence = KannadaAudioLevel.measure(FloatArray(1_600))
        assertTrue(silence.isEffectivelySilent)

        val audible = KannadaAudioLevel.measure(FloatArray(1_600) { if (it % 2 == 0) 0.08f else -0.08f })
        assertFalse(audible.isEffectivelySilent)
        assertTrue(audible.peak > silence.peak)
    }

    private fun spec(root: File, model: File, tokens: File) = KannadaModelPackSpec(root, model.length(), hash(model), tokens.length(), hash(tokens))
    private fun hash(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
