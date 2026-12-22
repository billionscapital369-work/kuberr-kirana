package com.svanamsofts.kiranichiti.voice

import java.util.Locale

/** Conservative transcript-text number parsing. This is parser support, not ASR evidence. */
object SpokenNumberNormalizer {
    data class Match(val value: Long, val start: Int, val end: Int)

    private val units = mapOf(
        "एक" to 1L, "ek" to 1L, "one" to 1L,
        "दो" to 2L, "do" to 2L, "two" to 2L,
        "तीन" to 3L, "teen" to 3L, "three" to 3L,
        "चार" to 4L, "char" to 4L, "chaar" to 4L, "four" to 4L,
        "पांच" to 5L, "पाँच" to 5L, "paanch" to 5L, "panch" to 5L, "five" to 5L,
        "छह" to 6L, "छः" to 6L, "chhe" to 6L, "six" to 6L,
        "सात" to 7L, "saat" to 7L, "seven" to 7L,
        "आठ" to 8L, "aath" to 8L, "eight" to 8L,
        "नौ" to 9L, "nau" to 9L, "nine" to 9L,
        "दस" to 10L, "das" to 10L, "ten" to 10L,
        "ग्यारह" to 11L, "gyarah" to 11L, "बारह" to 12L, "barah" to 12L,
        "तेरह" to 13L, "terah" to 13L, "चौदह" to 14L, "chaudah" to 14L,
        "पंद्रह" to 15L, "pandrah" to 15L, "सोलह" to 16L, "solah" to 16L,
        "सत्रह" to 17L, "satrah" to 17L, "अठारह" to 18L, "atharah" to 18L,
        "उन्नीस" to 19L, "unnis" to 19L,
        "इक्कीस" to 21L, "ikkees" to 21L, "बाईस" to 22L, "bais" to 22L,
        "तेईस" to 23L, "teis" to 23L, "चौबीस" to 24L, "chaubees" to 24L,
        "पच्चीस" to 25L, "pachis" to 25L, "छब्बीस" to 26L, "chhabbees" to 26L,
        "सत्ताईस" to 27L, "sattais" to 27L, "अट्ठाईस" to 28L, "atthais" to 28L,
        "उनतीस" to 29L, "untis" to 29L,
        "ಒಂದು" to 1L, "ondu" to 1L,
        "ಎರಡು" to 2L, "eradu" to 2L,
        "ಮೂರು" to 3L, "mooru" to 3L,
        "ನಾಲ್ಕು" to 4L, "naalku" to 4L, "nalaku" to 4L,
        "ಐದು" to 5L, "aidu" to 5L,
        "ಆರು" to 6L, "aaru" to 6L,
        "ಏಳು" to 7L, "elu" to 7L,
        "ಎಂಟು" to 8L, "entu" to 8L,
        "ಒಂಬತ್ತು" to 9L, "ombattu" to 9L,
        "ಹತ್ತು" to 10L, "hattu" to 10L,
        "ಹನ್ನೊಂದು" to 11L, "hannondu" to 11L,
        "ಹನ್ನೆರಡು" to 12L, "hanneradu" to 12L,
        "ಹದಿಮೂರು" to 13L, "hadimooru" to 13L,
        "ಹದಿನಾಲ್ಕು" to 14L, "hadinaalku" to 14L,
        "ಹದಿನೈದು" to 15L, "hadinaidu" to 15L,
        "ಹದಿನಾರು" to 16L, "hadinaaru" to 16L,
        "ಹದಿನೇಳು" to 17L, "hadinelu" to 17L,
        "ಹದಿನೆಂಟು" to 18L, "hadinentu" to 18L,
        "ಹತ್ತೊಂಬತ್ತು" to 19L, "hattombattu" to 19L,
    )

