package com.svanamsofts.kiranichiti.voice

/** Tracks voice-created rows only, in insertion order. */
internal class VoiceAdditionHistory {
    private val ids = mutableListOf<String>()
    fun record(id: String) { ids.remove(id); ids.add(id) }
    fun confirm(id: String) { ids.remove(id) }
    fun remove(id: String) { ids.remove(id) }
    fun consume(id: String) { ids.remove(id) }
    fun clear() { ids.clear() }
    fun latestExisting(activeIds: Set<String>): String? {
        ids.removeAll { it !in activeIds }
        return ids.lastOrNull()
    }
}
