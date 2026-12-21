package com.svanamsofts.kiranichiti.voice

/** Reject callbacks after Stop, Cancel, Undo, or lifecycle interruption. */
internal class RecognitionCaptureGuard {
    @Volatile private var activeId: Long? = null
    fun setActiveCapture(id: Long?) { activeId = id }
    fun invalidate() { activeId = null }
    fun current(): Long? = activeId
    fun accepts(id: Long?): Boolean = id != null && id == activeId
}
