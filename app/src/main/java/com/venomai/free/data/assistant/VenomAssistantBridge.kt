package com.venomai.free.data.assistant

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-local bridge connecting Android Default Digital Assistant components
 * (VenomAssistActivity, VenomVoiceInteractionSession) with VenomViewModel.
 */
object VenomAssistantBridge {

    /** Single shared session flag preventing concurrent wake + Gemini Live mic ownership. */
    val sessionActiveFlag = AtomicBoolean(false)

    @Volatile
    var onStartAssistantSession: ((showOverlay: Boolean, source: String) -> Unit)? = null

    @Volatile
    var onStopAssistantSession: ((reason: String) -> Unit)? = null

    @Volatile
    var onOverlayStatusListener: ((String) -> Unit)? = null

    @Volatile
    var onOverlayLevelListener: ((Float) -> Unit)? = null

    fun notifyStatus(label: String) {
        onOverlayStatusListener?.invoke(label)
    }

    fun notifyLevel(level: Float) {
        onOverlayLevelListener?.invoke(level)
    }
}
