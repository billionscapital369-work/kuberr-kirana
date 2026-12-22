package com.svanamsofts.kiranichiti.voice

import com.svanamsofts.kiranichiti.billing.Bill
import com.svanamsofts.kiranichiti.billing.BillLine
import com.svanamsofts.kiranichiti.billing.MeasureUnit
import com.svanamsofts.kiranichiti.billing.PaymentMode
import com.svanamsofts.kiranichiti.billing.PriceBasis
import com.svanamsofts.kiranichiti.billing.RateUnitBasis
import java.util.Locale

sealed interface VoiceBillingCommand {
    data class AddItem(
        val name: String,
        val quantity: Long,
        val unit: MeasureUnit,
        val transcript: String,
        val unitPricePaise: Long? = null,
        val lineTotalPaise: Long? = null,
        val rateUnitBasis: RateUnitBasis = RateUnitBasis.PER_SELECTED_UNIT,
    ) : VoiceBillingCommand
    data class AddItems(val items: List<AddItem>) : VoiceBillingCommand
    data class SetPreviousQuantity(val quantity: Long, val reference: VoiceItemReference = VoiceItemReference.PREVIOUS) : VoiceBillingCommand
    data class SetPreviousUnit(val unit: MeasureUnit, val reference: VoiceItemReference = VoiceItemReference.PREVIOUS) : VoiceBillingCommand
    data class SetPreviousRate(val ratePaise: Long, val reference: VoiceItemReference = VoiceItemReference.PREVIOUS, val rateUnitBasis: RateUnitBasis? = null) : VoiceBillingCommand
    data class SetPreviousLineTotal(val totalPaise: Long, val reference: VoiceItemReference = VoiceItemReference.PREVIOUS) : VoiceBillingCommand
    data class SetBillDiscount(val amountPaise: Long) : VoiceBillingCommand
    data class SetBillAdjustment(val amountPaise: Long) : VoiceBillingCommand
    data class RecordBalancePayment(val amountPaise: Long, val mode: PaymentMode) : VoiceBillingCommand
    data object RemovePrevious : VoiceBillingCommand
    data object RestorePrevious : VoiceBillingCommand
    data class Clarify(val message: String) : VoiceBillingCommand
}

/** Conservative parser for seller-reviewed text. It never supplies a price or an unstated unit. */
object VoiceBillingCommandParser {
    private val numberWords = mapOf(
        "एक" to 1L, "दो" to 2L, "तीन" to 3L, "चार" to 4L, "पांच" to 5L, "पाँच" to 5L,
        "छह" to 6L, "सात" to 7L, "आठ" to 8L, "नौ" to 9L, "दस" to 10L,
        "one" to 1L, "two" to 2L, "three" to 3L, "four" to 4L, "five" to 5L,
        "six" to 6L, "seven" to 7L, "eight" to 8L, "nine" to 9L, "ten" to 10L,
        "ಒಂದು" to 1L, "ಎರಡು" to 2L, "ಮೂರು" to 3L, "ನಾಲ್ಕು" to 4L, "ಐದು" to 5L,
        "ಆರು" to 6L, "ಏಳು" to 7L, "ಎಂಟು" to 8L, "ಒಂಬತ್ತು" to 9L, "ಹತ್ತು" to 10L,
        // Roman Kannada is accepted only as reviewed transcript text; this does
        // not imply that the bundled Hindi acoustic model recognizes it.
        "ondu" to 1L, "eradu" to 2L, "mooru" to 3L, "naalku" to 4L, "naalaku" to 4L,
        "aidu" to 5L, "aaru" to 6L, "elu" to 7L, "entu" to 8L, "ombattu" to 9L, "hattu" to 10L,
    )

    private val units = listOf(
        UnitWord(MeasureUnit.KILOGRAM, listOf("kilograms", "kilogram", "kilos", "kilo", "kgs", "kg", "केजी", "किलो", "किलोग्राम", "ಕಿಲೋ", "ಕಿಲೋಗ್ರಾಂ", "ಕೆಜಿ", "ಕೆ.ಜಿ.", "keji", "kilu")),
        UnitWord(MeasureUnit.GRAM, listOf("grams", "gram", "g", "ग्राम", "ಗ್ರಾಂ", "ಗ್ರಾಮ್", "gramu")),
        UnitWord(MeasureUnit.PACKET, listOf("packets", "packet", "पैकेट", "पैकेटों", "ಪ್ಯಾಕೆಟ್", "ಪ್ಯಾಕೆಟ್ಟು", "ಪ್ಯಾಕೆಟ್‌ಗಳು", "paketu")),
        UnitWord(MeasureUnit.LITRE, listOf("litres", "liters", "litre", "liter", "l", "लीटर", "ಲೀಟರ್", "ಲಿಟರ್", "ಲೀಟರು", "litru")),
        UnitWord(MeasureUnit.MILLILITRE, listOf("millilitres", "milliliters", "millilitre", "milliliter", "ml", "मिलीलीटर", "ಮಿಲಿಲೀಟರ್", "ಮಿಲಿಲೀಟರ್‌", "milliliteru")),
        UnitWord(MeasureUnit.PIECE, listOf("pieces", "piece", "pc", "नग", "ಪೀಸ್")),
        UnitWord(MeasureUnit.DOZEN, listOf("dozens", "dozen", "दर्जन", "ಡಜನ್")),
    ).sortedByDescending { word -> word.words.maxOf(String::length) }

    fun parse(transcript: String): VoiceBillingCommand {
        val clauses = splitExplicitItemClauses(transcript)
        if (clauses.size > 1) {
            val parsed = clauses.map { parseSingle(it) }
            if (parsed.all { it is VoiceBillingCommand.AddItem }) {
                return VoiceBillingCommand.AddItems(parsed.map { it as VoiceBillingCommand.AddItem })
            }
            return VoiceBillingCommand.Clarify("I could not verify every item in that sentence. Please say each item separately; nothing was added.")
        }
        return parseSingle(transcript)
    }

