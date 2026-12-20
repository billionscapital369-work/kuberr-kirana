package com.svanamsofts.kiranichiti.voice

import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCaptureMessagesTest {
    @Test fun permissionDenialExplainsManualEntryRemainsAvailable() {
        assertTrue(VoiceCaptureMessages.MICROPHONE_PERMISSION_DENIED.contains("manual item entry is still available"))
    }

    @Test fun recognitionFailureOffersRetryAndNoSpeechExplainsManualEntry() {
        assertTrue(VoiceCaptureMessages.RECOGNITION_FAILED.contains("retry"))
        assertTrue(VoiceCaptureMessages.NO_CLEAR_SPEECH.contains("Retry"))
        assertTrue(VoiceCaptureMessages.NO_CLEAR_SPEECH.contains("enter the item manually"))
    }
}
