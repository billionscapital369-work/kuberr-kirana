package com.svanamsofts.kiranichiti.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpokenNumberNormalizerTest {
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