    /** Balance collection requires an explicit received cue, amount, and exactly one payment mode. */
    private fun parseBalancePaymentCommand(text: String): VoiceBillingCommand? {
        val receivedCue = Regex(
            "(?i)(?:\\breceived\\b|\\bcollected\\b|\\bgot\\b|\\bpayment\\s+(?:received|collected)\\b|मिले|मिला|मिली|प्राप्त|वसूल|ಬಂದಿದೆ|ಪಡೆದ|ಸ್ವೀಕರಿ|ವಸೂಲಿ|ಸಿಕ್ಕಿದೆ|bandide|sikkide|paded|vasooli)",
        )
        if (!receivedCue.containsMatchIn(text)) return null

        val modes = buildList {
            if (Regex("(?i)(?<![\\p{L}])upi(?![\\p{L}])").containsMatchIn(text)) add(PaymentMode.UPI)
            if (Regex("(?i)(?<![\\p{L}])cash(?![\\p{L}])|नकद|कैश|ನಗದು|ಕ್ಯಾಶ್|nagadu|nagadhu").containsMatchIn(text)) add(PaymentMode.CASH)
            if (Regex("(?i)(?<![\\p{L}])(?:card|other)(?![\\p{L}])|कार्ड|ಕಾರ್ಡ್|ಬ್ಯಾಂಕ್").containsMatchIn(text)) add(PaymentMode.OTHER)
        }.distinct()
        if (modes.size != 1) return VoiceBillingCommand.Clarify(
            "I heard a balance payment. Say exactly one method: cash, UPI, or card/other. Nothing was recorded.",
        )

        if (Regex("(?<![\\p{L}])-\\s*(?:₹\\s*)?\\d").containsMatchIn(text)) {
            return VoiceBillingCommand.Clarify("A received amount must be positive. Repeat the actual amount; nothing was recorded.")
        }
        // Accept plain rupees, paise decimals, and Indian comma grouping without
        // accidentally treating "1,000" as one rupee plus a discarded zero.
        val numericAmounts = Regex("(?<![\\p{L}\\d])(?:₹\\s*)?(\\d{1,3}(?:,\\d{2,3})*(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)(?![\\p{L}\\d])")
            .findAll(text).toList()
        val amountPaise = if (numericAmounts.size == 1) {
            runCatching {
                java.math.BigDecimal(numericAmounts.single().groupValues[1].replace(",", ""))
                    .movePointRight(2).setScale(0, java.math.RoundingMode.UNNECESSARY).longValueExact()
            }.getOrNull()
        } else if (numericAmounts.isEmpty()) {
            val numbers = findNumberMatches(text)
            if (numbers.size != 1) null else runCatching { Math.multiplyExact(numbers.single().value, 100L) }.getOrNull()
        } else null
        if (amountPaise == null || amountPaise <= 0L) return VoiceBillingCommand.Clarify(
            "I heard a balance payment but could not identify one positive amount. Say the amount in rupees. Nothing was recorded.",
        )
        return VoiceBillingCommand.RecordBalancePayment(amountPaise, modes.single())
    }

    /** Bill-level totals require explicit bill wording; bare amounts never change a bill total. */
    private fun parseBillTotalCommand(text: String): VoiceBillingCommand? {
        val discount = Regex("(?i)(?:\\bbill\\s+discount\\b|\\bdiscount\\s+(?:on|for)\\s+(?:the\\s+)?bill\\b|बिल\\s*(?:पर\\s*)?(?:छूट|डिस्काउंट)|ಬಿಲ್\\s*(?:ಮೇಲೆ\\s*)?(?:ರಿಯಾಯಿತಿ|ಡಿಸ್ಕೌಂಟ್))").find(text)
        val adjustment = Regex("(?i)(?:\\bbill\\s+adjustment\\b|\\badjustment\\s+(?:on|for)\\s+(?:the\\s+)?bill\\b|बिल\\s*(?:का\\s*)?समायोजन|बिल\\s*एडजस्टमेंट|ಬಿಲ್\\s*(?:ಹೊಂದಾಣಿಕೆ|ಅಡ್ಜಸ್ಟ್ಮೆಂಟ್))").find(text)
        if (discount == null && adjustment == null) return null
        if (discount != null && adjustment != null) return VoiceBillingCommand.Clarify("Say the bill discount or the bill adjustment separately; nothing changed.")
        val marker = discount ?: requireNotNull(adjustment)
        val amountText = text.substring(marker.range.last + 1).trim().removePrefix(":").trim().trimEnd('.', ',', ';')
        val amountMatch = Regex("^[₹]?\\s*(-?\\d+(?:[.,]\\d{1,2})?)$").find(amountText)
            ?: return VoiceBillingCommand.Clarify("I heard a bill-level change but could not identify its amount. Say the amount in rupees.")
        val amount = runCatching {
            java.math.BigDecimal(amountMatch.groupValues[1].replace(',', '.'))
                .movePointRight(2).setScale(0, java.math.RoundingMode.UNNECESSARY).longValueExact()
        }.getOrNull() ?: return VoiceBillingCommand.Clarify("That bill amount is invalid. Repeat it using rupees and up to two decimal places.")
        if (discount != null) {
            if (amount < 0) return VoiceBillingCommand.Clarify("A bill discount cannot be negative. Say a positive discount amount.")
            return VoiceBillingCommand.SetBillDiscount(amount)
        }
        return VoiceBillingCommand.SetBillAdjustment(amount)
    }

    private fun splitExplicitItemClauses(transcript: String): List<String> {
        // ASR punctuation and explicit spoken connectors are the only boundaries.
        // Never guess boundaries from numbers/units: those may belong to product names.
        val parts = transcript.trim()
            .split(Regex("(?i)\\s*(?:;|(?<!\\d),(?!\\d))\\s*|\\s+(?:and then|and|then|plus|और फिर|और|फिर|साथ में|ಮತ್ತು|ಆಮೇಲೆ|ಜೊತೆಗೆ|ಹಾಗೂ)\\s+"))
            .map { it.trim().trim(',', ';').trim() }
        if (parts.size == 1) return listOf(transcript)
        // Empty clauses and groups beyond the supported bound must fail closed.
        if (parts.size !in 2..5 || parts.any(String::isBlank)) return listOf("", transcript)
        return parts
    }

