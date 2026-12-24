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
import android.util.Log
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Strict Turn-Taking Live Visual AI Cursor overlay controller (Android 12–15 safe):
 * - IDLE / FINISHED / PAUSED / STOPPED / FAILED: ONLY a compact bounded neon arrow sprite
 *   (~108dp × 108dp, ZERO full-screen MATCH_PARENT window, ZERO FLAG_WATCH_OUTSIDE_TOUCH sensor)
 *   moved via WindowManager.updateViewLayout(x, y) with FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE |
 *   FLAG_NOT_TOUCH_MODAL | FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS and alpha <= 0.78f.
 *   User finger clicks/taps/scrolls work 100% natively everywhere on screen.
 * - ACTIVE cursor task: temporarily attaches a transparent turn-taking touch shield (alpha = 0f,
 *   NO FLAG_NOT_TOUCHABLE) to prevent stray taps clashing with Venom's gesture. Briefly toggles
 *   FLAG_NOT_TOUCHABLE ON during AccessibilityService.dispatchGesture() so Android 15 routes
 *   Venom's own gesture straight to the target app, and guarantees detach via try/finally,
 *   emergency stop, lifecycle teardown, AND a hard 65s safety watchdog.
 */
object LiveCursorOverlayController {

    private const val TAG = "VenomCursor"
    private const val TRAIL_MAX_POINTS = 10
    private const val SPRITE_SIZE_DP = 108f
    private const val SPRITE_TIP_ANCHOR_DP = 48f

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var cursorView: ComposeView? = null
    private var cursorParams: WindowManager.LayoutParams? = null
    private var shieldView: View? = null
    private var shieldParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var appContextRef: Context? = null
    private var configCallbacks: ComponentCallbacks? = null
    private var animationJob: Job? = null
    private var yieldTickerJob: Job? = null
    private var spriteAnchorPx: Int = 144

    private val runToken = AtomicLong(0L)
    private val emergencyPaused = AtomicBoolean(false)
    private val activeTaskRunning = AtomicBoolean(false)
    private val lastBlockedTapLogMs = AtomicLong(0L)

    val smartYieldController = CursorSmartYieldController()
    val touchShieldController = CursorTurnTakingShieldController()

    private val shieldWatchdogRunnable = Runnable {
        if (touchShieldController.isAttached()) {
            Log.w(TAG, "WATCHDOG forced turn-taking shield detach after ${CursorTurnTakingShieldController.DEFAULT_WATCHDOG_TIMEOUT_MS}ms")
            activeTaskRunning.set(false)
            detachTurnTakingShieldOnMain()
        }
    }

    private val _snapshotFlow = MutableStateFlow(CursorUiSnapshot())
    val snapshotFlow: StateFlow<CursorUiSnapshot> = _snapshotFlow.asStateFlow()

    @Volatile
    private var lastScreenVisionActive: Boolean = false

