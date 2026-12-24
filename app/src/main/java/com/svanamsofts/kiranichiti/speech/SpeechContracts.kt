package com.svanamsofts.kiranichiti.speech

import kotlinx.coroutines.flow.Flow

/**
 * Supported speech-recognition languages.
 * Independent of app display language and product catalogue language.
 * Urdu is intentionally excluded per product requirement.
 */
enum class SpeechLanguage(
    val code: String,
    val displayName: String,
    val nativeLabel: String,
) {
    KANNADA("kn", "Kannada", "ಕನ್ನಡ"),
    HINDI("hi", "Hindi", "हिन्दी"),
    INDIAN_ENGLISH("en-IN", "Indian English", "English (IN)"),
    ;

    companion object {
        val DEFAULT: SpeechLanguage = KANNADA

        fun fromCode(code: String?): SpeechLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: DEFAULT
    }
}

enum class EngineAvailabilityStatus(val badgeLabel: String) {
    READY("Ready (Offline)"),
    DOWNLOAD_REQUIRED("Model Required"),
    NOT_INSTALLED("Not Installed"),
    EXPERIMENTAL_NOT_INTEGRATED("Experimental — Not Integrated"),
    GATED_UNAVAILABLE("Gated — Unavailable"),
    UNSUPPORTED_ABI("Unsupported CPU"),
    ERROR("Error"),
}

data class SpeechCapabilities(
    val streamingPartials: Boolean,
    val finalTranscription: Boolean,
    val mixedLanguage: Boolean,
    val keywordBias: Boolean,
    val offlineInference: Boolean,
    val cancellation: Boolean,
    val supportedSampleRatesHz: List<Int> = listOf(16000),
    val requiresUtteranceSegmentation: Boolean = !streamingPartials,
)

data class SpeechSessionConfiguration(
    val language: SpeechLanguage = SpeechLanguage.DEFAULT,
    /** Explicit engine language hint; null allows automatic detection (for code-switched speech). */
    val explicitLanguageHint: String? = language.code,
    val keywords: List<String> = emptyList(),
    val continuousMode: Boolean = true,
    val sampleRateHz: Int = 16000,
)

data class SpeechSessionMetrics(
    val modelLoadMs: Long? = null,
    val firstPartialLatencyMs: Long? = null,
    val lastPassMs: Double? = null,
    val finalizationLatencyMs: Long? = null,
    val totalAudioSeconds: Double = 0.0,
    val chunksProcessed: Int = 0,
    val droppedChunks: Int = 0,
    val duplicateWordsSuppressed: Int = 0,
)

data class EngineInfo(
    val engineId: String,
    val displayName: String,
    val language: SpeechLanguage,
    val runtimeType: String,
    val offlineAvailable: Boolean,
    val status: EngineAvailabilityStatus,
    val modelSizeLabel: String,
    val isStreaming: Boolean,
    val lastInitializationSummary: String,
    val knownLimitations: String,
    val sourceRepo: String,
    val expectedSha256: String? = null,
    val isSelectableForProduction: Boolean = false,
)

sealed class EngineInitializationResult {
    data class Ready(val loadTimeMs: Long, val reused: Boolean = false, val detail: String = "") :
        EngineInitializationResult()

    data class NotInstalled(val reason: String) : EngineInitializationResult()

    data class Error(val message: String, val cause: Throwable? = null) : EngineInitializationResult()
}

data class SpeechFinalResult(
    val text: String,
    val detectedLanguage: String?,
    val metrics: SpeechSessionMetrics,
    val cancelled: Boolean = false,
    val errorMessage: String? = null,
)

sealed class SpeechRecognitionEvent {
    data class ListeningStarted(val engineId: String, val isStreaming: Boolean) : SpeechRecognitionEvent()

    data class PartialTranscript(
        val committedText: String,
        val pendingText: String,
        val detectedLanguage: String?,
        val passMs: Double?,
    ) : SpeechRecognitionEvent()

    data class FinalTranscript(
        val text: String,
        val detectedLanguage: String?,
        val isSegmentRollover: Boolean = false,
    ) : SpeechRecognitionEvent()

    data class AudioLevel(val rmsNormalized: Float) : SpeechRecognitionEvent()

    data class StatusNote(val message: String) : SpeechRecognitionEvent()

    data class Error(val message: String, val recoverable: Boolean = true) : SpeechRecognitionEvent()

    data class Stopped(val result: SpeechFinalResult) : SpeechRecognitionEvent()
}

interface OfflineSpeechEngine {
    val engineId: String
    val displayName: String
    val language: SpeechLanguage
    val capabilities: SpeechCapabilities

    fun info(): EngineInfo

    suspend fun initialize(): EngineInitializationResult

    suspend fun startListening(configuration: SpeechSessionConfiguration)

    fun observeResults(): Flow<SpeechRecognitionEvent>

    suspend fun stopListening(): SpeechFinalResult

    suspend fun cancelListening()

    suspend fun release()
}