    private fun parseSingle(transcript: String): VoiceBillingCommand {
        val source = normalizeDigits(transcript).trim()
        val text = source.lowercase(Locale.ROOT)
        if (text.isBlank()) return VoiceBillingCommand.Clarify("I could not hear words. Retry or enter the item manually.")
        parseBalancePaymentCommand(text)?.let { return it }
        parseBillTotalCommand(text)?.let { return it }
        findKannadaWeightExpression(text)?.let { return parseKannadaWeightItem(source, transcript, it) }
        val fractionalQuantity = Regex("\\d+[.,]\\d+|(?<![\\p{L}])(डेढ़|ढाई|आधा|अर्धा|ಅರ್ಧ)(?![\\p{L}])")
        if (fractionalQuantity.containsMatchIn(text) && findUnit(text) != null) {
            return VoiceBillingCommand.Clarify("Fractional quantities are not supported yet. Edit the item manually or enter a whole quantity.")
        }

        val itemReference = parseVoiceItemReference(text)
        val refersToPrevious = itemReference == VoiceItemReference.PREVIOUS
        val refersToItem = itemReference != null
        val hasRemove = listOf("remove", "delete", "हटाओ", "हटा दो", "ತೆಗೆದು", "ತೆಗೆದುಹಾಕು").any(text::contains)
        val hasRestore = listOf("restore", "bring back", "वापस लाओ", "वापस जोड़ो", "ಮರಳಿ", "ಮತ್ತೆ ಸೇರಿಸು").any(text::contains)
        if (refersToPrevious && hasRemove) return VoiceBillingCommand.RemovePrevious
        if (refersToPrevious && hasRestore) return VoiceBillingCommand.RestorePrevious

        if (refersToItem && listOf("unit", "measure", "इकाई", "ಘಟಕ", "ಮಾಪನ").any(text::contains)) {
            val unit = findUnit(text)?.unit
                ?: return VoiceBillingCommand.Clarify("Which unit should I use for the referenced item?")
            return VoiceBillingCommand.SetPreviousUnit(unit, requireNotNull(itemReference))
        }

        if (refersToItem && listOf("rate", "price", "total", "amount", "दर", "ಬೆಲೆ", "ದರ", "ಒಟ್ಟು", "कुल").any(text::contains)) {
            val amount = findMarkedAmount(text)
                ?: return VoiceBillingCommand.Clarify("What amount should I set for the referenced item?")
            val paise = amount.paise
                ?: return VoiceBillingCommand.Clarify("I could not identify that amount. Please repeat the referenced item's rate or total.")
            val rateBasisMatch = findExplicitRateBasis(text)
            if (amount.isTotal && rateBasisMatch != null) return VoiceBillingCommand.Clarify("A line total and a per-unit rate basis are different. Say only the line total, or say a rate with its basis.")
            return if (amount.isTotal) VoiceBillingCommand.SetPreviousLineTotal(paise, requireNotNull(itemReference))
            else VoiceBillingCommand.SetPreviousRate(paise, requireNotNull(itemReference), rateBasisMatch?.basis)
        }

        val changeQuantity = refersToItem && listOf("quantity", "qty", "to ", "change", "set", "बदल", "मात्रा", "ಪ್ರಮಾಣ", "ಸಂಖ್ಯೆ").any(text::contains)
        if (changeQuantity) {
            val number = findFirstNumber(text)
                ?: return VoiceBillingCommand.Clarify("What quantity should I set for the referenced item?")
            return VoiceBillingCommand.SetPreviousQuantity(number.value, requireNotNull(itemReference))
        }
        if (refersToItem) return VoiceBillingCommand.Clarify("Please say whether to change, remove, or restore the referenced item.")

        val unitMatch = findUnit(text)
            ?: return VoiceBillingCommand.Clarify("Which unit should I use? Say a unit such as kg, packet, litre, or piece.")
        val quantityMatch = findQuantityForUnit(text, unitMatch.start)
            ?: return VoiceBillingCommand.Clarify("I could not identify a quantity. Edit the transcript or enter the item manually.")
        if (quantityMatch.value <= 0)
            return VoiceBillingCommand.Clarify("I could not confidently identify the quantity. Please repeat or correct it.")
        val amount = findMarkedAmount(text)
        if (amount?.paise == null && amount != null) return VoiceBillingCommand.Clarify("I heard a rate or total but could not confidently identify its amount. Enter the amount in the Rate cell.")
        val rateBasisMatch = findExplicitRateBasis(text)
        if (amount?.isTotal == true && rateBasisMatch != null) return VoiceBillingCommand.Clarify("A line total and a per-unit rate basis are different. Say only the line total, or say a rate with its basis.")
        val rateUnitBasis = rateBasisMatch?.let { match ->
            when {
                match.basis == RateUnitBasis.PER_KILOGRAM && unitMatch.unit == MeasureUnit.GRAM -> match.basis
                match.basis == RateUnitBasis.PER_LITRE && unitMatch.unit == MeasureUnit.MILLILITRE -> match.basis
                (match.basis == RateUnitBasis.PER_KILOGRAM && unitMatch.unit == MeasureUnit.KILOGRAM) || (match.basis == RateUnitBasis.PER_LITRE && unitMatch.unit == MeasureUnit.LITRE) -> RateUnitBasis.PER_SELECTED_UNIT
                else -> return VoiceBillingCommand.Clarify("The spoken rate basis does not match the item's unit. Use grams with per-kilogram, or millilitres with per-litre.")
            }
        } ?: RateUnitBasis.PER_SELECTED_UNIT
        var lineTotalPaise: Long? = null
        val pricePaise = amount?.let { found ->
            val amountPaise = found.paise
                ?: return VoiceBillingCommand.Clarify("I heard a rate or total but could not confidently identify its amount. Enter the amount in the Rate cell.")
            if (found.isTotal) {
                // A seller-spoken total is an independent amount. Keeping it as
                // such avoids changing the seller's billing basis or deriving a
                // rate that was never stated, even when the division is exact.
                lineTotalPaise = amountPaise
                null
            } else amountPaise
        }
        var name = source
        val removableRanges = mutableListOf(quantityMatch.start to quantityMatch.end, unitMatch.start to unitMatch.end)
        amount?.let { removableRanges += it.markerStart to it.markerEnd; removableRanges += it.start to it.end }
        rateBasisMatch?.let { removableRanges += it.start to it.end }
        removableRanges
            .sortedByDescending { it.first }
            .forEach { (tokenStart, tokenEnd) -> name = name.replaceRange(tokenStart, tokenEnd, " ") }
        listOf("add", "give", "put", "of", "the", "please", "item", "one", "rate", "price", "total", "amount", "rupees", "rupee", "एक", "रुपये", "रुपया", "रुपए", "ಬೆಲೆ", "ದರ", "ಒಟ್ಟು", "ರೂಪಾಯಿ", "ಒಂದು", "ಇನ್ನೊಂದು", "दालो", "डालो", "दे", "दीजिए", "देना", "की", "का", "के", "को", "ಮಾಡಿ", "ಕೊಡಿ", "ಕೊಡು", "ಹಾಕಿ", "ಹಾಕು", "kodi", "haaki", "haki")
            .forEach { name = name.replace(wholeWord(it), " ") }
        name = name.replace(Regex("\\s+"), " ")
            .trim { it.isWhitespace() || it in ".,;:!?\"'" }
        if (name.isBlank()) return VoiceBillingCommand.Clarify("I could not identify the item name. Edit the transcript before adding it.")
        return VoiceBillingCommand.AddItem(name, quantityMatch.value, unitMatch.unit, transcript.trim(), pricePaise, lineTotalPaise, rateUnitBasis)
    }

