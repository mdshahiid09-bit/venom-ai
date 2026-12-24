package com.venomai.free.cursor

import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.venomai.free.overlay.OverlayLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * 100% click-through Android WindowManager overlay for the Live Visual AI Cursor V2.
 * - Main overlay: TYPE_APPLICATION_OVERLAY | FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE | FLAG_LAYOUT_IN_SCREEN
 *   with crisp desktop-style neon arrow whose tip hotspot (0, 0) maps 1:1 to exact click pixel (tx, ty).
 * - Outside-touch sensor: tiny 1x1 transparent FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE | FLAG_WATCH_OUTSIDE_TOUCH
 *   view attached ONLY while a cursor task is actively running, driving Smart Yield (3s) with self-gesture suppression.
 */
object LiveCursorOverlayController {

    private const val TRAIL_MAX_POINTS = 10
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var cursorView: ComposeView? = null
    private var sensorView: View? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var appContextRef: Context? = null
    private var configCallbacks: ComponentCallbacks? = null
    private var animationJob: Job? = null
    private var yieldTickerJob: Job? = null

    private val runToken = AtomicLong(0L)
    private val emergencyPaused = AtomicBoolean(false)
    val smartYieldController = CursorSmartYieldController()

    private val _snapshotFlow = MutableStateFlow(CursorUiSnapshot())
    val snapshotFlow: StateFlow<CursorUiSnapshot> = _snapshotFlow.asStateFlow()

    @Volatile
    private var lastScreenVisionActive: Boolean = false

