package com.whisperbubble.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class BubblePhase {
    IDLE,
    RECORDING,
    TRANSCRIBING,
    POST_PROCESSING
}

data class BubbleUiState(
    val serviceRunning: Boolean = false,
    val isTextFieldFocused: Boolean = false,
    val phase: BubblePhase = BubblePhase.IDLE,
    val amplitude: Float = 0f,
    val lastMessage: String? = null,
    val lastError: String? = null
)

object BubbleStateHolder {
    private val _state = MutableStateFlow(BubbleUiState())
    val state: StateFlow<BubbleUiState> = _state.asStateFlow()

    fun update(transform: (BubbleUiState) -> BubbleUiState) {
        _state.value = transform(_state.value)
    }
}
