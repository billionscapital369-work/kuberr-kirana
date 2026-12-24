package com.svanamsofts.kiranichiti.speech.shruti

import android.content.Context
import com.svanamsofts.kiranichiti.speech.AudioCapturePipeline
import com.svanamsofts.kiranichiti.speech.EngineAvailabilityStatus
import com.svanamsofts.kiranichiti.speech.EngineInfo
import com.svanamsofts.kiranichiti.speech.EngineInitializationResult
import com.svanamsofts.kiranichiti.speech.OfflineSpeechEngine
import com.svanamsofts.kiranichiti.speech.ShrutiModelStore
import com.svanamsofts.kiranichiti.speech.SpeechCapabilities
import com.svanamsofts.kiranichiti.speech.SpeechFinalResult
import com.svanamsofts.kiranichiti.speech.SpeechLanguage
import com.svanamsofts.kiranichiti.speech.SpeechRecognitionEvent
import com.svanamsofts.kiranichiti.speech.SpeechSessionConfiguration
import com.svanamsofts.kiranichiti.speech.SpeechSessionMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Offline Kannada + English code-switched speech engine backed by Udgam Labs Shruti Kannada
 * running natively inside the Cactus Needle ARM64 runtime.
 *
 * Thread-safety: all native calls are serialized behind [nativeLock] (plus C++ g_needle_mutex)
 * because Needle's C API is process-global and non-thread-safe.
 */
