package com.venomai.free.overlay

/**
 * Shared reactive state for the Wake Word Voice Bottom Sheet Overlay.
 * Bound to the active Gemini Live / Voice session via StateFlow.
 */
sealed class OverlayState {
    data class Listening(
        val transcript: String = "",
        val statusText: String = "Listening…",
        val mainText: String = "Speak now…"
    ) : OverlayState()

    data class Processing(
        val transcript: String = "",
        val statusText: String = "Thinking…"
    ) : OverlayState()

    data class Speaking(
        val transcript: String = "",
        val replyText: String = "",
        val statusText: String = "Venom AI"
    ) : OverlayState()

    data class Executing(
        val actionLabel: String,
        val statusText: String = actionLabel
    ) : OverlayState()

    data class Error(
        val message: String,
        val canRetry: Boolean = true
    ) : OverlayState()

    data object Idle : OverlayState()
}
