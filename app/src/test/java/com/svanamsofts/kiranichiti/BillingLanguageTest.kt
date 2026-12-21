package com.svanamsofts.kiranichiti

import com.svanamsofts.kiranichiti.voice.OfflineSpeechModels
import org.junit.Assert.assertEquals
import org.junit.Test

class BillingLanguageTest {
    @Test fun newInstallDefaultsToKannadaAndUnknownPreferenceDoesNotBreakScreen() {
        assertEquals(BillingLanguage.KANNADA, BillingLanguage.fromPreference(null))
        assertEquals(BillingLanguage.KANNADA, BillingLanguage.fromPreference("unknown"))
    }

    @Test fun savedLanguageRoundTripsWithoutDefaultingDuringUpdates() {
        BillingLanguage.entries.forEach { language ->
            assertEquals(language, BillingLanguage.fromPreference(language.preferenceValue))
        }
    }

    @Test fun voicePreferenceIsIndependentAndPreservesSupportedSavedChoice() {
        assertEquals(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID, resolveVoicePreference(null))
        assertEquals(OfflineSpeechModels.HINDI_VOSK_ID, resolveVoicePreference(OfflineSpeechModels.HINDI_VOSK_ID))
        assertEquals(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID, resolveVoicePreference("english-not-installed"))
    }
}
