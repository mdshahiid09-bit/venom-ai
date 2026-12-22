package com.venomai.free.automation

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.venomai.free.MainActivity
import com.venomai.free.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Pure-JVM formatting and drag-clamp math for the floating Pomodoro countdown pill.
 */
object PomodoroOverlayMath {
    fun formatMmSs(remainingSeconds: Int): String {
        val safe = remainingSeconds.coerceAtLeast(0)
        val mins = safe / 60
        val secs = safe % 60
        return "%02d:%02d".format(mins, secs)
    }

    fun nextToggleLabel(isPaused: Boolean): String = if (isPaused) "▶" else "⏸"

    fun clampPosition(
        x: Int,
        y: Int,
        overlayWidth: Int,
        overlayHeight: Int,
        screenWidth: Int,
        screenHeight: Int,
        marginPx: Int = 8
    ): Pair<Int, Int> {
        val maxX = (screenWidth - overlayWidth - marginPx).coerceAtLeast(marginPx)
        val maxY = (screenHeight - overlayHeight - marginPx).coerceAtLeast(marginPx)
        return x.coerceIn(marginPx, maxX) to y.coerceIn(marginPx, maxY)
    }
}

/**
 * Sleek, compact, dark-obsidian cyan floating Pomodoro countdown overlay visible over ANY app.
 * - Smoothly finger-draggable (ACTION_MOVE updates WindowManager.LayoutParams.x/y clamped to screen).
 * - Built-in Pause/Resume and Stop/Close (X) controls.
 * - Cleanly removes its WindowManager view & notification fallback when stopped/finished.
 * - Falls back honestly to an ongoing countdown notification if SYSTEM_ALERT_WINDOW is missing.
 */
object FloatingPomodoroOverlay {

    private const val CHANNEL_ID = "venom_pomodoro_timer_channel"
    private const val NOTIF_ID = 4912

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile private var overlayView: View? = null
    @Volatile private var layoutParams: WindowManager.LayoutParams? = null
    @Volatile private var observerJob: Job? = null
    @Volatile private var timeTextView: TextView? = null
    @Volatile private var phaseTextView: TextView? = null
    @Volatile private var toggleBtn: TextView? = null
    @Volatile private var statusDot: View? = null

    fun canDrawOverlay(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    fun show(context: Context): Boolean {
        val appCtx = context.applicationContext
        ensureObserver(appCtx)
        if (!canDrawOverlay(appCtx)) {
            postOrUpdateFallbackNotification(appCtx, ProductivityToolsEngine.pomodoroState.value)
            return false
        }
        mainHandler.post { attachOverlayOnMain(appCtx) }
        return true
    }

    fun syncWithState(context: Context) {
        val appCtx = context.applicationContext
        val st = ProductivityToolsEngine.pomodoroState.value
        if (st.phase == "IDLE" && !st.isRunning && !st.isPaused) {
            dismiss(appCtx)
            return
        }
        if (canDrawOverlay(appCtx) && overlayView != null) {
            mainHandler.post { renderStateOnMain(st) }
        } else {
            postOrUpdateFallbackNotification(appCtx, st)
        }
    }

    fun dismiss(context: Context) {
        val appCtx = context.applicationContext
        observerJob?.cancel()
        observerJob = null
        mainHandler.post { detachOverlayOnMain(appCtx) }
        cancelFallbackNotification(appCtx)
    }

    private fun ensureObserver(appCtx: Context) {
        if (observerJob?.isActive == true) return
        observerJob = scope.launch {
            ProductivityToolsEngine.pomodoroState.collectLatest { st ->
                if (st.phase == "IDLE" && !st.isRunning && !st.isPaused) {
                    detachOverlayOnMain(appCtx)
                    cancelFallbackNotification(appCtx)
                    observerJob?.cancel()
                    observerJob = null
                } else if (overlayView != null) {
                    renderStateOnMain(st)
                } else if (canDrawOverlay(appCtx)) {
                    attachOverlayOnMain(appCtx)
                } else {
                    postOrUpdateFallbackNotification(appCtx, st)
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlayOnMain(appCtx: Context) {
        val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        if (overlayView != null) {
            renderStateOnMain(ProductivityToolsEngine.pomodoroState.value)
            return
        }
        cancelFallbackNotification(appCtx)

        val dp = { v: Float ->
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, appCtx.resources.displayMetrics).toInt()
        }

        val root = LinearLayout(appCtx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(7f), dp(8f), dp(7f))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24f).toFloat()
                setColor(Color.parseColor("#EB08101A"))
                setStroke(dp(1.5f).coerceAtLeast(2), Color.parseColor("#00E5FF"))
            }
            elevation = dp(10f).toFloat()
        }

        val dot = View(appCtx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(8f), dp(8f)).apply {
                marginEnd = dp(7f)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#00E5FF"))
            }
        }
        statusDot = dot
        root.addView(dot)

        val textCol = LinearLayout(appCtx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(10f)
            }
        }

        val phaseTv = TextView(appCtx).apply {
            text = "FOCUS"
            textSize = 9.5f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#7CEFFF"))
            includeFontPadding = false
            letterSpacing = 0.08f
        }
        phaseTextView = phaseTv
        textCol.addView(phaseTv)

