package com.svanamsofts.kiranichiti.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedVoiceResultQueueTest {
    @Test fun endpointResultsAreRetainedInOrderUntilEachIsResolved() {
        val queue = BoundedVoiceResultQueue(capacity = 3)
        assertEquals(VoiceResultOffer.ACTIVE, queue.offer(10, 10, "Rice 1 kg"))
        assertEquals(VoiceResultOffer.QUEUED, queue.offer(10, 10, "Oil 1 litre"))
        assertEquals(VoiceResultOffer.QUEUED, queue.offer(10, 10, "Tea 2 packet"))

        assertEquals("Rice 1 kg", queue.active()?.transcript)
        assertEquals("Oil 1 litre", queue.acceptActive()?.transcript)
        assertEquals("Tea 2 packet", queue.acceptActive()?.transcript)
        assertNull(queue.resolveActive())
    }

    @Test fun identicalConsecutiveTranscriptsRemainSeparateEndpoints() {
        val queue = BoundedVoiceResultQueue(capacity = 3)
        assertEquals(VoiceResultOffer.ACTIVE, queue.offer(4, 4, "Sugar 1 kg"))
        val first = requireNotNull(queue.active())
        assertEquals(VoiceResultOffer.QUEUED, queue.offer(4, 4, "Sugar 1 kg"))
        val second = requireNotNull(queue.acceptActive())

        assertEquals(first.transcript, second.transcript)
        assertNotEquals(first.id, second.id)
        assertEquals(4L, second.captureId)
    }

    @Test fun correctionReplacesOnlyActiveTranscriptAndRejectAdvances() {
        val queue = BoundedVoiceResultQueue(capacity = 3)
        queue.offer(7, 7, "Rcie 1 kg")
        queue.offer(7, 7, "Oil 1 litre")
        val first = requireNotNull(queue.active())

        assertTrue(queue.replaceActiveTranscript(7, "Rice 1 kg"))
        assertEquals("Rice 1 kg", queue.active()?.transcript)
        assertEquals("Oil 1 litre", queue.rejectActive()?.transcript) // reject corrected first result
    }

    @Test fun staleCaptureIsRejectedWithoutChangingActiveQueue() {
        val queue = BoundedVoiceResultQueue(capacity = 3)
        queue.offer(9, 9, "Rice 1 kg")

        assertEquals(VoiceResultOffer.STALE_CAPTURE, queue.offer(8, 9, "Old callback"))
        assertEquals("Rice 1 kg", queue.active()?.transcript)
    }

    @Test fun overflowRetainsOneTranscriptStopsAcceptanceAndPreservesOrder() {
        val queue = BoundedVoiceResultQueue(capacity = 2)
        assertEquals(VoiceResultOffer.ACTIVE, queue.offer(3, 3, "one"))
        assertEquals(VoiceResultOffer.QUEUED, queue.offer(3, 3, "two"))
        assertEquals(VoiceResultOffer.OVERFLOW_RETAINED, queue.offer(3, 3, "three"))
        assertEquals(VoiceResultOffer.OVERFLOW_REJECTED, queue.offer(3, 3, "four"))
        assertEquals(1, queue.rejectedAfterOverflow())

        assertEquals("one", queue.active()?.transcript)
        assertEquals("two", queue.acceptActive()?.transcript)
        assertEquals("three", queue.rejectActive()?.transcript)
        assertNull(queue.resolveActive())
        assertFalse(queue.isOverflowBlocked())
    }

    @Test fun finalEndpointIsOfferedOnceAndStaleCaptureIsRejected() {
        val queue = BoundedVoiceResultQueue(capacity = 2)
        val gate = RecognitionResultGate()
        val transcript = "Tea 2 packets"
        assertTrue(gate.onCaptureFinal(transcript))
        assertEquals(VoiceResultOffer.ACTIVE, queue.offer(11, 11, transcript))
        assertFalse(gate.onCaptureFinal(transcript))
        assertEquals(VoiceResultOffer.STALE_CAPTURE, queue.offer(11, null, "Tea 2 packets"))
        assertEquals("Tea 2 packets", queue.active()?.transcript)
        assertEquals(1, queue.pendingCount())
    }

    @Test fun retainedResultStillDispatchesAfterCaptureGuardChanges() {
        val queue = BoundedVoiceResultQueue(capacity = 2)
        val guard = RecognitionCaptureGuard().apply { setActiveCapture(21) }
        val offer = queue.offer(21, guard.current(), "Rice 1 kg")
        var dispatched = 0

        // Reproduce the callback/UI scheduling gap: enqueue succeeds, then a newer
        // capture replaces the guard before the main-thread delivery executes.
        guard.setActiveCapture(22)
        dispatchRetainedVoiceResult(offer) { dispatched += 1 }
        assertFalse(guard.invalidateIfCurrent(21))
        val staleOffer = queue.offer(21, guard.current(), "Old callback")
        dispatchRetainedVoiceResult(staleOffer) { dispatched += 1 }

        assertEquals(1, dispatched)
        assertEquals("Rice 1 kg", queue.active()?.transcript)
        assertEquals(22L, guard.current())
    }
}
