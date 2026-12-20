package com.svanamsofts.kiranichiti.printing

import com.svanamsofts.kiranichiti.billing.Payment
import com.svanamsofts.kiranichiti.billing.PaymentMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptTest {
    @Test fun footerIsFinalContentForBothPaperWidths() {
        val receipt = sample()
        val footer = "Developer: www.svanamsofts.com | Vijayapur | 6360953674"
        listOf(32, 48).forEach { columns ->
            val text = receipt.toText(columns).trimEnd()
            val finalLines = text.lineSequence().toList()
            assertTrue(finalLines.last().isNotBlank())
            assertTrue(text.replace(Regex("\\s+"), " ").trim().endsWith(footer))
            assertEquals("₹3.50", receipt.totalPaise.formatRupees())
        }
    }

    @Test fun receiptKeepsKannadaHindiEnglishAndPriceRequiredText() {
        val multilingual = sample().copy(items = listOf(
            ReceiptItem("ಅಕ್ಕಿ", 1, "kg", 250, 250),
            ReceiptItem("चावल", 1, "kg", 250, 250),
            ReceiptItem("Rice", 1, "kg", null, null),
        ))
        val text = multilingual.toText(32)
        assertTrue(text.contains("ಅಕ್ಕಿ"))
        assertTrue(text.contains("चावल"))
        assertTrue(text.contains("Rice"))
        assertTrue(text.contains("PRICE REQUIRED"))
    }

    private fun sample() = Receipt(
        shopName = "Shop", billNumber = "KC-1", dateTime = "2026-12-20 10:00",
        items = listOf(ReceiptItem("Rice", 1, "kg", 350, 350)), subtotalPaise = 350,
        discountPaise = 0, adjustmentPaise = 0, totalPaise = 350,
        payments = listOf(Payment(PaymentMode.CASH, 350)),
    )
}
