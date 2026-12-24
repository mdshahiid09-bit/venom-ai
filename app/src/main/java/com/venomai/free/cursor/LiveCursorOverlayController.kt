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
 * 100% click-through Android WindowManager overlay for the Live Visual AI Cursor.
 * Uses TYPE_APPLICATION_OVERLAY + FLAG_NOT_FOCUSABLE + FLAG_NOT_TOUCHABLE + FLAG_LAYOUT_IN_SCREEN
 * so normal user touches ALWAYS pass cleanly through to underlying apps.
 */
object LiveCursorOverlayController {

    private const val TRAIL_MAX_POINTS = 10
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var cursorView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var appContextRef: Context? = null
    private var configCallbacks: ComponentCallbacks? = null
    private var animationJob: Job? = null

    private val runToken = AtomicLong(0L)
    private val emergencyPaused = AtomicBoolean(false)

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
     * Auto-syncs cursor overlay visibility with Screen Vision + Cursor Master Toggle.
     * Shows dim/mini when idle (or hides when idle if user chose HIDE_WHEN_IDLE).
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

    /**
     * Updates the compact status pill immediately (e.g. Thinking / Scrolling / Paused).
     */
    fun setStatus(context: Context, state: CursorState, statusText: String = state.pillLabel) {
        val appCtx = context.applicationContext
        val cfg = CursorSettingsStore.init(appCtx)
        if (!cfg.masterEnabled || !canDrawOverlay(appCtx)) return
        ensureAttached(appCtx)
        val (w, h) = readDisplaySize(appCtx)
        val cur = _snapshotFlow.value
        _snapshotFlow.value = cur.copy(
            visible = true,
            state = state,
            statusText = statusText.take(28),
            isDimMini = state == CursorState.IDLE && cfg.idleVisibility == CursorIdleVisibility.DIM_MINI,
            isWarningAlert = state == CursorState.WARNING,
            position = CursorPathPlanner.clampToBounds(cur.position, w, h),
            screenWidthPx = w,
            screenHeightPx = h
        )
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
    }