    fun canDrawOverlay(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    fun isShowing(): Boolean = cursorView?.isAttachedToWindow == true

    fun isEmergencyPaused(): Boolean = emergencyPaused.get()

    fun clearEmergencyPause() {
        emergencyPaused.set(false)
    }

    /**
     * Suppresses self-generated AccessibilityService.dispatchGesture() touches from triggering Smart Yield.
     */
    fun suppressOutsideTouchFor(gestureDurationMs: Long) {
        smartYieldController.recordSelfGestureDispatch(System.currentTimeMillis(), gestureDurationMs)
    }

    /**
     * Attaches the non-blocking 1x1 outside-touch sensor ONLY while a cursor task is actively running.
     */
    fun setActiveTaskRunning(context: Context, running: Boolean) {
        val appCtx = context.applicationContext
        val cfg = CursorSettingsStore.init(appCtx)
        mainHandler.post {
            if (running && cfg.manualTouchAutoPause && canDrawOverlay(appCtx)) {
                attachOutsideTouchSensorOnMain(appCtx)
            } else {
                detachOutsideTouchSensorOnMain()
            }
        }
    }

    private fun attachOutsideTouchSensorOnMain(appCtx: Context) {
        if (sensorView?.isAttachedToWindow == true) return
        detachOutsideTouchSensorOnMain()
        val wm = windowManager ?: (appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager) ?: return
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            1,
            1,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        val v = View(appCtx).apply {
            setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    val genuineUserTouch = smartYieldController.onOutsideTouchEvent(System.currentTimeMillis())
                    if (genuineUserTouch) {
                        onUserSmartYieldTriggered(appCtx)
                    }
                }
                false
            }
        }
        runCatching {
            wm.addView(v, params)
            sensorView = v
            windowManager = wm
        }
    }

    private fun detachOutsideTouchSensorOnMain() {
        val sv = sensorView ?: return
        sensorView = null
        val wm = windowManager
        runCatching { wm?.removeViewImmediate(sv) }
            .onFailure { runCatching { wm?.removeView(sv) } }
    }

    private fun onUserSmartYieldTriggered(appCtx: Context) {
        runToken.incrementAndGet()
        animationJob?.cancel()
        val remSec = smartYieldController.remainingYieldSeconds(System.currentTimeMillis()).coerceAtLeast(1)
        _snapshotFlow.value = _snapshotFlow.value.copy(
            state = CursorState.YIELDING,
            controlBadge = CursorControlBadge.YIELDING,
            yieldRemainingSec = remSec,
            statusText = "Yielding to you · ${remSec}s",
            trailPoints = emptyList(),
            isDimMini = false,
            isWarningAlert = false
        )
        LiveCursorMissionPopupController.updateState(appCtx) {
            it.copy(
                controlBadge = CursorControlBadge.YIELDING,
                yieldRemainingSec = remSec,
                currentAction = "Yielding · ${remSec}s"
            )
        }
        if (yieldTickerJob?.isActive != true) {
            yieldTickerJob = scope.launch {
                while (smartYieldController.isYielding(System.currentTimeMillis())) {
                    val sec = smartYieldController.remainingYieldSeconds(System.currentTimeMillis())
                    _snapshotFlow.value = _snapshotFlow.value.copy(
                        state = CursorState.YIELDING,
                        controlBadge = CursorControlBadge.YIELDING,
                        yieldRemainingSec = sec,
                        statusText = "Yielding to you · ${sec}s"
                    )
                    LiveCursorMissionPopupController.updateState(appCtx) {
                        it.copy(
                            controlBadge = CursorControlBadge.YIELDING,
                            yieldRemainingSec = sec,
                            currentAction = "Yielding · ${sec}s"
                        )
                    }
                    delay(250L)
                }
                if (!emergencyPaused.get()) {
                    _snapshotFlow.value = _snapshotFlow.value.copy(
                        state = CursorState.THINKING,
                        controlBadge = CursorControlBadge.VENOM_ACTIVE,
                        yieldRemainingSec = 0,
                        statusText = "Re-checking screen"
                    )
                    LiveCursorMissionPopupController.updateState(appCtx) {
                        it.copy(
                            controlBadge = CursorControlBadge.VENOM_ACTIVE,
                            yieldRemainingSec = 0,
                            currentAction = "Re-observing"
                        )
                    }
                }
            }
        }
    }

    /**
     * Auto-syncs cursor overlay visibility with Screen Vision + Cursor Master Toggle.
     */
    fun syncWithScreenVision(context: Context, isScreenVisionActive: Boolean) {
        val appCtx = context.applicationContext
        lastScreenVisionActive = isScreenVisionActive
        val cfg = CursorSettingsStore.init(appCtx)
        if (!cfg.masterEnabled || !isScreenVisionActive) {
            hide()
            return
        }
        if (!canDrawOverlay(appCtx)) return
        if (cfg.idleVisibility == CursorIdleVisibility.HIDE_WHEN_IDLE && _snapshotFlow.value.state == CursorState.IDLE) {
            hide()
            return
        }
        ensureAttached(appCtx)
        val cur = _snapshotFlow.value
        val (w, h) = readDisplaySize(appCtx)
        val pos = if (cur.position.x <= 1f && cur.position.y <= 1f) {
            CursorPathPlanner.defaultIdleAnchor(w, h)
        } else {
            CursorPathPlanner.clampToBounds(cur.position, w, h)
        }
        _snapshotFlow.value = cur.copy(
            visible = true,
            position = pos,
            isDimMini = cur.state == CursorState.IDLE && cfg.idleVisibility == CursorIdleVisibility.DIM_MINI,
            screenWidthPx = w,
            screenHeightPx = h
        )
    }

    fun ensureAttached(context: Context): Boolean {
        val appCtx = context.applicationContext
        if (!canDrawOverlay(appCtx)) return false
        mainHandler.post {
            val existing = cursorView
            if (existing != null && existing.isAttachedToWindow) {
                lifecycleOwner?.startAndResume()
                return@post
            }
            if (existing != null) {
                detachOnMain()
            }
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            val (w, h) = readDisplaySize(appCtx)
            if (_snapshotFlow.value.position.x <= 1f && _snapshotFlow.value.position.y <= 1f) {
                _snapshotFlow.value = _snapshotFlow.value.copy(
                    position = CursorPathPlanner.defaultIdleAnchor(w, h),
                    screenWidthPx = w,
                    screenHeightPx = h
                )
            }
            val owner = OverlayLifecycleOwner().apply { attachCreate() }
            val composeView = ComposeView(appCtx).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent {
                    val snap by snapshotFlow.collectAsState()
                    val cfg by CursorSettingsStore.settingsFlow.collectAsState()
                    LiveCursorCanvas(snapshot = snap, settings = cfg)
                }
            }

            val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    fitInsetsTypes = 0
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            try {
                wm.addView(composeView, params)
                owner.startAndResume()
                windowManager = wm
                cursorView = composeView
                lifecycleOwner = owner
                appContextRef = appCtx

                val handleResize = {
                    val cur = _snapshotFlow.value
                    val (newW, newH) = readDisplaySize(appCtx)
                    if (newW != cur.screenWidthPx || newH != cur.screenHeightPx) {
                        runToken.incrementAndGet()
                        animationJob?.cancel()
                        val reset = CursorPathPlanner.resetForOrientationChange(
                            current = cur.position,
                            oldWidthPx = cur.screenWidthPx,
                            oldHeightPx = cur.screenHeightPx,
                            newWidthPx = newW,
                            newHeightPx = newH
                        )
                        _snapshotFlow.value = reset.copy(
                            visible = cur.visible,
                            state = if (cur.state == CursorState.MOVING) CursorState.IDLE else cur.state,
                            controlBadge = cur.controlBadge,
                            statusText = cur.statusText,
                            isDimMini = cur.isDimMini,
                            isWarningAlert = cur.isWarningAlert
                        )
                    }
                }

                composeView.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
                    if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                        composeView.post { handleResize() }
                    }
                }

                val callbacks = object : ComponentCallbacks {
                    override fun onConfigurationChanged(newConfig: Configuration) {
                        mainHandler.post { handleResize() }
                    }

                    override fun onLowMemory() {}
                }
                configCallbacks = callbacks
                runCatching { appCtx.registerComponentCallbacks(callbacks) }
            } catch (_: Throwable) {
                runCatching { wm.removeViewImmediate(composeView) }
                owner.onDestroy()
            }
        }
        return true
    }

    fun setStatus(context: Context, state: CursorState, statusText: String = state.pillLabel) {
        val appCtx = context.applicationContext
        val cfg = CursorSettingsStore.init(appCtx)
        if (!cfg.masterEnabled || !canDrawOverlay(appCtx)) return
        ensureAttached(appCtx)
        val (w, h) = readDisplaySize(appCtx)
        val cur = _snapshotFlow.value
        val badge = when (state) {
            CursorState.IDLE -> CursorControlBadge.IDLE
            CursorState.PAUSED -> CursorControlBadge.PAUSED
            CursorState.WARNING -> CursorControlBadge.SENSITIVE
            CursorState.YIELDING -> CursorControlBadge.YIELDING
            else -> CursorControlBadge.VENOM_ACTIVE
        }
        _snapshotFlow.value = cur.copy(
            visible = true,
            state = state,
            controlBadge = badge,
            statusText = statusText.take(28),
            isDimMini = state == CursorState.IDLE && cfg.idleVisibility == CursorIdleVisibility.DIM_MINI,
            isWarningAlert = state == CursorState.WARNING,
            position = CursorPathPlanner.clampToBounds(cur.position, w, h),
            screenWidthPx = w,
            screenHeightPx = h
        )
        LiveCursorMissionPopupController.updateCursorCoords(cur.position.x, cur.position.y, statusText)
    }

    /**
     * Shows an amber/red warning pill and pauses automated gestures WITHOUT hiding the cursor.
     */
    fun showSensitiveWarning(context: Context, reason: String) {
        emergencyPaused.set(true)
        runToken.incrementAndGet()
        animationJob?.cancel()
        val appCtx = context.applicationContext
        if (!canDrawOverlay(appCtx)) return
        ensureAttached(appCtx)
        val (w, h) = readDisplaySize(appCtx)
        val cur = _snapshotFlow.value
        _snapshotFlow.value = cur.copy(
            visible = true,
            state = CursorState.WARNING,
            controlBadge = CursorControlBadge.SENSITIVE,
            statusText = reason.ifBlank { "Sensitive Screen" }.take(28),
            trailPoints = emptyList(),
            rippleProgress = 0f,
            rippleCenter = null,
            isDimMini = false,
            isWarningAlert = true,
            position = CursorPathPlanner.clampToBounds(cur.position, w, h),
            screenWidthPx = w,
            screenHeightPx = h
        )
        LiveCursorMissionPopupController.updateState(appCtx) {
            it.copy(
                controlBadge = CursorControlBadge.SENSITIVE,
                currentAction = "Blocked (Safe)",
                historyLines = MissionControlStateReducer.appendHistory(it.historyLines, "Warning: $reason")
            )
        }
    }

    /**
     * Emergency cancel triggered by voice ("Ruko" / "Stop") or Popup Stop/Pause.
     */
    fun pauseFromEmergencyStop(reason: String = "Paused") {
        emergencyPaused.set(true)
        runToken.incrementAndGet()
        animationJob?.cancel()
        animationJob = null
        val cur = _snapshotFlow.value
        if (cur.visible) {
            _snapshotFlow.value = cur.copy(
                state = CursorState.PAUSED,
                controlBadge = CursorControlBadge.PAUSED,
                statusText = reason.ifBlank { "Paused" }.take(24),
                trailPoints = emptyList(),
                rippleProgress = 0f,
                rippleCenter = null,
                isDimMini = false,
                isWarningAlert = false
            )
        }
    }

    /**
     * Smoothly glides the cursor arrow tip (0,0 hotspot) along a clamped cubic Bezier curve to exact [target].
     */
    suspend fun animateGlideTo(
        context: Context,
        target: CursorPoint,
        stateLabel: CursorState = CursorState.MOVING,
        statusText: String = stateLabel.pillLabel,
        playRippleAtEnd: Boolean = false
    ): Boolean {
        val appCtx = context.applicationContext
        val cfg = CursorSettingsStore.init(appCtx)
        if (!cfg.masterEnabled || !canDrawOverlay(appCtx)) return false
        if (emergencyPaused.get() || smartYieldController.isYielding(System.currentTimeMillis())) return false

        ensureAttached(appCtx)
        val myToken = runToken.incrementAndGet()
        val (w, h) = readDisplaySize(appCtx)
        val start = CursorPathPlanner.clampToBounds(_snapshotFlow.value.position, w, h)
        val end = CursorPathPlanner.clampToBounds(target, w, h)
        val steps = 20
        val points = CursorPathPlanner.buildGlidePath(start, end, w, h, steps = steps)
        val frameDelayMs = (cfg.speedPreset.glideDurationMs / steps.coerceAtLeast(1)).coerceIn(8L, 60L)
        val trail = ArrayDeque<CursorPoint>()

        for (pt in points) {
            if (runToken.get() != myToken || emergencyPaused.get() || smartYieldController.isYielding(System.currentTimeMillis())) {
                return false
            }
            if (cfg.motionTrailEnabled) {
                trail.addLast(pt)
                while (trail.size > TRAIL_MAX_POINTS) trail.removeFirst()
            }
            val hotspot = CursorPathPlanner.hotspotToCanvasOffset(pt.x, pt.y)
            _snapshotFlow.value = _snapshotFlow.value.copy(
                visible = true,
                state = stateLabel,
                controlBadge = CursorControlBadge.VENOM_ACTIVE,
                position = hotspot,
                trailPoints = if (cfg.motionTrailEnabled) trail.toList() else emptyList(),
                statusText = statusText.take(28),
                isDimMini = false,
                isWarningAlert = false,
                screenWidthPx = w,
                screenHeightPx = h
            )
            LiveCursorMissionPopupController.updateCursorCoords(hotspot.x, hotspot.y, statusText)
            delay(frameDelayMs)
        }

        if (playRippleAtEnd && cfg.tapRippleEnabled && runToken.get() == myToken && !emergencyPaused.get()) {
            playTapRipple(end, myToken)
        }

        if (runToken.get() == myToken) {
            _snapshotFlow.value = _snapshotFlow.value.copy(
                trailPoints = emptyList(),
                rippleProgress = 0f,
                rippleCenter = null
            )
        }
        return runToken.get() == myToken && !emergencyPaused.get() && !smartYieldController.isYielding(System.currentTimeMillis())
    }

    suspend fun playTapRipple(center: CursorPoint, expectedToken: Long = runToken.get()) {
        _snapshotFlow.value = _snapshotFlow.value.copy(
            state = CursorState.TAPPING,
            statusText = "Clicking",
            rippleCenter = center,
            rippleProgress = 0.08f
        )
        for (i in 1..9) {
            if (runToken.get() != expectedToken || emergencyPaused.get()) return
            _snapshotFlow.value = _snapshotFlow.value.copy(rippleProgress = (i / 9f).coerceIn(0f, 1f))
            delay(22L)
        }
        _snapshotFlow.value = _snapshotFlow.value.copy(rippleProgress = 0f, rippleCenter = null)
    }

    /**
     * 1-tap safe visual preview triggered from Venom Lab -> Live Visual AI Cursor.
     */
    fun testGlide(context: Context): Boolean {
        val appCtx = context.applicationContext
        if (!canDrawOverlay(appCtx)) return false
        clearEmergencyPause()
        smartYieldController.reset()
        val cfg = CursorSettingsStore.init(appCtx)
        ensureAttached(appCtx)
        animationJob?.cancel()
        val (w, h) = readDisplaySize(appCtx)
        val start = CursorPathPlanner.defaultIdleAnchor(w, h)
        val center = CursorPoint(w * 0.50f, h * 0.42f)
        val lower = CursorPoint(w * 0.30f, h * 0.62f)
        _snapshotFlow.value = _snapshotFlow.value.copy(
            visible = true,
            position = start,
            state = CursorState.THINKING,
            controlBadge = CursorControlBadge.VENOM_ACTIVE,
            statusText = "Thinking",
            isDimMini = false,
            isWarningAlert = false,
            screenWidthPx = w,
            screenHeightPx = h
        )
        animationJob = scope.launch {
            val prevMaster = cfg.masterEnabled
            if (!prevMaster) {
                CursorSettingsStore.update(appCtx) { it.copy(masterEnabled = true) }
            }
            try {
                delay(240L)
                val ok1 = animateGlideTo(appCtx, center, CursorState.MOVING, "Moving", playRippleAtEnd = true)
                if (!ok1) return@launch
                delay(160L)
                val ok2 = animateGlideTo(appCtx, lower, CursorState.SCROLLING, "Scrolling", playRippleAtEnd = false)
                if (!ok2) return@launch
                delay(200L)
                animateGlideTo(appCtx, start, CursorState.IDLE, "Ready", playRippleAtEnd = false)
                _snapshotFlow.value = _snapshotFlow.value.copy(
                    state = CursorState.IDLE,
                    controlBadge = CursorControlBadge.IDLE,
                    statusText = "Ready",
                    isDimMini = cfg.idleVisibility == CursorIdleVisibility.DIM_MINI,
                    visible = lastScreenVisionActive && cfg.idleVisibility == CursorIdleVisibility.DIM_MINI
                )
            } finally {
                if (!prevMaster) {
                    CursorSettingsStore.update(appCtx) { it.copy(masterEnabled = false) }
                    hide()
                } else if (!lastScreenVisionActive) {
                    delay(450L)
                    hide()
                }
            }
        }
        return true
    }

    fun hide() {
        runToken.incrementAndGet()
        animationJob?.cancel()
        animationJob = null
        yieldTickerJob?.cancel()
        yieldTickerJob = null
        _snapshotFlow.value = _snapshotFlow.value.copy(
            visible = false,
            state = CursorState.IDLE,
            controlBadge = CursorControlBadge.IDLE,
            trailPoints = emptyList(),
            rippleProgress = 0f,
            rippleCenter = null,
            yieldRemainingSec = 0,
            isWarningAlert = false
        )
        mainHandler.post {
            detachOutsideTouchSensorOnMain()
            detachOnMain()
        }
    }

    /**
     * Full cleanup for Service onTaskRemoved() / onDestroy() / Master Toggle OFF.
     * Removes main cursor overlay, 1x1 outside-touch sensor, AND Mission Control popup.
     */
    fun release() {
        lastScreenVisionActive = false
        emergencyPaused.set(false)
        smartYieldController.reset()
        LiveCursorMissionPopupController.release()
        hide()
    }

    private fun detachOnMain() {
        val view = cursorView
        val owner = lifecycleOwner
        val wm = windowManager
        val cb = configCallbacks
        val ctxRef = appContextRef
        cursorView = null
        lifecycleOwner = null
        windowManager = null
        configCallbacks = null
        appContextRef = null
        if (cb != null && ctxRef != null) {
            runCatching { ctxRef.unregisterComponentCallbacks(cb) }
        }
        if (view != null) {
            runCatching { wm?.removeViewImmediate(view) }
                .onFailure { runCatching { wm?.removeView(view) } }
            owner?.onDestroy()
        }
    }

    fun readDisplaySize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val b = wm.currentWindowMetrics.bounds
            b.width().coerceAtLeast(100) to b.height().coerceAtLeast(100)
        } else {
            val dm: DisplayMetrics = context.resources.displayMetrics
            dm.widthPixels.coerceAtLeast(100) to dm.heightPixels.coerceAtLeast(100)
        }
    }
}

