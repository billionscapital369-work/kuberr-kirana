package com.svanamsofts.kiranichiti.voice

/** A model descriptor separates language/model policy from the billing command parser. */
data class OfflineSpeechModel(
    val id: String,
    val displayName: String,
    val languages: Set<SpeechLanguage>,
    val archiveBytes: Long?,
    val expandedBytes: Long?,
    val license: String,
    val availableOffline: Boolean,
    val unavailableReason: String? = null,
)

enum class SpeechLanguage { HINDI, KANNADA, ENGLISH, MIXED_HI_EN, MIXED_HI_KN_EN }

object OfflineSpeechModels {
    const val HINDI_VOSK_ID = "vosk-hi-small-0.22"
    const val KANNADA_INDICCONFORMER_ID = "indicconformer-kn"

    /** Only models actually shipped and wired into this app may be marked available. */
    val all = listOf(
        OfflineSpeechModel(
            id = HINDI_VOSK_ID,
            displayName = "Hindi (Vosk small)",
            languages = setOf(SpeechLanguage.HINDI),
            archiveBytes = 44_458_845,
            expandedBytes = 82_084_166,
            license = "Apache-2.0",
            availableOffline = true,
        ),
        OfflineSpeechModel(
            KANNADA_INDICCONFORMER_ID, "Kannada (IndicConformer INT8 CTC)",
            setOf(SpeechLanguage.KANNADA), null, null,
            "MIT source checkpoint; Apache-2.0 sherpa-onnx export; Apache-2.0 runtime", false,
            "Kannada model is opt-in only. Recognition requires a locally supplied model pack with a verified SHA-256 manifest; no model is bundled or downloaded.",
        ),
        OfflineSpeechModel("vosk-en-in", "Indian English", setOf(SpeechLanguage.ENGLISH), null, null, "Apache-2.0", false,
            "No English model is installed in this app."),
        OfflineSpeechModel("hinglish", "Mixed Hindi and English", setOf(SpeechLanguage.HINDI, SpeechLanguage.ENGLISH, SpeechLanguage.MIXED_HI_EN), null, null, "Apache-2.0 source; repack review pending", false,
            "No Hindi-English model is installed; Kannada code-switching is not supported."),
    )

    fun find(id: String): OfflineSpeechModel? = all.firstOrNull { it.id == id }
}

internal enum class OfflineSpeechBackend { HINDI_VOSK, KANNADA_SHERPA }

/** Model selection is explicit; Kannada never becomes the default or an implicit fallback. */
internal object OfflineSpeechModelSelector {
    fun select(modelId: String, enableKannada: Boolean = false): OfflineSpeechBackend = when (modelId) {
        OfflineSpeechModels.HINDI_VOSK_ID -> OfflineSpeechBackend.HINDI_VOSK
        OfflineSpeechModels.KANNADA_INDICCONFORMER_ID -> {
            check(enableKannada) { "Kannada recognition is disabled until explicitly selected with a verified local model pack." }
            OfflineSpeechBackend.KANNADA_SHERPA
        }
        else -> throw IllegalArgumentException("This offline speech model is not known to KUBERR KIRANA.")
    }
}

/** Lifecycle contract for local recognizers. Implementations must never use network fallback. */
interface OfflineSpeechRecognizer : AutoCloseable {
    val descriptor: OfflineSpeechModel
    interface Listener {
        fun onPartialTranscript(text: String)
        fun onPartialTranscript(text: String, captureId: Long) = onPartialTranscript(text)
        fun onFinalTranscript(text: String)
        fun onFinalTranscript(text: String, captureId: Long) = onFinalTranscript(text)
        fun onCaptureFinalTranscript(text: String, captureId: Long, deliver: Boolean) { if (deliver) onFinalTranscript(text, captureId) }
        fun onRecognitionError(message: String)
        fun onRecognitionError(message: String, captureId: Long) = onRecognitionError(message)
    }

    suspend fun isModelAvailable(): Boolean
    suspend fun prepare()
    fun startListening(onCaptureStarted: (Long) -> Unit = {}): Long
    fun stopListening()
    fun cancelListening()
}
