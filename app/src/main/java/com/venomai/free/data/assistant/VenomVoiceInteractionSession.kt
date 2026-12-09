package com.venomai.free.data.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.view.View
import androidx.core.content.ContextCompat
import com.venomai.free.MainActivity
import com.venomai.free.data.wakeword.VenomPopupHandle
import com.venomai.free.data.wakeword.VenomPopupViewFactory

/**
 * Renders the same compact Venom AI bottom popup UI inside Android's native
 * Default Digital Assistant session window.
 * Tracks explicit session ownership (startedByThisSession) so onHide() only stops
 * a session started by this VoiceInteractionSession instance.
 */
class VenomVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    private var popupHandle: VenomPopupHandle? = null
    private var startedByThisSession: Boolean = false

    override fun onCreateContentView(): View {
        val handle = VenomPopupViewFactory.create(
            context = context,
            initialStatus = "I'm listening...",
            animate = true,
            onCloseClicked = { finish() }
        )
        popupHandle = handle
        return handle.rootView
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasMic) {
            popupHandle?.updateStatus("Microphone permission required")
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            finish()
            return
        }

        VenomAssistantBridge.onOverlayStatusListener = { label ->
            popupHandle?.updateStatus(label)
        }
        VenomAssistantBridge.onOverlayLevelListener = { lvl ->
            popupHandle?.updateLevel(lvl)
        }

        val starter = VenomAssistantBridge.onStartAssistantSession
        if (starter != null && !VenomAssistantBridge.sessionActiveFlag.get()) {
            startedByThisSession = true
            starter.invoke(false, "default_assistant")
        } else if (starter == null) {
            // App process not warm yet — launch MainActivity cleanly
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra("venom_auto_start_live", true)
            }
            runCatching { context.startActivity(intent) }
            finish()
        }
    }

    override fun onHide() {
        super.onHide()
        popupHandle?.stopAnimations()
        VenomAssistantBridge.onOverlayStatusListener = null
        VenomAssistantBridge.onOverlayLevelListener = null
        if (startedByThisSession) {
            startedByThisSession = false
            VenomAssistantBridge.onStopAssistantSession?.invoke("assistant_session_hidden")
        }
    }
}
