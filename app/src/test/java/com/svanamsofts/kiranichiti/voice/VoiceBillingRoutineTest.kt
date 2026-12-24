package com.svanamsofts.kiranichiti.voice

import com.svanamsofts.kiranichiti.billing.Bill
import com.svanamsofts.kiranichiti.billing.MeasureUnit
import com.svanamsofts.kiranichiti.billing.PriceBasis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceBillingRoutineTest {
    @Test fun quantityBeforeOrAfterItemNameProducesTheSameRow() {
        val quantityFirst = VoiceBillingCommandParser.parse("5 kilo akki") as VoiceBillingCommand.AddItem
        val itemFirst = VoiceBillingCommandParser.parse("akki 5 kilo") as VoiceBillingCommand.AddItem

        listOf(quantityFirst, itemFirst).forEach { command ->
            assertEquals("akki", command.name.lowercase())
            assertEquals(5L, command.quantity)
            assertEquals(MeasureUnit.KILOGRAM, command.unit)
            assertNull(command.unitPricePaise)
            assertNull(command.lineTotalPaise)
        }
    }

    @Test fun explicitRateAndExplicitLineTotalStayDifferent() {
        val rate = VoiceBillingCommandParser.parse("akki 5 kilo rate 60") as VoiceBillingCommand.AddItem
        val total = VoiceBillingCommandParser.parse("akki 5 kilo total 300") as VoiceBillingCommand.AddItem

        assertEquals(6_000L, rate.unitPricePaise)
        assertNull(rate.lineTotalPaise)
        assertNull(total.unitPricePaise)
        assertEquals(30_000L, total.lineTotalPaise)

        val bill = applyConfirmedVoiceCommand(Bill(), total)
        assertEquals(PriceBasis.LINE_TOTAL, bill.lines.single().priceBasis)
        assertEquals(30_000L, bill.lines.single().amountPaise)
        assertTrue(bill.lines.single().priceStatus.name == "CONFIRMED")
    }
}
