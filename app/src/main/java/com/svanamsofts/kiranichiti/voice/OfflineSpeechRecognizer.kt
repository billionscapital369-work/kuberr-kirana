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

enum class SpeechLanguage { HINDI, KANNADA, ENGLISH, MIXED_HI_EN, MIXED_HI_KN_EN, MIXED_KN_EN }

object OfflineSpeechModels {
    const val HINDI_VOSK_ID = "vosk-hi-small-0.22"
    const val SHRUTI_NEEDLE_ID = "shruti-kannada-needle"
    const val KANNADA_INDICCONFORMER_ID = "indicconformer-kn"
    const val ENGLISH_VOSK_ID = "vosk-en-in-small-0.4"

    /** Shipped models can be available while remaining explicitly opt-in. */
    val all = listOf(
        OfflineSpeechModel(
            id = SHRUTI_NEEDLE_ID,
            displayName = "Shruti Kannada (Udgam Labs)",
            languages = setOf(SpeechLanguage.KANNADA, SpeechLanguage.ENGLISH, SpeechLanguage.MIXED_KN_EN),
            archiveBytes = 29_742_447,
            expandedBytes = 29_742_447,
            license = "Apache-2.0 (Udgam Labs model; Cactus Compute runtime)",
            availableOffline = true,
        ),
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
            setOf(SpeechLanguage.KANNADA), KannadaIndicConformerArtifact.MODEL_BYTES,
            KannadaIndicConformerArtifact.MODEL_BYTES + KannadaIndicConformerArtifact.TOKENS_BYTES,
            "MIT (AI4Bharat IndicConformer and export); Apache-2.0 sherpa-onnx runtime", false,
            "The tokenizer is bundled, but the 140 MB acoustic model pack is not present in this APK. Install a checksum-verified local model pack before recognition. Kannada remains experimental.",
        ),
        OfflineSpeechModel(ENGLISH_VOSK_ID, "Indian English (Vosk small)", setOf(SpeechLanguage.ENGLISH), null, null, "Apache-2.0", false,
            "The Vosk EN-IN model archive is not bundled in this APK. Install the approved offline model pack before recognition."),
        OfflineSpeechModel("hinglish", "Mixed Hindi and English", setOf(SpeechLanguage.HINDI, SpeechLanguage.ENGLISH, SpeechLanguage.MIXED_HI_EN), null, null, "Apache-2.0 source; repack review pending", false,
            "No Hindi-English model is installed; Kannada code-switching is not supported."),
    )

    fun find(id: String): OfflineSpeechModel? = all.firstOrNull { it.id == id }
}

internal enum class OfflineSpeechBackend { HINDI_VOSK, ENGLISH_VOSK, KANNADA_SHERPA, SHRUTI_NEEDLE }

/** Shruti is the new-install Kannada default; existing Hindi and experimental IndicConformer choices remain selectable. */
internal object OfflineSpeechModelSelector {
    fun select(modelId: String, enableKannada: Boolean = true): OfflineSpeechBackend = when (modelId) {
        OfflineSpeechModels.HINDI_VOSK_ID -> OfflineSpeechBackend.HINDI_VOSK
        OfflineSpeechModels.ENGLISH_VOSK_ID -> OfflineSpeechBackend.ENGLISH_VOSK
        OfflineSpeechModels.SHRUTI_NEEDLE_ID -> {
            check(enableKannada) { "Kannada recognition is disabled for this capture." }
            OfflineSpeechBackend.SHRUTI_NEEDLE
        }
        OfflineSpeechModels.KANNADA_INDICCONFORMER_ID -> {
            check(enableKannada) { "Kannada recognition is experimental; select Hindi or English manually if it is unsuitable on this device." }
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
    /** Wait until a cancelled or stopped capture has released microphone and inference resources. */
    suspend fun awaitIdle() = Unit
    fun startListening(onCaptureStarted: (Long) -> Unit = {}): Long
    fun stopListening()
    fun cancelListening()
}
