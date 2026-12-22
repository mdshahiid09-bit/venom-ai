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
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.venomai.free.MainActivity
import com.venomai.free.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Pure-JVM formatting, state labels, and drag-clamp math for the floating Pomodoro countdown pill.
 * Contains ZERO emoji characters.
 */
object PomodoroOverlayMath {
    const val LABEL_FOCUS = "FOCUS"
    const val LABEL_BREAK = "BREAK"
    const val LABEL_PAUSED = "PAUSED"
    const val LABEL_DONE = "DONE"
    const val COMPLETION_MESSAGE = "Focus session complete ho gaya! Badhiya kaam kiya -- ab thoda break le lo."
    const val DONE_AUTO_DISMISS_MS = 3_000L

    fun formatMmSs(remainingSeconds: Int): String {
        val safe = remainingSeconds.coerceAtLeast(0)
        val mins = safe / 60
        val secs = safe % 60
        return "%02d:%02d".format(mins, secs)
    }

    fun phaseLabelFor(state: PomodoroState): String = when {
        state.phase == LABEL_DONE -> LABEL_DONE
        state.isPaused -> LABEL_PAUSED
        state.phase == LABEL_BREAK -> LABEL_BREAK
        else -> LABEL_FOCUS
    }

    fun shouldShowPlayIcon(isPaused: Boolean): Boolean = isPaused

    fun hasNoEmojiOrPictograph(text: String): Boolean {
        val forbidden = setOf('\u23F8', '\u25B6', '\u2715', '\u274C', '\u23F0', '\u23F1', '\u23F3')
        for (ch in text) {
            if (ch in forbidden) return false
            val type = Character.getType(ch)
            if (type == Character.OTHER_SYMBOL.toInt() || type == Character.SURROGATE.toInt()) {
                return false
            }
        }
        return true
    }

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
 * - Uses crisp Android Vector Drawables ONLY (zero emojis / text glyphs).
 * - Smoothly finger-draggable (ACTION_MOVE updates WindowManager.LayoutParams.x/y clamped to screen).
 * - Built-in Pause/Play and Close controls synced identically with voice commands.
 * - On completion (00:00): subtle haptic pulse + brief chime (NO local TTS engine),
 *   shows DONE for 3 seconds, posts completion notification fallback if Live voice is idle,
 *   then cleanly calls WindowManager.removeView().
 */
object FloatingPomodoroOverlay {

    private const val CHANNEL_ID = "venom_pomodoro_timer_channel"
    private const val COMPLETION_CHANNEL_ID = "venom_pomodoro_done_channel"
    private const val NOTIF_ID = 4912
    private const val COMPLETION_NOTIF_ID = 4913

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile private var overlayView: View? = null
    @Volatile private var layoutParams: WindowManager.LayoutParams? = null
    @Volatile private var observerJob: Job? = null
    @Volatile private var doneDismissJob: Job? = null
    @Volatile private var lastHandledCompletionSeq: Int = 0
    @Volatile private var timeTextView: TextView? = null
    @Volatile private var phaseTextView: TextView? = null
    @Volatile private var toggleIconView: ImageView? = null
    @Volatile private var timerIconView: ImageView? = null

    fun canDrawOverlay(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    fun show(context: Context): Boolean {
        val appCtx = context.applicationContext
        doneDismissJob?.cancel()
        doneDismissJob = null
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
        doneDismissJob?.cancel()
        doneDismissJob = null
        observerJob?.cancel()
        observerJob = null
        mainHandler.post { detachOverlayOnMain(appCtx) }
        cancelFallbackNotification(appCtx)
    }

    private fun ensureObserver(appCtx: Context) {
        if (observerJob?.isActive == true) return
        observerJob = scope.launch {
            ProductivityToolsEngine.pomodoroState.collectLatest { st ->
                when {
                    st.phase == PomodoroOverlayMath.LABEL_DONE -> {
                        if (overlayView != null) {
                            renderStateOnMain(st)
                        } else if (canDrawOverlay(appCtx)) {
                            attachOverlayOnMain(appCtx)
                        }
                        if (st.completionSeq > lastHandledCompletionSeq) {
                            lastHandledCompletionSeq = st.completionSeq
                            handleCompletionFeedback(appCtx, st)
                        }
                    }
                    st.phase == "IDLE" && !st.isRunning && !st.isPaused -> {
                        detachOverlayOnMain(appCtx)
                        cancelFallbackNotification(appCtx)
                        observerJob?.cancel()
                        observerJob = null
                    }
                    overlayView != null -> renderStateOnMain(st)
                    canDrawOverlay(appCtx) -> attachOverlayOnMain(appCtx)
                    else -> postOrUpdateFallbackNotification(appCtx, st)
                }
            }
        }
    }

    private fun handleCompletionFeedback(appCtx: Context, st: PomodoroState) {
        // Subtle haptic pulse (no runtime permission / no local TTS)
        runCatching {
            overlayView?.performHapticFeedback(
                HapticFeedbackConstants.LONG_PRESS,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            )
        }
        // Brief notification chime (NO local TTS)
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            RingtoneManager.getRingtone(appCtx, uri)?.play()
        }
        cancelFallbackNotification(appCtx)
        if (!st.lastCompletionSpokenByLive) {
            postCompletionFallbackNotification(
                appCtx,
                st.completionMessage.ifBlank { PomodoroOverlayMath.COMPLETION_MESSAGE }
            )
        }
        doneDismissJob?.cancel()
        doneDismissJob = scope.launch {
            delay(PomodoroOverlayMath.DONE_AUTO_DISMISS_MS)
            ProductivityToolsEngine.stopPomodoro()
            detachOverlayOnMain(appCtx)
            observerJob?.cancel()
            observerJob = null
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
            setPadding(dp(10f), dp(6f), dp(7f), dp(6f))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24f).toFloat()
                setColor(Color.parseColor("#EB08101A"))
                setStroke(dp(1.5f).coerceAtLeast(2), Color.parseColor("#00E5FF"))
            }
            elevation = dp(10f).toFloat()
        }

