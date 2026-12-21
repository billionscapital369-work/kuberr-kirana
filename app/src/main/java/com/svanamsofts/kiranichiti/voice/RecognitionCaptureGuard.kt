package com.svanamsofts.kiranichiti.voice

/** Reject callbacks after Stop, Cancel, Undo, or lifecycle interruption. */
internal class RecognitionCaptureGuard {
    @Volatile private var activeId: Long? = null
    @Synchronized fun setActiveCapture(id: Long?) { activeId = id }
    @Synchronized fun invalidate() { activeId = null }
    @Synchronized fun invalidateIfCurrent(id: Long): Boolean {
        if (activeId != id) return false
        activeId = null
        return true
    }
    @Synchronized fun current(): Long? = activeId
    @Synchronized fun accepts(id: Long?): Boolean = id != null && id == activeId
}
