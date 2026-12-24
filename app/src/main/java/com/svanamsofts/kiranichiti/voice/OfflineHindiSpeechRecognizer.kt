package com.svanamsofts.kiranichiti.voice

import android.content.Context
import android.util.Log
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay

/** On-device Hindi ASR. It has no network code or online fallback. */
class OfflineHindiSpeechRecognizer(context: Context, private val listener: OfflineSpeechRecognizer.Listener) : OfflineSpeechRecognizer {
    override val descriptor: OfflineSpeechModel = requireNotNull(OfflineSpeechModels.find(OfflineSpeechModels.HINDI_VOSK_ID))

    private val appContext = context.applicationContext
    private val resourceLock = Any()
    @Volatile private var model: Model? = null
    @Volatile private var recognizer: Recognizer? = null
    @Volatile private var speechService: SpeechService? = null
    @Volatile private var activeCaptureId: Long? = null
    @Volatile private var finalCallbackDelivered = false
    private val resultGate = RecognitionResultGate()
    @Volatile private var closed = false

    override suspend fun isModelAvailable(): Boolean = withContext(Dispatchers.IO) {
        val installed = installedModelDirectory()
        val archiveAvailable = runCatching { appContext.assets.open(MODEL_ASSET).use { true } }.getOrDefault(false)
        installed?.let(::isCompleteModelDirectory) == true || archiveAvailable
    }

    /** Do not start a replacement capture while Vosk still owns the previous session. */
    override suspend fun awaitIdle() {
        while (activeCaptureId != null || speechService != null) delay(IDLE_POLL_MS)
    }

    override suspend fun prepare() = withContext(Dispatchers.IO) {
        check(!closed) { "Voice recognition is closed. Reopen the billing screen and retry." }
        check(isModelAvailable()) { VoiceCaptureMessages.MODEL_MISSING }
        if (model == null) {
            val modelDirectory = installBundledModel()
            check(isCompleteModelDirectory(modelDirectory)) { "Hindi speech model files are incomplete. Reinstall KUBERR KIRANA." }
            synchronized(resourceLock) {
                check(!closed) { "Voice recognition is closed. Reopen the billing screen and retry." }
                if (model == null) {
                    model = try {
                        Model(modelDirectory.absolutePath)
                    } catch (error: Exception) {
                        throw IllegalStateException(VoiceCaptureMessages.MODEL_INITIALIZATION_FAILED, error)
                    } catch (error: LinkageError) {
                        throw IllegalStateException(VoiceCaptureMessages.MODEL_INITIALIZATION_FAILED, error)
                    }
                }
            }
        }
    }

    override fun startListening(onCaptureStarted: (Long) -> Unit): Long {
        check(!closed) { "Voice recognition is closed." }
        val loadedModel = checkNotNull(model) { "The Hindi speech model is not ready. Retry." }
        check(speechService == null) { "Recording is already active." }
        val captureId = synchronized(resourceLock) {
            check(activeCaptureId == null) { "Recording is already active." }
            RecognitionCaptureIds.next().also { activeCaptureId = it; finalCallbackDelivered = false; resultGate.reset() }
        }
        onCaptureStarted(captureId)
        try {
            val currentRecognizer = Recognizer(loadedModel, SAMPLE_RATE_HZ.toFloat())
            recognizer = currentRecognizer
            val service = SpeechService(currentRecognizer, SAMPLE_RATE_HZ.toFloat())
            speechService = service
            val started = service.startListening(object : RecognitionListener {
                override fun onPartialResult(hypothesis: String) {
                    if (isActiveCapture(captureId)) listener.onPartialTranscript(readText(hypothesis), captureId)
                }
                override fun onResult(hypothesis: String) {
                    val text = readText(hypothesis)
                    if (isActiveCapture(captureId) && resultGate.onEndpointResult(text)) listener.onFinalTranscript(text, captureId)
                }
                override fun onFinalResult(hypothesis: String) {
                    val text = readText(hypothesis)
                    if (isActiveCapture(captureId) && markFinalCallback(captureId)) {
                        listener.onCaptureFinalTranscript(text, captureId, resultGate.onCaptureFinal(text))
                        clearActiveCapture(captureId)
                    }
                }
                override fun onError(exception: Exception) {
                    Log.w(TAG, "On-device Hindi recognition failed", exception)
                    if (isActiveCapture(captureId) && markFinalCallback(captureId)) {
                        clearActiveCapture(captureId); releaseCapture(cancel = true); releaseRecognizerResources()
                        listener.onRecognitionError(VoiceCaptureMessages.recognitionFailure(exception), captureId)
                    }
                }
                override fun onTimeout() {
                    if (isActiveCapture(captureId) && markFinalCallback(captureId)) {
                        clearActiveCapture(captureId); releaseCapture(cancel = true); releaseRecognizerResources()
                        listener.onRecognitionError(VoiceCaptureMessages.NO_CLEAR_SPEECH, captureId)
                    }
                }
            })
            check(started) { "Could not start the microphone. Retry." }
            return captureId
        } catch (error: Exception) {
            clearActiveCapture(captureId); releaseCapture(cancel = true); releaseRecognizerResources()
            throw IllegalStateException(VoiceCaptureMessages.recordingFailure(error), error)
        } catch (error: LinkageError) {
            clearActiveCapture(captureId); releaseCapture(cancel = true); releaseRecognizerResources()
            throw IllegalStateException(VoiceCaptureMessages.RECORDING_FAILED, error)
        }
    }

