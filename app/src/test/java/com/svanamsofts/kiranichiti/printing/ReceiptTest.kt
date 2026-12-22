package com.svanamsofts.kiranichiti.printing

import com.svanamsofts.kiranichiti.billing.Payment
import com.svanamsofts.kiranichiti.billing.PaymentMode
import com.svanamsofts.kiranichiti.billing.Bill
import com.svanamsofts.kiranichiti.billing.BillLine
import com.svanamsofts.kiranichiti.billing.MeasureUnit
import com.svanamsofts.kiranichiti.billing.PriceBasis
import com.svanamsofts.kiranichiti.billing.prepareCheckout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptTest {

    @Test fun gramReceiptUsesAndPrintsKilogramRateBasis() {
        val bill = Bill().add(
            BillLine(
                name = "Sugar", quantity = 125, unit = MeasureUnit.GRAM,
                rateUnitBasis = com.svanamsofts.kiranichiti.billing.RateUnitBasis.PER_KILOGRAM,
            ).confirmPrice(8_000),
        )
        val receipt = bill.toUnpaidDraftReceipt("GRAM-KG-RATE")
        val text = receipt.toText(48)
        assertEquals(1_000L, receipt.items.single().amountPaise)
        assertTrue(text.contains("@ ₹80.00/kg"))
        assertTrue(text.contains("TOTAL: ₹10.00"))
    }

    @Test fun millilitreReceiptUsesAndPrintsLitreRateBasis() {
        val bill = Bill().add(
            BillLine(
                name = "Oil", quantity = 125, unit = MeasureUnit.MILLILITRE,
                rateUnitBasis = com.svanamsofts.kiranichiti.billing.RateUnitBasis.PER_LITRE,
            ).confirmPrice(8_000),
        )
        val receipt = bill.toUnpaidDraftReceipt("ML-L-RATE")
        val text = receipt.toText(48)
        assertEquals(1_000L, receipt.items.single().amountPaise)
        assertTrue(text.contains("@ ₹80.00/L"))
        assertTrue(text.contains("TOTAL: ₹10.00"))
    }

    @Test fun unpricedDraftCannotBecomeAShareableReceipt() {
        val bill = Bill().add(BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM))

        val failure = runCatching { bill.toUnpaidDraftReceipt("DRAFT-1") }.exceptionOrNull()

        assertEquals("Confirm a seller price for Rice before sharing the receipt.", failure?.message)
    }

    @Test fun pricedUnpaidDraftShowsTotalAndFullAmountDue() {
        val bill = Bill().add(BillLine(name = "Rice", quantity = 2, unit = MeasureUnit.KILOGRAM).confirmPrice(250))

        val receipt = bill.toUnpaidDraftReceipt("DRAFT-2")
        val text = receipt.toText(48)

        assertEquals(500L, receipt.totalPaise)
        assertEquals(0L, receipt.receivedPaise)
        assertEquals(500L, receipt.balanceDuePaise)
        assertTrue(text.contains("TOTAL: ₹5.00"))
        assertTrue(text.contains("Amount received: ₹0.00"))
        assertTrue(text.contains("Balance due: ₹5.00"))
    }

    @Test fun independentLineTotalPrintsExactlyWithoutInventingUnitRate() {
        val bill = Bill().add(BillLine(name = "Oil", quantity = 3, unit = MeasureUnit.LITRE).confirmLineTotal(10_001))
        val receipt = bill.toUnpaidDraftReceipt("DRAFT-TOTAL")
        val text = receipt.toText(48)

        assertEquals(10_001L, receipt.items.single().amountPaise)
        assertEquals(null, receipt.items.single().unitPricePaise)
        assertTrue(text.contains("line total ₹100.01"))
    }

    @Test fun paidBillReceiptShowsCollectedAndCreditAmounts() {
        val bill = Bill().add(BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM).confirmPrice(1_000))
        val fullyPaid = bill.toReceipt("KC-PAID", listOf(Payment(PaymentMode.CASH, 1_000)))
        val checkout = prepareCheckout(bill, listOf(Payment(PaymentMode.CASH, 600)), allowCredit = true)

        val receipt = bill.toReceipt("KC-3", checkout.paymentsToSave)

        assertEquals(1_000L, fullyPaid.receivedPaise)
        assertEquals(0L, fullyPaid.balanceDuePaise)
        assertEquals(1_000L, receipt.totalPaise)
        assertEquals(600L, receipt.receivedPaise)
        assertEquals(400L, receipt.balanceDuePaise)
        val text = receipt.toText(32)
        assertTrue(text.contains("Amount received: ₹6.00"))
        assertTrue(text.contains("Balance due: ₹4.00"))
    }

    @Test fun receiptCannotBypassExistingCheckoutPriceRequirement() {
        val bill = Bill().add(BillLine(name = "Salt", quantity = 1, unit = MeasureUnit.PACKET))

        assertEquals(null, bill.payablePaise)
        assertTrue(runCatching { prepareCheckout(bill, emptyList(), allowCredit = true) }.isFailure)
        assertTrue(runCatching { bill.toUnpaidDraftReceipt("DRAFT-4") }.isFailure)
    }

    @Test fun receiptRenderingRefusesMissingPriceInsteadOfPrintingZero() {
        val unpriced = sample().copy(
            items = listOf(ReceiptItem("Salt", 1, "packet", null, null)),
            subtotalPaise = 0,
            totalPaise = 0,
            payments = emptyList(),
        )

        val failure = runCatching { unpriced.toText(32) }.exceptionOrNull()

        assertEquals("Confirm a seller price for Salt before creating the receipt.", failure?.message)
    }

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

    @Test fun receiptKeepsKannadaHindiAndEnglishText() {
        val multilingual = sample().copy(items = listOf(
            ReceiptItem("ಅಕ್ಕಿ", 1, "kg", 100, 100),
            ReceiptItem("चावल", 1, "kg", 100, 100),
            ReceiptItem("Rice", 1, "kg", 150, 150),
        ))
        val text = multilingual.toText(32)
        assertTrue(text.contains("ಅಕ್ಕಿ"))
        assertTrue(text.contains("चावल"))
        assertTrue(text.contains("Rice"))
    }

    private fun sample() = Receipt(
        shopName = "Shop", billNumber = "KC-1", dateTime = "2026-12-20 10:00",
        items = listOf(ReceiptItem("Rice", 1, "kg", 350, 350)), subtotalPaise = 350,
        discountPaise = 0, adjustmentPaise = 0, totalPaise = 350,
        payments = listOf(Payment(PaymentMode.CASH, 350)),
    )
}
