package com.svanamsofts.kiranichiti.voice

import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCaptureMessagesTest {
    @Test fun permissionDenialExplainsManualEntryRemainsAvailable() {
        assertTrue(VoiceCaptureMessages.MICROPHONE_PERMISSION_DENIED.contains("manual item entry is still available"))
    }

    @Test fun recognitionFailureOffersRetryAndNoSpeechExplainsManualEntry() {
        assertTrue(VoiceCaptureMessages.RECOGNITION_FAILED.contains("retry", ignoreCase = true))
        assertTrue(VoiceCaptureMessages.NO_CLEAR_SPEECH.contains("Retry"))
        assertTrue(VoiceCaptureMessages.NO_CLEAR_SPEECH.contains("enter the item manually"))
    }

    @Test fun modelAndMicrophoneFailureStatesHaveSpecificSellerMessages() {
        assertTrue(VoiceCaptureMessages.MODEL_MISSING.contains("model is missing"))
        assertTrue(VoiceCaptureMessages.MODEL_INSTALL_FAILED.contains("incomplete"))
        assertTrue(VoiceCaptureMessages.MODEL_INITIALIZATION_FAILED.contains("could not initialize"))
        assertTrue(VoiceCaptureMessages.RECORDING_FAILED.contains("recording could not start"))
        assertTrue(VoiceCaptureMessages.recordingFailure(IllegalStateException()) == VoiceCaptureMessages.RECORDING_FAILED)
        assertTrue(VoiceCaptureMessages.recordingFailure(SecurityException()) == VoiceCaptureMessages.MICROPHONE_PERMISSION_DENIED)
        assertTrue(VoiceCaptureMessages.recognitionFailure(IllegalStateException()) == VoiceCaptureMessages.RECOGNITION_FAILED)
    }
}