    private fun isActiveCapture(id: Long): Boolean = activeCaptureId == id
    private fun markFinalCallback(id: Long): Boolean = synchronized(resourceLock) {
        if (activeCaptureId != id || finalCallbackDelivered) false else { finalCallbackDelivered = true; true }
    }
    private fun clearActiveCapture(id: Long) {
        synchronized(resourceLock) { if (activeCaptureId == id) activeCaptureId = null }
    }

    /**
     * Vosk joins its worker in stop(), but posts onFinalResult to the main-thread
     * Handler. Keep the capture ID active until that callback is dispatched; clearing
     * it here would discard a valid final transcript. awaitIdle() gates the next start.
     */
    override fun stopListening() {
        val service = speechService ?: return
        val captureId = activeCaptureId
        var stopFailure: Throwable? = null
        try {
            service.stop()
        } catch (error: Throwable) {
            stopFailure = error
        } finally {
            runCatching { service.shutdown() }
            if (speechService === service) speechService = null
        }

        if (stopFailure != null && captureId != null && markFinalCallback(captureId)) {
            clearActiveCapture(captureId)
            listener.onRecognitionError(VoiceCaptureMessages.RECOGNITION_FAILED, captureId)
        }
        // The worker has joined, so close the per-capture recognizer, but KEEP the
        // expensive Vosk Model loaded. Reopening it for every Item/Qty/Rate capture
        // caused avoidable startup delay. The model is released only on close().
        releaseRecognizerResources()
    }

    /** Used for lifecycle interruption: stop without accepting a partial command. */
    override fun cancelListening() {
        synchronized(resourceLock) { activeCaptureId = null; finalCallbackDelivered = true }
        releaseCapture(cancel = true)
        releaseRecognizerResources()
    }

    override fun close() {
        synchronized(resourceLock) {
            if (closed) return
            closed = true
            activeCaptureId = null
            finalCallbackDelivered = true
            releaseCapture(cancel = true)
            releaseModelResources()
        }
    }

    private fun releaseRecognizerResources() {
        synchronized(resourceLock) {
            recognizer?.close()
            recognizer = null
        }
    }

    private fun releaseModelResources() {
        synchronized(resourceLock) {
            recognizer?.close()
            recognizer = null
            model?.close()
            model = null
        }
    }

    private fun releaseCapture(cancel: Boolean) {
        val service = speechService ?: return
        try {
            if (cancel) service.cancel() else service.stop()
        } catch (error: Exception) {
            Log.w(TAG, "Failed to stop microphone cleanly", error)
        } finally {
            service.shutdown()
            speechService = null
        }
    }

