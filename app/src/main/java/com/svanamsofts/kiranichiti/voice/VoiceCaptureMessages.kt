package com.svanamsofts.kiranichiti.voice

object VoiceCaptureMessages {
    const val MICROPHONE_PERMISSION_DENIED =
        "Microphone access was not allowed. Voice billing needs microphone permission; manual item entry is still available."
    const val MODEL_MISSING =
        "The bundled Hindi speech model is missing. Reinstall KUBERR KIRANA or continue with manual entry."
    const val MODEL_INSTALL_FAILED =
        "The Hindi speech model could not be installed or is incomplete. Check free storage, reinstall KUBERR KIRANA, and retry."
    const val MODEL_INITIALIZATION_FAILED =
        "The Hindi speech model could not initialize. Reinstall KUBERR KIRANA and retry; manual entry is still available."
    const val RECORDING_FAILED =
        "Hindi voice recording could not start or was interrupted. Check microphone access and retry, or enter the item manually."
    const val RECOGNITION_FAILED =
        "On-device Hindi speech recognition failed. Retry or enter the item manually."
    const val NO_CLEAR_SPEECH =
        "No clear speech was detected. Retry or enter the item manually."
    const val KANNADA_RECORDING_FAILED =
        "Kannada voice recording could not start or was interrupted. Retry or enter the item manually."
    const val KANNADA_RECOGNITION_FAILED =
        "On-device Kannada speech recognition failed. Retry or enter the item manually."
    const val KANNADA_MICROPHONE_TOO_QUIET =
        "The microphone captured almost no sound. Move closer, check microphone access, then retry."
    const val KANNADA_UTTERANCE_TOO_LONG =
        "This Kannada utterance reached the 20-second safety limit. Stop after one bill item, or retry."

    fun recordingFailure(error: Throwable): String = when (error) {
        is SecurityException -> MICROPHONE_PERMISSION_DENIED
        else -> RECORDING_FAILED
    }

    fun recognitionFailure(error: Throwable): String = when (error) {
        is SecurityException -> MICROPHONE_PERMISSION_DENIED
        else -> RECOGNITION_FAILED
    }
}
