package com.svanamsofts.kiranichiti.voice

/** Per-capture endpoint/final reconciliation; reset for each new capture. */
internal class RecognitionResultGate {
    private val endpointCounts = LinkedHashMap<String, Int>(16, 0.75f, true)
    private var captureFinalSeen = false

    @Synchronized fun onEndpointResult(text: String): Boolean {
        val value = text.trim()
        if (value.isEmpty()) return false
        endpointCounts[value] = Math.addExact(endpointCounts[value] ?: 0, 1)
        while (endpointCounts.size > MAX_TRACKED_ENDPOINTS) {
            endpointCounts.entries.iterator().run { next(); remove() }
        }
        return true
    }

    @Synchronized fun onCaptureFinal(text: String): Boolean {
        val value = text.trim()
        if (captureFinalSeen) return false
        captureFinalSeen = true
        if (value.isEmpty()) return false
        val endpointCount = endpointCounts[value] ?: 0
        if (endpointCount > 0) {
            if (endpointCount == 1) endpointCounts.remove(value) else endpointCounts[value] = endpointCount - 1
            return false
        }
        return true
    }

    @Synchronized fun reset() {
        endpointCounts.clear()
        captureFinalSeen = false
    }

    private companion object {
        const val MAX_TRACKED_ENDPOINTS = 128
    }
}
