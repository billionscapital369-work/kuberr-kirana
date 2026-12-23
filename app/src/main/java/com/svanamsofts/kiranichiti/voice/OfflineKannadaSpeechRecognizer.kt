package com.svanamsofts.kiranichiti.voice

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal interface KannadaAsrEngine : AutoCloseable {
    fun recognize(samples: FloatArray): String
}

internal fun interface KannadaAsrEngineFactory {
    fun create(files: VerifiedKannadaModelFiles): KannadaAsrEngine
}

internal object KannadaCapturePolicy {
    const val SAMPLE_RATE_HZ = 16_000
    const val MAX_SECONDS = 20
    const val MAX_SAMPLES = SAMPLE_RATE_HZ * MAX_SECONDS
    const val NEMO_CTC_MODEL_TYPE = "nemo_ctc"

    fun rejects(sampleCount: Int): Boolean = sampleCount >= MAX_SAMPLES
}

/** Signal checks distinguish a dead/very quiet microphone from a model decode miss. */
internal data class KannadaAudioLevel(val rms: Float, val peak: Float) {
    val isEffectivelySilent: Boolean
        get() = rms < 0.0025f && peak < 0.012f

    companion object {
        fun measure(samples: FloatArray): KannadaAudioLevel {
            if (samples.isEmpty()) return KannadaAudioLevel(0f, 0f)
            var sumSquares = 0.0
            var peak = 0f
            for (sample in samples) {
                sumSquares += sample.toDouble() * sample.toDouble()
                peak = maxOf(peak, kotlin.math.abs(sample))
            }
            return KannadaAudioLevel(kotlin.math.sqrt(sumSquares / samples.size).toFloat(), peak)
        }
    }
}

/** Runtime and model validation is injectable so failure paths can be unit-tested without JNI. */
internal class KannadaAsrEngineLoader(
    private val abis: () -> Array<String> = { Build.SUPPORTED_ABIS },
    private val runtimeProbe: () -> Unit = {
        Class.forName("com.k2fsa.sherpa.onnx.OfflineRecognizer", true, KannadaAsrEngineLoader::class.java.classLoader)
    },
    private val engineFactory: KannadaAsrEngineFactory = KannadaAsrEngineFactory(::SherpaKannadaAsrEngine),
) {
    fun validateRuntime() {
        val supported = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        if (abis().none { it in supported }) {
            throw KannadaModelPackException(KannadaModelPackFailure.UNSUPPORTED_ABI, "This device ABI is not included in the sherpa-onnx Android runtime.")
        }
        try {
            runtimeProbe()
        } catch (error: Exception) {
            throw KannadaModelPackException(KannadaModelPackFailure.RUNTIME_UNAVAILABLE, "The sherpa-onnx Android runtime is unavailable.", error)
        } catch (error: LinkageError) {
            throw KannadaModelPackException(KannadaModelPackFailure.RUNTIME_UNAVAILABLE, "The sherpa-onnx Android runtime or native ABI library is unavailable.", error)
        }
    }

    fun load(spec: KannadaModelPackSpec): KannadaAsrEngine {
        val files = KannadaModelPackValidator.validate(spec)
        validateRuntime()
        return try {
            engineFactory.create(files)
        } catch (error: Exception) {
            throw KannadaModelPackException(KannadaModelPackFailure.INITIALIZATION_FAILED, "The Kannada acoustic model could not initialize.", error)
        } catch (error: LinkageError) {
            throw KannadaModelPackException(KannadaModelPackFailure.INITIALIZATION_FAILED, "The Kannada acoustic model or native runtime could not initialize.", error)
        }
    }
}

