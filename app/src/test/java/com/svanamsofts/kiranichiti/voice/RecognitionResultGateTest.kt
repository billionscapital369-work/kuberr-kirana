package com.svanamsofts.kiranichiti.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionResultGateTest {
    @Test fun repeatedIdenticalEndpointUtterancesAreBothDeliveredAndFinalIsSuppressed() {
        val gate = RecognitionResultGate()
        assertTrue(gate.onEndpointResult("rice one kg"))
        assertTrue(gate.onEndpointResult("rice one kg"))
        assertFalse(gate.onCaptureFinal("rice one kg"))
        assertFalse(gate.onCaptureFinal("rice one kg"))
    }
    @Test fun samePhraseIsAllowedInNextCapture() {
        val gate = RecognitionResultGate()
        assertTrue(gate.onEndpointResult("rice one kg"))
        gate.reset()
        assertTrue(gate.onEndpointResult("rice one kg"))
    }
    @Test fun unendpointedFinalCanBeDelivered() {
        val gate = RecognitionResultGate()
        assertTrue(gate.onCaptureFinal("tea two packets"))
        assertFalse(gate.onCaptureFinal("tea two packets"))
    }

    @Test fun captureFinalCanBeDeliveredOnlyOnceEvenWhenTextDiffersFromEndpoint() {
        val gate = RecognitionResultGate()
        assertTrue(gate.onEndpointResult("rice"))
        assertTrue(gate.onCaptureFinal("rice and tea"))
        assertFalse(gate.onCaptureFinal("rice and tea"))
    }

    @Test fun repeatedKannadaEndpointTextIsDeliveredAndFinalIsSuppressed() {
        val gate = RecognitionResultGate()
        val recognized = "ಎರಡು ಕಿಲೋ ಅಕ್ಕಿ"

        assertTrue(gate.onEndpointResult(recognized))
        assertTrue(gate.onEndpointResult(recognized))
        assertFalse(gate.onCaptureFinal(recognized))
    }
}