    fun canDrawOverlay(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    fun isShowing(): Boolean = cursorView?.isAttachedToWindow == true

    fun isEmergencyPaused(): Boolean = emergencyPaused.get()

    fun isShieldAttached(): Boolean = touchShieldController.isAttached()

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
     * Passive zero-overlay hook retained for compatibility with VenomAccessibilityService.
     */
    fun onPassiveUserInteraction(context: Context) {
        if (!activeTaskRunning.get()) return
        val appCtx = context.applicationContext
        if (!CursorSettingsStore.init(appCtx).manualTouchAutoPause) return
        val genuine = smartYieldController.onOutsideTouchEvent(System.currentTimeMillis())
        if (genuine) {
            onUserSmartYieldTriggered(appCtx)
        }
    }

    /**
     * Strict turn-taking shield toggle: attaches ONLY while a cursor task is actively running,
     * and ALWAYS detaches immediately when finished/paused/stopped/failed.
     */
    fun setActiveTaskRunning(context: Context, running: Boolean) {
        val appCtx = context.applicationContext
        activeTaskRunning.set(running)
        if (running) {
            runOnMainSyncOrPost(waitMs = 100L) { attachTurnTakingShieldOnMain(appCtx) }
        } else {
            runOnMainSyncOrPost(waitMs = 120L) { detachTurnTakingShieldOnMain() }
        }
    }

    /**
     * Temporarily makes the active turn-taking shield pass-through (FLAG_NOT_TOUCHABLE)
     * strictly during AccessibilityService.dispatchGesture() so Android 15 routes Venom's own
     * tap/swipe straight to the underlying app (YouTube/Chrome/WhatsApp) instead of our shield.
     */
    fun setShieldGesturePassThrough(passThrough: Boolean) {
        if (!touchShieldController.isAttached()) return
        val changed = if (passThrough) {
            touchShieldController.beginGesturePassThrough()
        } else {
            touchShieldController.endGesturePassThrough()
        }
        if (!changed) return
        runOnMainSyncOrPost(waitMs = 150L) {
            val sv = shieldView ?: return@runOnMainSyncOrPost
            val sp = shieldParams ?: return@runOnMainSyncOrPost
            val wm = windowManager ?: return@runOnMainSyncOrPost
            if (!sv.isAttachedToWindow) return@runOnMainSyncOrPost
            sp.flags = if (passThrough) {
                sp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                sp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }
            runCatching { wm.updateViewLayout(sv, sp) }
            Log.i(TAG, "shield state=${touchShieldController.state} passThrough=$passThrough t=${System.currentTimeMillis()}")
        }
    }

    fun getShieldStateName(): String = touchShieldController.state.name

    /**
     * Hard fail-safe release usable from finally blocks, emergency stops, and lifecycle callbacks.
     */
    fun releaseActiveTouchShield() {
        activeTaskRunning.set(false)
        mainHandler.removeCallbacks(shieldWatchdogRunnable)
        runOnMainSyncOrPost(waitMs = 120L) { detachTurnTakingShieldOnMain() }
    }

    private fun runOnMainSyncOrPost(waitMs: Long, block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val latch = CountDownLatch(1)
        mainHandler.post {
            try {
                block()
            } finally {
                latch.countDown()
            }
        }
        runCatching { latch.await(waitMs, TimeUnit.MILLISECONDS) }
    }

    private fun attachTurnTakingShieldOnMain(appCtx: Context) {
        if (!activeTaskRunning.get() || !canDrawOverlay(appCtx)) return
        if (shieldView?.isAttachedToWindow == true) return
        detachTurnTakingShieldOnMain()
        val wm = windowManager ?: (appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager) ?: return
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
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            alpha = 0f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
        val v = View(appCtx).apply {
            setOnTouchListener { _, event ->
                if (touchShieldController.state == CursorShieldState.SHIELD_BLOCKING) {
                    val now = System.currentTimeMillis()
                    if (event.action == MotionEvent.ACTION_DOWN && now - lastBlockedTapLogMs.get() > 750L) {
                        lastBlockedTapLogMs.set(now)
                        Log.i(TAG, "shield absorbed stray user touch at (${event.rawX.toInt()},${event.rawY.toInt()}) during active task")
                    }
                    true
                } else {
                    false
                }
            }
        }
        runCatching {
            wm.addView(v, params)
            shieldView = v
            shieldParams = params
            windowManager = wm
            val now = System.currentTimeMillis()
            touchShieldController.acquire(now)
            mainHandler.removeCallbacks(shieldWatchdogRunnable)
            mainHandler.postDelayed(shieldWatchdogRunnable, CursorTurnTakingShieldController.DEFAULT_WATCHDOG_TIMEOUT_MS)
            Log.i(TAG, "shield ATTACHED t=$now watchdog=${CursorTurnTakingShieldController.DEFAULT_WATCHDOG_TIMEOUT_MS}ms")
        }.onFailure { err ->
            Log.w(TAG, "shield attach failed: ${err.message}")
            touchShieldController.release(System.currentTimeMillis())
        }
    }

    private fun detachTurnTakingShieldOnMain() {
        mainHandler.removeCallbacks(shieldWatchdogRunnable)
        val sv = shieldView
        shieldView = null
        shieldParams = null
        val wasAttached = touchShieldController.release(System.currentTimeMillis())
        if (sv != null) {
            val wm = windowManager ?: (appContextRef?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
            runCatching { wm?.removeViewImmediate(sv) }
                .onFailure { runCatching { wm?.removeView(sv) } }
            Log.i(TAG, "shield DETACHED t=${System.currentTimeMillis()} wasAttached=$wasAttached")
        }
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
                    delay(200L)
                }
                if (!emergencyPaused.get()) {
                    _snapshotFlow.value = _snapshotFlow.value.copy(
                        state = CursorState.THINKING,
                        controlBadge = CursorControlBadge.VENOM_ACTIVE,
                        yieldRemainingSec = 0,
                        statusText = "Re-checking screen"
                    )
                }
            }
        }
    }

    /**
     * Auto-syncs bounded arrow sprite visibility with Screen Vision + Cursor Master Toggle.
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
        updateSnapshotAndSpritePosition(
            cur.copy(
                visible = true,
                position = pos,
                isDimMini = cur.state == CursorState.IDLE && cfg.idleVisibility == CursorIdleVisibility.DIM_MINI,
                screenWidthPx = w,
                screenHeightPx = h
            )
        )
    }

    private fun updateSnapshotAndSpritePosition(next: CursorUiSnapshot) {
        _snapshotFlow.value = next
        mainHandler.post {
            val view = cursorView ?: return@post
            val params = cursorParams ?: return@post
            val wm = windowManager ?: return@post
            if (!view.isAttachedToWindow) return@post
            val targetX = (next.position.x - spriteAnchorPx).roundToInt()
            val targetY = (next.position.y - spriteAnchorPx).roundToInt()
            if (params.x != targetX || params.y != targetY) {
                params.x = targetX
                params.y = targetY
                runCatching { wm.updateViewLayout(view, params) }
            }
        }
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
            val density = appCtx.resources.displayMetrics.density.coerceAtLeast(1f)
            val spriteSizePx = (SPRITE_SIZE_DP * density).roundToInt().coerceAtLeast(96)
            spriteAnchorPx = (SPRITE_TIP_ANCHOR_DP * density).roundToInt().coerceAtLeast(32)

            val (w, h) = readDisplaySize(appCtx)
            val initPos = if (_snapshotFlow.value.position.x <= 1f && _snapshotFlow.value.position.y <= 1f) {
                CursorPathPlanner.defaultIdleAnchor(w, h)
            } else {
                CursorPathPlanner.clampToBounds(_snapshotFlow.value.position, w, h)
            }
            _snapshotFlow.value = _snapshotFlow.value.copy(
                position = initPos,
                screenWidthPx = w,
                screenHeightPx = h
            )

            val owner = OverlayLifecycleOwner().apply { attachCreate() }
            val composeView = ComposeView(appCtx).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent {
                    val snap by snapshotFlow.collectAsState()
                    val cfg by CursorSettingsStore.settingsFlow.collectAsState()
                    LiveCursorSpriteCanvas(snapshot = snap, settings = cfg)
                }
            }

            val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            // Strictly bounded WRAP_CONTENT-sized sprite window — ZERO full-screen MATCH_PARENT window when idle!
            val params = WindowManager.LayoutParams(
                spriteSizePx,
                spriteSizePx,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (initPos.x - spriteAnchorPx).roundToInt()
                y = (initPos.y - spriteAnchorPx).roundToInt()
                alpha = CursorPathPlanner.OVERLAY_MAX_SAFE_ALPHA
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
                cursorParams = params
                lifecycleOwner = owner
                appContextRef = appCtx
                Log.i(TAG, "cursor sprite attached ${spriteSizePx}x${spriteSizePx}px tipAnchor=$spriteAnchorPx pos=(${initPos.x.toInt()},${initPos.y.toInt()})")

                val callbacks = object : ComponentCallbacks {
                    override fun onConfigurationChanged(newConfig: Configuration) {
                        mainHandler.post {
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
                                updateSnapshotAndSpritePosition(
                                    reset.copy(
                                        visible = cur.visible,
                                        state = if (cur.state == CursorState.MOVING) CursorState.IDLE else cur.state,
                                        controlBadge = cur.controlBadge,
                                        statusText = cur.statusText,
                                        isDimMini = cur.isDimMini,
                                        isWarningAlert = cur.isWarningAlert
                                    )
                                )
                            }
                        }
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
        updateSnapshotAndSpritePosition(
            cur.copy(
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
        )
        LiveCursorMissionPopupController.updateCursorCoords(cur.position.x, cur.position.y, statusText)
    }

    /**
     * Switches the arrow glow to amber/red warning and IMMEDIATELY releases the active touch shield
     * WITHOUT hiding the cursor.
     */
    fun showSensitiveWarning(context: Context, reason: String) {
        emergencyPaused.set(true)
        runToken.incrementAndGet()
        animationJob?.cancel()
        releaseActiveTouchShield()
        val appCtx = context.applicationContext
        if (!canDrawOverlay(appCtx)) return
        ensureAttached(appCtx)
        val (w, h) = readDisplaySize(appCtx)
        val cur = _snapshotFlow.value
        updateSnapshotAndSpritePosition(
            cur.copy(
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
        )
        Log.i(TAG, "sensitive warning shown: $reason (shield released)")
    }

    /**
     * Emergency cancel triggered by voice ("Ruko" / "Stop") or Popup Stop/Pause.
     * ALWAYS releases the active touch shield immediately so user touches work 100%!
     */
    fun pauseFromEmergencyStop(reason: String = "Paused") {
        emergencyPaused.set(true)
        runToken.incrementAndGet()
        animationJob?.cancel()
        animationJob = null
        releaseActiveTouchShield()
        val cur = _snapshotFlow.value
        if (cur.visible) {
            updateSnapshotAndSpritePosition(
                cur.copy(
                    state = CursorState.PAUSED,
                    controlBadge = CursorControlBadge.PAUSED,
                    statusText = reason.ifBlank { "Paused" }.take(24),
                    trailPoints = emptyList(),
                    rippleProgress = 0f,
                    rippleCenter = null,
                    isDimMini = false,
                    isWarningAlert = false
                )
            )
        }
        Log.i(TAG, "emergency stop: $reason (shield released)")
    }

    /**
     * Smoothly glides the bounded sprite arrow tip (0,0 hotspot) along a clamped cubic Bezier curve to [target].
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
        val steps = 16
        val points = CursorPathPlanner.buildGlidePath(start, end, w, h, steps = steps)
        val durationMs = CursorPathPlanner.computeHumanGlideDurationMs(start, end, cfg.speedPreset.glideDurationMs)
        val frameDelayMs = (durationMs / steps.coerceAtLeast(1)).coerceIn(8L, 38L)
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
            updateSnapshotAndSpritePosition(
                _snapshotFlow.value.copy(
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
            )
            delay(frameDelayMs)
        }

        if (playRippleAtEnd && cfg.tapRippleEnabled && runToken.get() == myToken && !emergencyPaused.get()) {
            playTapRipple(end, myToken)
        }

        if (runToken.get() == myToken) {
            updateSnapshotAndSpritePosition(
                _snapshotFlow.value.copy(
                    trailPoints = emptyList(),
                    rippleProgress = 0f,
                    rippleCenter = null
                )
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
        for (i in 1..8) {
            if (runToken.get() != expectedToken || emergencyPaused.get()) return
            _snapshotFlow.value = _snapshotFlow.value.copy(rippleProgress = (i / 8f).coerceIn(0f, 1f))
            delay(20L)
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
        updateSnapshotAndSpritePosition(
            _snapshotFlow.value.copy(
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
        )
        animationJob = scope.launch {
            val prevMaster = cfg.masterEnabled
            if (!prevMaster) {
                CursorSettingsStore.update(appCtx) { it.copy(masterEnabled = true) }
            }
            try {
                delay(180L)
                val ok1 = animateGlideTo(appCtx, center, CursorState.MOVING, "Moving", playRippleAtEnd = true)
                if (!ok1) return@launch
                delay(140L)
                val ok2 = animateGlideTo(appCtx, lower, CursorState.SCROLLING, "Scrolling", playRippleAtEnd = false)
                if (!ok2) return@launch
                delay(160L)
                animateGlideTo(appCtx, start, CursorState.IDLE, "Ready", playRippleAtEnd = false)
                updateSnapshotAndSpritePosition(
                    _snapshotFlow.value.copy(
                        state = CursorState.IDLE,
                        controlBadge = CursorControlBadge.IDLE,
                        statusText = "Ready",
                        isDimMini = cfg.idleVisibility == CursorIdleVisibility.DIM_MINI,
                        visible = lastScreenVisionActive && cfg.idleVisibility == CursorIdleVisibility.DIM_MINI
                    )
                )
            } finally {
                if (!prevMaster) {
                    CursorSettingsStore.update(appCtx) { it.copy(masterEnabled = false) }
                    hide()
                } else if (!lastScreenVisionActive) {
                    delay(350L)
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
        activeTaskRunning.set(false)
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
            detachTurnTakingShieldOnMain()
            detachOnMain()
        }
    }

    /**
     * Full cleanup for Service onTaskRemoved() / onDestroy() / Master Toggle OFF.
     */
    fun release() {
        lastScreenVisionActive = false
        emergencyPaused.set(false)
        activeTaskRunning.set(false)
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
        cursorParams = null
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

/**
 * Compact bounded sprite renderer (~108dp × 108dp).
 * Arrow tip sits EXACTLY at (48dp, 48dp) inside the sprite so params.x + 48dp == exact screen click X.
 */
@Composable
private fun LiveCursorSpriteCanvas(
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
    val anchorPx = 48f * density.density

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tip = Offset(anchorPx, anchorPx)

            // Relative fading trail inside the bounded sprite (never needs a full-screen window!)
            if (settings.motionTrailEnabled && snapshot.trailPoints.size > 1) {
                val n = snapshot.trailPoints.size
                for (i in 0 until n - 1) {
                    val frac = (i + 1).toFloat() / n.toFloat()
                    val p0 = snapshot.trailPoints[i]
                    val p1 = snapshot.trailPoints[i + 1]
                    val o0 = Offset(
                        (p0.x - snapshot.position.x + anchorPx).coerceIn(2f, size.width - 2f),
                        (p0.y - snapshot.position.y + anchorPx).coerceIn(2f, size.height - 2f)
                    )
                    val o1 = Offset(
                        (p1.x - snapshot.position.x + anchorPx).coerceIn(2f, size.width - 2f),
                        (p1.y - snapshot.position.y + anchorPx).coerceIn(2f, size.height - 2f)
                    )
                    drawLine(
                        color = pointerColor.copy(alpha = frac * 0.42f),
                        start = o0,
                        end = o1,
                        strokeWidth = (2.0f + frac * 4.4f) * density.density,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Crisp neon tap ripple centered EXACTLY on the arrow tip hotspot
            if (settings.tapRippleEnabled && snapshot.rippleCenter != null && snapshot.rippleProgress > 0f) {
                val p = snapshot.rippleProgress.coerceIn(0f, 1f)
                val radius = (8f + p * 32f) * density.density
                val ringAlpha = (1f - p).coerceIn(0f, 1f) * 0.88f
                drawCircle(
                    color = pointerColor.copy(alpha = ringAlpha * 0.22f),
                    radius = radius * 0.72f,
                    center = tip
                )
                drawCircle(
                    color = pointerColor.copy(alpha = ringAlpha),
                    radius = radius,
                    center = tip,
                    style = Stroke(width = 2.4f * density.density)
                )
            }

            // Neon glow behind arrow tip
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(pointerColor.copy(alpha = 0.44f * pointerAlpha), Color.Transparent),
                    center = tip,
                    radius = 20f * density.density * pointerScale
                ),
                radius = 20f * density.density * pointerScale,
                center = tip
            )

            // Exact desktop-style neon mouse arrow with tip hotspot (0,0) at (anchorPx, anchorPx)
            val s = 18f * density.density * pointerScale
            val arrow = Path().apply {
                moveTo(tip.x, tip.y)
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

        // Pure clean neon arrow default: status pill strictly hidden unless user explicitly disables pureArrowOnly
        val showPill = !settings.pureArrowOnly && settings.statusPillEnabled &&
            !(snapshot.isDimMini && snapshot.state == CursorState.IDLE)
        AnimatedVisibility(
            visible = showPill,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (snapshot.isWarningAlert) Color(0xE02A1108) else Color(0xCC0B1324))
                    .border(1.dp, if (snapshot.isWarningAlert) amber else pointerColor.copy(alpha = 0.68f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(pointerColor))
                Text(
                    text = snapshot.statusText.ifBlank { snapshot.state.pillLabel },
                    color = Color(0xFFEAF6FF),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
