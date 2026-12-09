package com.venomai.free.data.assistant

import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Compatibility stub RecognitionService required by Android's VoiceInteractionService metadata.
 * Does NOT pretend to perform speech recognition; cleanly reports ERROR_CLIENT.
 */
class VenomRecognitionService : RecognitionService() {

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        runCatching { listener?.error(SpeechRecognizer.ERROR_CLIENT) }
    }

    override fun onCancel(listener: Callback?) {
        // No-op cleanup
    }

    override fun onStopListening(listener: Callback?) {
        runCatching { listener?.error(SpeechRecognizer.ERROR_CLIENT) }
    }
}
