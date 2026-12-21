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

    @Test fun sellingNavigationAndCoreActionsAreLocalizedForEveryDisplayLanguage() {
        val keys = listOf("nav_sell", "nav_print", "nav_bills", "nav_settings", "save_bill", "whatsapp_share", "checkout", "catalogue", "product_name", "search_products")
        BillingLanguage.entries.forEach { language ->
            keys.forEach { key -> assertEquals("Missing $key translation for $language", false, billingText(language, key) == key) }
        }
        assertEquals("ಮಾರಾಟ", billingText(BillingLanguage.KANNADA, "nav_sell"))
        assertEquals("बिक्री", billingText(BillingLanguage.HINDI, "nav_sell"))
        assertEquals("Sell", billingText(BillingLanguage.ENGLISH, "nav_sell"))
    }
}
