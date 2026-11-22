package com.example.noscam.speech

import java.util.Collections

object ConversationHistoryManager {
    private val _history = mutableListOf<String>()

    val history: List<String>
        get() = Collections.unmodifiableList(_history)

    fun addSegment(segment: String) {
        val trimmed = segment.trim()
        if (trimmed.isNotBlank()) {
            if (_history.lastOrNull() != trimmed && !_history.contains(trimmed)) {
                _history.add(trimmed)
            }
        }
    }

    fun clear() {
        _history.clear()
    }
}
