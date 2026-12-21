package com.svanamsofts.kiranichiti.voice

/** Per-capture endpoint de-duplication; reset for each new capture. */
internal class RecognitionResultGate {
    private val endpointPhrases = mutableSetOf<String>()
    @Synchronized fun onEndpointResult(text: String): Boolean {
        val value = text.trim()
        return value.isNotEmpty() && endpointPhrases.add(value)
    }
    @Synchronized fun onCaptureFinal(text: String): Boolean {
        val value = text.trim()
        return value.isNotEmpty() && !endpointPhrases.contains(value)
    }
    @Synchronized fun reset() { endpointPhrases.clear() }
}