    private data class RateBasisMatch(val basis: RateUnitBasis, val start: Int, val end: Int)

    /** Only explicit spoken basis phrases alter the default unit-rate interpretation. */
    private fun findExplicitRateBasis(text: String): RateBasisMatch? {
        val phrases = listOf(
            RateUnitBasis.PER_KILOGRAM to listOf("per\\s+kilograms?", "per\\s+kilos?", "per\\s+kilo", "per\\s+kg", "प्रति\\s*किलो(?:ग्राम)?", "ಪ್ರತಿ\\s*ಕೆಜಿ", "ಪ್ರತಿ\\s*ಕಿಲೋ(?:ಗ್ರಾಂ)?"),
            RateUnitBasis.PER_LITRE to listOf("per\\s+litres?", "per\\s+liters?", "per\\s+l", "प्रति\\s*लीटर", "ಪ್ರತಿ\\s*ಲೀಟರ್", "ಪ್ರತಿ\\s*ಲಿಟರ್"),
        )
        val matches = phrases.flatMap { (basis, patterns) ->
            patterns.mapNotNull { pattern ->
                Regex("(?<![\\p{L}])(?:$pattern)(?![\\p{L}])", RegexOption.IGNORE_CASE)
                    .find(text)?.let { RateBasisMatch(basis, it.range.first, it.range.last + 1) }
            }
        }
        if (matches.isEmpty()) return null
        val first = matches.minBy { it.start }
        return first.takeIf { matches.all { it.basis == first.basis } }
    }

    private data class RegionalWeightExpression(val grams: Long, val start: Int, val end: Int)

    /**
     * Local Vijayapura shop speech. Paavu kilo = 250 g; ardha paavu kilo = 125 g;
     * one paavu = 100 g. Store whole grams to avoid fractional rounding.
     */
    private fun findKannadaWeightExpression(text: String): RegionalWeightExpression? {
        val expressions = listOf(
            125L to listOf("ಅರ್ಧ\\s*ಪಾವು\\s*ಕಿಲೋ", "ಅರ್ಧ\\s*ಪಾವುಕಿಲೋ", "ardha\\s*pav\\s*kilo", "ardha\\s*pavkilo"),
            1500L to listOf("ಒಂದೂವರೆ\\s*(?:ಕೆಜಿ|ಕಿಲೋ|ಕಿಲೋಗ್ರಾಂ)", "ಒಂದೂವರೆಕೆಜಿ", "onduvare\\s*(?:keji|kilo)", "ondovare\\s*(?:keji|kilo)", "ondavare\\s*(?:keji|kilo)"),
            500L to listOf("ಅರ್ಧ\\s*(?:ಕೆಜಿ|ಕಿಲೋ|ಕಿಲೋಗ್ರಾಂ)", "ಅರ್ಧಕೆಜಿ", "ardha\\s*(?:keji|kilo)"),
            250L to listOf("ಪಾವು\\s*ಕಿಲೋ", "ಪಾವ್\\s*ಕಿಲೋ", "pav\\s*kilo", "pavkilo"),
            100L to listOf("ಒಂದು\\s*ಪಾವು", "ಒಂದುಪಾವು", "ಒಂದು\\s*ಪಾವ್", "ondu\\s*pavu?", "ond\\s*pavu?"),
        )
        return expressions.asSequence().flatMap { (grams, patterns) ->
            patterns.asSequence().mapNotNull { pattern ->
                Regex("(?<![\\p{L}])(?:$pattern)(?![\\p{L}])", RegexOption.IGNORE_CASE)
                    .find(text)?.let { RegionalWeightExpression(grams, it.range.first, it.range.last + 1) }
            }
        }.minWithOrNull(compareBy<RegionalWeightExpression> { it.start }.thenByDescending { it.end - it.start })
    }

    private fun parseKannadaWeightItem(
        source: String,
        transcript: String,
        expression: RegionalWeightExpression,
    ): VoiceBillingCommand {
        val normalized = source.lowercase(Locale.ROOT)
        val amount = findMarkedAmount(normalized)
        val rateBasisMatch = findExplicitRateBasis(normalized)
        if (amount?.isTotal == true && rateBasisMatch != null) return VoiceBillingCommand.Clarify("A line total and a per-unit rate basis are different. Say only the line total, or say a rate with its basis.")
        if (rateBasisMatch != null && rateBasisMatch.basis != RateUnitBasis.PER_KILOGRAM) return VoiceBillingCommand.Clarify("The spoken rate basis does not match this weight quantity. Use per-kilogram for grams.")
        if (amount?.paise == null && amount != null) {
            return VoiceBillingCommand.Clarify("I heard a rate or total but could not confidently identify its amount. Enter the amount in the Rate cell.")
        }
        var lineTotalPaise: Long? = null
        val pricePaise = amount?.let {
            if (it.isTotal) { lineTotalPaise = it.paise; null } else it.paise
        }
        var name = source
        val ranges = mutableListOf(expression.start to expression.end)
        amount?.let { ranges += it.markerStart to it.markerEnd; ranges += it.start to it.end }
        rateBasisMatch?.let { ranges += it.start to it.end }
        ranges.sortedByDescending { it.first }.forEach { (start, end) ->
            name = name.replaceRange(start, end, " ")
        }
        listOf("rate", "price", "total", "amount", "ಬೆಲೆ", "ದರ", "ಒಟ್ಟು", "ರೂಪಾಯಿ", "rupees", "rupee", "ಒಂದು", "ಕೊಡಿ", "ಕೊಡು", "ಹಾಕಿ", "ಹಾಕು")
            .forEach { name = name.replace(wholeWord(it), " ") }
        name = name.replace(Regex("\\s+"), " ").trim { it.isWhitespace() || it in ".,;:!?\"'" }
        if (name.isBlank()) return VoiceBillingCommand.Clarify("I could not identify the item name. Edit the transcript before adding it.")
        return VoiceBillingCommand.AddItem(name, expression.grams, MeasureUnit.GRAM, transcript.trim(), pricePaise, lineTotalPaise, if (rateBasisMatch != null) RateUnitBasis.PER_KILOGRAM else RateUnitBasis.PER_SELECTED_UNIT)
    }