    private val direct = mapOf(
        "ippattu" to 20L, "ippathaidu" to 25L, "ippatentu" to 28L,
        "muvattu" to 30L, "nalavattu" to 40L, "nalavatthu" to 40L,
        "aivattu" to 50L, "aravattu" to 60L, "eppattu" to 70L,
        "embattu" to 80L, "tombattu" to 90L,
        "ಇಪ್ಪತ್ತು" to 20L, "ಇಪ್ಪತ್ತೊಂದು" to 21L, "ಇಪ್ಪತ್ತೆರಡು" to 22L,
        "ಇಪ್ಪತ್ತಮೂರು" to 23L, "ಇಪ್ಪತ್ತನಾಲ್ಕು" to 24L, "ಇಪ್ಪತ್ತೈದು" to 25L,
        "ಇಪ್ಪತ್ತಾರು" to 26L, "ಇಪ್ಪತ್ತೇಳು" to 27L, "ಇಪ್ಪತ್ತೆಂಟು" to 28L,
        "ಇಪ್ಪತ್ತೊಂಬತ್ತು" to 29L, "ippatteradu" to 22L,
        "ಮೂವತ್ತು" to 30L, "ನಲವತ್ತು" to 40L,
        "ಐವತ್ತು" to 50L, "ಅರವತ್ತು" to 60L, "ಎಪ್ಪತ್ತು" to 70L,
        "ಎಂಬತ್ತು" to 80L, "ತೊಂಬತ್ತು" to 90L,
        "बीस" to 20L, "tees" to 30L, "तीस" to 30L,
        "चालीस" to 40L, "chaalis" to 40L, "पचास" to 50L, "pachaas" to 50L,
        "साठ" to 60L, "saath" to 60L, "सत्तर" to 70L, "sattar" to 70L,
        "अस्सी" to 80L, "assi" to 80L, "नब्बे" to 90L, "nabbe" to 90L,
        "पचपन" to 55L, "pachpan" to 55L,
        "fifty" to 50L, "fifty five" to 55L,
        "ಐವತ್ತೈದು" to 55L, "aivattaidu" to 55L,
        "innuru" to 200L, "yaradnoora" to 200L, "munnoora" to 300L, "munnooru" to 300L,
        "ಒಂದೂವರೆ ನೂರು" to 150L, "ondovare nooru" to 150L,
        "डेढ़ सौ" to 150L, "dedh sau" to 150L,
        "ढाई सौ" to 250L, "dhai sau" to 250L,
        "ಐನೂರು" to 500L, "ainooru" to 500L,
    )

    private val hundreds = mapOf(
        "sau" to 100L, "सौ" to 100L, "nooru" to 100L, "noora" to 100L, "ನೂರು" to 100L,
        "innuru" to 200L, "eradu noora" to 200L, "ಮುನೂರು" to 300L,
        "ನಾನೂರು" to 400L, "naalku noora" to 400L,
    )

    private val tokenPattern = Regex("(?<![\\p{L}\\p{M}])(?:\\d+|[\\p{L}\\p{M}]+)(?![\\p{L}\\p{M}])")

    fun parse(phrase: String): Long? {
        val words = phrase.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter(String::isNotBlank)
        if (words.isEmpty()) return null
        if (words.size == 1) return words[0].toLongOrNull()?.takeIf { it > 0 } ?: direct[words[0]] ?: units[words[0]]
        if (words.count { it.toLongOrNull() != null } > 1) return null
        direct[words.joinToString(" ")]?.let { return it }
        val normalized = words.joinToString(" ")
        hundreds[normalized]?.let { return it }

        // Hindi and compositional Kannada forms: `do sau bais` => 200 + 22.
        var total = 0L
        var group = 0L
        var sawNumber = false
        for (word in words) {
            val value = word.toLongOrNull()?.takeIf { it > 0 } ?: direct[word] ?: units[word]
            if (value != null) {
                group = Math.addExact(group, value)
                sawNumber = true
            } else if (word in setOf("sau", "सौ", "noora", "nooru", "ನೂರು")) {
                group = Math.multiplyExact(if (group == 0L) 1L else group, 100L)
                total = Math.addExact(total, group)
                group = 0
                sawNumber = true
            } else if (word in setOf("ಸಾವಿರ", "savira", "sahira", "हजार", "हज़ार", "hazaar", "hajar")) {
                group = Math.multiplyExact(if (group == 0L) 1L else group, 1_000L)
                total = Math.addExact(total, group)
                group = 0
                sawNumber = true
            } else return null
        }
        return if (sawNumber) Math.addExact(total, group).takeIf { it > 0 } else null
    }

    fun findMatches(text: String): List<Match> {
        val tokens = tokenPattern.findAll(text).toList()
        val result = mutableListOf<Match>()
        var index = 0
        while (index < tokens.size) {
            var accepted: Match? = null
            var acceptedEnd = index
            for (end in index until minOf(tokens.size, index + 5)) {
                val phrase = text.substring(tokens[index].range.first, tokens[end].range.last + 1)
                val value = parse(phrase) ?: continue
                accepted = Match(value, tokens[index].range.first, tokens[end].range.last + 1)
                acceptedEnd = end
            }
            if (accepted == null) index++ else {
                result += accepted
                index = acceptedEnd + 1
            }
        }
        return result.filterNot { candidate ->
            result.any { other ->
                other !== candidate && other.start <= candidate.start && other.end >= candidate.end &&
                    (other.end - other.start) > (candidate.end - candidate.start)
            }
        }
    }
}
