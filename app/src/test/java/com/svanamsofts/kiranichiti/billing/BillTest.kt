package com.svanamsofts.kiranichiti.billing

import org.junit.Assert.*
import org.junit.Test

class BillTest {
    @Test fun kilogramRateConvertsGramQuantitiesWithoutChangingPaisePrecision() {
        fun amount(grams: Long) = BillLine(
            name = "Sugar", quantity = grams, unit = MeasureUnit.GRAM,
            rateUnitBasis = RateUnitBasis.PER_KILOGRAM,
        ).confirmPrice(8_000).amountPaise
        assertEquals(4_000L, amount(500))
        assertEquals(1_000L, amount(125))
        assertEquals(12_000L, amount(1_500))
        assertEquals(800L, amount(100))
    }

    @Test fun litreRateConvertsMillilitreQuantitiesAndRoundsToPaise() {
        fun amount(ml: Long) = BillLine(
            name = "Oil", quantity = ml, unit = MeasureUnit.MILLILITRE,
            rateUnitBasis = RateUnitBasis.PER_LITRE,
        ).confirmPrice(8_000).amountPaise
        assertEquals(4_000L, amount(500))
        assertEquals(1_000L, amount(125))
        assertEquals(12_000L, amount(1_500))
        assertEquals(800L, amount(100))
    }

    @Test fun subPaiseLiquidRateRoundsHalfUpToOnePaise() {
        val line = BillLine(
            name = "Sample oil", quantity = 1, unit = MeasureUnit.MILLILITRE,
            rateUnitBasis = RateUnitBasis.PER_LITRE,
        ).confirmPrice(500)
        assertEquals(1L, line.amountPaise)
    }

    @Test fun litreRateBasisIsRejectedForNonMillilitreUnits() {
        assertThrows(IllegalArgumentException::class.java) {
            BillLine(name = "Oil", quantity = 1, unit = MeasureUnit.LITRE, rateUnitBasis = RateUnitBasis.PER_LITRE)
        }
    }

    @Test fun perGramRateRetainsLegacyQuantityTimesRateBehavior() {
        val line = BillLine(
            name = "Spice", quantity = 125, unit = MeasureUnit.GRAM,
            rateUnitBasis = RateUnitBasis.PER_SELECTED_UNIT,
        ).confirmPrice(80)
        assertEquals(10_000L, line.amountPaise)
    }

    @Test fun directLineTotalIsNeverRecalculatedFromKilogramRateBasis() {
        val line = BillLine(
            name = "Sugar", quantity = 125, unit = MeasureUnit.GRAM,
            rateUnitBasis = RateUnitBasis.PER_KILOGRAM,
        ).confirmLineTotal(999)
        assertEquals(999L, line.amountPaise)
        assertNull(line.unitPricePaise)
    }

    @Test fun dozenUnitUsesSellerConfirmedRate() {
        val line = BillLine(name = "Soap", quantity = 2, unit = MeasureUnit.DOZEN).confirmPrice(1200)
        assertEquals(2400L, line.amountPaise)
    }

    @Test fun confirmedDirectLineTotalIsPreservedWithoutAnInexactUnitRate() {
        val line = BillLine(name = "Oil", quantity = 3, unit = MeasureUnit.LITRE).confirmLineTotal(10_001)
        val bill = Bill().add(line)

        assertEquals(PriceBasis.LINE_TOTAL, line.priceBasis)
        assertNull(line.unitPricePaise)
        assertEquals(10_001L, line.amountPaise)
        assertEquals(10_001L, bill.payablePaise)
    }

    @Test fun unconfirmedDirectLineTotalStillBlocksCheckout() {
        val line = BillLine(
            name = "Oil", quantity = 3, unit = MeasureUnit.LITRE,
            priceBasis = PriceBasis.LINE_TOTAL, lineTotalPaise = 10_001,
        )
        val bill = Bill().add(line)

        assertEquals(10_001L, line.amountPaise)
        assertEquals(PriceStatus.PRICE_REQUIRED, line.priceStatus)
        assertNull(bill.payablePaise)
        assertFalse(validateCheckout(bill, listOf(Payment(PaymentMode.CASH, 10_001))))
    }

    @Test fun dozenIsThePricedUnitAndQuantityMultipliesByConfirmedRate() {
        val line = BillLine(name = "Soap", quantity = 2, unit = MeasureUnit.DOZEN).confirmPrice(1_200)
        val bill = Bill().add(line)
        assertEquals("dozen", line.unit.label)
        assertEquals(2_400L, line.amountPaise)
        assertEquals(2_400L, bill.payablePaise)
    }

    @Test fun moneyParsingPreservesPaiseAndRejectsFractionsOfPaise() {
        assertEquals(1L, parseRupeesPaise("0.01"))
        assertEquals(100_001L, parseRupeesPaise("1000.01"))
        assertThrows(ArithmeticException::class.java) { parseRupeesPaise("1.001") }
        assertEquals(-125L, parseSignedRupeesPaise("-1.25"))
    }

    @Test fun unfamiliarFreeTextItemCanBeAddedWithoutPrice() {
        val line = BillLine(name = "Kallu", quantity = 500, unit = MeasureUnit.GRAM)
        val bill = Bill().add(line)
        assertEquals("Kallu", bill.lines.single().name)
        assertEquals(PriceStatus.PRICE_REQUIRED, bill.lines.single().priceStatus)
        assertNull(bill.payablePaise)
    }