    private data class NumberMatch(val value: Long, val token: String, val start: Int, val end: Int)
    private data class UnitMatch(val unit: MeasureUnit, val token: String, val start: Int, val end: Int)
    private data class MarkedAmount(val paise: Long?, val start: Int, val end: Int, val markerStart: Int, val markerEnd: Int, val isTotal: Boolean)

    private fun findMarkedAmount(text: String): MarkedAmount? {
        val markers = listOf(
            "rate" to false, "price" to false, "दर" to false, "ಬೆಲೆ" to false, "ದರ" to false,
            "total" to true, "amount" to true, "कुल" to true, "रुपये" to false, "रुपया" to false,
            "ರೂಪಾಯಿ" to false, "ಒಟ್ಟು" to true,
        ).mapNotNull { (word, isTotal) ->
            wholeWord(word).find(text)?.let { Triple(it.range.first, it.range.last + 1, isTotal) }
        }.minByOrNull { it.first } ?: return null
        val amountStart = markers.second
        val rest = text.substring(amountStart)
        val decimal = Regex("^\\s*(\\d+(?:[.,]\\d{1,2})?)").find(rest)
        if (decimal != null) {
            val value = decimal.groupValues[1].replace(',', '.')
            val paise = runCatching {
                java.math.BigDecimal(value).movePointRight(2).setScale(0, java.math.RoundingMode.UNNECESSARY).longValueExact()
            }.getOrNull()
            return MarkedAmount(paise, amountStart + decimal.range.first, amountStart + decimal.range.last + 1, markers.first, markers.second, markers.third)
        }
        val after = SpokenNumberNormalizer.findMatches(rest).firstOrNull()
        val before = if (after == null) findNumberMatches(text.substring(0, markers.first)).lastOrNull() else null
        val number = after?.let { NumberMatch(it.value, text.substring(amountStart + it.start, amountStart + it.end), it.start, it.end) }
            ?: before
            ?: return MarkedAmount(null, amountStart, amountStart, markers.first, markers.second, markers.third)
        val start = if (after != null) amountStart + number.start else number.start
        val end = if (after != null) amountStart + number.end else number.end
        val paise = runCatching { Math.multiplyExact(number.value, 100L) }.getOrNull()
        return MarkedAmount(paise, start, end, markers.first, markers.second, markers.third)
    }

    private fun findNumberMatches(text: String): List<NumberMatch> {
        val numeric = Regex("(?<![\\p{L}])\\d+(?![\\p{L}])").findAll(text).mapNotNull { match ->
            match.value.toLongOrNull()?.takeIf { it > 0 }?.let { NumberMatch(it, match.value, match.range.first, match.range.last + 1) }
        }.toList()
        val words = numberWords.mapNotNull { (word, number) ->
            wholeWord(word).find(text)?.let { NumberMatch(number, it.value, it.range.first, it.range.last + 1) }
        } + SpokenNumberNormalizer.findMatches(text).map {
            NumberMatch(it.value, text.substring(it.start, it.end), it.start, it.end)
        }
        val matches = (numeric + words).distinctBy { it.start to it.end }
        return matches.filterNot { candidate ->
            matches.any { other ->
                other !== candidate && other.start <= candidate.start && other.end >= candidate.end &&
                    other.end - other.start > candidate.end - candidate.start
            }
        }.sortedBy { it.start }
    }
    private fun findFirstNumber(text: String): NumberMatch? = findNumberMatches(text).firstOrNull()
    private fun findQuantityForUnit(text: String, unitStart: Int): NumberMatch? =
        findNumberMatches(text).lastOrNull { it.end <= unitStart }
    /** Accepts a unit-only correction, never fuzzy-matching product names. */
    fun parseUnitOnly(transcript: String): MeasureUnit? {
        val text = transcript.trim().lowercase(Locale.ROOT)
            .replace(Regex("^(unit|measure|इकाई|ಘಟಕ|ಮಾಪನ)\\s+"), "")
            .trim()
        if (text.isBlank()) return null
        val match = findUnit(text) ?: return null
        val remainder = text.replaceRange(match.start, match.end, " ")
            .replace(Regex("[\\s.,;:!?]+"), "")
        return match.unit.takeIf { remainder.isEmpty() }
    }

    private fun findUnit(text: String): UnitMatch? = units.asSequence().flatMap { unit ->
        unit.words.asSequence().mapNotNull { word ->
            wholeWord(word).find(text)?.let { UnitMatch(unit.unit, it.value, it.range.first, it.range.last + 1) }
        }
    }.minWithOrNull(compareBy<UnitMatch> { it.start }.thenByDescending { it.token.length })

    private fun wholeWord(value: String) = Regex("(?<![\\p{L}])" + Regex.escape(value) + "(?![\\p{L}])", RegexOption.IGNORE_CASE)

    private fun normalizeDigits(text: String): String = buildString(text.length) {
        text.forEach { char ->
            val normalized = when (char) {
                in '०'..'९' -> ('0'.code + (char.code - '०'.code)).toChar()
                in '೦'..'೯' -> ('0'.code + (char.code - '೦'.code)).toChar()
                else -> char
            }
            append(normalized)
        }
    }

    private data class UnitWord(val unit: MeasureUnit, val words: List<String>)
}


/**
 * Applies a seller's item-name correction to a recognized draft without reparsing
 * or changing its verified quantity, unit, explicit price basis, or raw transcript.
 */
fun correctRecognizedItemName(command: VoiceBillingCommand.AddItem, correctedName: String): VoiceBillingCommand.AddItem {
    require(correctedName.isNotBlank()) { "Enter the corrected item name." }
    require(correctedName.trim().length <= 120) { "Item name is too long." }
    return command.copy(name = correctedName.trim())
}

/** Relative speech references are resolved only against an explicit bill-row cursor. */
enum class VoiceItemReference { PREVIOUS, NEXT, THIS, THAT }

fun parseVoiceItemReference(transcript: String): VoiceItemReference? {
    val text = transcript.lowercase(Locale.ROOT)
    val terms = listOf(
        VoiceItemReference.PREVIOUS to listOf("previous", "last", "hindina", "ಹಿಂದಿನ", "ಹಿಂದಿನದು", "पिछला", "पिछले", "पिछली"),
        VoiceItemReference.NEXT to listOf("next", "mundina", "ಮುಂದಿನ", "ಮುಂದಿನದು", "अगला", "अगले", "अगली"),
        VoiceItemReference.THIS to listOf("this", "idu", "ಇದು", "ಈ", "यह", "इस"),
        VoiceItemReference.THAT to listOf("that", "adu", "ಅದು", "ಆ", "वह", "उस"),
    )
    val matches = terms.flatMap { (reference, words) ->
        words.filter { word ->
            Regex("(?<![\\p{L}])" + Regex.escape(word) + "(?![\\p{L}])", RegexOption.IGNORE_CASE).containsMatchIn(text)
        }.map { reference }
    }.distinct()
    return matches.singleOrNull()
}

