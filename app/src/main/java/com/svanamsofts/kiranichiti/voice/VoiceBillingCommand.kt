package com.svanamsofts.kiranichiti.voice

import com.svanamsofts.kiranichiti.billing.Bill
import com.svanamsofts.kiranichiti.billing.BillLine
import com.svanamsofts.kiranichiti.billing.MeasureUnit
import java.util.Locale

sealed interface VoiceBillingCommand {
    data class AddItem(val name: String, val quantity: Long, val unit: MeasureUnit, val transcript: String) : VoiceBillingCommand
    data class SetPreviousQuantity(val quantity: Long) : VoiceBillingCommand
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
        UnitWord(MeasureUnit.KILOGRAM, listOf("kilograms", "kilogram", "kilos", "kilo", "kgs", "kg", "किलो", "किलोग्राम", "ಕಿಲೋ", "ಕಿಲೋಗ್ರಾಂ")),
        UnitWord(MeasureUnit.GRAM, listOf("grams", "gram", "g", "ग्राम", "ಗ್ರಾಂ")),
        UnitWord(MeasureUnit.PACKET, listOf("packets", "packet", "पैकेट", "पैकेटों", "ಪ್ಯಾಕೆಟ್", "ಪ್ಯಾಕೆಟ್ಟು")),
        UnitWord(MeasureUnit.LITRE, listOf("litres", "liters", "litre", "liter", "l", "लीटर", "ಲಿಟರ್", "ಲೀಟರ್")),
        UnitWord(MeasureUnit.MILLILITRE, listOf("millilitres", "milliliters", "millilitre", "milliliter", "ml", "मिलीलीटर", "ಮಿಲಿಲೀಟರ್")),
        UnitWord(MeasureUnit.PIECE, listOf("pieces", "piece", "pc", "नग", "ಪೀಸ್")),
        UnitWord(MeasureUnit.DOZEN, listOf("dozens", "dozen", "दर्जन", "ಡಜನ್")),
    ).sortedByDescending { word -> word.words.maxOf(String::length) }

    fun parse(transcript: String): VoiceBillingCommand {
        val source = normalizeDigits(transcript).trim()
        val text = source.lowercase(Locale.ROOT)
        if (text.isBlank()) return VoiceBillingCommand.Clarify("I could not hear words. Retry or enter the item manually.")
        val fractionalQuantity = Regex("\\d+[.,]\\d+|(?<![\\p{L}])(डेढ़|ढाई|आधा|अर्धा|ಅರ್ಧ)(?![\\p{L}])")
        if (fractionalQuantity.containsMatchIn(text) && findUnit(text) != null) {
            return VoiceBillingCommand.Clarify("Fractional quantities are not supported yet. Edit the item manually or enter a whole quantity.")
        }

        val previous = listOf("previous", "last", "hindina", "pichhle", "pichhli", "pichhla", "ಹಿಂದಿನ", "पिछले", "पिछली", "पिछला")
        val refersToPrevious = previous.any { text.contains(it) }
        val hasRemove = listOf("remove", "delete", "हटाओ", "हटा दो", "ತೆಗೆದು", "ತೆಗೆದುಹಾಕು").any(text::contains)
        val hasRestore = listOf("restore", "bring back", "वापस लाओ", "वापस जोड़ो", "ಮರಳಿ", "ಮತ್ತೆ ಸೇರಿಸು").any(text::contains)
        if (refersToPrevious && hasRemove) return VoiceBillingCommand.RemovePrevious
        if (refersToPrevious && hasRestore) return VoiceBillingCommand.RestorePrevious

        val changeQuantity = refersToPrevious && listOf("quantity", "qty", "to ", "change", "set", "बदल", "मात्रा", "ಪ್ರಮಾಣ", "ಸಂಖ್ಯೆ").any(text::contains)
        if (changeQuantity) {
            val number = findFirstNumber(text)
                ?: return VoiceBillingCommand.Clarify("What quantity should I set for the previous item?")
            return VoiceBillingCommand.SetPreviousQuantity(number.value)
        }
        if (refersToPrevious) return VoiceBillingCommand.Clarify("Please say whether to change, remove, or restore the previous item.")

        val unitMatch = findUnit(text)
            ?: return VoiceBillingCommand.Clarify("Which unit should I use? Say a unit such as kg, packet, litre, or piece.")
        val quantityMatch = findQuantityForUnit(text, unitMatch.start)
            ?: return VoiceBillingCommand.Clarify("I could not identify a quantity. Edit the transcript or enter the item manually.")
        if (quantityMatch.value <= 0)
            return VoiceBillingCommand.Clarify("I could not confidently identify the quantity. Please repeat or correct it.")
        var name = source
        listOf(quantityMatch.start to quantityMatch.end, unitMatch.start to unitMatch.end)
            .sortedByDescending { it.first }
            .forEach { (tokenStart, tokenEnd) -> name = name.replaceRange(tokenStart, tokenEnd, " ") }
        listOf("add", "give", "put", "of", "the", "please", "item", "दालो", "डालो", "दे", "दीजिए", "देना", "की", "का", "के", "को", "ಮಾಡಿ", "ಕೊಡಿ", "ಹಾಕಿ", "kodi", "haaki", "haki")
            .forEach { name = name.replace(wholeWord(it), " ") }
        name = name.replace(Regex("\\s+"), " ")
            .trim { it.isWhitespace() || it in ".,;:!?\"'" }
        if (name.isBlank()) return VoiceBillingCommand.Clarify("I could not identify the item name. Edit the transcript before adding it.")
        return VoiceBillingCommand.AddItem(name, quantityMatch.value, unitMatch.unit, transcript.trim())
    }

    private data class NumberMatch(val value: Long, val token: String, val start: Int, val end: Int)
    private data class UnitMatch(val unit: MeasureUnit, val token: String, val start: Int, val end: Int)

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

