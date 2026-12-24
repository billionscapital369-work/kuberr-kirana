package com.svanamsofts.kiranichiti.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSpeechModelSelectionTest {
    @Test fun shrutiIsBundledKannadaEnglishDefaultCandidateAndKeepsLegacyFallbacks() {
        val model = requireNotNull(OfflineSpeechModels.find(OfflineSpeechModels.SHRUTI_NEEDLE_ID))
        assertTrue(model.availableOffline)
        assertTrue(model.languages.contains(SpeechLanguage.KANNADA))
        assertTrue(model.languages.contains(SpeechLanguage.MIXED_KN_EN))
        assertEquals(OfflineSpeechBackend.SHRUTI_NEEDLE, OfflineSpeechModelSelector.select(OfflineSpeechModels.SHRUTI_NEEDLE_ID))
    }

    @Test fun hindiModelIsBundledAndSelectableOffline() {
        val model = requireNotNull(OfflineSpeechModels.find(OfflineSpeechModels.HINDI_VOSK_ID))
        assertTrue(model.availableOffline)
        assertEquals(setOf(SpeechLanguage.HINDI), model.languages)
        assertEquals(OfflineSpeechBackend.HINDI_VOSK, OfflineSpeechModelSelector.select(OfflineSpeechModels.HINDI_VOSK_ID))
    }

    @Test fun indianEnglishRemainsSelectableButCorrectlyReportsMissingModelPack() {
        val model = requireNotNull(OfflineSpeechModels.find(OfflineSpeechModels.ENGLISH_VOSK_ID))
        assertFalse(model.availableOffline)
        assertTrue(model.unavailableReason.orEmpty().contains("not bundled"))
        assertEquals(OfflineSpeechBackend.ENGLISH_VOSK, OfflineSpeechModelSelector.select(OfflineSpeechModels.ENGLISH_VOSK_ID))
    }

    @Test fun kannadaRemainsSelectableButCorrectlyReportsMissingAcousticModel() {
        val model = requireNotNull(OfflineSpeechModels.find(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID))
        assertFalse(model.availableOffline)
        assertTrue(model.unavailableReason.orEmpty().contains("acoustic model pack"))
        assertEquals(OfflineSpeechBackend.KANNADA_SHERPA, OfflineSpeechModelSelector.select(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID, enableKannada = true))
    }
}
