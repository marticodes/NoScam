package com.example.noscam.voice

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

object CheckInManager {
    private val _incomingCheckIn = MutableStateFlow(value = false)
    val incomingCheckIn: StateFlow<Boolean> = _incomingCheckIn.asStateFlow()

    private val _startVoiceCallEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val startVoiceCallEvent: SharedFlow<Unit> = _startVoiceCallEvent.asSharedFlow()

    fun triggerIncomingCheckIn() {
        _incomingCheckIn.value = true
    }

    fun answerCheckIn() {
        _incomingCheckIn.value = false
        _startVoiceCallEvent.tryEmit(Unit)
    }

    fun declineCheckIn() {
        _incomingCheckIn.value = false
    }
}