        val timerTv = TextView(appCtx).apply {
            text = PomodoroOverlayMath.formatMmSs(ProductivityToolsEngine.pomodoroState.value.remainingSeconds)
            textSize = 15.5f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.WHITE)
            includeFontPadding = false
        }
        timeTextView = timerTv
        textCol.addView(timerTv)
        root.addView(textCol)

        val pauseResumeTv = TextView(appCtx).apply {
            text = PomodoroOverlayMath.nextToggleLabel(ProductivityToolsEngine.pomodoroState.value.isPaused)
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#00E5FF"))
            layoutParams = LinearLayout.LayoutParams(dp(28f), dp(28f)).apply {
                marginEnd = dp(4f)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2200E5FF"))
            }
            setOnClickListener {
                val cur = ProductivityToolsEngine.pomodoroState.value
                if (cur.isPaused) {
                    ProductivityToolsEngine.resumePomodoro()
                } else {
                    ProductivityToolsEngine.pausePomodoro()
                }
                renderStateOnMain(ProductivityToolsEngine.pomodoroState.value)
            }
        }
        toggleBtn = pauseResumeTv
        root.addView(pauseResumeTv)

        val closeTv = TextView(appCtx).apply {
            text = "✕"
            textSize = 12f
            setTypeface(Typeface.DEFAULT_BOLD)
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#FF7A90"))
            layoutParams = LinearLayout.LayoutParams(dp(28f), dp(28f))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#26FF5277"))
            }
            setOnClickListener {
                ProductivityToolsEngine.stopPomodoro()
                dismiss(appCtx)
            }
        }
        root.addView(closeTv)

        val dm = appCtx.resources.displayMetrics
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels - dp(185f)).coerceAtLeast(dp(16f))
            y = dp(96f)
        }

        // Smooth finger dragging clamped inside screen bounds
        var startX = 0
        var startY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var dragging = false
        val touchSlop = dp(6f)
        root.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartX).toInt()
                    val dy = (event.rawY - touchStartY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        dragging = true
                    }
                    if (dragging) {
                        val metrics = appCtx.resources.displayMetrics
                        val w = if (view.width > 0) view.width else dp(170f)
                        val h = if (view.height > 0) view.height else dp(48f)
                        val (cx, cy) = PomodoroOverlayMath.clampPosition(
                            x = startX + dx,
                            y = startY + dy,
                            overlayWidth = w,
                            overlayHeight = h,
                            screenWidth = metrics.widthPixels,
                            screenHeight = metrics.heightPixels,
                            marginPx = dp(8f)
                        )
                        params.x = cx
                        params.y = cy
                        runCatching { wm.updateViewLayout(view, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(root, params)
            overlayView = root
            layoutParams = params
            renderStateOnMain(ProductivityToolsEngine.pomodoroState.value)
        }.onFailure {
            postOrUpdateFallbackNotification(appCtx, ProductivityToolsEngine.pomodoroState.value)
        }
    }

    private fun renderStateOnMain(st: PomodoroState) {
        val mmss = PomodoroOverlayMath.formatMmSs(st.remainingSeconds)
        timeTextView?.text = mmss
        val phaseLabel = when {
            st.isPaused -> "PAUSED"
            st.phase == "BREAK" -> "BREAK"
            else -> "FOCUS"
        }
        phaseTextView?.text = phaseLabel
        toggleBtn?.text = PomodoroOverlayMath.nextToggleLabel(st.isPaused)
        val accentHex = when {
            st.isPaused -> "#FFC107"
            st.phase == "BREAK" -> "#4ADE80"
            else -> "#00E5FF"
        }
        (statusDot?.background as? GradientDrawable)?.setColor(Color.parseColor(accentHex))
        phaseTextView?.setTextColor(Color.parseColor(accentHex))
    }

    private fun detachOverlayOnMain(appCtx: Context) {
        val view = overlayView ?: return
        overlayView = null
        layoutParams = null
        timeTextView = null
        phaseTextView = null
        toggleBtn = null
        statusDot = null
        runCatching {
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            wm?.removeView(view)
        }
    }

    private fun postOrUpdateFallbackNotification(appCtx: Context, st: PomodoroState) {
        if (st.phase == "IDLE" && !st.isRunning && !st.isPaused) {
            cancelFallbackNotification(appCtx)
            return
        }
        runCatching {
            val mgr = appCtx.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Pomodoro Focus Timer",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Ongoing Pomodoro countdown fallback when Overlay permission is off"
                    setSound(null, null)
                }
                mgr.createNotificationChannel(ch)
            }
            val openIntent = PendingIntent.getActivity(
                appCtx,
                NOTIF_ID,
                Intent(appCtx, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val phaseLabel = if (st.isPaused) "Paused" else st.phase.lowercase().replaceFirstChar { it.uppercase() }
            val mmss = PomodoroOverlayMath.formatMmSs(st.remainingSeconds)
            val notif = NotificationCompat.Builder(appCtx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_venom_notif)
                .setContentTitle("Venom Pomodoro • $phaseLabel ($mmss)")
                .setContentText(
                    st.taskLabel.ifBlank { "Grant Display Over Other Apps for the draggable floating timer pill." }
                )
                .setOngoing(st.isRunning || st.isPaused)
                .setOnlyAlertOnce(true)
                .setContentIntent(openIntent)
                .build()
            mgr.notify(NOTIF_ID, notif)
        }
    }

    private fun cancelFallbackNotification(appCtx: Context) {
        runCatching {
            val mgr = appCtx.getSystemService(NotificationManager::class.java)
            mgr?.cancel(NOTIF_ID)
        }
    }
}
