package com.svanamsofts.kiranichiti.voice

import com.svanamsofts.kiranichiti.billing.Bill
import com.svanamsofts.kiranichiti.billing.BillLine
import com.svanamsofts.kiranichiti.billing.MeasureUnit
import com.svanamsofts.kiranichiti.billing.PriceStatus
import com.svanamsofts.kiranichiti.billing.PriceBasis
import com.svanamsofts.kiranichiti.billing.RateUnitBasis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class VoiceBillingCommandParserTest {
    @Test fun ShrutiIsDefaultHindiVoskRemainsAvailableAndIndicConformerRequiresExplicitEnablement() {
        assertEquals(
            OfflineSpeechBackend.SHRUTI_NEEDLE,
            OfflineSpeechModelSelector.select(OfflineSpeechModels.SHRUTI_NEEDLE_ID),
        )
        assertEquals(
            OfflineSpeechBackend.HINDI_VOSK,
            OfflineSpeechModelSelector.select(OfflineSpeechModels.HINDI_VOSK_ID),
        )
        assertEquals(
            OfflineSpeechBackend.KANNADA_SHERPA,
            OfflineSpeechModelSelector.select(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID, enableKannada = true),
        )
        assertThrows(IllegalStateException::class.java) {
            OfflineSpeechModelSelector.select(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID, enableKannada = false)
        }
        assertTrue(OfflineSpeechModels.all.none { "urdu" in it.displayName.lowercase() })
        assertTrue(OfflineSpeechModels.all.none { SpeechLanguage.MIXED_HI_KN_EN in it.languages })
        assertFalse(OfflineSpeechModels.find(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID)!!.availableOffline)
        assertEquals(44_458_845L, OfflineSpeechModels.find(OfflineSpeechModels.HINDI_VOSK_ID)!!.archiveBytes)
    }

    @Test fun candidateModelCoverageDoesNotConflateEnglishKannadaOrCodeSwitching() {
        val shruti = OfflineSpeechModels.find(OfflineSpeechModels.SHRUTI_NEEDLE_ID)!!
        val kannada = OfflineSpeechModels.find(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID)!!
        val english = OfflineSpeechModels.find(OfflineSpeechModels.ENGLISH_VOSK_ID)!!
        val hinglish = OfflineSpeechModels.find("hinglish")!!

        assertEquals(
            setOf(SpeechLanguage.KANNADA, SpeechLanguage.ENGLISH, SpeechLanguage.MIXED_KN_EN),
            shruti.languages,
        )
        assertEquals(setOf(SpeechLanguage.KANNADA), kannada.languages)
        assertEquals(setOf(SpeechLanguage.ENGLISH), english.languages)
        assertEquals(
            setOf(SpeechLanguage.HINDI, SpeechLanguage.ENGLISH, SpeechLanguage.MIXED_HI_EN),
            hinglish.languages,
        )
        assertTrue(shruti.availableOffline)
        assertFalse(kannada.availableOffline)
        assertFalse(english.availableOffline)
        assertFalse(hinglish.availableOffline)
        assertTrue(hinglish.languages.none { it == SpeechLanguage.MIXED_HI_KN_EN })
    }

    @Test fun kannadaArtifactManifestPinsExactVerifiedFiles() {
        val pack = KannadaIndicConformerArtifact.modelPack(java.io.File("fixture"))
        assertEquals(140_337_395L, pack.modelBytes)
        assertEquals("16d950f36cfdb01eecc827dfa7b153562fff7e0aa4a81f6fe3011fa061a352d2", pack.modelSha256)
        assertEquals(67_605L, pack.tokensBytes)
        assertEquals("ee60967630213f31951817ac8b402b92ec18cce80718a24a49b388e56672dfb2", pack.tokensSha256)
    }

    @Test fun regionalUnitPronunciationAliasesAreExactAndKeepOriginalTranscript() {
        val cases = listOf(
            "ಎರಡು ಕೆಜಿ ಅಕ್ಕಿ" to MeasureUnit.KILOGRAM,
            "ಎರಡು keji akki" to MeasureUnit.KILOGRAM,
            "ಎರಡು ಗ್ರಾಂ ಸಕ್ಕರೆ" to MeasureUnit.GRAM,
            "ಎರಡು gramu sakkare" to MeasureUnit.GRAM,
            "ಒಂದು paketu tea" to MeasureUnit.PACKET,
            "ಒಂದು litru oil" to MeasureUnit.LITRE,
            "दो केजी चावल" to MeasureUnit.KILOGRAM,
        )
        cases.forEach { (spoken, expectedUnit) ->
            val command = VoiceBillingCommandParser.parse(spoken) as VoiceBillingCommand.AddItem
            assertEquals(expectedUnit, command.unit)
            assertEquals(spoken, command.transcript)
            assertTrue(command.name.isNotBlank())
        }
    }

    @Test fun quantityAndUnitAreRecognizedBeforeOrAfterTheItemName() {
        val quantityFirst = VoiceBillingCommandParser.parse("5 kilo akki") as VoiceBillingCommand.AddItem
        val itemFirst = VoiceBillingCommandParser.parse("akki 5 kilo") as VoiceBillingCommand.AddItem

        listOf(quantityFirst, itemFirst).forEach { command ->
            assertEquals("akki", command.name)
            assertEquals(5L, command.quantity)
            assertEquals(MeasureUnit.KILOGRAM, command.unit)
            assertNull(command.unitPricePaise)
            assertNull(command.lineTotalPaise)
        }
    }

    @Test fun unitAliasMustBeAWholeTokenAndMustNotRewriteProductNames() {
        val kejiwali = VoiceBillingCommandParser.parse("one packet kejiwali") as VoiceBillingCommand.AddItem
        assertEquals("kejiwali", kejiwali.name)
        val gramophone = VoiceBillingCommandParser.parse("one packet Gramophone") as VoiceBillingCommand.AddItem
        assertEquals("Gramophone", gramophone.name)
        assertEquals(MeasureUnit.PACKET, gramophone.unit)
    }

    @Test fun correctingRecognizedItemNamePreservesVerifiedQuantityUnitPriceAndRawTranscript() {
        val rateCommand = VoiceBillingCommandParser.parse("two kg sugarr rate fifty five") as VoiceBillingCommand.AddItem
        val correctedRate = correctRecognizedItemName(rateCommand, "Sugar")
        assertEquals("Sugar", correctedRate.name)
        assertEquals(2L, correctedRate.quantity)
        assertEquals(MeasureUnit.KILOGRAM, correctedRate.unit)
        assertEquals(5_500L, correctedRate.unitPricePaise)
        assertNull(correctedRate.lineTotalPaise)
        assertEquals(rateCommand.transcript, correctedRate.transcript)

        val totalCommand = VoiceBillingCommandParser.parse("two kg sugr total 110") as VoiceBillingCommand.AddItem
        val correctedTotal = correctRecognizedItemName(totalCommand, "Sugar")
        assertEquals(2L, correctedTotal.quantity)
        assertEquals(MeasureUnit.KILOGRAM, correctedTotal.unit)
        assertNull(correctedTotal.unitPricePaise)
        assertEquals(11_000L, correctedTotal.lineTotalPaise)
        assertEquals(totalCommand.transcript, correctedTotal.transcript)
        assertTrue(runCatching { correctRecognizedItemName(totalCommand, "  ") }.isFailure)
    }

    @Test fun romanKannadaReviewedTextParsesWithoutClaimingKannadaAsr() {
        val command = VoiceBillingCommandParser.parse("eradu kilo akki kodi") as VoiceBillingCommand.AddItem

        assertEquals("akki", command.name)
        assertEquals(2L, command.quantity)
        assertEquals(MeasureUnit.KILOGRAM, command.unit)
    }

    @Test fun kannadaQuantityAndUnitProduceUnpricedFreeTextItem() {
        val command = VoiceBillingCommandParser.parse("ಎರಡು ಕಿಲೋ ಅಕ್ಕಿ ಕೊಡಿ") as VoiceBillingCommand.AddItem
        val bill = applyConfirmedVoiceCommand(Bill(), command)

        assertEquals("ಅಕ್ಕಿ", bill.lines.single().name)
        assertEquals(2L, bill.lines.single().quantity)
        assertEquals(MeasureUnit.KILOGRAM, bill.lines.single().unit)
        assertEquals(PriceStatus.PRICE_REQUIRED, bill.lines.single().priceStatus)
        assertNull(bill.payablePaise)
    }

    @Test fun separateKannadaUtterancesCreateIndependentUnpricedRows() {
        val first = VoiceBillingCommandParser.parse("ಒಂದು ಕಿಲೋ ಅಕ್ಕಿ") as VoiceBillingCommand.AddItem
        val second = VoiceBillingCommandParser.parse("ಎರಡು ಪ್ಯಾಕೆಟ್ ಚಹಾ") as VoiceBillingCommand.AddItem
        val bill = applyConfirmedVoiceCommand(applyConfirmedVoiceCommand(Bill(), first), second)

        assertEquals(2, bill.lines.size)
        assertEquals("ಅಕ್ಕಿ", bill.lines[0].name)
        assertEquals(1L, bill.lines[0].quantity)
        assertEquals("ಚಹಾ", bill.lines[1].name)
        assertEquals(2L, bill.lines[1].quantity)
        assertTrue(bill.lines.all { it.priceStatus == PriceStatus.PRICE_REQUIRED })
        assertNull(bill.payablePaise)
    }

    @Test fun compoundHindiAndKannadaQuantitiesFlowIntoBillingParser() {
        val hindi = VoiceBillingCommandParser.parse("do sau bais kilo chawal") as VoiceBillingCommand.AddItem
        val kannada = VoiceBillingCommandParser.parse("munnoora nalavatthu gram sakkare") as VoiceBillingCommand.AddItem
        val nativeHindi = VoiceBillingCommandParser.parse("एक सौ आठ किलो चावल") as VoiceBillingCommand.AddItem
        assertEquals(222L, hindi.quantity)
        assertEquals(340L, kannada.quantity)
        assertEquals(108L, nativeHindi.quantity)
        assertEquals("chawal", hindi.name)
        assertEquals("sakkare", kannada.name)
    }

    @Test fun completeRateAndDirectLineTotalAreKeptAsSeparatePriceBases() {
        val rate = VoiceBillingCommandParser.parse("Sugar 2 kg rate fifty five") as VoiceBillingCommand.AddItem
        val total = VoiceBillingCommandParser.parse("Sugar 2 kg total 110") as VoiceBillingCommand.AddItem
        val nativeRate = VoiceBillingCommandParser.parse("सक्कर 2 किलो 55 रुपये") as VoiceBillingCommand.AddItem
        assertEquals("Sugar", rate.name)
        assertEquals(2L, rate.quantity)
        assertEquals(5_500L, rate.unitPricePaise)
        assertEquals(5_500L, nativeRate.unitPricePaise)
        assertEquals("Sugar", total.name)
        assertNull(total.unitPricePaise)
        assertEquals(11_000L, total.lineTotalPaise)
        val line = applyConfirmedVoiceCommand(Bill(), total).lines.single()
        assertEquals(PriceBasis.LINE_TOTAL, line.priceBasis)
        assertEquals(11_000L, line.amountPaise)
    }

    @Test fun voiceParsesOnlyExplicitPerKilogramAndPerLitreRateBases() {
        val kg = VoiceBillingCommandParser.parse("sugar 500 gram rate 80 per kg") as VoiceBillingCommand.AddItem
        val litre = VoiceBillingCommandParser.parse("oil 500 ml rate 80 per litre") as VoiceBillingCommand.AddItem
        val default = VoiceBillingCommandParser.parse("oil 500 ml rate 80") as VoiceBillingCommand.AddItem
        assertEquals("sugar", kg.name)
        assertEquals(RateUnitBasis.PER_KILOGRAM, kg.rateUnitBasis)
        assertEquals(4_000L, applyConfirmedVoiceCommand(Bill(), kg).lines.single().amountPaise)
        assertEquals("oil", litre.name)
        assertEquals(RateUnitBasis.PER_LITRE, litre.rateUnitBasis)
        assertEquals(4_000L, applyConfirmedVoiceCommand(Bill(), litre).lines.single().amountPaise)
        assertEquals(RateUnitBasis.PER_SELECTED_UNIT, default.rateUnitBasis)
        assertEquals(4_000_000L, applyConfirmedVoiceCommand(Bill(), default).lines.single().amountPaise)
    }

    @Test fun voiceDoesNotCombineLineTotalWithPerUnitRateBasis() {
        assertTrue(VoiceBillingCommandParser.parse("sugar 500 gram total 40 per kg") is VoiceBillingCommand.Clarify)
    }

    @Test fun voiceRateBasisRejectsIncompatibleUnitsAndSupportsRegionalWeightSpeech() {
        assertTrue(VoiceBillingCommandParser.parse("sugar 500 gram rate 80 per litre") is VoiceBillingCommand.Clarify)
        val kannada = VoiceBillingCommandParser.parse("ಅಕ್ಕಿ ಅರ್ಧ ಕಿಲೋ rate 80 per kg") as VoiceBillingCommand.AddItem
        assertEquals(RateUnitBasis.PER_KILOGRAM, kannada.rateUnitBasis)
        assertEquals(4_000L, applyConfirmedVoiceCommand(Bill(), kannada).lines.single().amountPaise)
    }

    @Test fun indivisibleDirectTotalRemainsExactWithoutDerivingARate() {
        val command = VoiceBillingCommandParser.parse("Sugar 3 kg total 100") as VoiceBillingCommand.AddItem
        assertNull(command.unitPricePaise)
        assertEquals(10_000L, command.lineTotalPaise)
        val confirmed = applyConfirmedVoiceCommand(Bill(), command).lines.single()
        assertEquals(PriceBasis.LINE_TOTAL, confirmed.priceBasis)
        assertEquals(10_000L, confirmed.amountPaise)
        assertEquals(PriceStatus.CONFIRMED, confirmed.priceStatus)
    }

    @Test fun numericProductNameSurvivesKannadaQuantityAndUnitParsing() {
        val command = VoiceBillingCommandParser.parse("ಒಂದು ಪ್ಯಾಕೆಟ್ 3 Roses ಕೊಡಿ") as VoiceBillingCommand.AddItem

        assertEquals("3 Roses", command.name)
        assertEquals(1L, command.quantity)
        assertEquals(MeasureUnit.PACKET, command.unit)
    }

    @Test fun supportedHindiKannadaTextMixParsesWithoutInventingValues() {
        val command = VoiceBillingCommandParser.parse("दो packet साबुन ಕೊಡಿ") as VoiceBillingCommand.AddItem

        assertEquals("साबुन", command.name)
        assertEquals(2L, command.quantity)
        assertEquals(MeasureUnit.PACKET, command.unit)
    }

    @Test fun regionalMixedPhrasesStripOnlyExplicitItemQuantityAndUnitTokens() {
        val kannadaEnglish = VoiceBillingCommandParser.parse("ಒಂದು Sugar 2 kg ಹಾಕು") as VoiceBillingCommand.AddItem
        val englishQuantity = VoiceBillingCommandParser.parse("ಅಕ್ಕಿ five kg") as VoiceBillingCommand.AddItem
        val hindiEnglish = VoiceBillingCommandParser.parse("एक Sugar दो किलो") as VoiceBillingCommand.AddItem
        val repeatedItem = VoiceBillingCommandParser.parse("ಇನ್ನೊಂದು oil one litre") as VoiceBillingCommand.AddItem

        assertEquals("Sugar", kannadaEnglish.name)
        assertEquals(2L, kannadaEnglish.quantity)
        assertEquals("ಅಕ್ಕಿ", englishQuantity.name)
        assertEquals(5L, englishQuantity.quantity)
        assertEquals("Sugar", hindiEnglish.name)
        assertEquals(2L, hindiEnglish.quantity)
        assertEquals("oil", repeatedItem.name)
        assertEquals(1L, repeatedItem.quantity)
    }

    @Test fun numberWordInsideProductNameIsPreserved() {
        val command = VoiceBillingCommandParser.parse("1 packet दो साबुन") as VoiceBillingCommand.AddItem
        assertEquals("दो साबुन", command.name)
    }

    @Test fun voiceCorrectionKeepsRowIdentityAndRequiresPriceAgain() {
        val original = BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM).confirmPrice(12_000)
        val bill = Bill().add(original)
        val command = VoiceBillingCommand.AddItem("Basmati Rice", 2, MeasureUnit.KILOGRAM, "two kg Basmati Rice")
        val corrected = replaceLineFromVoice(bill, original.lineId, command)
        assertEquals(1, corrected.lines.size)
        assertEquals(original.lineId, corrected.lines.single().lineId)
        assertEquals("Basmati Rice", corrected.lines.single().name)
        assertEquals(2L, corrected.lines.single().quantity)
        assertNull(corrected.lines.single().unitPricePaise)
        assertEquals(PriceStatus.PRICE_REQUIRED, corrected.lines.single().priceStatus)
        assertNull(corrected.payablePaise)
    }

    @Test fun hindiQuantityAndUnitProduceFreeTextAddCommand() {
        val command = VoiceBillingCommandParser.parse("दो किलो चीनी डालो") as VoiceBillingCommand.AddItem

        assertEquals("चीनी", command.name)
        assertEquals(2L, command.quantity)
        assertEquals(MeasureUnit.KILOGRAM, command.unit)
    }

    @Test fun dozenAndQualifierRemainInTheFreeTextItemDescription() {
        val command = VoiceBillingCommandParser.parse("Rin 1 dozen small") as VoiceBillingCommand.AddItem
        assertEquals("Rin small", command.name)
        assertEquals(1L, command.quantity)
        assertEquals(MeasureUnit.DOZEN, command.unit)
    }

    @Test fun likelyHindiAsrConfusionIsNotSilentlyUsedAsAQuantity() {
        assertTrue(VoiceBillingCommandParser.parse("है किलो चावल") is VoiceBillingCommand.Clarify)
    }

    @Test fun numericProductNamesArePreserved() {
        listOf("7up", "5 Star", "3 Roses", "10 Minute").forEach { name ->
            val command = VoiceBillingCommandParser.parse("1 packet $name") as VoiceBillingCommand.AddItem
            assertEquals(name, command.name)
            assertEquals(1L, command.quantity)
        }
    }

    @Test fun onlyQuantityTokenIsRemovedFromProductName() {
        val command = VoiceBillingCommandParser.parse("5 Star 1 packet") as VoiceBillingCommand.AddItem
        assertEquals("5 Star", command.name)
    }

    @Test fun wholeWordRegexHandlesDevanagariKannadaAndLatinText() {
        val hindi = VoiceBillingCommandParser.parse("दो किलो चीनी डालो") as VoiceBillingCommand.AddItem
        val kannada = VoiceBillingCommandParser.parse("ಎರಡು ಕಿಲೋ ಅಕ್ಕಿ ಕೊಡಿ") as VoiceBillingCommand.AddItem
        val english = VoiceBillingCommandParser.parse("Give five packets of Tea") as VoiceBillingCommand.AddItem

        assertEquals("चीनी", hindi.name)
        assertEquals("ಅಕ್ಕಿ", kannada.name)
        assertEquals(2L, kannada.quantity)
        assertEquals("Tea", english.name)
        assertEquals(5L, english.quantity)
    }

    @Test fun englishPacketAndOilPhrasesAreUnderstood() {
        val tea = VoiceBillingCommandParser.parse("Give five packets of Tea") as VoiceBillingCommand.AddItem
        val oil = VoiceBillingCommandParser.parse("One litre of Oil") as VoiceBillingCommand.AddItem

        assertEquals("Tea", tea.name)
        assertEquals(5L, tea.quantity)
        assertEquals(MeasureUnit.PACKET, tea.unit)
        assertEquals("Oil", oil.name)
        assertEquals(1L, oil.quantity)
        assertEquals(MeasureUnit.LITRE, oil.unit)
    }

    @Test fun hindiDigitsAndMixedWordsAreParsedWithoutPrice() {
        val command = VoiceBillingCommandParser.parse("Add ३ packet Dhoop") as VoiceBillingCommand.AddItem
        val bill = applyConfirmedVoiceCommand(Bill(), command)

        assertEquals("Dhoop", bill.lines.single().name)
        assertEquals(command.transcript, bill.lines.single().originalSpokenText)
        assertEquals(3L, bill.lines.single().quantity)
        assertEquals(PriceStatus.PRICE_REQUIRED, bill.lines.single().priceStatus)
        assertNull(bill.payablePaise)
    }

    @Test fun previousItemActionsRequireReviewAndResolveTheLatestLine() {
        val change = VoiceBillingCommandParser.parse("Change the previous item's quantity to three")
        assertEquals(VoiceBillingCommand.SetPreviousQuantity(3), change)

        val first = BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM)
        val second = BillLine(name = "Tea", quantity = 2, unit = MeasureUnit.PACKET)
        val bill = Bill().add(first).add(second)
        val preview = previewVoiceCommand(bill, change)
        assertTrue(preview.summary.contains("Tea"))
        val changed = applyConfirmedVoiceCommand(bill, change)
        assertEquals(1L, changed.lines.first().quantity)
        assertEquals(3L, changed.lines.last().quantity)

        val removed = applyConfirmedVoiceCommand(bill, VoiceBillingCommandParser.parse("Remove the previous item"))
        assertEquals("Tea", removed.removedLines.single().name)
        val restored = applyConfirmedVoiceCommand(removed, VoiceBillingCommandParser.parse("Restore the previous item"))
        assertEquals(listOf("Rice", "Tea"), restored.lines.map { it.name })
    }

    @Test fun hindinaMeansPreviousAndAmbiguousReferenceDoesNotExecute() {
        assertEquals(
            VoiceBillingCommand.SetPreviousQuantity(3),
            VoiceBillingCommandParser.parse("hindina item quantity three"),
        )
        assertTrue(VoiceBillingCommandParser.parse("mundina item") is VoiceBillingCommand.Clarify)
        assertTrue(VoiceBillingCommandParser.parse("previous item") is VoiceBillingCommand.Clarify)
        assertTrue(previewVoiceCommand(Bill(), VoiceBillingCommand.RemovePrevious).command is VoiceBillingCommand.Clarify)
        assertEquals(
            VoiceBillingCommand.SetPreviousQuantity(3),
            VoiceBillingCommandParser.parse("ಹಿಂದಿನ item ಪ್ರಮಾಣ ೩"),
        )
    }

    @Test fun unknownItemTextRemainsFreeTextAndUnstatedUnitNeedsClarification() {
        val command = VoiceBillingCommandParser.parse("add two packets of Kallu") as VoiceBillingCommand.AddItem
        val bill = applyConfirmedVoiceCommand(Bill(), command)

        assertEquals("Kallu", bill.lines.single().name)
        assertNull(bill.lines.single().unitPricePaise)
        assertFalse(bill.hasRequiredPrices)
        assertTrue(VoiceBillingCommandParser.parse("add two sugar") is VoiceBillingCommand.Clarify)
    }

    @Test fun editedTranscriptIsParsedAgainRatherThanApplyingStaleInterpretation() {
        val first = VoiceBillingCommandParser.parse("add two kg sugar")
        val edited = VoiceBillingCommandParser.parse("add five kg sugar")

        assertEquals(2L, (first as VoiceBillingCommand.AddItem).quantity)
        assertEquals(5L, (edited as VoiceBillingCommand.AddItem).quantity)
    }

    @Test fun fractionalQuantitiesAskForClarificationInsteadOfBecomingWholeNumbers() {
        assertTrue(VoiceBillingCommandParser.parse("1.5 kg rice") is VoiceBillingCommand.Clarify)
        assertTrue(VoiceBillingCommandParser.parse("डेढ़ किलो चावल") is VoiceBillingCommand.Clarify)
        val localHalfKilo = VoiceBillingCommandParser.parse("ಅರ್ಧ ಕಿಲೋ ಅಕ್ಕಿ") as VoiceBillingCommand.AddItem
        assertEquals("ಅಕ್ಕಿ", localHalfKilo.name)
        assertEquals(500L, localHalfKilo.quantity)
        assertEquals(MeasureUnit.GRAM, localHalfKilo.unit)
    }

    @Test fun previousItemRateAndLineTotalCommandsRequireReviewAndPreserveRowIdentity() {
        val rateCommand = VoiceBillingCommandParser.parse("previous item rate 55")
        val totalCommand = VoiceBillingCommandParser.parse("ಹಿಂದಿನ item ಒಟ್ಟು 110")
        assertEquals(VoiceBillingCommand.SetPreviousRate(5_500L), rateCommand)
        assertEquals(VoiceBillingCommand.SetPreviousLineTotal(11_000L), totalCommand)

        val original = BillLine(name = "Rice", quantity = 2, unit = MeasureUnit.KILOGRAM)
        val bill = Bill().add(original)
        val ratePreview = previewVoiceCommand(bill, rateCommand)
        assertTrue(ratePreview.summary.contains("Rice"))
        assertTrue(ratePreview.summary.contains("55.00"))

        val priced = applyConfirmedVoiceCommand(bill, rateCommand)
        assertEquals(original.lineId, priced.lines.single().lineId)
        assertEquals(5_500L, priced.lines.single().unitPricePaise)
        assertEquals(11_000L, priced.lines.single().amountPaise)
        assertEquals(PriceBasis.UNIT_RATE, priced.lines.single().priceBasis)

        val totalBill = applyConfirmedVoiceCommand(bill, totalCommand)
        assertEquals(original.lineId, totalBill.lines.single().lineId)
        assertNull(totalBill.lines.single().unitPricePaise)
        assertEquals(11_000L, totalBill.lines.single().lineTotalPaise)
        assertEquals(PriceBasis.LINE_TOTAL, totalBill.lines.single().priceBasis)
        assertEquals(11_000L, totalBill.lines.single().amountPaise)
    }

    @Test fun spokenRateBasisCorrectionPreservesTargetRowQuantityAndUsesExplicitBasis() {
        val rice = BillLine(name = "Rice", quantity = 500, unit = MeasureUnit.GRAM, rateUnitBasis = RateUnitBasis.PER_SELECTED_UNIT)
        val tea = BillLine(name = "Tea", quantity = 2, unit = MeasureUnit.PACKET)
        val bill = Bill().add(rice).add(tea)

        val perKg = VoiceBillingCommandParser.parse("previous item rate 80 per kg")
        assertEquals(VoiceBillingCommand.SetPreviousRate(8_000L, VoiceItemReference.PREVIOUS, RateUnitBasis.PER_KILOGRAM), perKg)
        val preview = previewVoiceCommand(bill, perKg, tea.lineId)
        assertEquals(rice.lineId, preview.targetLineId)
        assertTrue(preview.summary.contains("/kg"))
        val updated = applyConfirmedVoiceCommand(bill, perKg, tea.lineId, preview.targetLineId)
        assertEquals(rice.lineId, updated.lines.first().lineId)
        assertEquals(500L, updated.lines.first().quantity)
        assertEquals(MeasureUnit.GRAM, updated.lines.first().unit)
        assertEquals(RateUnitBasis.PER_KILOGRAM, updated.lines.first().rateUnitBasis)
        assertEquals(4_000L, updated.lines.first().amountPaise)
        assertEquals(2L, updated.lines.last().quantity)
    }

    @Test fun spokenPerLitreCorrectionAndUnspokenBasisPreservationWorkForExistingRows() {
        val oil = BillLine(name = "Oil", quantity = 500, unit = MeasureUnit.MILLILITRE)
        val bill = Bill().add(oil)
        val perLitre = VoiceBillingCommandParser.parse("previous item rate 80 per litre")
        assertEquals(VoiceBillingCommand.SetPreviousRate(8_000L, VoiceItemReference.PREVIOUS, RateUnitBasis.PER_LITRE), perLitre)
        val updated = applyConfirmedVoiceCommand(bill, perLitre)
        assertEquals(oil.lineId, updated.lines.single().lineId)
        assertEquals(500L, updated.lines.single().quantity)
        assertEquals(RateUnitBasis.PER_LITRE, updated.lines.single().rateUnitBasis)
        assertEquals(4_000L, updated.lines.single().amountPaise)

        val preserve = VoiceBillingCommandParser.parse("previous item rate 90")
        assertEquals(null, (preserve as VoiceBillingCommand.SetPreviousRate).rateUnitBasis)
        val preserved = applyConfirmedVoiceCommand(updated, preserve)
        assertEquals(RateUnitBasis.PER_LITRE, preserved.lines.single().rateUnitBasis)
        assertEquals(4_500L, preserved.lines.single().amountPaise)
    }

    @Test fun incompatibleSpokenRateBasisClarifiesAndCannotBeApplied() {
        val packet = BillLine(name = "Tea", quantity = 2, unit = MeasureUnit.PACKET)
        val bill = Bill().add(packet)
        val command = VoiceBillingCommandParser.parse("previous item rate 80 per kg")
        val preview = previewVoiceCommand(bill, command)
        assertTrue(preview.command is VoiceBillingCommand.Clarify)
        assertTrue(runCatching { applyConfirmedVoiceCommand(bill, command) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(VoiceBillingCommandParser.parse("previous item total 110 per kg") is VoiceBillingCommand.Clarify)
    }

    @Test fun previousItemPriceCommandClarifiesWhenAmountOrTargetIsMissing() {
        assertTrue(VoiceBillingCommandParser.parse("previous item rate") is VoiceBillingCommand.Clarify)
        val command = VoiceBillingCommand.SetPreviousRate(5_500L)
        val preview = previewVoiceCommand(Bill(), command)
        assertTrue(preview.command is VoiceBillingCommand.Clarify)
        assertTrue(preview.summary.contains("no active previous item"))
    }

    @Test fun previousItemUnitChangeIsExplicitAndPreservesConfirmedRateAndIdentity() {
        val command = VoiceBillingCommandParser.parse("change previous item unit to packet")
        assertEquals(VoiceBillingCommand.SetPreviousUnit(MeasureUnit.PACKET), command)

        val original = BillLine(name = "Tea", quantity = 2, unit = MeasureUnit.KILOGRAM).confirmPrice(5_500L)
        val bill = Bill().add(original)
        val preview = previewVoiceCommand(bill, command)
        assertTrue(preview.summary.contains("Tea"))
        assertTrue(preview.summary.contains("kg"))
        assertTrue(preview.summary.contains("packet"))

        val changed = applyConfirmedVoiceCommand(bill, command)
        assertEquals(original.lineId, changed.lines.single().lineId)
        assertEquals(MeasureUnit.PACKET, changed.lines.single().unit)
        assertEquals(5_500L, changed.lines.single().unitPricePaise)
        assertEquals(11_000L, changed.lines.single().amountPaise)
    }

    @Test fun unitCorrectionConvertsMetricQuantityAndRateBasisWithoutChangingAmount() {
        val gramLine = BillLine(
            name = "Rice", quantity = 1000, unit = MeasureUnit.GRAM,
            rateUnitBasis = RateUnitBasis.PER_KILOGRAM,
        ).confirmPrice(8_000L)
        val gramBill = Bill().add(gramLine)
        val preview = previewVoiceCommand(gramBill, VoiceBillingCommand.SetPreviousUnit(MeasureUnit.KILOGRAM))
        assertTrue(preview.summary.contains("1000 g to 1 kg"))
        val toKilogram = applyConfirmedVoiceCommand(
            gramBill, VoiceBillingCommand.SetPreviousUnit(MeasureUnit.KILOGRAM),
            confirmedTargetLineId = preview.targetLineId,
        ).lines.single()
        assertEquals(gramLine.lineId, toKilogram.lineId)
        assertEquals(1L, toKilogram.quantity)
        assertEquals(MeasureUnit.KILOGRAM, toKilogram.unit)
        assertEquals(RateUnitBasis.PER_SELECTED_UNIT, toKilogram.rateUnitBasis)
        assertEquals(8_000L, toKilogram.unitPricePaise)
        assertEquals(8_000L, toKilogram.amountPaise)

        val mlLine = BillLine(
            name = "Oil", quantity = 1000, unit = MeasureUnit.MILLILITRE,
            rateUnitBasis = RateUnitBasis.PER_LITRE,
        ).confirmPrice(8_000L)
        val toLitre = applyConfirmedVoiceCommand(
            Bill().add(mlLine), VoiceBillingCommand.SetPreviousUnit(MeasureUnit.LITRE),
        ).lines.single()
        assertEquals(mlLine.lineId, toLitre.lineId)
        assertEquals(1L, toLitre.quantity)
        assertEquals(RateUnitBasis.PER_SELECTED_UNIT, toLitre.rateUnitBasis)
        assertEquals(8_000L, toLitre.amountPaise)
    }

    @Test fun fractionalMetricUnitCorrectionRequiresClarification() {
        val halfKilo = BillLine(
            name = "Rice", quantity = 500, unit = MeasureUnit.GRAM,
            rateUnitBasis = RateUnitBasis.PER_KILOGRAM,
        ).confirmPrice(8_000L)
        val bill = Bill().add(halfKilo)
        val preview = previewVoiceCommand(bill, VoiceBillingCommand.SetPreviousUnit(MeasureUnit.KILOGRAM))
        assertTrue(preview.command is VoiceBillingCommand.Clarify)
        assertTrue(runCatching {
            applyConfirmedVoiceCommand(bill, VoiceBillingCommand.SetPreviousUnit(MeasureUnit.KILOGRAM))
        }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(500L, bill.lines.single().quantity)
        assertEquals(MeasureUnit.GRAM, bill.lines.single().unit)
    }

    @Test fun previousItemUnitChangeClarifiesWhenUnitIsMissing() {
        assertTrue(VoiceBillingCommandParser.parse("change previous item unit") is VoiceBillingCommand.Clarify)
    }

    @Test fun relativeItemReferencesRecognizeNorthKarnatakaKannadaHindiAndEnglish() {
        assertEquals(VoiceItemReference.PREVIOUS, parseVoiceItemReference("hindina item"))
        assertEquals(VoiceItemReference.PREVIOUS, parseVoiceItemReference("ಹಿಂದಿನ item"))
        assertEquals(VoiceItemReference.NEXT, parseVoiceItemReference("mundina item"))
        assertEquals(VoiceItemReference.NEXT, parseVoiceItemReference("ಮುಂದಿನ item"))
        assertEquals(VoiceItemReference.THIS, parseVoiceItemReference("idu item"))
        assertEquals(VoiceItemReference.THIS, parseVoiceItemReference("ಈ item"))
        assertEquals(VoiceItemReference.THAT, parseVoiceItemReference("adu item"))
        assertEquals(VoiceItemReference.THAT, parseVoiceItemReference("ಆ item"))
        assertEquals(VoiceItemReference.THAT, parseVoiceItemReference("that item"))
        assertNull(parseVoiceItemReference("this previous item"))
        assertNull(parseVoiceItemReference("ordinary item"))
    }

    @Test fun relativeItemReferencesResolveOnlyWhenBillCursorMakesTargetUnambiguous() {
        val first = BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM)
        val second = BillLine(name = "Tea", quantity = 2, unit = MeasureUnit.PACKET)
        val third = BillLine(name = "Oil", quantity = 1, unit = MeasureUnit.LITRE)
        val bill = Bill().add(first).add(second).add(third)

        assertEquals(second.lineId, resolveVoiceItemReference(bill, VoiceItemReference.PREVIOUS, third.lineId)?.lineId)
        assertEquals(third.lineId, resolveVoiceItemReference(bill, VoiceItemReference.NEXT, second.lineId)?.lineId)
        assertEquals(second.lineId, resolveVoiceItemReference(bill, VoiceItemReference.THIS, second.lineId)?.lineId)
        assertNull(resolveVoiceItemReference(bill, VoiceItemReference.PREVIOUS, first.lineId))
        assertNull(resolveVoiceItemReference(bill, VoiceItemReference.NEXT, third.lineId))
        assertNull(resolveVoiceItemReference(bill, VoiceItemReference.THIS, null))
        assertNull(resolveVoiceItemReference(bill, VoiceItemReference.THAT, second.lineId))

        val twoLineBill = Bill().add(first).add(second)
        assertEquals(first.lineId, resolveVoiceItemReference(twoLineBill, VoiceItemReference.THAT, second.lineId)?.lineId)
        assertEquals(third.lineId, resolveVoiceItemReference(bill, VoiceItemReference.PREVIOUS, null)?.lineId)
    }

    @Test fun correctionConfirmationUsesExactPreviewedRowAndRejectsStaleTarget() {
        val rice = BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM)
        val tea = BillLine(name = "Tea", quantity = 2, unit = MeasureUnit.PACKET)
        val oil = BillLine(name = "Oil", quantity = 1, unit = MeasureUnit.LITRE)
        val bill = Bill().add(rice).add(tea).add(oil)
        val command = VoiceBillingCommandParser.parse("next item quantity three")
        val preview = previewVoiceCommand(bill, command, tea.lineId)

        assertEquals(oil.lineId, preview.targetLineId)
        val changedSelection = applyConfirmedVoiceCommand(bill, command, rice.lineId, preview.targetLineId)
        assertEquals(3L, changedSelection.lines.last().quantity)
        assertEquals(1L, changedSelection.lines.first().quantity)

        val billAfterTargetRemoved = bill.remove(oil.lineId)
        val failure = runCatching {
            applyConfirmedVoiceCommand(billAfterTargetRemoved, command, tea.lineId, preview.targetLineId)
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertEquals(2L, billAfterTargetRemoved.lines.last().quantity)
    }

    @Test fun nextThisAndThatCorrectionsParsePreviewAndApplyAgainstSelectedRows() {
        val first = BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM)
        val selected = BillLine(name = "Tea", quantity = 2, unit = MeasureUnit.PACKET)
        val third = BillLine(name = "Oil", quantity = 1, unit = MeasureUnit.LITRE)
        val bill = Bill().add(first).add(selected).add(third)

        val nextQuantity = VoiceBillingCommandParser.parse("next item quantity three")
        assertEquals(VoiceBillingCommand.SetPreviousQuantity(3, VoiceItemReference.NEXT), nextQuantity)
        val nextPreview = previewVoiceCommand(bill, nextQuantity, selected.lineId)
        assertTrue(nextPreview.summary.contains("Oil"))
        val nextUpdated = applyConfirmedVoiceCommand(bill, nextQuantity, selected.lineId)
        assertEquals(3L, nextUpdated.lines.last().quantity)
        assertEquals(2L, nextUpdated.lines[1].quantity)

        val thisUnit = VoiceBillingCommandParser.parse("this item unit kg")
        assertEquals(VoiceBillingCommand.SetPreviousUnit(MeasureUnit.KILOGRAM, VoiceItemReference.THIS), thisUnit)
        val thisUpdated = applyConfirmedVoiceCommand(bill, thisUnit, selected.lineId)
        assertEquals(MeasureUnit.KILOGRAM, thisUpdated.lines[1].unit)
        assertEquals(selected.lineId, thisUpdated.lines[1].lineId)

        val previousRate = VoiceBillingCommandParser.parse("previous item rate 55")
        assertEquals(VoiceBillingCommand.SetPreviousRate(5_500L), previousRate)
        val nextRate = VoiceBillingCommandParser.parse("next item rate 55")
        assertEquals(VoiceBillingCommand.SetPreviousRate(5_500L, VoiceItemReference.NEXT), nextRate)
        val priced = applyConfirmedVoiceCommand(bill, nextRate, selected.lineId)
        assertEquals(5_500L, priced.lines.last().unitPricePaise)
        assertEquals(PriceBasis.UNIT_RATE, priced.lines.last().priceBasis)

        val thatTotal = VoiceBillingCommandParser.parse("that item total 110")
        assertEquals(VoiceBillingCommand.SetPreviousLineTotal(11_000L, VoiceItemReference.THAT), thatTotal)
        val twoRows = Bill().add(first).add(selected)
        val thatPreview = previewVoiceCommand(twoRows, thatTotal, selected.lineId)
        assertTrue(thatPreview.summary.contains("Rice"))
        val totalUpdated = applyConfirmedVoiceCommand(twoRows, thatTotal, selected.lineId)
        assertEquals(PriceBasis.LINE_TOTAL, totalUpdated.lines.first().priceBasis)
        assertEquals(11_000L, totalUpdated.lines.first().lineTotalPaise)

        val ambiguousThat = previewVoiceCommand(bill, thatTotal, selected.lineId)
        assertTrue(ambiguousThat.command is VoiceBillingCommand.Clarify)
        assertTrue(previewVoiceCommand(bill, nextQuantity, third.lineId).command is VoiceBillingCommand.Clarify)
        assertTrue(previewVoiceCommand(bill, thisUnit, null).command is VoiceBillingCommand.Clarify)
    }

    @Test fun selectedBillRowDefinesPreviousItemForPreviewAndConfirmedExecution() {
        val first = BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM)
        val selected = BillLine(name = "Tea", quantity = 2, unit = MeasureUnit.PACKET)
        val bill = Bill().add(first).add(selected)
        val command = VoiceBillingCommand.SetPreviousQuantity(4)

        val preview = previewVoiceCommand(bill, command, selected.lineId)
        assertTrue(preview.summary.contains("Rice"))
        assertTrue(preview.summary.contains("from 1 to 4"))

        val updated = applyConfirmedVoiceCommand(bill, command, selected.lineId)
        assertEquals(4L, updated.lines.first().quantity)
        assertEquals(2L, updated.lines.last().quantity)
        assertEquals(first.lineId, updated.lines.first().lineId)
        assertEquals(selected.lineId, updated.lines.last().lineId)

        val boundary = previewVoiceCommand(bill, command, first.lineId)
        assertTrue(boundary.command is VoiceBillingCommand.Clarify)
    }
    @Test fun explicitMultiItemUtteranceRequiresEveryClauseToParseAndAppliesAsOneGroup() {
        val command = VoiceBillingCommandParser.parse("two kg rice and one packet tea")
        assertTrue(command is VoiceBillingCommand.AddItems)
        val grouped = command as VoiceBillingCommand.AddItems
        assertEquals(listOf("rice", "tea"), grouped.items.map { it.name })
        assertEquals(listOf(2L, 1L), grouped.items.map { it.quantity })
        val preview = previewVoiceCommand(Bill(), grouped)
        assertTrue(preview.summary.contains("all 2 items"))
        val bill = applyConfirmedVoiceCommand(Bill(), grouped)
        assertEquals(listOf("rice", "tea"), bill.lines.map { it.name })
        assertTrue(bill.lines.all { it.priceStatus == PriceStatus.PRICE_REQUIRED })
        assertNull(bill.payablePaise)
    }

    @Test fun malformedClauseRejectsEntireMultiItemUtteranceWithoutPartialBillChanges() {
        val command = VoiceBillingCommandParser.parse("two kg rice and some tea")
        assertTrue(command is VoiceBillingCommand.Clarify)
        val existing = Bill().add(BillLine(name = "Oil", quantity = 1, unit = MeasureUnit.LITRE))
        assertEquals(listOf("Oil"), existing.lines.map { it.name })
    }

    @Test fun punctuationAndNaturalSpokenConnectorsSeparateCompleteItemClauses() {
        val comma = VoiceBillingCommandParser.parse("two kg rice, one packet tea") as VoiceBillingCommand.AddItems
        assertEquals(listOf("rice", "tea"), comma.items.map { it.name })

        val hindi = VoiceBillingCommandParser.parse("दो किलो चावल और फिर एक पैकेट चाय") as VoiceBillingCommand.AddItems
        assertEquals(listOf("चावल", "चाय"), hindi.items.map { it.name })

        val kannada = VoiceBillingCommandParser.parse("ಎರಡು ಕಿಲೋ ಅಕ್ಕಿ ಮತ್ತು ಒಂದು ಪ್ಯಾಕೆಟ್ ಚಹಾ") as VoiceBillingCommand.AddItems
        assertEquals(listOf("ಅಕ್ಕಿ", "ಚಹಾ"), kannada.items.map { it.name })

        val then = VoiceBillingCommandParser.parse("one kg rice then two packets tea") as VoiceBillingCommand.AddItems
        assertEquals(listOf(1L, 2L), then.items.map { it.quantity })
    }

    @Test fun conjunctionInsideProductNameIsNotAcceptedAsPartialMultiItemGroup() {
        assertTrue(VoiceBillingCommandParser.parse("one packet salt and pepper") is VoiceBillingCommand.Clarify)
        assertTrue(VoiceBillingCommandParser.parse("one packet salt, pepper") is VoiceBillingCommand.Clarify)
    }

    @Test fun excessiveOrEmptyClausesNeverProducePartialMultiItemCommands() {
        assertTrue(VoiceBillingCommandParser.parse("one kg rice, two kg wheat, one packet tea, one litre oil, one piece soap, one packet salt") is VoiceBillingCommand.Clarify)
        assertTrue(VoiceBillingCommandParser.parse("one kg rice,, one packet tea") is VoiceBillingCommand.Clarify)
    }
    @Test fun unitOnlyRecoveryAcceptsExactRegionalAliasesAndRejectsProductNames() {
        assertEquals(MeasureUnit.KILOGRAM, VoiceBillingCommandParser.parseUnitOnly("kg"))
        assertEquals(MeasureUnit.KILOGRAM, VoiceBillingCommandParser.parseUnitOnly("keji"))
        assertEquals(MeasureUnit.KILOGRAM, VoiceBillingCommandParser.parseUnitOnly("ಕಿಲೋ"))
        assertEquals(MeasureUnit.KILOGRAM, VoiceBillingCommandParser.parseUnitOnly("केजी"))
        assertEquals(MeasureUnit.PACKET, VoiceBillingCommandParser.parseUnitOnly("ಪ್ಯಾಕೆಟ್ಟು"))
        assertEquals(MeasureUnit.LITRE, VoiceBillingCommandParser.parseUnitOnly("litru"))
        assertNull(VoiceBillingCommandParser.parseUnitOnly("Gramophone"))
        assertNull(VoiceBillingCommandParser.parseUnitOnly("kg rice"))
        assertNull(VoiceBillingCommandParser.parseUnitOnly("maybe kilo"))
    }

    @Test fun vijayapuraKannadaWeightExpressionsNormalizeToExactWholeGrams() {
        val cases = listOf(
            "ಅಕ್ಕಿ ಪಾವು ಕಿಲೋ" to 250L,
            "ಅಕ್ಕಿ ಅರ್ಧ ಕಿಲೋ" to 500L,
            "ಅಕ್ಕಿ ಒಂದೂವರೆ ಕೆಜಿ" to 1500L,
            "ಅಕ್ಕಿ ಒಂದು ಪಾವು" to 100L,
            "ಅಕ್ಕಿ ಅರ್ಧ ಪಾವು ಕಿಲೋ" to 125L,
            "akki pav kilo" to 250L,
            "akki ardha kilo" to 500L,
            "akki onduvare keji" to 1500L,
            "akki ond pav" to 100L,
            "akki ardha pavkilo" to 125L,
        )
        cases.forEach { (spoken, expectedGrams) ->
            val parsed = VoiceBillingCommandParser.parse(spoken)
            assertTrue("$spoken should parse as an item", parsed is VoiceBillingCommand.AddItem)
            parsed as VoiceBillingCommand.AddItem
            assertEquals(spoken, expectedGrams, parsed.quantity)
            assertEquals(MeasureUnit.GRAM, parsed.unit)
            assertTrue(parsed.name.isNotBlank())
            assertEquals(spoken, parsed.transcript)
        }
    }

    @Test fun regionalWeightExpressionKeepsPriceBasisExplicit() {
        val parsed = VoiceBillingCommandParser.parse("ಅಕ್ಕಿ ಅರ್ಧ ಕಿಲೋ total 80") as VoiceBillingCommand.AddItem
        assertEquals(500L, parsed.quantity)
        assertEquals(MeasureUnit.GRAM, parsed.unit)
        assertNull(parsed.unitPricePaise)
        assertEquals(8_000L, parsed.lineTotalPaise)
    }


    @Test fun explicitBillDiscountParsesAndNeverAliasesItemRateOrLineTotal() {
        assertEquals(VoiceBillingCommand.SetBillDiscount(550L), VoiceBillingCommandParser.parse("bill discount 5.50"))
        assertEquals(VoiceBillingCommand.SetBillDiscount(500L), VoiceBillingCommandParser.parse("discount on bill 5"))
        assertEquals(VoiceBillingCommand.SetBillDiscount(500L), VoiceBillingCommandParser.parse("बिल पर छूट 5"))
        assertEquals(VoiceBillingCommand.SetBillDiscount(500L), VoiceBillingCommandParser.parse("ಬಿಲ್ ರಿಯಾಯಿತಿ 5"))
        assertTrue(VoiceBillingCommandParser.parse("bill discount") is VoiceBillingCommand.Clarify)
        assertTrue(VoiceBillingCommandParser.parse("discount 5") is VoiceBillingCommand.Clarify)
        assertEquals(VoiceBillingCommand.SetPreviousLineTotal(11_000L), VoiceBillingCommandParser.parse("previous item total 110"))
        assertEquals(VoiceBillingCommand.SetPreviousRate(5_500L), VoiceBillingCommandParser.parse("previous item rate 55"))
    }

    @Test fun explicitBillAdjustmentSupportsSignedAmountsAndSeparateParsing() {
        assertEquals(VoiceBillingCommand.SetBillAdjustment(250L), VoiceBillingCommandParser.parse("bill adjustment 2.50"))
        assertEquals(VoiceBillingCommand.SetBillAdjustment(-500L), VoiceBillingCommandParser.parse("bill adjustment -5"))
        assertEquals(VoiceBillingCommand.SetBillAdjustment(-250L), VoiceBillingCommandParser.parse("ಬಿಲ್ ಹೊಂದಾಣಿಕೆ -2.50"))
        assertTrue(VoiceBillingCommandParser.parse("bill adjustment") is VoiceBillingCommand.Clarify)
        assertTrue(VoiceBillingCommandParser.parse("bill discount 5 and bill adjustment 2") is VoiceBillingCommand.Clarify)
    }

    @Test fun billDiscountPreviewAndConfirmationChangeOnlyBillDiscount() {
        val item = BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM).confirmPrice(10_000L)
        val bill = Bill().add(item)
        val command = VoiceBillingCommand.SetBillDiscount(1_000L)
        val preview = previewVoiceCommand(bill, command)
        assertTrue(preview.summary.contains("current payable ₹100.00"))
        assertTrue(preview.summary.contains("proposed payable ₹90.00"))
        val changed = applyConfirmedVoiceCommand(bill, command, confirmedTargetBillId = preview.targetBillId)
        assertEquals(1_000L, changed.discountPaise)
        assertEquals(0L, changed.adjustmentPaise)
        assertEquals(10_000L, changed.subtotalPaise)
        assertEquals(9_000L, changed.payablePaise)
        assertEquals(item.lineId, changed.lines.single().lineId)
        assertEquals(10_000L, changed.lines.single().unitPricePaise)
    }

    @Test fun billAdjustmentPreviewAndConfirmationDoNotRewriteItemPricing() {
        val item = BillLine(name = "Oil", quantity = 1, unit = MeasureUnit.LITRE).confirmPrice(10_000L)
        val bill = Bill().add(item).applyDiscount(500L)
        val command = VoiceBillingCommand.SetBillAdjustment(-250L)
        val preview = previewVoiceCommand(bill, command)
        assertTrue(preview.summary.contains("proposed payable ₹92.50"))
        val changed = applyConfirmedVoiceCommand(bill, command, confirmedTargetBillId = preview.targetBillId)
        assertEquals(500L, changed.discountPaise)
        assertEquals(-250L, changed.adjustmentPaise)
        assertEquals(9_250L, changed.payablePaise)
        assertEquals(10_000L, changed.lines.single().unitPricePaise)
        assertEquals(item.lineId, changed.lines.single().lineId)
    }

    @Test fun billLevelVoiceChangesRejectUnpricedRowsInvalidAmountsAndStalePreviews() {
        val unpriced = Bill().add(BillLine(name = "Tea", quantity = 1, unit = MeasureUnit.PACKET))
        assertTrue(previewVoiceCommand(unpriced, VoiceBillingCommand.SetBillDiscount(100L)).command is VoiceBillingCommand.Clarify)
        assertTrue(previewVoiceCommand(unpriced, VoiceBillingCommand.SetBillAdjustment(100L)).command is VoiceBillingCommand.Clarify)

        val item = BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM).confirmPrice(10_000L)
        val bill = Bill().add(item)
        assertTrue(previewVoiceCommand(bill, VoiceBillingCommand.SetBillDiscount(10_001L)).command is VoiceBillingCommand.Clarify)
        assertTrue(previewVoiceCommand(bill, VoiceBillingCommand.SetBillAdjustment(-10_001L)).command is VoiceBillingCommand.Clarify)

        val command = VoiceBillingCommand.SetBillDiscount(500L)
        val preview = previewVoiceCommand(bill, command)
        val changedAfterPreview = bill.replace(item.copy(quantity = 2))
        assertTrue(runCatching {
            applyConfirmedVoiceCommand(changedAfterPreview, command, confirmedTargetBillId = preview.targetBillId)
        }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(0L, changedAfterPreview.discountPaise)
        assertEquals(2L, changedAfterPreview.lines.single().quantity)
    }

    @Test fun balanceCollectionVoiceCommandCannotMutateTheActiveBillDirectly() {
        val bill = Bill().add(BillLine(name = "Rice", quantity = 1, unit = MeasureUnit.KILOGRAM).confirmPrice(5_000L))
        val command = VoiceBillingCommand.RecordBalancePayment(
            2_000L,
            com.svanamsofts.kiranichiti.billing.PaymentMode.UPI,
        )
        assertThrows(IllegalArgumentException::class.java) {
            applyConfirmedVoiceCommand(bill, command)
        }
        assertEquals(5_000L, bill.payablePaise)
        assertEquals(5_000L, bill.lines.single().unitPricePaise)
    }

    @Test fun balanceCollectionVoiceRequiresOneAmountAndOneExplicitReceivedMode() {
        assertEquals(
            VoiceBillingCommand.RecordBalancePayment(20_000L, com.svanamsofts.kiranichiti.billing.PaymentMode.UPI),
            VoiceBillingCommandParser.parse("received 200 rupees by UPI"),
        )
        assertEquals(
            VoiceBillingCommand.RecordBalancePayment(12_500L, com.svanamsofts.kiranichiti.billing.PaymentMode.CASH),
            VoiceBillingCommandParser.parse("₹125.00 cash received"),
        )
        assertEquals(
            VoiceBillingCommand.RecordBalancePayment(100_000L, com.svanamsofts.kiranichiti.billing.PaymentMode.UPI),
            VoiceBillingCommandParser.parse("received ₹1,000 by UPI"),
        )
        assertEquals(
            VoiceBillingCommand.RecordBalancePayment(20_000L, com.svanamsofts.kiranichiti.billing.PaymentMode.UPI),
            VoiceBillingCommandParser.parse("200 ರೂಪಾಯಿ UPI ಮೂಲಕ ಬಂದಿದೆ"),
        )
        assertEquals(
            VoiceBillingCommand.RecordBalancePayment(20_000L, com.svanamsofts.kiranichiti.billing.PaymentMode.CASH),
            VoiceBillingCommandParser.parse("ಎರಡು ನೂರು ರೂಪಾಯಿ ನಗದು ಬಂದಿದೆ"),
        )
        assertEquals(
            VoiceBillingCommand.RecordBalancePayment(15_000L, com.svanamsofts.kiranichiti.billing.PaymentMode.CASH),
            VoiceBillingCommandParser.parse("डेढ़ सौ रुपये नकद मिले"),
        )
        assertEquals(
            VoiceBillingCommand.RecordBalancePayment(25_000L, com.svanamsofts.kiranichiti.billing.PaymentMode.UPI),
            VoiceBillingCommandParser.parse("ढाई सौ रुपये UPI मिले"),
        )
        assertEquals(
            VoiceBillingCommand.RecordBalancePayment(120_000L, com.svanamsofts.kiranichiti.billing.PaymentMode.UPI),
            VoiceBillingCommandParser.parse("ondu savira eradu nooru UPI bandide"),
        )
        assertEquals(
            VoiceBillingCommand.RecordBalancePayment(20_000L, com.svanamsofts.kiranichiti.billing.PaymentMode.CASH),
            VoiceBillingCommandParser.parse("200 रुपये नकद मिले"),
        )
        assertTrue(VoiceBillingCommandParser.parse("received 200") is VoiceBillingCommand.Clarify)
        assertTrue(VoiceBillingCommandParser.parse("received cash") is VoiceBillingCommand.Clarify)
        assertTrue(VoiceBillingCommandParser.parse("received 200 cash by UPI") is VoiceBillingCommand.Clarify)
        assertTrue(VoiceBillingCommandParser.parse("received 0 cash") is VoiceBillingCommand.Clarify)
        assertTrue(VoiceBillingCommandParser.parse("received -200 cash") is VoiceBillingCommand.Clarify)
        assertTrue(VoiceBillingCommandParser.parse("received 200 cash and 300 UPI") is VoiceBillingCommand.Clarify)
    }

}