data class VoiceCommandPreview(val command: VoiceBillingCommand, val summary: String)

fun previewVoiceCommand(bill: Bill, command: VoiceBillingCommand): VoiceCommandPreview = when (command) {
    is VoiceBillingCommand.AddItem -> VoiceCommandPreview(command, "Add ${command.quantity} ${command.unit.label} ${command.name}. Seller price will remain required.")
    is VoiceBillingCommand.SetPreviousQuantity -> bill.lines.lastOrNull()?.let {
        VoiceCommandPreview(command, "Change ${it.name} from ${it.quantity} to ${command.quantity} ${it.unit.label}?")
    } ?: VoiceCommandPreview(VoiceBillingCommand.Clarify("There is no active previous item to change."), "There is no active previous item to change.")
    VoiceBillingCommand.RemovePrevious -> bill.lines.lastOrNull()?.let {
        VoiceCommandPreview(command, "Remove the most recently added item, ${it.name}?")
    } ?: VoiceCommandPreview(VoiceBillingCommand.Clarify("There is no active previous item to remove."), "There is no active previous item to remove.")
    VoiceBillingCommand.RestorePrevious -> bill.removedLines.lastOrNull()?.let {
        VoiceCommandPreview(command, "Restore the most recently removed item, ${it.name}?")
    } ?: VoiceCommandPreview(VoiceBillingCommand.Clarify("There is no removed item to restore."), "There is no removed item to restore.")
    is VoiceBillingCommand.Clarify -> VoiceCommandPreview(command, command.message)
}

fun applyConfirmedVoiceCommand(bill: Bill, command: VoiceBillingCommand): Bill = when (command) {
    is VoiceBillingCommand.AddItem -> bill.add(
        BillLine(name = command.name, originalSpokenText = command.transcript, quantity = command.quantity, unit = command.unit),
    )
    is VoiceBillingCommand.SetPreviousQuantity -> {
        val previous = bill.lines.lastOrNull() ?: throw IllegalArgumentException("There is no active previous item to change.")
        bill.replace(previous.copy(quantity = command.quantity))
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
        unitPricePaise = null,
        priceStatus = com.svanamsofts.kiranichiti.billing.PriceStatus.PRICE_REQUIRED,
    )
    return bill.replace(replacement)
}
