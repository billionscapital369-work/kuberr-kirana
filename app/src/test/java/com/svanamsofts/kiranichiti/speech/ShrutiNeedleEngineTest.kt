package com.svanamsofts.kiranichiti.speech

import com.svanamsofts.kiranichiti.speech.shruti.NeedleBridge
import com.svanamsofts.kiranichiti.speech.shruti.NeedleLoadOutcome
import com.svanamsofts.kiranichiti.speech.shruti.NeedleNativeBridge
import com.svanamsofts.kiranichiti.speech.shruti.NeedleStreamOutput
import com.svanamsofts.kiranichiti.speech.shruti.ShrutiNeedleKannadaEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ShrutiNeedleEngineTest {

    private class FakeNeedleBridge(
        var supportedAbi: Boolean = true,
        var mask: Int = 2,
        var streamReplies: ArrayDeque<NeedleStreamOutput> = ArrayDeque(),
        var stopReply: NeedleStreamOutput = NeedleStreamOutput(ok = true, text = ""),
    ) : NeedleBridge {
        var loadCalls = 0
        var lastLanguage: String? = null
        var lastKeywords: String? = null
        var stopCalls = 0

        override fun isLibraryLoaded(): Boolean = true
        override fun isSupportedAbi(): Boolean = supportedAbi
        override fun loadErrorMessage(): String? = null
        override fun loadModelFile(path: String, modelId: String): NeedleLoadOutcome {
            loadCalls++
            return NeedleLoadOutcome(ok = true, reused = loadCalls > 1, modelsMask = mask)
        }
        override fun modelsMask(): Int = mask
        override fun lastError(): String = ""
        override fun reset() = Unit
        override fun transcribe(pcm: FloatArray, sampleCount: Int, language: String?, keywords: String?, wordTimestamps: Boolean) =
            NeedleStreamOutput(ok = true, text = "ಸಕ್ಕರೆ")
        override fun streamProcess(pcm: FloatArray, sampleCount: Int, language: String?, keywords: String?): NeedleStreamOutput {
            lastLanguage = language
            lastKeywords = keywords
            return streamReplies.removeFirstOrNull() ?: NeedleStreamOutput(ok = true)
        }
        override fun streamStop(): NeedleStreamOutput {
            stopCalls++
            return stopReply
        }
    }

    @Test fun loadsOnceAndStreamsPartialsWithoutDuplicateCommitAndFinalizesTail() = runTest {
        val tempModel = File.createTempFile("shruti-test", ".cact").apply {
            writeBytes(ByteArray(2048))
            deleteOnExit()
        }
        val fake = FakeNeedleBridge(
            streamReplies = ArrayDeque(
                listOf(
                    NeedleStreamOutput(ok = true, text = "ಐದು ಕಿಲೋ", pending = "ಸಕ್ಕ"),
                    NeedleStreamOutput(ok = true, text = "ಐದು ಕಿಲೋ", pending = "ಸಕ್ಕರೆ"), // duplicate committed tail
                )
            ),
            stopReply = NeedleStreamOutput(ok = true, text = "ಸಕ್ಕರೆ", detectedLanguage = "kn"),
        )
        val engine = ShrutiNeedleKannadaEngine(
            context = null,
            bridge = fake,
            modelFileResolver = { tempModel },
            useRealMicrophone = false,
        )

        val init1 = engine.initialize()
        val init2 = engine.initialize()
        assertTrue(init1 is EngineInitializationResult.Ready)
        assertTrue(init2 is EngineInitializationResult.Ready)
        assertEquals(1, fake.loadCalls)

        engine.startListening(
            SpeechSessionConfiguration(
                language = SpeechLanguage.KANNADA,
                explicitLanguageHint = "kn",
                keywords = listOf("ಸಕ್ಕರೆ", "Tata Salt"),
            )
        )

        val partials = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            engine.observeResults().take(2).toList()
        }
        engine.processPcmChunkForTest(FloatArray(16000), languageHint = "kn", keywords = "ಸಕ್ಕರೆ\nTata Salt")
        engine.processPcmChunkForTest(FloatArray(16000), languageHint = "kn", keywords = "ಸಕ್ಕರೆ\nTata Salt")
        val collected = partials.await()

        val lastPartial = collected.filterIsInstance<SpeechRecognitionEvent.PartialTranscript>().last()
        assertEquals("ಐದು ಕಿಲೋ", lastPartial.committedText)
        assertEquals("ಸಕ್ಕರೆ", lastPartial.pendingText)
        assertEquals("kn", fake.lastLanguage)
        assertEquals("ಸಕ್ಕರೆ\nTata Salt", fake.lastKeywords)

        val stopped = engine.stopListening()
        assertEquals("ಐದು ಕಿಲೋ ಸಕ್ಕರೆ", stopped.text)
        assertEquals("kn", stopped.detectedLanguage)
        assertEquals(2, stopped.metrics.duplicateWordsSuppressed)
        assertEquals(1, fake.stopCalls)
    }

    @Test fun cancelClearsStateAndAllowsRepeatedRestart() = runTest {
        val tempModel = File.createTempFile("shruti-test-cancel", ".cact").apply {
            writeBytes(ByteArray(2048))
            deleteOnExit()
        }
        val fake = FakeNeedleBridge(
            streamReplies = ArrayDeque(listOf(NeedleStreamOutput(ok = true, text = "stale"))),
            stopReply = NeedleStreamOutput(ok = true, text = ""),
        )
        val engine = ShrutiNeedleKannadaEngine(
            context = null,
            bridge = fake,
            modelFileResolver = { tempModel },
            useRealMicrophone = false,
        )
        engine.startListening(SpeechSessionConfiguration(language = SpeechLanguage.KANNADA))
        engine.processPcmChunkForTest(FloatArray(16000))
        engine.cancelListening()

        engine.startListening(SpeechSessionConfiguration(language = SpeechLanguage.KANNADA))
        val secondStop = engine.stopListening()
        assertEquals("", secondStop.text)
        assertFalse(secondStop.cancelled)
    }

    @Test fun parsesNeedleJsonResponsesSafely() {
        val okLoad = NeedleNativeBridge.parseLoadJson("""{"ok":true,"reused":false,"modelsMask":2}""")
        assertTrue(okLoad.ok)
        assertEquals(2, okLoad.modelsMask)

        val errLoad = NeedleNativeBridge.parseLoadJson("""{"ok":false,"error":"bad magic"}""")
        assertFalse(errLoad.ok)
        assertEquals("bad magic", errLoad.error)

        val stream = NeedleNativeBridge.parseStreamJson(
            """{"text":"ಎರಡು","pending":"ಕೆಜಿ","language":"kn","received":1.0,"pass_ms":84.5}"""
        )
        assertTrue(stream.ok)
        assertEquals("ಎರಡು", stream.text)
        assertEquals("ಕೆಜಿ", stream.pending)
        assertEquals("kn", stream.detectedLanguage)
        assertEquals(84.5, stream.passMs ?: 0.0, 0.001)
    }

    @Test fun audioResamplerPreserves16kLengthAndDownsamples48kCleanly() {
        val input16k = ShortArray(16000) { 16384 }
        val out16k = AudioCapturePipeline.resamplePcm16ToTarget(input16k, 16000, 16000, 16000)
        assertEquals(16000, out16k.size)
        assertEquals(0.5f, out16k[0], 0.001f)

        val input48k = ShortArray(48000) { 0 }
        val outDown = AudioCapturePipeline.resamplePcm16ToTarget(input48k, 48000, 48000, 16000)
        assertTrue(outDown.size in 15999..16001)
    }

    @Test fun speechLanguageEnumExcludesUrduAndDefaultsToKannada() {
        assertEquals(SpeechLanguage.KANNADA, SpeechLanguage.DEFAULT)
        assertFalse(SpeechLanguage.entries.any { it.code.equals("ur", ignoreCase = true) || it.displayName.contains("Urdu", ignoreCase = true) })
    }
}