/**
 * Resolve relative references against the currently selected row.
 * With no selected row, PREVIOUS retains legacy "most recently added" behaviour.
 * THAT is accepted only when exactly one non-selected row exists.
 */
fun resolveVoiceItemReference(
    bill: Bill,
    reference: VoiceItemReference,
    selectedLineId: String?,
): BillLine? {
    if (bill.lines.isEmpty()) return null
    val selectedIndex = selectedLineId?.let { id -> bill.lines.indexOfFirst { it.lineId == id } }
        ?.takeIf { it >= 0 }
    return when (reference) {
        VoiceItemReference.PREVIOUS -> if (selectedIndex == null) bill.lines.lastOrNull()
            else bill.lines.getOrNull(selectedIndex - 1)
        VoiceItemReference.NEXT -> selectedIndex?.let { bill.lines.getOrNull(it + 1) }
        VoiceItemReference.THIS -> selectedIndex?.let { bill.lines.getOrNull(it) }
        VoiceItemReference.THAT -> bill.lines.filterIndexed { index, _ -> index != selectedIndex }
            .singleOrNull()
    }
}

data class VoiceCommandPreview(val command: VoiceBillingCommand, val summary: String, val targetLineId: String? = null, val targetBillId: String? = null)

private fun billVoicePreviewToken(bill: Bill): String = buildString {
    append(bill.id).append('|').append(bill.discountPaise).append('|').append(bill.adjustmentPaise)
    bill.lines.forEach { line -> append('|').append(line.lineId).append(':').append(line.name).append(':').append(line.quantity).append(':').append(line.unit.name).append(':').append(line.priceStatus.name).append(':').append(line.priceBasis.name).append(':').append(line.unitPricePaise).append(':').append(line.lineTotalPaise).append(':').append(line.rateUnitBasis.name) }
}

/**
 * Applies a seller-confirmed unit correction. Metric scale conversions preserve
 * physical quantity and monetary value; if the integer quantity model cannot
 * represent the conversion exactly, fail closed. Other unit changes retain the
 * seller's quantity/price but normalize an incompatible rate basis.
 */
private fun convertVoiceUnitCorrection(line: BillLine, target: MeasureUnit): BillLine? {
    if (line.unit == target) return line
    return try {
        when (line.unit to target) {
        MeasureUnit.GRAM to MeasureUnit.KILOGRAM,
        MeasureUnit.MILLILITRE to MeasureUnit.LITRE -> {
            if (line.quantity % 1000L != 0L) return null
            val adjustedRate = if (line.priceBasis == PriceBasis.UNIT_RATE &&
                line.rateUnitBasis == RateUnitBasis.PER_SELECTED_UNIT) {
                line.unitPricePaise?.let { Math.multiplyExact(it, 1000L) }
            } else line.unitPricePaise
            line.copy(
                quantity = line.quantity / 1000L,
                unit = target,
                unitPricePaise = adjustedRate,
                rateUnitBasis = RateUnitBasis.PER_SELECTED_UNIT,
            )
        }
        MeasureUnit.KILOGRAM to MeasureUnit.GRAM,
        MeasureUnit.LITRE to MeasureUnit.MILLILITRE -> {
            val adjustedQuantity = Math.multiplyExact(line.quantity, 1000L)
            val newBasis = when (line.unit) {
                MeasureUnit.KILOGRAM -> RateUnitBasis.PER_KILOGRAM
                else -> RateUnitBasis.PER_LITRE
            }
            line.copy(quantity = adjustedQuantity, unit = target, rateUnitBasis = newBasis)
        }
        else -> {
            val safeBasis = when {
                line.rateUnitBasis == RateUnitBasis.PER_KILOGRAM && target != MeasureUnit.GRAM -> RateUnitBasis.PER_SELECTED_UNIT
                line.rateUnitBasis == RateUnitBasis.PER_LITRE && target != MeasureUnit.MILLILITRE -> RateUnitBasis.PER_SELECTED_UNIT
                else -> line.rateUnitBasis
            }
            line.copy(unit = target, rateUnitBasis = safeBasis)
        }
        }
    } catch (_: ArithmeticException) {
        null
    }
}

/** Converts an explicitly spoken basis into the row's stored basis without guessing. */
private fun resolveCorrectionRateBasis(unit: MeasureUnit, spoken: RateUnitBasis): RateUnitBasis? = when (spoken) {
    RateUnitBasis.PER_KILOGRAM -> when (unit) {
        MeasureUnit.GRAM -> RateUnitBasis.PER_KILOGRAM
        MeasureUnit.KILOGRAM -> RateUnitBasis.PER_SELECTED_UNIT
        else -> null
    }
    RateUnitBasis.PER_LITRE -> when (unit) {
        MeasureUnit.MILLILITRE -> RateUnitBasis.PER_LITRE
        MeasureUnit.LITRE -> RateUnitBasis.PER_SELECTED_UNIT
        else -> null
    }
    RateUnitBasis.PER_SELECTED_UNIT -> RateUnitBasis.PER_SELECTED_UNIT
}

