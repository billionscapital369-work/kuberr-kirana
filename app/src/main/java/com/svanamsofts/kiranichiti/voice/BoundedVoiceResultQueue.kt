package com.svanamsofts.kiranichiti.voice

import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicLong

internal data class QueuedVoiceResult(
    val id: Long,
    val captureId: Long,
    val transcript: String,
)

internal enum class VoiceResultOffer {
    ACTIVE,
    QUEUED,
    OVERFLOW_RETAINED,
    OVERFLOW_REJECTED,
    STALE_CAPTURE,
    EMPTY,
}

/** Dispatch only offers that actually entered the bounded queue. */
internal fun dispatchRetainedVoiceResult(offer: VoiceResultOffer, dispatch: () -> Unit) {
    if (offer == VoiceResultOffer.ACTIVE ||
        offer == VoiceResultOffer.QUEUED ||
        offer == VoiceResultOffer.OVERFLOW_RETAINED
    ) dispatch()
}

/**
 * Ordered, bounded staging for endpoint transcripts. One active result and up to
 * [capacity] accepted results are kept in FIFO order. One additional endpoint is
 * retained in an overflow slot and causes capture to stop; later endpoints are
 * explicitly rejected until the retained results are reviewed.
 */
internal class BoundedVoiceResultQueue(private val capacity: Int = DEFAULT_CAPACITY) {
    init { require(capacity > 0) }

    private val waiting = ArrayDeque<QueuedVoiceResult>()
    private var current: QueuedVoiceResult? = null
    private var overflow: QueuedVoiceResult? = null
    private var overflowBlocked = false
    private var rejectedAfterOverflow = 0

    @Synchronized
    fun offer(captureId: Long, currentCaptureId: Long?, transcript: String): VoiceResultOffer {
        val value = transcript.trim()
        if (value.isEmpty()) return VoiceResultOffer.EMPTY
        if (currentCaptureId != captureId) return VoiceResultOffer.STALE_CAPTURE
        if (overflowBlocked) {
            if (rejectedAfterOverflow < Int.MAX_VALUE) rejectedAfterOverflow += 1
            return VoiceResultOffer.OVERFLOW_REJECTED
        }

        val result = QueuedVoiceResult(IDS.incrementAndGet(), captureId, value)
        if (current == null) {
            current = result
            return VoiceResultOffer.ACTIVE
        }
        if (waiting.size + 1 < capacity) {
            waiting.addLast(result)
            return VoiceResultOffer.QUEUED
        }

        overflow = result
        overflowBlocked = true
        return VoiceResultOffer.OVERFLOW_RETAINED
    }

    @Synchronized fun active(): QueuedVoiceResult? = current
    @Synchronized fun pendingCount(): Int = (if (current == null) 0 else 1) + waiting.size + (if (overflow == null) 0 else 1)
    @Synchronized fun isOverflowBlocked(): Boolean = overflowBlocked
    @Synchronized fun rejectedAfterOverflow(): Int = rejectedAfterOverflow

    @Synchronized
    fun replaceActiveTranscript(captureId: Long, transcript: String): Boolean {
        val value = transcript.trim()
        val active = current ?: return false
        if (active.captureId != captureId || value.isEmpty()) return false
        current = active.copy(transcript = value)
        return true
    }

    /** Accept or reject the active endpoint; both actions advance in arrival order. */
    @Synchronized
    fun acceptActive(): QueuedVoiceResult? = advance()

    @Synchronized
    fun rejectActive(): QueuedVoiceResult? = advance()

    @Synchronized
    fun resolveActive(): QueuedVoiceResult? = advance()

    private fun advance(): QueuedVoiceResult? {
        if (current == null) return null
        current = when {
            waiting.isNotEmpty() -> waiting.removeFirst()
            overflow != null -> overflow.also { overflow = null }
            else -> null
        }
        if (current == null) overflowBlocked = false
        return current
    }

    @Synchronized
    fun hasPending(): Boolean = current != null

    private companion object {
        const val DEFAULT_CAPACITY = 8
        val IDS = AtomicLong(0)
    }
}