private class SherpaKannadaAsrEngine(files: VerifiedKannadaModelFiles) : KannadaAsrEngine {
    private val recognizer = OfflineRecognizer(
        // Model paths are app-private filesystem paths, not APK assets. sherpa-onnx
        // selects newFromFile when AssetManager is null.
        assetManager = null,
        config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE_HZ, featureDim = 80, dither = 0f),
            modelConfig = OfflineModelConfig(
                nemo = OfflineNemoEncDecCtcModelConfig(model = files.model.absolutePath),
                tokens = files.tokens.absolutePath,
                numThreads = DEFAULT_NUM_THREADS,
                provider = "cpu",
                // Explicit model family avoids Sherpa-ONNX probing/loading this NeMo CTC model twice.
                modelType = KannadaCapturePolicy.NEMO_CTC_MODEL_TYPE,
            ),
            decodingMethod = "greedy_search",
        ),
    )

    override fun recognize(samples: FloatArray): String {
        val stream: OfflineStream = recognizer.createStream()
        return try {
            stream.acceptWaveform(samples, SAMPLE_RATE_HZ)
            recognizer.decode(stream)
            recognizer.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    override fun close() = recognizer.release()

    private companion object {
        const val SAMPLE_RATE_HZ = 16_000
        const val DEFAULT_NUM_THREADS = 2
    }
}

/**
 * Kannada CTC adapter. It is constructed only through an explicit model selection
 * with a SHA-256/size manifest; no model download or extraction is performed.
 */
class OfflineKannadaSpeechRecognizer internal constructor(
    private val modelPack: KannadaModelPackSpec,
    private val listener: OfflineSpeechRecognizer.Listener,
    private val engineLoader: KannadaAsrEngineLoader = KannadaAsrEngineLoader(),
    private val installBundledModel: (() -> KannadaModelPackSpec)? = null,
) : OfflineSpeechRecognizer {
    override val descriptor: OfflineSpeechModel = requireNotNull(OfflineSpeechModels.find(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID))

    private val lock = Any()
    private val lifecycle = RecognitionCaptureLifecycle()
    @Volatile private var engine: KannadaAsrEngine? = null
    @Volatile private var active: Capture? = null
    @Volatile private var closed = false

    override suspend fun isModelAvailable(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (installBundledModel == null) KannadaModelPackValidator.validate(modelPack)
            engineLoader.validateRuntime()
        }.isSuccess
    }

    override suspend fun prepare() = withContext(Dispatchers.IO) {
        check(!closed) { "Kannada recognition is closed. Reopen the billing screen and retry." }
        if (engine == null) {
            val loaded = try {
                engineLoader.load(modelPack)
            } catch (error: KannadaModelPackException) {
                val canRestoreFromBundledAsset = installBundledModel != null && error.reason in setOf(
                    KannadaModelPackFailure.MISSING_FILES,
                    KannadaModelPackFailure.INCOMPLETE_FILE,
                    KannadaModelPackFailure.CHECKSUM_MISMATCH,
                )
                if (!canRestoreFromBundledAsset) throw error
                engineLoader.load(requireNotNull(installBundledModel).invoke())
            }
            synchronized(lock) {
                if (closed) loaded.close() else if (engine == null) engine = loaded else loaded.close()
            }
            check(!closed) { "Kannada recognition is closed. Reopen the billing screen and retry." }
        }
    }

    override suspend fun awaitIdle() {
        while (synchronized(lock) { active != null }) delay(IDLE_POLL_MS)
    }

    override fun startListening(onCaptureStarted: (Long) -> Unit): Long {
        check(!closed) { "Kannada recognition is closed." }
        checkNotNull(engine) { "The verified Kannada model is not ready. Retry or use manual item entry." }
        val minimumBuffer = AudioRecord.getMinBufferSize(
            KannadaCapturePolicy.SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        check(minimumBuffer > 0) { "The device does not support 16 kHz mono microphone capture." }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            KannadaCapturePolicy.SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minimumBuffer, BUFFER_SAMPLES * 2),
        )
        check(recorder.state == AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            "The microphone could not be initialized for Kannada recognition."
        }

        val capture = synchronized(lock) {
            check(!closed) { recorder.release(); "Kannada recognition is closed." }
            check(active == null) { recorder.release(); "Recording is already active." }
            Capture(RecognitionCaptureIds.next(), recorder).also { active = it; lifecycle.begin(it.id) }
        }
        try {
            recorder.startRecording()
            check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "The microphone did not start." }
            onCaptureStarted(capture.id)
            Thread({ captureAudio(capture) }, "kuberr-kannada-asr-${capture.id}").apply {
                isDaemon = true
                start()
            }
            return capture.id
        } catch (error: Exception) {
            capture.cancelled = true
            lifecycle.cancel(capture.id)
            finishCapture(capture)
            if (error is SecurityException) throw IllegalStateException(VoiceCaptureMessages.MICROPHONE_PERMISSION_DENIED, error)
            throw IllegalStateException(VoiceCaptureMessages.KANNADA_RECORDING_FAILED, error)
        } catch (error: LinkageError) {
            capture.cancelled = true
            lifecycle.cancel(capture.id)
            finishCapture(capture)
            throw IllegalStateException(VoiceCaptureMessages.KANNADA_RECORDING_FAILED, error)
        }
    }

    /**
     * Keep the microphone reader dedicated to capture. IndicConformer is an offline
     * batch model; decoding a growing recording here starves AudioRecord and drops
     * incoming audio. Decode exactly once after Stop, on this worker thread.
     */
    private fun captureAudio(capture: Capture) {
        val samples = FloatArray(MAX_CAPTURE_SAMPLES)
        var sampleCount = 0
        val buffer = ShortArray(BUFFER_SAMPLES)
        var failure: Throwable? = null

        try {
            while (!capture.cancelled && !capture.stopRequested && sampleCount < MAX_CAPTURE_SAMPLES) {
                val count = capture.recorder.read(
                    buffer,
                    0,
                    minOf(buffer.size, MAX_CAPTURE_SAMPLES - sampleCount),
                    AudioRecord.READ_BLOCKING,
                )
                when {
                    count > 0 -> {
                        for (index in 0 until count) {
                            samples[sampleCount + index] = buffer[index] / PCM_SCALE
                        }
                        sampleCount += count
                    }
                    capture.stopRequested || capture.cancelled -> break
                    else -> throw IllegalStateException("Microphone read failed ($count).")
                }
            }
        } catch (error: Throwable) {
            if (!capture.cancelled && !capture.stopRequested) failure = error
        }

        try {
            when {
                capture.cancelled -> Unit
                KannadaCapturePolicy.rejects(sampleCount) ->
                    finishWithError(capture, VoiceCaptureMessages.KANNADA_UTTERANCE_TOO_LONG)
                failure != null ->
                    finishWithError(capture, VoiceCaptureMessages.KANNADA_RECOGNITION_FAILED, failure)
                sampleCount == 0 ->
                    finishWithError(capture, VoiceCaptureMessages.NO_CLEAR_SPEECH)
                else -> {
                    val completedAudio = samples.copyOf(sampleCount)
                    val audioLevel = KannadaAudioLevel.measure(completedAudio)
                    val text = requireNotNull(engine).recognize(completedAudio)
                    if (text.isBlank()) {
                        val message = if (audioLevel.isEffectivelySilent) {
                            VoiceCaptureMessages.KANNADA_MICROPHONE_TOO_QUIET
                        } else {
                            VoiceCaptureMessages.NO_CLEAR_SPEECH
                        }
                        finishWithError(capture, message)
                    } else finishWithFinal(capture, text)
                }
            }
        } catch (error: Throwable) {
            finishWithError(capture, VoiceCaptureMessages.KANNADA_RECOGNITION_FAILED, error)
        } finally {
            finishCapture(capture)
        }
    }

    private fun finishWithFinal(capture: Capture, text: String) {
        val shouldDeliver = lifecycle.finish(capture.id, text)
        val isCurrent = synchronized(lock) { active === capture && !capture.cancelled }
        if (shouldDeliver && isCurrent) {
            listener.onCaptureFinalTranscript(text, capture.id, deliver = true)
        }
    }

    private fun finishWithError(capture: Capture, message: String, cause: Throwable? = null) {
        val shouldDeliver = lifecycle.fail(capture.id)
        val isCurrent = synchronized(lock) { active === capture && !capture.cancelled }
        if (shouldDeliver && isCurrent) listener.onRecognitionError(message, capture.id)
    }

    private fun finishCapture(capture: Capture) {
        runCatching { if (capture.recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) capture.recorder.stop() }
        capture.recorder.release()
        val closeEngine = synchronized(lock) {
            if (active === capture) active = null
            closed && active == null
        }
        if (closeEngine) releaseEngine()
    }

    override fun stopListening() {
        val capture = active ?: return
        capture.stopRequested = true
        runCatching { if (capture.recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) capture.recorder.stop() }
    }

    override fun cancelListening() {
        val capture = active ?: return
        capture.cancelled = true
        capture.stopRequested = true
        lifecycle.cancel(capture.id)
        runCatching { if (capture.recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) capture.recorder.stop() }
    }

    override fun close() {
        val capture = synchronized(lock) {
            if (closed) return
            closed = true
            active?.also { it.cancelled = true; it.stopRequested = true; lifecycle.cancel(it.id) }
        }
        capture?.let { runCatching { if (it.recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.recorder.stop() } }
        if (capture == null) releaseEngine()
    }

    private fun releaseEngine() {
        synchronized(lock) {
            if (active != null) return
            engine?.close()
            engine = null
        }
    }

    private class Capture(val id: Long, val recorder: AudioRecord) {
        @Volatile var stopRequested = false
        @Volatile var cancelled = false
    }

    private companion object {
        const val SAMPLE_RATE_HZ = KannadaCapturePolicy.SAMPLE_RATE_HZ
        const val BUFFER_SAMPLES = 4_096
        const val PCM_SCALE = 32_768f
        const val IDLE_POLL_MS = 20L
        const val MAX_CAPTURE_SAMPLES = KannadaCapturePolicy.MAX_SAMPLES
    }
}