fun previewVoiceCommand(bill: Bill, command: VoiceBillingCommand, selectedLineId: String? = null): VoiceCommandPreview = when (command) {
    is VoiceBillingCommand.RecordBalancePayment -> VoiceCommandPreview(command, "Receive ₹${java.math.BigDecimal.valueOf(command.amountPaise, 2).toPlainString()} by ${command.mode.name} against the selected completed bill. Confirm in the balance dialog.")
    is VoiceBillingCommand.SetBillDiscount -> {
        val payable = bill.payablePaise
        if (payable == null) VoiceCommandPreview(VoiceBillingCommand.Clarify("Confirm every item price before changing the bill discount."), "Bill discount is unavailable until every item has a confirmed price.")
        else if (command.amountPaise > bill.subtotalPaise) VoiceCommandPreview(VoiceBillingCommand.Clarify("The bill discount cannot exceed the priced subtotal."), "Discount ₹${java.math.BigDecimal.valueOf(command.amountPaise, 2).toPlainString()} exceeds subtotal ₹${java.math.BigDecimal.valueOf(bill.subtotalPaise, 2).toPlainString()}. No change will be made.")
        else {
            val nextPayable = runCatching { Math.addExact(bill.subtotalPaise - command.amountPaise, bill.adjustmentPaise) }.getOrNull()
            if (nextPayable == null || nextPayable < 0) VoiceCommandPreview(VoiceBillingCommand.Clarify("That discount would make the bill total negative or overflow. No change was made."), "The proposed discount is invalid. Current payable ₹${java.math.BigDecimal.valueOf(payable, 2).toPlainString()}.")
            else VoiceCommandPreview(command, "Set bill discount from ₹${java.math.BigDecimal.valueOf(bill.discountPaise, 2).toPlainString()} to ₹${java.math.BigDecimal.valueOf(command.amountPaise, 2).toPlainString()}? Subtotal ₹${java.math.BigDecimal.valueOf(bill.subtotalPaise, 2).toPlainString()}; current payable ₹${java.math.BigDecimal.valueOf(payable, 2).toPlainString()}; proposed payable ₹${java.math.BigDecimal.valueOf(nextPayable, 2).toPlainString()}.", targetBillId = billVoicePreviewToken(bill))
        }
    }
    is VoiceBillingCommand.SetBillAdjustment -> {
        val payable = bill.payablePaise
        if (payable == null) VoiceCommandPreview(VoiceBillingCommand.Clarify("Confirm every item price before changing the bill adjustment."), "Bill adjustment is unavailable until every item has a confirmed price.")
        else {
            val nextPayable = runCatching { Math.addExact(bill.subtotalPaise - bill.discountPaise, command.amountPaise) }.getOrNull()
            if (nextPayable == null || nextPayable < 0) VoiceCommandPreview(VoiceBillingCommand.Clarify("That adjustment would make the bill total negative or overflow. No change was made."), "The proposed adjustment is invalid. Current payable ₹${java.math.BigDecimal.valueOf(payable, 2).toPlainString()}.")
            else VoiceCommandPreview(command, "Set bill adjustment from ₹${java.math.BigDecimal.valueOf(bill.adjustmentPaise, 2).toPlainString()} to ₹${java.math.BigDecimal.valueOf(command.amountPaise, 2).toPlainString()}? Current payable ₹${java.math.BigDecimal.valueOf(payable, 2).toPlainString()}; proposed payable ₹${java.math.BigDecimal.valueOf(nextPayable, 2).toPlainString()}.", targetBillId = billVoicePreviewToken(bill))
        }
    }
    is VoiceBillingCommand.AddItems -> VoiceCommandPreview(command, "Add all ${command.items.size} items?\\n" + command.items.joinToString("\\n") { item -> "• ${item.quantity} ${item.unit.label} ${item.name}" + (item.unitPricePaise?.let { " · rate ₹${java.math.BigDecimal.valueOf(it, 2).toPlainString()}" } ?: item.lineTotalPaise?.let { " · line total ₹${java.math.BigDecimal.valueOf(it, 2).toPlainString()}" }.orEmpty()) + when (item.rateUnitBasis) { RateUnitBasis.PER_KILOGRAM -> " /kg"; RateUnitBasis.PER_LITRE -> " /L"; else -> "" } } + "\\nEach item needs seller-confirmed pricing before checkout.")
    is VoiceBillingCommand.AddItem -> VoiceCommandPreview(command, "Add ${command.quantity} ${command.unit.label} ${command.name}${command.unitPricePaise?.let { " at ₹${java.math.BigDecimal.valueOf(it, 2).toPlainString()}" } ?: command.lineTotalPaise?.let { " for total ₹${java.math.BigDecimal.valueOf(it, 2).toPlainString()}" }.orEmpty()}${when (command.rateUnitBasis) { RateUnitBasis.PER_KILOGRAM -> " per kg"; RateUnitBasis.PER_LITRE -> " per litre"; else -> "" }}. Confirm the item and seller price.")
    is VoiceBillingCommand.SetPreviousQuantity -> resolveVoiceItemReference(bill, command.reference, selectedLineId)?.let {
        VoiceCommandPreview(command, "Change ${it.name} from ${it.quantity} to ${command.quantity} ${it.unit.label}?", it.lineId)
    } ?: VoiceCommandPreview(VoiceBillingCommand.Clarify("There is no unambiguous referenced item to change."), "There is no active previous item to change.")
    is VoiceBillingCommand.SetPreviousUnit -> resolveVoiceItemReference(bill, command.reference, selectedLineId)?.let { line ->
        val corrected = convertVoiceUnitCorrection(line, command.unit)
        if (corrected == null) VoiceCommandPreview(
            VoiceBillingCommand.Clarify("That unit conversion would require a fractional quantity. Keep the current unit or enter the corrected quantity manually."),
            "Cannot convert ${line.quantity} ${line.unit.label} to a whole ${command.unit.label} quantity.",
        ) else VoiceCommandPreview(
            command,
            "Change ${line.name} from ${line.quantity} ${line.unit.label} to ${corrected.quantity} ${command.unit.label}?",
            line.lineId,
        )
    } ?: VoiceCommandPreview(VoiceBillingCommand.Clarify("There is no active previous item to change."), "There is no active previous item to change.")
    is VoiceBillingCommand.SetPreviousRate -> resolveVoiceItemReference(bill, command.reference, selectedLineId)?.let { line ->
        val basis = command.rateUnitBasis?.let { resolveCorrectionRateBasis(line.unit, it) }
        if (command.rateUnitBasis != null && basis == null) {
            VoiceCommandPreview(VoiceBillingCommand.Clarify("The spoken rate basis does not match ${line.unit.label}. Use grams with per-kilogram, or millilitres with per-litre."), "The spoken rate basis does not match ${line.unit.label}.")
        } else {
            val effectiveBasis = basis ?: line.rateUnitBasis
            val suffix = when (effectiveBasis) { RateUnitBasis.PER_KILOGRAM -> "/kg"; RateUnitBasis.PER_LITRE -> "/L"; else -> "/${line.unit.label}" }
            VoiceCommandPreview(command, "Set ${line.name} rate to ₹${java.math.BigDecimal.valueOf(command.ratePaise, 2).toPlainString()}$suffix?", line.lineId)
        }
    } ?: VoiceCommandPreview(VoiceBillingCommand.Clarify("There is no unambiguous referenced item to price."), "There is no active previous item to price.")
    is VoiceBillingCommand.SetPreviousLineTotal -> resolveVoiceItemReference(bill, command.reference, selectedLineId)?.let {
        VoiceCommandPreview(command, "Set ${it.name} line total to ₹${java.math.BigDecimal.valueOf(command.totalPaise, 2).toPlainString()}?", it.lineId)
    } ?: VoiceCommandPreview(VoiceBillingCommand.Clarify("There is no active previous item to price."), "There is no active previous item to price.")
    VoiceBillingCommand.RemovePrevious -> bill.lines.lastOrNull()?.let {
        VoiceCommandPreview(command, "Remove the most recently added item, ${it.name}?")
    } ?: VoiceCommandPreview(VoiceBillingCommand.Clarify("There is no active previous item to remove."), "There is no active previous item to remove.")
    VoiceBillingCommand.RestorePrevious -> bill.removedLines.lastOrNull()?.let {
        VoiceCommandPreview(command, "Restore the most recently removed item, ${it.name}?")
    } ?: VoiceCommandPreview(VoiceBillingCommand.Clarify("There is no removed item to restore."), "There is no removed item to restore.")
    is VoiceBillingCommand.Clarify -> VoiceCommandPreview(command, command.message)
}

