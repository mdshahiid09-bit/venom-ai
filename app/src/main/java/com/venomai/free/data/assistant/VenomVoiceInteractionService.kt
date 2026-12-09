package com.venomai.free.data.assistant

import android.service.voice.VoiceInteractionService

/**
 * Android Default Digital Assistant VoiceInteractionService entry point.
 * Declared in AndroidManifest.xml with BIND_VOICE_INTERACTION and @xml/venom_interaction_service.
 */
class VenomVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }
}
