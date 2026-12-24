package com.svanamsofts.kiranichiti.voice

import com.svanamsofts.kiranichiti.VoiceDraftSnapshot
import com.svanamsofts.kiranichiti.billing.MeasureUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceDraftSnapshotTest {
    @Test fun rejectingQueuedCorrectionCanRestoreItsOriginalTarget() {
        val snapshot = VoiceDraftSnapshot(
            itemName = "Rice",
            quantity = "2",
            unit = MeasureUnit.KILOGRAM,
            priceText = "55.00",
            lineTotalPaise = null,
            lineTotalText = "",
            lineTotalConfirmed = false,
            pendingProductConfirmation = false,
            voiceDraftActive = false,
            spokenText = null,
            activeCell = "rate",
            stagedQueuedResultId = null,
            correctingLineId = "original-line-id",
        )
        val queue = BoundedVoiceResultQueue(capacity = 2)
        queue.offer(31, 31, "Wrong replacement")
        var correctionTarget: String? = null

        snapshot.restoreCorrectionTarget { correctionTarget = it }
        queue.rejectActive()

        assertEquals("original-line-id", correctionTarget)
        assertEquals(0, queue.pendingCount())
    }
}