@Composable
private fun LiveCursorCanvas(
    snapshot: CursorUiSnapshot,
    settings: CursorSettings
) {
    if (!snapshot.visible) return

    val density = LocalDensity.current
    val cyan = Color(0xFF00E5FF)
    val violet = Color(0xFF8B5CF6)
    val amber = Color(0xFFFFB300)
    val crimson = Color(0xFFFF3B6B)
    val emerald = Color(0xFF10F5A0)

    val pointerColor = when {
        snapshot.isWarningAlert || snapshot.state == CursorState.WARNING -> crimson
        snapshot.state == CursorState.YIELDING -> amber
        snapshot.state == CursorState.PAUSED -> amber
        snapshot.state == CursorState.TAPPING -> emerald
        else -> cyan
    }
    val pointerAlpha = if (snapshot.isDimMini && snapshot.state == CursorState.IDLE) 0.50f else 0.98f
    val pointerScale = if (snapshot.isDimMini && snapshot.state == CursorState.IDLE) 0.78f else 1.0f

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Soft fading Bezier motion trail
            if (settings.motionTrailEnabled && snapshot.trailPoints.size > 1) {
                val n = snapshot.trailPoints.size
                for (i in 0 until n - 1) {
                    val frac = (i + 1).toFloat() / n.toFloat()
                    val p0 = snapshot.trailPoints[i]
                    val p1 = snapshot.trailPoints[i + 1]
                    drawLine(
                        color = pointerColor.copy(alpha = frac * 0.42f),
                        start = Offset(p0.x, p0.y),
                        end = Offset(p1.x, p1.y),
                        strokeWidth = (2.0f + frac * 4.8f) * density.density,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Neon tap ripple ring centered EXACTLY on click hotspot (rc.x, rc.y)
            val rc = snapshot.rippleCenter
            if (settings.tapRippleEnabled && rc != null && snapshot.rippleProgress > 0f) {
                val p = snapshot.rippleProgress.coerceIn(0f, 1f)
                val radius = (8f + p * 34f) * density.density
                val ringAlpha = (1f - p).coerceIn(0f, 1f) * 0.88f
                drawCircle(
                    color = pointerColor.copy(alpha = ringAlpha * 0.22f),
                    radius = radius * 0.72f,
                    center = Offset(rc.x, rc.y)
                )
                drawCircle(
                    color = pointerColor.copy(alpha = ringAlpha),
                    radius = radius,
                    center = Offset(rc.x, rc.y),
                    style = Stroke(width = 2.4f * density.density)
                )
            }

            // Exact desktop-style neon mouse arrow whose hotspot tip (0,0) aligns 1:1 with (tip.x, tip.y)
            val tip = Offset(snapshot.position.x, snapshot.position.y)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(pointerColor.copy(alpha = 0.44f * pointerAlpha), Color.Transparent),
                    center = tip,
                    radius = 20f * density.density * pointerScale
                ),
                radius = 20f * density.density * pointerScale,
                center = tip
            )

            val s = 18f * density.density * pointerScale
            val arrow = Path().apply {
                moveTo(tip.x, tip.y) // Exact (0,0) click hotspot tip
                lineTo(tip.x, tip.y + s * 1.18f)
                lineTo(tip.x + s * 0.30f, tip.y + s * 0.90f)
                lineTo(tip.x + s * 0.50f, tip.y + s * 1.32f)
                lineTo(tip.x + s * 0.68f, tip.y + s * 1.24f)
                lineTo(tip.x + s * 0.48f, tip.y + s * 0.82f)
                lineTo(tip.x + s * 0.88f, tip.y + s * 0.76f)
                close()
            }
            drawPath(
                path = arrow,
                color = Color(0xE0070C18).copy(alpha = pointerAlpha)
            )
            drawPath(
                path = arrow,
                brush = Brush.linearGradient(
                    colors = listOf(pointerColor.copy(alpha = pointerAlpha), violet.copy(alpha = pointerAlpha)),
                    start = tip,
                    end = Offset(tip.x + s, tip.y + s)
                ),
                style = Stroke(
                    width = 1.9f * density.density,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            drawCircle(
                color = Color.White.copy(alpha = pointerAlpha),
                radius = 2.0f * density.density * pointerScale,
                center = tip
            )
        }

        // Compact translucent glass status / yield / warning pill
        val showPill = settings.statusPillEnabled &&
            !(snapshot.isDimMini && snapshot.state == CursorState.IDLE)
        AnimatedVisibility(
            visible = showPill,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.offset {
                val pillOffsetX = (snapshot.position.x + 16f * density.density)
                    .coerceIn(12f * density.density, (snapshot.screenWidthPx - 160f * density.density).coerceAtLeast(12f * density.density))
                val pillOffsetY = (snapshot.position.y + 18f * density.density)
                    .coerceIn(32f * density.density, (snapshot.screenHeightPx - 64f * density.density).coerceAtLeast(32f * density.density))
                IntOffset(pillOffsetX.roundToInt(), pillOffsetY.roundToInt())
            }
        ) {
            val pillBorder = when {
                snapshot.isWarningAlert || snapshot.state == CursorState.WARNING -> amber
                snapshot.state == CursorState.YIELDING || snapshot.state == CursorState.PAUSED -> amber.copy(alpha = 0.88f)
                else -> pointerColor.copy(alpha = 0.68f)
            }
            val pillBg = when {
                snapshot.isWarningAlert || snapshot.state == CursorState.WARNING -> Color(0xE02A1108)
                else -> Color(0xCC0B1324)
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(pillBg)
                    .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(pointerColor)
                )
                Text(
                    text = snapshot.statusText.ifBlank { snapshot.state.pillLabel },
                    color = if (snapshot.isWarningAlert || snapshot.state == CursorState.YIELDING) Color(0xFFFFE082) else Color(0xFFEAF6FF),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
