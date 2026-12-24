package com.svanamsofts.kiranichiti.speech.shruti

data class NeedleLoadOutcome(
    val ok: Boolean,
    val reused: Boolean = false,
    val modelsMask: Int = 0,
    val error: String? = null,
)

data class NeedleStreamOutput(
    val ok: Boolean,
    val text: String = "",
    val pending: String = "",
    val detectedLanguage: String? = null,
    val passMs: Double? = null,
    val receivedSeconds: Double? = null,
    val error: String? = null,
)

interface NeedleBridge {
    fun isLibraryLoaded(): Boolean
    fun isSupportedAbi(): Boolean
    fun loadErrorMessage(): String?
    fun loadModelFile(path: String, modelId: String): NeedleLoadOutcome
    fun modelsMask(): Int
    fun lastError(): String
    fun reset()
    fun transcribe(
        pcm: FloatArray,
        sampleCount: Int,
        language: String?,
        keywords: String?,
        wordTimestamps: Boolean,
    ): NeedleStreamOutput

    fun streamProcess(
        pcm: FloatArray,
        sampleCount: Int,
        language: String?,
        keywords: String?,
    ): NeedleStreamOutput

    fun streamStop(): NeedleStreamOutput
}

/**
 * JNI bridge to app/src/main/cpp/kuberr_needle_jni.cpp wrapping the verified
 * ARM64 Cactus Needle library (commit 80896a6582ec288abc3f39d0026e931975926c60).
 */
object NeedleNativeBridge : NeedleBridge {
    private val libraryLoaded: Boolean
    private val loadThrowableMessage: String?

    init {
        var loaded = false
        var err: String? = null
        try {
            System.loadLibrary("kuberr_needle_jni")
            loaded = true
        } catch (t: UnsatisfiedLinkError) {
            err = "Native library kuberr_needle_jni failed to load: ${t.message}"
        } catch (t: SecurityException) {
            err = "Native library load blocked: ${t.message}"
        }
        libraryLoaded = loaded
        loadThrowableMessage = err
    }

    private external fun nativeIsSupportedAbi(): Boolean
    private external fun nativeLoadModelFile(path: String, modelId: String): String
    private external fun nativeModelsMask(): Int
    private external fun nativeLastError(): String
    private external fun nativeReset()
    private external fun nativeTranscribe(
        pcm: FloatArray,
        sampleCount: Int,
        language: String?,
        keywords: String?,
        wordTimestamps: Boolean,
    ): String

    private external fun nativeStreamProcess(
        pcm: FloatArray,
        sampleCount: Int,
        language: String?,
        keywords: String?,
    ): String

    private external fun nativeStreamStop(): String

    override fun isLibraryLoaded(): Boolean = libraryLoaded

    override fun isSupportedAbi(): Boolean = libraryLoaded && nativeIsSupportedAbi()

    override fun loadErrorMessage(): String? = loadThrowableMessage

    override fun loadModelFile(path: String, modelId: String): NeedleLoadOutcome {
        if (!libraryLoaded) return NeedleLoadOutcome(ok = false, error = loadThrowableMessage)
        val raw = nativeLoadModelFile(path, modelId)
        return parseLoadJson(raw)
    }

    override fun modelsMask(): Int = if (libraryLoaded) nativeModelsMask() else 0

    override fun lastError(): String = if (libraryLoaded) nativeLastError() else (loadThrowableMessage ?: "Library not loaded")

    override fun reset() {
        if (libraryLoaded) nativeReset()
    }

    override fun transcribe(
        pcm: FloatArray,
        sampleCount: Int,
        language: String?,
        keywords: String?,
        wordTimestamps: Boolean,
    ): NeedleStreamOutput {
        if (!libraryLoaded) return NeedleStreamOutput(ok = false, error = loadThrowableMessage)
        return parseStreamJson(nativeTranscribe(pcm, sampleCount, language, keywords, wordTimestamps))
    }

    override fun streamProcess(
        pcm: FloatArray,
        sampleCount: Int,
        language: String?,
        keywords: String?,
    ): NeedleStreamOutput {
        if (!libraryLoaded) return NeedleStreamOutput(ok = false, error = loadThrowableMessage)
        return parseStreamJson(nativeStreamProcess(pcm, sampleCount, language, keywords))
    }

    override fun streamStop(): NeedleStreamOutput {
        if (!libraryLoaded) return NeedleStreamOutput(ok = false, error = loadThrowableMessage)
        return parseStreamJson(nativeStreamStop())
    }

    internal fun parseLoadJson(raw: String): NeedleLoadOutcome {
        val ok = extractBoolean(raw, "ok") ?: return NeedleLoadOutcome(ok = false, error = "Invalid JSON from Needle JNI.")
        return if (ok) {
            NeedleLoadOutcome(
                ok = true,
                reused = extractBoolean(raw, "reused") ?: false,
                modelsMask = extractNumber(raw, "modelsMask")?.toInt() ?: 0,
            )
        } else {
            NeedleLoadOutcome(ok = false, error = extractString(raw, "error") ?: "Unknown Needle load error")
        }
    }

    internal fun parseStreamJson(raw: String): NeedleStreamOutput {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) {
            return NeedleStreamOutput(ok = false, error = "Invalid JSON from Needle JNI.")
        }
        val okField = extractBoolean(trimmed, "ok")
        if (okField == false) {
            return NeedleStreamOutput(ok = false, error = extractString(trimmed, "error") ?: "Unknown Needle inference error")
        }
        return NeedleStreamOutput(
            ok = true,
            text = extractString(trimmed, "text") ?: "",
            pending = extractString(trimmed, "pending") ?: "",
            detectedLanguage = extractString(trimmed, "language")?.takeIf { it.isNotBlank() },
            passMs = extractNumber(trimmed, "pass_ms"),
            receivedSeconds = extractNumber(trimmed, "received"),
        )
    }

    private fun extractBoolean(json: String, key: String): Boolean? {
        val m = Regex("\"$key\"\\s*:\\s*(true|false)").find(json) ?: return null
        return m.groupValues[1] == "true"
    }

    private fun extractNumber(json: String, key: String): Double? {
        val m = Regex("\"$key\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)").find(json) ?: return null
        return m.groupValues[1].toDoubleOrNull()
    }

    private fun extractString(json: String, key: String): String? {
        val pattern = Regex("\"$key\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
        val m = pattern.find(json) ?: return null
        return unescapeJsonString(m.groupValues[1])
    }

    private fun unescapeJsonString(raw: String): String = buildString(raw.length) {
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    '"' -> append('"')
                    '\\' -> append('\\')
                    '/' -> append('/')
                    'b' -> append('\b')
                    'f' -> append('\u000C')
                    'n' -> append('\n')
                    'r' -> append('\r')
                    't' -> append('\t')
                    'u' -> if (i + 5 < raw.length) {
                        raw.substring(i + 2, i + 6).toIntOrNull(16)?.let { append(it.toChar()) }
                        i += 4
                    }
                    else -> append(next)
                }
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }
}
