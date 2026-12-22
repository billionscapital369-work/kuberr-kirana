package com.svanamsofts.kiranichiti.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSpeechModelSelectionTest {
    @Test fun indianEnglishIsAvailableAsAnOfflineModel() {
        val model = requireNotNull(OfflineSpeechModels.find(OfflineSpeechModels.ENGLISH_VOSK_ID))
        assertTrue(model.availableOffline)
        assertEquals(setOf(SpeechLanguage.ENGLISH), model.languages)
        assertEquals(OfflineSpeechBackend.ENGLISH_VOSK, OfflineSpeechModelSelector.select(OfflineSpeechModels.ENGLISH_VOSK_ID))
    }

    @Test fun hindiAndKannadaRemainIndependentlySelectable() {
        assertEquals(OfflineSpeechBackend.HINDI_VOSK, OfflineSpeechModelSelector.select(OfflineSpeechModels.HINDI_VOSK_ID))
        assertEquals(OfflineSpeechBackend.KANNADA_SHERPA, OfflineSpeechModelSelector.select(OfflineSpeechModels.KANNADA_INDICCONFORMER_ID, enableKannada = true))
    }
}
