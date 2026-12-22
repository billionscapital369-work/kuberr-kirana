package com.svanamsofts.kiranichiti.voice

import org.junit.Assert.*
import org.junit.Test

class BalancePaymentCaptureTargetGuardTest {
    @Test fun acceptsOnlyTheBillAndCaptureThatStartedRecording() {
        val guard = BalancePaymentCaptureTargetGuard()
        guard.begin("bill-A", 41L)
        assertTrue(guard.accepts("bill-A", 41L))
        assertFalse(guard.accepts("bill-B", 41L))
        assertFalse(guard.accepts("bill-A", 42L))
        assertFalse(guard.accepts(null, 41L))
        assertFalse(guard.accepts("bill-A", null))
    }

    @Test fun finishAndCancelInvalidateLateCallbacks() {
        val guard = BalancePaymentCaptureTargetGuard()
        guard.begin("bill-A", 41L)
        guard.finish("bill-A", 41L)
        assertFalse(guard.accepts("bill-A", 41L))
        guard.begin("bill-B", 42L)
        guard.cancel()
        assertFalse(guard.accepts("bill-B", 42L))
    }

    @Test fun staleFinishCannotClearANewerCapture() {
        val guard = BalancePaymentCaptureTargetGuard()
        guard.begin("bill-A", 41L)
        guard.begin("bill-B", 42L)
        guard.finish("bill-A", 41L)
        assertTrue(guard.accepts("bill-B", 42L))
    }
}