        val timerIcon = ImageView(appCtx).apply {
            setImageResource(R.drawable.ic_pomodoro_timer)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            layoutParams = LinearLayout.LayoutParams(dp(16f), dp(16f)).apply {
                marginEnd = dp(7f)
            }
        }
        timerIconView = timerIcon
        root.addView(timerIcon)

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
            text = PomodoroOverlayMath.phaseLabelFor(ProductivityToolsEngine.pomodoroState.value)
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

        val pausePlayIcon = ImageView(appCtx).apply {
            val isPaused = ProductivityToolsEngine.pomodoroState.value.isPaused
            setImageResource(
                if (PomodoroOverlayMath.shouldShowPlayIcon(isPaused)) R.drawable.ic_pomodoro_play else R.drawable.ic_pomodoro_pause
            )
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = dp(6f)
            setPadding(pad, pad, pad, pad)
            contentDescription = if (isPaused) "Resume timer" else "Pause timer"
            layoutParams = LinearLayout.LayoutParams(dp(30f), dp(30f)).apply {
                marginEnd = dp(5f)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2400E5FF"))
            }
            setOnClickListener {
                val cur = ProductivityToolsEngine.pomodoroState.value
                if (cur.phase == PomodoroOverlayMath.LABEL_DONE) {
                    ProductivityToolsEngine.stopPomodoro()
                    dismiss(appCtx)
                    return@setOnClickListener
                }
                if (cur.isPaused) {
                    ProductivityToolsEngine.resumePomodoro()
                } else {
                    ProductivityToolsEngine.pausePomodoro()
                }
                renderStateOnMain(ProductivityToolsEngine.pomodoroState.value)
            }
        }
        toggleIconView = pausePlayIcon
        root.addView(pausePlayIcon)

        val closeIcon = ImageView(appCtx).apply {
            setImageResource(R.drawable.ic_pomodoro_close)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = dp(7f)
            setPadding(pad, pad, pad, pad)
            contentDescription = "Close timer"
            layoutParams = LinearLayout.LayoutParams(dp(30f), dp(30f))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#26FF6B7A"))
            }
            setOnClickListener {
                ProductivityToolsEngine.stopPomodoro()
                dismiss(appCtx)
            }
        }
        root.addView(closeIcon)

        val dm = appCtx.resources.displayMetrics
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels - dp(196f)).coerceAtLeast(dp(16f))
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
                        val w = if (view.width > 0) view.width else dp(180f)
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
        val phaseLabel = PomodoroOverlayMath.phaseLabelFor(st)
        phaseTextView?.text = phaseLabel
        val showPlay = PomodoroOverlayMath.shouldShowPlayIcon(st.isPaused)
        toggleIconView?.setImageResource(
            if (showPlay) R.drawable.ic_pomodoro_play else R.drawable.ic_pomodoro_pause
        )
        toggleIconView?.contentDescription = if (showPlay) "Resume timer" else "Pause timer"
        toggleIconView?.visibility = if (st.phase == PomodoroOverlayMath.LABEL_DONE) View.GONE else View.VISIBLE

        val accentColor = Color.parseColor(
            when {
                st.phase == PomodoroOverlayMath.LABEL_DONE -> "#4ADE80"
                st.isPaused -> "#FFC107"
                st.phase == PomodoroOverlayMath.LABEL_BREAK -> "#4ADE80"
                else -> "#00E5FF"
            }
        )
        timerIconView?.setColorFilter(accentColor)
        phaseTextView?.setTextColor(accentColor)
    }

    private fun detachOverlayOnMain(appCtx: Context) {
        val view = overlayView ?: return
        overlayView = null
        layoutParams = null
        timeTextView = null
        phaseTextView = null
        toggleIconView = null
        timerIconView = null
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
            val phaseLabel = PomodoroOverlayMath.phaseLabelFor(st)
            val mmss = PomodoroOverlayMath.formatMmSs(st.remainingSeconds)
            val notif = NotificationCompat.Builder(appCtx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_venom_notif)
                .setContentTitle("Venom Pomodoro - $phaseLabel ($mmss)")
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

    private fun postCompletionFallbackNotification(appCtx: Context, message: String) {
        runCatching {
            val mgr = appCtx.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    COMPLETION_CHANNEL_ID,
                    "Pomodoro Completed",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts when a focus session finishes while Live voice is idle"
                }
                mgr.createNotificationChannel(ch)
            }
            val openIntent = PendingIntent.getActivity(
                appCtx,
                COMPLETION_NOTIF_ID,
                Intent(appCtx, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notif = NotificationCompat.Builder(appCtx, COMPLETION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_venom_notif)
                .setContentTitle("Focus Session Complete")
                .setContentText(message)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(openIntent)
                .build()
            mgr.notify(COMPLETION_NOTIF_ID, notif)
        }
    }

    private fun cancelFallbackNotification(appCtx: Context) {
        runCatching {
            val mgr = appCtx.getSystemService(NotificationManager::class.java)
            mgr?.cancel(NOTIF_ID)
        }
    }
}
