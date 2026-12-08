package com.discipline.assistant.voice

import kotlinx.coroutines.flow.MutableStateFlow

enum class Phase { IDLE, WAKE, LISTENING, THINKING, SPEAKING }

/** Shared UI state, written by ListeningService and read by the dashboard. */
object AssistantState {
    val phase = MutableStateFlow(Phase.IDLE)
    val level = MutableStateFlow(0f)          // 0..1 microphone level while listening
    val transcript = MutableStateFlow("")
    val reply = MutableStateFlow("")
}