    /**
     * Emergency cancel triggered by voice ("Ruko" / "Stop") or manual user touch.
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
     * Smoothly glides the cursor along a clamped cubic Bezier curve and optionally plays tap ripple.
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
        if (emergencyPaused.get()) return false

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
            if (runToken.get() != myToken || emergencyPaused.get()) return false
            if (cfg.motionTrailEnabled) {
                trail.addLast(pt)
                while (trail.size > TRAIL_MAX_POINTS) trail.removeFirst()
            }
            _snapshotFlow.value = _snapshotFlow.value.copy(
                visible = true,
                state = stateLabel,
                position = pt,
                trailPoints = if (cfg.motionTrailEnabled) trail.toList() else emptyList(),
                statusText = statusText.take(28),
                isDimMini = false,
                isWarningAlert = false,
                screenWidthPx = w,
                screenHeightPx = h
            )
            delay(frameDelayMs)
        }

        if (playRippleAtEnd && cfg.tapRippleEnabled && runToken.get() == myToken && !emergencyPaused.get()) {
            _snapshotFlow.value = _snapshotFlow.value.copy(
                state = CursorState.TAPPING,
                statusText = "Tapping",
                rippleCenter = end,
                rippleProgress = 0.05f
            )
            for (i in 1..10) {
                if (runToken.get() != myToken || emergencyPaused.get()) return false
                _snapshotFlow.value = _snapshotFlow.value.copy(
                    rippleProgress = (i / 10f).coerceIn(0f, 1f)
                )
                delay(26L)
            }
        }

        if (runToken.get() == myToken) {
            _snapshotFlow.value = _snapshotFlow.value.copy(
                trailPoints = emptyList(),
                rippleProgress = 0f,
                rippleCenter = null
            )
        }
        return runToken.get() == myToken && !emergencyPaused.get()
    }

    /**
     * 1-tap safe visual preview triggered from Venom Lab -> Live Visual AI Cursor.
     * Does NOT automate or click any underlying app.
     */
    fun testGlide(context: Context): Boolean {
        val appCtx = context.applicationContext
        if (!canDrawOverlay(appCtx)) return false
        clearEmergencyPause()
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
                delay(260L)
                val ok1 = animateGlideTo(appCtx, center, CursorState.MOVING, "Moving", playRippleAtEnd = true)
                if (!ok1) return@launch
                delay(180L)
                val ok2 = animateGlideTo(appCtx, lower, CursorState.SCROLLING, "Scrolling", playRippleAtEnd = false)
                if (!ok2) return@launch
                delay(220L)
                animateGlideTo(appCtx, start, CursorState.IDLE, "Ready", playRippleAtEnd = false)
                _snapshotFlow.value = _snapshotFlow.value.copy(
                    state = CursorState.IDLE,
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
        _snapshotFlow.value = _snapshotFlow.value.copy(
            visible = false,
            state = CursorState.IDLE,
            trailPoints = emptyList(),
            rippleProgress = 0f,
            rippleCenter = null,
            isWarningAlert = false
        )
        mainHandler.post { detachOnMain() }
    }

    /**
     * Full cleanup for Service onTaskRemoved() / onDestroy() / Master Toggle OFF.
     */
    fun release() {
        lastScreenVisionActive = false
        emergencyPaused.set(false)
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

    private fun readDisplaySize(context: Context): Pair<Int, Int> {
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
        snapshot.state == CursorState.PAUSED -> amber
        snapshot.state == CursorState.TAPPING -> emerald
        else -> cyan
    }
    val pointerAlpha = if (snapshot.isDimMini && snapshot.state == CursorState.IDLE) 0.48f else 0.96f
    val pointerScale = if (snapshot.isDimMini && snapshot.state == CursorState.IDLE) 0.78f else 1.0f

    Box(modifier = Modifier.fillMaxSize()) {
        // Motion trail + tap ripple + glowing vector pointer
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
                        strokeWidth = (2.2f + frac * 5.2f) * density.density,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Neon tap ripple ring
            val rc = snapshot.rippleCenter
            if (settings.tapRippleEnabled && rc != null && snapshot.rippleProgress > 0f) {
                val p = snapshot.rippleProgress.coerceIn(0f, 1f)
                val radius = (10f + p * 38f) * density.density
                val ringAlpha = (1f - p).coerceIn(0f, 1f) * 0.85f
                drawCircle(
                    color = pointerColor.copy(alpha = ringAlpha * 0.22f),
                    radius = radius * 0.75f,
                    center = Offset(rc.x, rc.y)
                )
                drawCircle(
                    color = pointerColor.copy(alpha = ringAlpha),
                    radius = radius,
                    center = Offset(rc.x, rc.y),
                    style = Stroke(width = 2.6f * density.density)
                )
            }

            // Glowing pointer tip & halo
            val tip = Offset(snapshot.position.x, snapshot.position.y)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(pointerColor.copy(alpha = 0.42f * pointerAlpha), Color.Transparent),
                    center = tip,
                    radius = 22f * density.density * pointerScale
                ),
                radius = 22f * density.density * pointerScale,
                center = tip
            )

            val s = 17f * density.density * pointerScale
            val arrow = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(tip.x + s * 0.12f, tip.y + s * 1.15f)
                lineTo(tip.x + s * 0.46f, tip.y + s * 0.86f)
                lineTo(tip.x + s * 0.94f, tip.y + s * 0.74f)
                close()
            }
            drawPath(
                path = arrow,
                color = Color(0xCC0A0F1F).copy(alpha = pointerAlpha)
            )
            drawPath(
                path = arrow,
                brush = Brush.linearGradient(
                    colors = listOf(pointerColor.copy(alpha = pointerAlpha), violet.copy(alpha = pointerAlpha)),
                    start = tip,
                    end = Offset(tip.x + s, tip.y + s)
                ),
                style = Stroke(
                    width = 2.2f * density.density,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            drawCircle(
                color = Color.White.copy(alpha = pointerAlpha),
                radius = 2.6f * density.density * pointerScale,
                center = tip
            )
        }

        // Compact translucent glass status / warning pill
        val showPill = settings.statusPillEnabled &&
            !(snapshot.isDimMini && snapshot.state == CursorState.IDLE)
        AnimatedVisibility(
            visible = showPill,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.offset {
                val pillOffsetX = (snapshot.position.x + 18f * density.density)
                    .coerceIn(12f * density.density, (snapshot.screenWidthPx - 140f * density.density).coerceAtLeast(12f * density.density))
                val pillOffsetY = (snapshot.position.y + 18f * density.density)
                    .coerceIn(32f * density.density, (snapshot.screenHeightPx - 64f * density.density).coerceAtLeast(32f * density.density))
                IntOffset(pillOffsetX.roundToInt(), pillOffsetY.roundToInt())
            }
        ) {
            val pillBorder = when {
                snapshot.isWarningAlert || snapshot.state == CursorState.WARNING -> amber
                snapshot.state == CursorState.PAUSED -> amber.copy(alpha = 0.85f)
                else -> pointerColor.copy(alpha = 0.65f)
            }
            val pillBg = when {
                snapshot.isWarningAlert || snapshot.state == CursorState.WARNING -> Color(0xDD2A1108)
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
                    color = if (snapshot.isWarningAlert) Color(0xFFFFE082) else Color(0xFFEAF6FF),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
