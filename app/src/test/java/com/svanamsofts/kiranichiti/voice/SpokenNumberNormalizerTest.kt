package com.svanamsofts.kiranichiti.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpokenNumberNormalizerTest {
    @Test fun kannadaHundredsAreTokenizedWithCombiningMarks() {
        assertEquals(200L, SpokenNumberNormalizer.parse("ಎರಡು ನೂರು"))
        assertEquals(200L, SpokenNumberNormalizer.findMatches("ಎರಡು ನೂರು ರೂಪಾಯಿ ನಗದು ಬಂದಿದೆ").single().value)
    }

    @Test fun parsesRequestedRomanKannadaExamples() {
        assertEquals(110L, SpokenNumberNormalizer.parse("noora hattu"))
        assertEquals(340L, SpokenNumberNormalizer.parse("munnoora nalavatthu"))
        assertEquals(228L, SpokenNumberNormalizer.parse("yaradnoora ippatentu"))
        assertEquals(25L, SpokenNumberNormalizer.parse("ippathaidu"))
        assertEquals(55L, SpokenNumberNormalizer.parse("fifty five"))
        assertEquals(55L, SpokenNumberNormalizer.parse("ಐವತ್ತೈದು"))
    }

    @Test fun parsesRequestedHindiCompoundNumbers() {
        assertEquals(222L, SpokenNumberNormalizer.parse("do sau bais"))
        assertEquals(108L, SpokenNumberNormalizer.parse("ek sau aath"))
        assertEquals(222L, SpokenNumberNormalizer.parse("दो सौ बाईस"))
        assertEquals(108L, SpokenNumberNormalizer.parse("एक सौ आठ"))
    }

    @Test fun parsesKannadaHundredsThousandsAndCommonFractionalHundreds() {
        assertEquals(200L, SpokenNumberNormalizer.parse("ಎರಡು ನೂರು"))
        assertEquals(300L, SpokenNumberNormalizer.parse("ಮೂರು ನೂರು"))
        assertEquals(1_200L, SpokenNumberNormalizer.parse("ಒಂದು ಸಾವಿರ ಎರಡು ನೂರು"))
        assertEquals(1_240L, SpokenNumberNormalizer.parse("ondu savira eradu noora nalavattu"))
        assertEquals(150L, SpokenNumberNormalizer.parse("ಒಂದೂವರೆ ನೂರು"))
        assertEquals(150L, SpokenNumberNormalizer.parse("डेढ़ सौ"))
        assertEquals(250L, SpokenNumberNormalizer.parse("ढाई सौ"))
        assertEquals(222L, SpokenNumberNormalizer.parse("ಎರಡು ನೂರು ಇಪ್ಪತ್ತೆರಡು"))
    }

    @Test fun rejectsAmbiguousOrUnknownNumberPhrases() {
        assertNull(SpokenNumberNormalizer.parse("do packet"))
        assertNull(SpokenNumberNormalizer.parse("maybe twenty"))
        assertNull(SpokenNumberNormalizer.parse("2 3"))
    }

    @Test fun exposesNumberSpanForExistingBillingParser() {
        val matches = SpokenNumberNormalizer.findMatches("do sau bais kilo chawal")
        assertEquals(1, matches.size)
        assertEquals(222L, matches.single().value)
        assertEquals("do sau bais", "do sau bais kilo chawal".substring(matches.single().start, matches.single().end))
    }
}
