package com.svanamsofts.kiranichiti.voice

/**
 * Binds one balance-payment voice capture to the exact completed bill that was
 * open when recording began. A late callback can never be applied to a later dialog.
 */
internal class BalancePaymentCaptureTargetGuard {
    private var active: Target? = null

    @Synchronized
    fun begin(billId: String, captureId: Long) {
        require(billId.isNotBlank()) { "A bill ID is required for balance-payment voice capture." }
        require(captureId > 0L) { "A valid capture ID is required." }
        active = Target(billId, captureId)
    }

    @Synchronized
    fun accepts(billId: String?, captureId: Long?): Boolean =
        billId != null && captureId != null && active == Target(billId, captureId)

    @Synchronized
    fun finish(billId: String?, captureId: Long?) {
        if (accepts(billId, captureId)) active = null
    }

    @Synchronized
    fun cancel() {
        active = null
    }

    private data class Target(val billId: String, val captureId: Long)
}
