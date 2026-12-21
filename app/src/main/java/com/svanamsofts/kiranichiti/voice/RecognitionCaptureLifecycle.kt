package com.svanamsofts.kiranichiti.voice

import java.util.concurrent.atomic.AtomicLong

/** IDs are process-wide so callbacks from a replaced recognizer cannot collide with a new session. */
internal object RecognitionCaptureIds {
    private val sequence = AtomicLong(0)
    fun next(): Long = sequence.incrementAndGet()
}

/** Capture-scoped stale-result and exactly-once gate shared with adapter tests. */
internal class RecognitionCaptureLifecycle(private val results: RecognitionResultGate = RecognitionResultGate()) {
    private var activeId: Long? = null
    private var terminalId: Long? = null

    @Synchronized fun begin(id: Long) {
        activeId = id
        terminalId = null
        results.reset()
    }

    @Synchronized fun cancel(id: Long) {
        if (activeId == id) {
            activeId = null
            terminalId = id
        }
    }

    @Synchronized fun finish(id: Long, text: String): Boolean {
        if (activeId != id || terminalId == id) return false
        terminalId = id
        activeId = null
        return results.onCaptureFinal(text)
    }

    @Synchronized fun fail(id: Long): Boolean {
        if (activeId != id || terminalId == id) return false
        terminalId = id
        activeId = null
        return true
    }
}