class ShrutiNeedleKannadaEngine(
    private val context: Context?,
    private val bridge: NeedleBridge = NeedleNativeBridge,
    private val modelFileResolver: () -> java.io.File? = {
        context?.let(ShrutiModelStore::resolveInstalledModelFile)
    },
    private val useRealMicrophone: Boolean = true,
) : OfflineSpeechEngine {

    override val engineId: String = ENGINE_ID
    override val displayName: String = "Shruti Kannada (Udgam Labs)"
    override val language: SpeechLanguage = SpeechLanguage.KANNADA
    override val capabilities: SpeechCapabilities = SpeechCapabilities(
        streamingPartials = true,
        finalTranscription = true,
        mixedLanguage = true,
        keywordBias = true,
        offlineInference = true,
        cancellation = true,
        supportedSampleRatesHz = listOf(16000),
        requiresUtteranceSegmentation = false,
    )

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nativeLock = Mutex()
    private val events = MutableSharedFlow<SpeechRecognitionEvent>(extraBufferCapacity = 64)

    @Volatile private var initialized = false
    @Volatile private var listening = false
    @Volatile private var lastInitSummary: String = "Not initialized yet"
    @Volatile private var currentMetrics = SpeechSessionMetrics()

    private var capturePipeline: AudioCapturePipeline? = null
    private var streamWorkerJob: Job? = null
    private val committedSegments = mutableListOf<String>()
    private var currentSegmentCommitted = StringBuilder()
    private var lastDetectedLanguage: String? = null
    private var sessionStartMs: Long = 0L

    override fun info(): EngineInfo {
        val status = when {
            !bridge.isLibraryLoaded() -> EngineAvailabilityStatus.ERROR
            !bridge.isSupportedAbi() -> EngineAvailabilityStatus.UNSUPPORTED_ABI
            initialized -> EngineAvailabilityStatus.READY
            context != null && ShrutiModelStore.hasVerifiedLocalModel(context) -> EngineAvailabilityStatus.READY
            else -> EngineAvailabilityStatus.DOWNLOAD_REQUIRED
        }
        val summary = if (!bridge.isLibraryLoaded()) {
            bridge.loadErrorMessage() ?: "Native Needle library unavailable."
        } else {
            lastInitSummary
        }
        return EngineInfo(
            engineId = engineId,
            displayName = displayName,
            language = language,
            runtimeType = "Native Cactus Needle (ARM64 JNI)",
            offlineAvailable = status == EngineAvailabilityStatus.READY,
            status = status,
            modelSizeLabel = "29.7 MB (.cact, 4-bit)",
            isStreaming = true,
            lastInitializationSummary = summary,
            knownLimitations = "Conversational Kannada+English WER is high (~56.6% DiarBench upstream). Always verify item/rate/total before checkout. 30 s per segment (auto-rolls over). Physical Vijayapura voice testing pending.",
            sourceRepo = "udgamlabs/shruti-kannada @ ${ShrutiModelStore.MODEL_HF_REVISION.take(8)}",
            expectedSha256 = ShrutiModelStore.MODEL_EXPECTED_SHA256,
            isSelectableForProduction = bridge.isSupportedAbi(),
        )
    }

    private fun monotonicMs(): Long = System.nanoTime() / 1_000_000L

    override suspend fun initialize(): EngineInitializationResult = withContext(Dispatchers.IO) {
        nativeLock.withLock {
            if (!bridge.isLibraryLoaded()) {
                val msg = bridge.loadErrorMessage() ?: "libkuberr_needle_jni.so could not be loaded."
                lastInitSummary = msg
                return@withLock EngineInitializationResult.Error(msg)
            }
            if (!bridge.isSupportedAbi()) {
                val msg = "Shruti native Needle library requires an ARM64 (arm64-v8a) Android device."
                lastInitSummary = msg
                return@withLock EngineInitializationResult.Error(msg)
            }
            if (initialized && (bridge.modelsMask() and NEEDLE_SPEECH_BIT) != 0) {
                lastInitSummary = "Loaded in memory (reused)"
                return@withLock EngineInitializationResult.Ready(loadTimeMs = 0L, reused = true, detail = lastInitSummary)
            }
            val modelFile = modelFileResolver()
            if (modelFile == null || !modelFile.isFile) {
                val msg = "shruti-kannada.cact is not installed. Download (29.7 MB) or import local file in Speech Settings."
                lastInitSummary = msg
                return@withLock EngineInitializationResult.NotInstalled(msg)
            }
            val start = monotonicMs()
            val outcome = bridge.loadModelFile(modelFile.absolutePath, MODEL_ID)
            val elapsed = (monotonicMs() - start).coerceAtLeast(0L)
            if (!outcome.ok || (outcome.modelsMask and NEEDLE_SPEECH_BIT) == 0) {
                val err = outcome.error ?: "Model loaded without NEEDLE_SPEECH capability."
                lastInitSummary = "Load failed: $err"
                return@withLock EngineInitializationResult.Error(err)
            }
            initialized = true
            currentMetrics = currentMetrics.copy(modelLoadMs = elapsed)
            lastInitSummary = if (outcome.reused) "Ready (reused loaded weights)" else "Loaded in ${elapsed} ms"
            EngineInitializationResult.Ready(loadTimeMs = elapsed, reused = outcome.reused, detail = lastInitSummary)
        }
    }

    override suspend fun startListening(configuration: SpeechSessionConfiguration) {
        if (!initialized) {
            val init = initialize()
            if (init !is EngineInitializationResult.Ready) {
                val msg = when (init) {
                    is EngineInitializationResult.NotInstalled -> init.reason
                    is EngineInitializationResult.Error -> init.message
                    else -> "Engine not initialized."
                }
                events.tryEmit(SpeechRecognitionEvent.Error(msg, recoverable = true))
                error(msg)
            }
        }
        if (listening) {
            events.tryEmit(SpeechRecognitionEvent.StatusNote("Listening session already active."))
            return
        }

        listening = true
        sessionStartMs = monotonicMs()
        committedSegments.clear()
        currentSegmentCommitted.clear()
        lastDetectedLanguage = null
        currentMetrics = SpeechSessionMetrics(modelLoadMs = currentMetrics.modelLoadMs)

        val keywordBlob = configuration.keywords
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString("\n")
            .takeIf { it.isNotEmpty() }

        val langHint = configuration.explicitLanguageHint?.takeIf { it.isNotBlank() }

        events.tryEmit(SpeechRecognitionEvent.ListeningStarted(engineId = engineId, isStreaming = true))

        if (!useRealMicrophone) return

        val pipeline = AudioCapturePipeline(
            targetSampleRateHz = 16000,
            chunkSamples = 16000, // 1.0 s chunks
            maxQueuedChunks = 8,
            onAudioLevel = { rms -> events.tryEmit(SpeechRecognitionEvent.AudioLevel(rms)) },
        )
        capturePipeline = pipeline
        val audioChunks = pipeline.start(engineScope)

        streamWorkerJob = engineScope.launch {
            var segmentSamples = 0
            try {
                for (chunk in audioChunks) {
                    if (!listening) break
                    val output = nativeLock.withLock {
                        bridge.streamProcess(chunk, chunk.size, langHint, keywordBlob)
                    }
                    segmentSamples += chunk.size
                    handleStreamOutput(output, chunk.size)

                    // Needle's internal buffer caps around 30 s per stream; roll over cleanly at 28 s.
                    if (configuration.continuousMode && segmentSamples >= MAX_SEGMENT_SAMPLES) {
                        val finalized = nativeLock.withLock { bridge.streamStop() }
                        commitSegmentStop(finalized, isRollover = true)
                        segmentSamples = 0
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                events.tryEmit(SpeechRecognitionEvent.Error("Streaming error: ${t.message}", recoverable = true))
            }
        }
    }

    /** Exposed internally so JVM unit tests can feed deterministic PCM chunks without a hardware microphone. */
    internal suspend fun processPcmChunkForTest(
        chunk: FloatArray,
        languageHint: String? = "kn",
        keywords: String? = null,
    ) {
        val output = nativeLock.withLock {
            bridge.streamProcess(chunk, chunk.size, languageHint, keywords)
        }
        handleStreamOutput(output, chunk.size)
    }

    private fun handleStreamOutput(output: NeedleStreamOutput, sampleCount: Int) {
        if (!output.ok) {
            events.tryEmit(SpeechRecognitionEvent.Error(output.error ?: "Needle stream decode failed", recoverable = true))
            return
        }
        output.detectedLanguage?.let { lastDetectedLanguage = it }
        val newChunkWords = appendCommittedUnique(output.text)
        val firstLatency = currentMetrics.firstPartialLatencyMs ?: if (newChunkWords || output.pending.isNotBlank()) {
            (monotonicMs() - sessionStartMs).coerceAtLeast(0L)
        } else null

        currentMetrics = currentMetrics.copy(
            firstPartialLatencyMs = firstLatency,
            lastPassMs = output.passMs ?: currentMetrics.lastPassMs,
            totalAudioSeconds = currentMetrics.totalAudioSeconds + (sampleCount / 16000.0),
            chunksProcessed = currentMetrics.chunksProcessed + 1,
            droppedChunks = capturePipeline?.droppedChunks ?: currentMetrics.droppedChunks,
        )

        events.tryEmit(
            SpeechRecognitionEvent.PartialTranscript(
                committedText = fullCommittedText(),
                pendingText = output.pending.trim(),
                detectedLanguage = lastDetectedLanguage,
                passMs = output.passMs,
            )
        )
    }

    private fun commitSegmentStop(output: NeedleStreamOutput, isRollover: Boolean) {
        if (!output.ok) {
            events.tryEmit(SpeechRecognitionEvent.Error(output.error ?: "Needle stop finalization failed", recoverable = true))
            return
        }
        output.detectedLanguage?.let { lastDetectedLanguage = it }
        appendCommittedUnique(output.text)
        val segmentText = currentSegmentCommitted.toString().trim()
        if (segmentText.isNotEmpty()) {
            committedSegments += segmentText
        }
        currentSegmentCommitted.clear()
        if (isRollover && segmentText.isNotEmpty()) {
            events.tryEmit(
                SpeechRecognitionEvent.FinalTranscript(
                    text = segmentText,
                    detectedLanguage = lastDetectedLanguage,
                    isSegmentRollover = true,
                )
            )
        }
    }

    private fun appendCommittedUnique(incomingRaw: String): Boolean {
        val incoming = incomingRaw.trim()
        if (incoming.isEmpty()) return false
        val existing = currentSegmentCommitted.toString().trim()
        if (existing.isEmpty()) {
            currentSegmentCommitted.append(incoming)
            return true
        }
        // Guard against duplicate tail commits if the runtime repeats the last phrase.
        if (existing.endsWith(incoming)) {
            currentMetrics = currentMetrics.copy(
                duplicateWordsSuppressed = currentMetrics.duplicateWordsSuppressed + incoming.split(Regex("\\s+")).size
            )
            return false
        }
        currentSegmentCommitted.append(' ').append(incoming)
        return true
    }

    private fun fullCommittedText(): String =
        (committedSegments + currentSegmentCommitted.toString().trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")

    override fun observeResults(): Flow<SpeechRecognitionEvent> = events.asSharedFlow()

    override suspend fun stopListening(): SpeechFinalResult {
        val stopStart = monotonicMs()
        listening = false
        capturePipeline?.stopAndJoin()
        capturePipeline = null
        streamWorkerJob?.join()
        streamWorkerJob = null

        var errorMessage: String? = null
        if (initialized) {
            val stopOutput = nativeLock.withLock { bridge.streamStop() }
            if (stopOutput.ok) {
                commitSegmentStop(stopOutput, isRollover = false)
            } else {
                errorMessage = stopOutput.error
            }
        }
        val finalText = fullCommittedText()
        val finalLatency = (monotonicMs() - stopStart).coerceAtLeast(0L)
        currentMetrics = currentMetrics.copy(finalizationLatencyMs = finalLatency)

        val result = SpeechFinalResult(
            text = finalText,
            detectedLanguage = lastDetectedLanguage,
            metrics = currentMetrics,
            cancelled = false,
            errorMessage = errorMessage,
        )
        if (finalText.isNotBlank()) {
            events.tryEmit(SpeechRecognitionEvent.FinalTranscript(finalText, lastDetectedLanguage))
        }
        events.tryEmit(SpeechRecognitionEvent.Stopped(result))
        return result
    }

    override suspend fun cancelListening() {
        listening = false
        capturePipeline?.cancelImmediately()
        capturePipeline = null
        streamWorkerJob?.cancel()
        streamWorkerJob = null

        // Flush any buffered stream tail inside Needle so the next session starts clean.
        if (initialized) {
            nativeLock.withLock {
                runCatching { bridge.streamStop() }
            }
        }
        committedSegments.clear()
        currentSegmentCommitted.clear()
        val result = SpeechFinalResult(
            text = "",
            detectedLanguage = null,
            metrics = currentMetrics,
            cancelled = true,
        )
        events.tryEmit(SpeechRecognitionEvent.Stopped(result))
    }

    override suspend fun release() {
        // Needle C API provides no unload function for loaded weights.
        // Stop capture workers; native weights remain process-global and reusable.
        cancelListening()
        engineScope.cancel()
    }

    companion object {
        const val ENGINE_ID = "shruti_kannada_needle"
        private const val MODEL_ID = "shruti-kannada-${ShrutiModelStore.MODEL_HF_REVISION}"
        private const val NEEDLE_SPEECH_BIT = 2
        private const val MAX_SEGMENT_SAMPLES = 16000 * 28 // Roll over safely before Needle's 30s ceiling
    }
}