    @Test fun onlyConfirmedPricesAreIncludedAndCheckoutRequiresAllPrices() {
        val priced = BillLine(name = "Rice", quantity = 2, unit = MeasureUnit.KILOGRAM).confirmPrice(6500)
        val unpriced = BillLine(name = "Salt", quantity = 1, unit = MeasureUnit.PACKET)
        val bill = Bill().add(priced).add(unpriced)
        assertEquals(13_000L, bill.subtotalPaise)
        assertNull(bill.payablePaise)
        assertFalse(validateCheckout(bill, listOf(Payment(PaymentMode.CASH, 13_000))))
    }

    @Test fun priceConfirmationAndSplitPaymentUsePaise() {
        val line = BillLine(name = "Tea", quantity = 2, unit = MeasureUnit.PACKET).confirmPrice(12_499)
        val bill = Bill().add(line)
        assertEquals(24_998L, bill.payablePaise)
        assertTrue(validateCheckout(bill, listOf(
            Payment(PaymentMode.CASH, 10_000), Payment(PaymentMode.UPI, 14_998),
        )))
        assertFalse(validateCheckout(bill, listOf(Payment(PaymentMode.CASH, 24_997))))
    }

    @Test fun editingQuantityKeepsStableLineId() {
        val original = BillLine(name = "Soap", quantity = 1, unit = MeasureUnit.PIECE)
        val edited = original.copy(quantity = 3)
        val bill = Bill().add(original).replace(edited)
        assertEquals(original.lineId, bill.lines.single().lineId)
        assertEquals(3L, bill.lines.single().quantity)
    }

    @Test fun removedItemKeepsStableIdentityAndCanBeRestored() {
        val original = BillLine(name = "Tea", quantity = 2, unit = MeasureUnit.PACKET)
        val bill = Bill().add(original)
        val removed = bill.remove(original.lineId)

        assertTrue(removed.lines.isEmpty())
        assertEquals(original, removed.removedLines.single())
        val restored = removed.restore(original.lineId)
        assertEquals(original, restored.lines.single())
        assertTrue(restored.removedLines.isEmpty())
        assertEquals(original.lineId, restored.lines.single().lineId)
    }

    @Test fun discountCannotExceedSubtotal() {
        val bill = Bill().add(BillLine(name = "Milk", quantity = 1, unit = MeasureUnit.LITRE).confirmPrice(5000))
        assertEquals(4_500L, bill.applyDiscount(500).payablePaise)
        assertThrows(IllegalArgumentException::class.java) { bill.applyDiscount(5001) }
    }

    @Test fun splitPaymentAndCreditBalanceAreCalculatedExactly() {
        val bill = Bill().add(BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM).confirmPrice(10_001))
        val summary = prepareCheckout(bill, listOf(
            Payment(PaymentMode.CASH, 4_000), Payment(PaymentMode.UPI, 3_001),
        ), allowCredit = true)
        assertEquals(10_001L, summary.payablePaise)
        assertEquals(7_001L, summary.receivedPaise)
        assertEquals(3_000L, summary.balanceDuePaise)
        assertEquals(PaymentMode.CREDIT, summary.paymentsToSave.last().mode)
        assertThrows(IllegalArgumentException::class.java) {
            prepareCheckout(bill, listOf(Payment(PaymentMode.CASH, 10_002)), allowCredit = true)
        }
    }

    @Test fun checkoutRefusesUnpricedLinesAndUnapprovedPartialPayment() {
        val unpriced = Bill().add(BillLine(name = "Unknown", quantity = 1, unit = MeasureUnit.PIECE))
        assertThrows(IllegalArgumentException::class.java) { prepareCheckout(unpriced, emptyList(), allowCredit = true) }
        val bill = unpriced.replace(unpriced.lines.single().confirmPrice(500))
        assertThrows(IllegalArgumentException::class.java) {
            prepareCheckout(bill, listOf(Payment(PaymentMode.CASH, 100)), allowCredit = false)
        }
    }

    @Test fun completedCheckoutMustReconcilePricesPaymentsAndCredit() {
        val bill = Bill().add(BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM).confirmPrice(10_001))
        val validPayments = listOf(
            Payment(PaymentMode.CASH, 4_000),
            Payment(PaymentMode.UPI, 3_001),
            Payment(PaymentMode.CREDIT, 3_000),
        )
        requireValidCompletedCheckout(bill, validPayments, balanceDuePaise = 3_000)

        assertThrows(IllegalArgumentException::class.java) {
            requireValidCompletedCheckout(bill, validPayments.dropLast(1), balanceDuePaise = 3_000)
        }
        assertThrows(IllegalArgumentException::class.java) {
            requireValidCompletedCheckout(bill, validPayments, balanceDuePaise = 2_999)
        }
        val unpriced = bill.add(BillLine(name = "Unknown item", quantity = 1, unit = MeasureUnit.PIECE))
        assertThrows(IllegalArgumentException::class.java) {
            requireValidCompletedCheckout(unpriced, validPayments, balanceDuePaise = 3_000)
        }
    }

    @Test fun adjustmentCanRepresentReturnWithoutFloatingPoint() {
        val bill = Bill().add(BillLine(name = "Oil", quantity = 1, unit = MeasureUnit.LITRE).confirmPrice(1000))
        val adjusted = bill.copy(adjustmentPaise = -125)
        assertEquals(875L, adjusted.payablePaise)
        assertThrows(IllegalArgumentException::class.java) { bill.copy(adjustmentPaise = -1001) }
    }
}
