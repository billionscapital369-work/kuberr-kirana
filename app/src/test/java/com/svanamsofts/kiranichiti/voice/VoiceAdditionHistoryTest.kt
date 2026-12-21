package com.svanamsofts.kiranichiti.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceAdditionHistoryTest {
    @Test fun undoUsesVoiceInsertionOrderAndNeverSelectsManualRows() {
        val history = VoiceAdditionHistory()
        history.record("voice-1")
        history.record("voice-2")
        assertEquals("voice-2", history.latestExisting(setOf("voice-1", "manual-1", "voice-2")))
        history.consume("voice-2")
        assertEquals("voice-1", history.latestExisting(setOf("voice-1", "manual-1", "voice-2")))
        history.consume("voice-1")
        assertNull(history.latestExisting(setOf("manual-1")))
    }
    @Test fun deletedAndConfirmedRowsAreNotUndoable() {
        val history = VoiceAdditionHistory()
        history.record("voice-1")
        history.record("voice-2")
        history.confirm("voice-2")
        history.remove("voice-1")
        assertNull(history.latestExisting(setOf("voice-1", "voice-2")))
    }
}
