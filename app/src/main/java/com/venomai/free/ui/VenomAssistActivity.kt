package com.venomai.free.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.venomai.free.MainActivity
import com.venomai.free.data.assistant.VenomAssistantBridge

/**
 * Transparent entry Activity for android.intent.action.ASSIST and android.intent.action.VOICE_COMMAND
 * so Venom AI is discoverable in Android's Default Digital Assistant app list.
 * Validates mic permission & active session bridge, triggers assistant or opens MainActivity,
 * and finishes immediately without leaving a blank task.
 */
class VenomAssistActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val starter = VenomAssistantBridge.onStartAssistantSession
        if (hasMic && starter != null) {
            starter.invoke(true, "assist_activity")
        } else {
            val launch = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (hasMic) putExtra("venom_auto_start_live", true)
            }
            runCatching { startActivity(launch) }
        }
        finish()
    }
}
