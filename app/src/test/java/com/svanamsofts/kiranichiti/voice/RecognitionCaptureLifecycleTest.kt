package com.svanamsofts.kiranichiti.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionCaptureLifecycleTest {
    @Test fun captureIdsDoNotCollideAcrossRecognizerSessions() {
        val firstRecognizer = RecognitionCaptureIds.next()
        val replacementRecognizer = RecognitionCaptureIds.next()
        assertTrue(replacementRecognizer > firstRecognizer)
    }

    @Test fun rejectsStaleCaptureAndDeliversCurrentFinalOnce() {
        val lifecycle = RecognitionCaptureLifecycle()
        lifecycle.begin(10)
        lifecycle.begin(11)
        assertFalse(lifecycle.finish(10, "ಎರಡು ಕಿಲೋ ಅಕ್ಕಿ"))
        assertTrue(lifecycle.finish(11, "ಎರಡು ಕಿಲೋ ಅಕ್ಕಿ"))
        assertFalse(lifecycle.finish(11, "ಎರಡು ಕಿಲೋ ಅಕ್ಕಿ"))
        assertFalse(lifecycle.fail(11))
    }

    @Test fun cancellationPreventsLateFinalOrError() {
        val lifecycle = RecognitionCaptureLifecycle()
        lifecycle.begin(20)
        lifecycle.cancel(20)
        assertFalse(lifecycle.finish(20, "ಅಕ್ಕಿ ಒಂದು ಕೆಜಿ"))
        assertFalse(lifecycle.fail(20))
    }

    @Test fun suppressesDuplicateFinalAcrossEndpointAndStop() {
        val gate = RecognitionResultGate()
        val lifecycle = RecognitionCaptureLifecycle(gate)
        lifecycle.begin(30)
        assertTrue(gate.onEndpointResult("rice one kg"))
        assertFalse(lifecycle.finish(30, "rice one kg"))
    }
}