    private fun installBundledModel(): File {
        val root = installedModelDirectory() ?: File(appContext.filesDir, "offline-speech/hindi-small-0.22")
        if (isCompleteModelDirectory(root)) return root
        val parent = requireNotNull(root.parentFile)
        check(parent.exists() || parent.mkdirs()) { "Could not prepare local Hindi model storage." }
        val temporary = File(parent, "hindi-small-0.22.extracting")
        temporary.deleteRecursively()
        check(temporary.mkdirs()) { "Could not prepare local Hindi model storage." }
        try {
            appContext.assets.open(MODEL_ASSET).use { input ->
                ZipInputStream(input).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val relative = entry.name.removePrefix("$MODEL_DIRECTORY/")
                        if (relative.isNotBlank() && relative != entry.name) {
                            val output = File(temporary, relative)
                            val canonicalRoot = temporary.canonicalFile.toPath()
                            require(output.canonicalFile.toPath().startsWith(canonicalRoot)) { "Invalid file in local Hindi model." }
                            if (entry.isDirectory) {
                                check(output.isDirectory || output.mkdirs()) { "Could not unpack Hindi model." }
                            } else {
                                check(output.parentFile?.isDirectory == true || output.parentFile?.mkdirs() == true) { "Could not unpack Hindi model." }
                                FileOutputStream(output).use { zip.copyTo(it) }
                            }
                        }
                        zip.closeEntry()
                    }
                }
            }
            check(isCompleteModelDirectory(temporary)) { "Hindi speech model files are incomplete. Reinstall KUBERR KIRANA." }
            root.deleteRecursively()
            check(temporary.renameTo(root)) { "Could not finish installing the Hindi speech model." }
            return root
        } catch (error: Exception) {
            temporary.deleteRecursively()
            throw IllegalStateException(VoiceCaptureMessages.MODEL_INSTALL_FAILED, error)
        }
    }

    private fun installedModelDirectory(): File? = File(appContext.filesDir, "offline-speech/hindi-small-0.22")
        .takeIf(File::isDirectory)

    private fun isCompleteModelDirectory(directory: File): Boolean = listOf(
        "am/final.mdl", "conf/model.conf", "graph/HCLr.fst", "graph/Gr.fst",
    ).all { File(directory, it).isFile }

    private fun readText(json: String): String = runCatching {
        JSONObject(json).let { result -> result.optString("text", result.optString("partial")) }.trim()
    }.getOrDefault("")

    companion object {
        private const val TAG = "OfflineHindiASR"
        private const val MODEL_ASSET = "vosk-model-small-hi-0.22.zip"
        private const val MODEL_DIRECTORY = "vosk-model-small-hi-0.22"
        private const val SAMPLE_RATE_HZ = 16_000
        private const val IDLE_POLL_MS = 10L
    }
}

/** Explicit selector: unavailable language/model IDs fail locally with a seller-readable reason. */
object OfflineSpeechRecognizerFactory {
    fun create(
        context: Context,
        modelId: String,
        listener: OfflineSpeechRecognizer.Listener,
        enableKannada: Boolean = true,
        kannadaModelPack: KannadaModelPackSpec? = null,
        keywords: List<String> = emptyList(),
    ): OfflineSpeechRecognizer {
        return when (OfflineSpeechModelSelector.select(modelId, enableKannada)) {
            OfflineSpeechBackend.HINDI_VOSK -> {
                check(requireNotNull(OfflineSpeechModels.find(modelId)).availableOffline) {
                    "The selected Hindi speech model is not installed offline."
                }
                OfflineHindiSpeechRecognizer(context, listener)
            }
            OfflineSpeechBackend.ENGLISH_VOSK -> {
                check(requireNotNull(OfflineSpeechModels.find(modelId)).availableOffline) {
                    "The selected Indian English speech model is not installed offline."
                }
                OfflineEnglishSpeechRecognizer(context, listener)
            }
            OfflineSpeechBackend.SHRUTI_NEEDLE -> ShrutiOfflineSpeechRecognizer(context, listener, keywords)
            OfflineSpeechBackend.KANNADA_SHERPA -> {
                val appContext = context.applicationContext
                val spec = kannadaModelPack ?: KannadaIndicConformerArtifact.modelPack(
                    File(appContext.filesDir, "offline-speech/indicconformer-kn"),
                )
                OfflineKannadaSpeechRecognizer(spec, listener) {
                    KannadaModelPackInstaller.installFromStreams(
                        spec,
                        appContext.filesDir,
                        { appContext.assets.open(KannadaIndicConformerArtifact.MODEL_ASSET) },
                        { appContext.assets.open(KannadaIndicConformerArtifact.TOKENS_ASSET) },
                    )
                }
            }
        }
    }
}