fun applyConfirmedVoiceCommand(bill: Bill, command: VoiceBillingCommand, selectedLineId: String? = null, confirmedTargetLineId: String? = null, confirmedTargetBillId: String? = null): Bill = when (command) {
    is VoiceBillingCommand.RecordBalancePayment -> throw IllegalArgumentException("Balance payments must be confirmed in the selected completed bill's balance dialog.")
    is VoiceBillingCommand.SetBillDiscount -> {
        require(confirmedTargetBillId == billVoicePreviewToken(bill)) { "The bill changed after the voice preview. Review the new totals before confirming." }
        bill.applyDiscount(command.amountPaise)
    }
    is VoiceBillingCommand.SetBillAdjustment -> {
        require(confirmedTargetBillId == billVoicePreviewToken(bill)) { "The bill changed after the voice preview. Review the new totals before confirming." }
        require(bill.hasRequiredPrices) { "Confirm every item price before changing the bill adjustment." }
        bill.copy(adjustmentPaise = command.amountPaise)
    }
    is VoiceBillingCommand.AddItems -> {
        require(command.items.size in 2..5) { "A grouped voice addition must contain two to five validated items." }
        command.items.fold(bill) { current, item -> applyConfirmedVoiceCommand(current, item) }
    }
    is VoiceBillingCommand.AddItem -> bill.add(
        BillLine(name = command.name, originalSpokenText = command.transcript, quantity = command.quantity, unit = command.unit, rateUnitBasis = command.rateUnitBasis)
            .let { line -> when {
                command.unitPricePaise != null -> line.confirmPrice(command.unitPricePaise)
                command.lineTotalPaise != null -> line.confirmLineTotal(command.lineTotalPaise)
                else -> line
            } },
    )
    is VoiceBillingCommand.SetPreviousQuantity -> {
        val previous = (if (confirmedTargetLineId != null) bill.lines.singleOrNull { it.lineId == confirmedTargetLineId } else resolveVoiceItemReference(bill, command.reference, selectedLineId)) ?: throw IllegalArgumentException("There is no unambiguous referenced item relative to the selected row.")
        bill.replace(previous.copy(quantity = command.quantity))
    }
    is VoiceBillingCommand.SetPreviousUnit -> {
        val previous = (if (confirmedTargetLineId != null) bill.lines.singleOrNull { it.lineId == confirmedTargetLineId } else resolveVoiceItemReference(bill, command.reference, selectedLineId)) ?: throw IllegalArgumentException("There is no unambiguous referenced item relative to the selected row.")
        val corrected = convertVoiceUnitCorrection(previous, command.unit)
            ?: throw IllegalArgumentException("That unit conversion requires a fractional quantity. Keep the current unit or enter the corrected quantity manually.")
        bill.replace(corrected)
    }
    is VoiceBillingCommand.SetPreviousRate -> {
        val previous = (if (confirmedTargetLineId != null) bill.lines.singleOrNull { it.lineId == confirmedTargetLineId } else resolveVoiceItemReference(bill, command.reference, selectedLineId)) ?: throw IllegalArgumentException("There is no unambiguous previous item relative to the selected row.")
        val correctedBasis = command.rateUnitBasis?.let { resolveCorrectionRateBasis(previous.unit, it) }
        require(command.rateUnitBasis == null || correctedBasis != null) { "The spoken rate basis is incompatible with the referenced item's unit." }
        bill.replace(previous.copy(rateUnitBasis = correctedBasis ?: previous.rateUnitBasis).confirmPrice(command.ratePaise))
    }
    is VoiceBillingCommand.SetPreviousLineTotal -> {
        val previous = (if (confirmedTargetLineId != null) bill.lines.singleOrNull { it.lineId == confirmedTargetLineId } else resolveVoiceItemReference(bill, command.reference, selectedLineId)) ?: throw IllegalArgumentException("There is no unambiguous referenced item relative to the selected row.")
        bill.replace(previous.confirmLineTotal(command.totalPaise))
    }
    VoiceBillingCommand.RemovePrevious -> {
        val previous = bill.lines.lastOrNull() ?: throw IllegalArgumentException("There is no active previous item to remove.")
        bill.remove(previous.lineId)
    }
    VoiceBillingCommand.RestorePrevious -> {
        val previous = bill.removedLines.lastOrNull() ?: throw IllegalArgumentException("There is no removed item to restore.")
        bill.restore(previous.lineId)
    }
    is VoiceBillingCommand.Clarify -> throw IllegalArgumentException(command.message)
}


/** Replaces a selected row only after the full replacement line has passed BillLine validation. */
fun replaceLineFromVoice(bill: Bill, lineId: String, command: VoiceBillingCommand): Bill {
    require(command is VoiceBillingCommand.AddItem) { "A correction must identify a replacement item." }
    val existing = bill.lines.singleOrNull { it.lineId == lineId }
        ?: throw IllegalArgumentException("The item being corrected is no longer on this bill.")
    val replacement = existing.copy(
        name = command.name,
        originalSpokenText = command.transcript,
        quantity = command.quantity,
        unit = command.unit,
        rateUnitBasis = command.rateUnitBasis,
        unitPricePaise = null,
        priceStatus = com.svanamsofts.kiranichiti.billing.PriceStatus.PRICE_REQUIRED,
        priceBasis = if (command.lineTotalPaise != null) PriceBasis.LINE_TOTAL else PriceBasis.UNIT_RATE,
        lineTotalPaise = command.lineTotalPaise,
    )
    return bill.replace(replacement)
}
