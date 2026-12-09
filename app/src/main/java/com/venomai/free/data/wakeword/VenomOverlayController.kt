package com.venomai.free.data.wakeword

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager

/**
 * Manages the single compact Gemini-inspired dark bottom overlay card via WindowManager.
 * - Checks Settings.canDrawOverlays before attaching; never crashes if overlay permission is OFF.
 * - Guarantees at most one overlay attached at a time.
 * - Supports configurable silence timeout (5 / 8 / 15 seconds, default 8s).
 * - On dismiss: removes view immediately, clears references, cancels timers/animations,
 *   and triggers callback so the wake engine suppresses re-triggers for 4 seconds.
 */
object VenomOverlayController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var activeHandle: VenomPopupHandle? = null
    private var silenceTimeoutMs: Long = 8000L
    private var onDismissedCallback: ((reason: String) -> Unit)? = null

    private val silenceRunnable = Runnable {
        dismiss(reason = "silence_timeout")
    }

    fun isShowing(): Boolean = activeHandle != null

    fun canShowOverlay(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
    }

    fun show(
        context: Context,
        initialStatus: String = "I'm listening...",
        animate: Boolean = true,
        silenceTimeoutSec: Int = 8,
        onDismissed: (reason: String) -> Unit
    ): Boolean {
        if (!canShowOverlay(context)) return false
        silenceTimeoutMs = (silenceTimeoutSec.coerceIn(5, 30)) * 1000L
        onDismissedCallback = onDismissed

        mainHandler.post {
            if (activeHandle != null) {
                activeHandle?.updateStatus(initialStatus)
                resetSilenceTimer()
                return@post
            }
            val appCtx = context.applicationContext
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            val handle = VenomPopupViewFactory.create(
                context = appCtx,
                initialStatus = initialStatus,
                animate = animate,
                onCloseClicked = { dismiss(reason = "manual_close") }
            )
            val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM
            }

            runCatching {
                wm.addView(handle.rootView, params)
                windowManager = wm
                activeHandle = handle
                resetSilenceTimer()
            }.onFailure {
                handle.stopAnimations()
                activeHandle = null
            }
        }
        return true
    }

    fun updateStatus(statusLabel: String) {
        activeHandle?.updateStatus(statusLabel)
        if (statusLabel.contains("speaking", ignoreCase = true) ||
            statusLabel.contains("Thinking", ignoreCase = true)
        ) {
            resetSilenceTimer()
        }
    }

    fun updateAudioLevel(level: Float) {
        activeHandle?.updateLevel(level)
        if (level >= 0.14f) {
            resetSilenceTimer()
        }
    }

    fun resetSilenceTimer() {
        mainHandler.removeCallbacks(silenceRunnable)
        if (activeHandle != null) {
            mainHandler.postDelayed(silenceRunnable, silenceTimeoutMs)
        }
    }

    fun dismiss(reason: String = "programmatic") {
        mainHandler.post {
            mainHandler.removeCallbacks(silenceRunnable)
            val handle = activeHandle
            val wm = windowManager
            val cb = onDismissedCallback
            activeHandle = null
            windowManager = null
            onDismissedCallback = null

            if (handle != null) {
                handle.stopAnimations()
                runCatching { wm?.removeViewImmediate(handle.rootView) }
                    .onFailure { runCatching { wm?.removeView(handle.rootView) } }
                cb?.invoke(reason)
            }
        }
    }
}
