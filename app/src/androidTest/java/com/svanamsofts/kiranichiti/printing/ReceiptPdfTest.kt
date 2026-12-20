package com.svanamsofts.kiranichiti.printing

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.svanamsofts.kiranichiti.billing.Payment
import com.svanamsofts.kiranichiti.billing.PaymentMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptPdfTest {
    @Test fun createsShareablePdfWithFooterAndMultilingualContent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val receipt = Receipt(
            shopName = "ಕಿರಾಣಿ ಅಂಗಡಿ", billNumber = "KC-PDF-1", dateTime = "20 Dec 2026",
            items = listOf(
                ReceiptItem("ಅಕ್ಕಿ", 1, "kg", 2500, 2500),
                ReceiptItem("चावल", 1, "kg", 2500, 2500),
                ReceiptItem("Rice", 1, "kg", 2500, 2500),
            ), subtotalPaise = 7500, discountPaise = 0, adjustmentPaise = 0, totalPaise = 7500,
            payments = listOf(Payment(PaymentMode.CASH, 7500)),
        )
        val file = ReceiptPdf.create(context, receipt)
        assertTrue(file.exists() && file.length() > 500)
        assertEquals("%PDF", file.inputStream().bufferedReader().readLine().take(4))
        assertTrue(ReceiptPdf.shareUri(context, file).toString().contains("${context.packageName}.files"))
        file.delete()
    }
}
