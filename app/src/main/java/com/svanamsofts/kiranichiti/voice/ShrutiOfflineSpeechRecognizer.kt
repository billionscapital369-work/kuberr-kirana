package com.svanamsofts.kiranichiti.voice

import android.content.Context
import com.svanamsofts.kiranichiti.speech.EngineInitializationResult
import com.svanamsofts.kiranichiti.speech.OfflineSpeechEngine
import com.svanamsofts.kiranichiti.speech.ShrutiModelStore
import com.svanamsofts.kiranichiti.speech.SpeechLanguage
import com.svanamsofts.kiranichiti.speech.SpeechRecognitionEvent
import com.svanamsofts.kiranichiti.speech.SpeechSessionConfiguration
import com.svanamsofts.kiranichiti.speech.shruti.NeedleNativeBridge
import com.svanamsofts.kiranichiti.speech.shruti.ShrutiNeedleKannadaEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Adapter preserving the established billing app's capture IDs, queue and review gates. */
class ShrutiOfflineSpeechRecognizer(
    context: Context,
    private val listener: OfflineSpeechRecognizer.Listener,
    private val catalogueKeywords: List<String> = emptyList(),
    private val engine: OfflineSpeechEngine = ShrutiNeedleKannadaEngine(context.applicationContext),
) : OfflineSpeechRecognizer {
    private val appContext = context.applicationContext
    override val descriptor: OfflineSpeechModel =
        requireNotNull(OfflineSpeechModels.find(OfflineSpeechModels.SHRUTI_NEEDLE_ID))

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var activeCaptureId: Long? = null
    @Volatile private var operationJob: Job? = null

    private val eventJob = scope.launch {
        engine.observeResults().collect { event ->
            val captureId = activeCaptureId ?: return@collect
            when (event) {
                is SpeechRecognitionEvent.PartialTranscript -> {
                    val partial = listOf(event.committedText, event.pendingText)
                        .filter(String::isNotBlank).joinToString(" ").trim()
                    if (partial.isNotBlank()) listener.onPartialTranscript(partial, captureId)
                }
                is SpeechRecognitionEvent.Error -> {
                    if (activeCaptureId == captureId) {
                        activeCaptureId = null
                        listener.onRecognitionError(event.message, captureId)
                        scope.launch { runCatching { engine.cancelListening() } }
                    }
                }
                is SpeechRecognitionEvent.Stopped -> {
                    if (activeCaptureId == captureId) {
                        activeCaptureId = null
                        if (event.result.cancelled) return@collect
                        val message = event.result.errorMessage
                        if (message != null && event.result.text.isBlank()) {
                            listener.onRecognitionError(message, captureId)
                        } else {
                            listener.onCaptureFinalTranscript(
                                event.result.text,
                                captureId,
                                deliver = event.result.text.isNotBlank(),
                            )
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    override suspend fun isModelAvailable(): Boolean = withContext(Dispatchers.IO) {
        NeedleNativeBridge.isLibraryLoaded() &&
            NeedleNativeBridge.isSupportedAbi() &&
            ShrutiModelStore.resolveInstalledModelFile(appContext) != null
    }

    override suspend fun prepare() {
        when (val result = engine.initialize()) {
            is EngineInitializationResult.Ready -> Unit
            is EngineInitializationResult.NotInstalled -> throw IllegalStateException(result.reason)
            is EngineInitializationResult.Error -> throw IllegalStateException(result.message, result.cause)
        }
    }

    override suspend fun awaitIdle() {
        operationJob?.join()
    }

    override fun startListening(onCaptureStarted: (Long) -> Unit): Long {
        check(activeCaptureId == null) { "Shruti recording is already active." }
        val captureId = RecognitionCaptureIds.next()
        activeCaptureId = captureId
        onCaptureStarted(captureId)
        operationJob = scope.launch {
            try {
                engine.startListening(
                    SpeechSessionConfiguration(
                        language = SpeechLanguage.KANNADA,
                        explicitLanguageHint = null,
                        keywords = (catalogueKeywords + DEFAULT_KIRANA_KEYWORDS).filter(String::isNotBlank).distinct().take(128),
                        continuousMode = true,
                        sampleRateHz = 16_000,
                    ),
                )
            } catch (error: Throwable) {
                if (activeCaptureId == captureId) {
                    activeCaptureId = null
                    listener.onRecognitionError(
                        error.message?.takeIf(String::isNotBlank) ?: VoiceCaptureMessages.KANNADA_RECOGNITION_FAILED,
                        captureId,
                    )
                }
            }
        }
        return captureId
    }

    override fun stopListening() {
        val captureId = activeCaptureId ?: return
        operationJob = scope.launch {
            try {
                engine.stopListening()
            } catch (error: Throwable) {
                if (activeCaptureId == captureId) {
                    activeCaptureId = null
                    listener.onRecognitionError(
                        error.message?.takeIf(String::isNotBlank) ?: VoiceCaptureMessages.KANNADA_RECOGNITION_FAILED,
                        captureId,
                    )
                }
            }
        }
    }

    override fun cancelListening() {
        activeCaptureId = null
        operationJob = scope.launch { runCatching { engine.cancelListening() } }
    }

    override fun close() {
        activeCaptureId = null
        eventJob.cancel()
        scope.launch { runCatching { engine.release() } }.invokeOnCompletion { scope.cancel() }
    }

    private companion object {
        val DEFAULT_KIRANA_KEYWORDS = listOf(
            "ಅಕ್ಕಿ", "akki", "rice", "ಸಕ್ಕರೆ", "sakkare", "sugar", "ಗೋಧಿ", "wheat",
            "ಎಣ್ಣೆ", "enne", "oil", "ಹಾಲು", "haalu", "milk", "ಉಪ್ಪು", "uppu", "salt",
            "ತೊಗರಿ ಬೇಳೆ", "toor dal", "ಕಡಲೆ ಬೇಳೆ", "chana dal", "ಅವಲಕ್ಕಿ", "avalakki",
            "ರಾಗಿ", "ragi", "ಜೋಳ", "jowar", "ಈರುಳ್ಳಿ", "eerulli", "onion",
            "ಆಲೂಗಡ್ಡೆ", "alugadde", "potato", "ಟೊಮೇಟೊ", "tomato", "ಮೆಣಸಿನ ಪುಡಿ",
            "chilli powder", "ಅರಿಶಿನ", "arishina", "turmeric", "ಜೀರಿಗೆ", "jeera",
            "ಸಾಸಿವೆ", "sasive", "mustard", "ಕೊತ್ತಂಬರಿ", "kothambari", "coriander",
            "ತೆಂಗಿನಕಾಯಿ", "coconut", "ಬಾಳೆಹಣ್ಣು", "banana", "ಸಾಬೂನು", "soap",
            "ಚಹಾ", "tea", "ಕಾಫಿ", "coffee", "bread", "biscuit", "ಮಸಾಲೆ", "masala",
        )
    }
}
