package com.venomai.free.overlay.edge

import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.Path as AndroidPath
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.RoundedCorner
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Hardware-derived exact screen geometry so the 4-side neon edge glow fits 100%
 * pixel-perfectly on every Android device (punch-hole left/center/right, pill, notch,
 * flat/rounded corners, Samsung Ultra sharp corners, Pixel/OnePlus deep corners).
 */
private data class ScreenEdgeGeometry(
    val cornerTL: Float = 56f,
    val cornerTR: Float = 56f,
    val cornerBR: Float = 56f,
    val cornerBL: Float = 56f,
    val topCutoutRect: Rect? = null,
    val isTopNotchTouchingEdge: Boolean = false,
    val isPunchHoleFloating: Boolean = false
)

/**
 * Displays a touch-pass-through 4-side animated neon border with true PathMeasure
 * infinity-running multi-color beams, exact per-corner hardware fit, automatic notch
 * contour wrapping, and synchronized camera cutout halo glow.
 */
/**
 * Pure-Kotlin state decision guard for [EdgeVisionOverlayController] so show/hide
 * sync stays edge-triggered, avoids showToken churn, and recovers from detached views.
 */
object EdgeGlowStateGuard {
    fun shouldReuseAttachedOverlay(
        hasExistingView: Boolean,
        isAttachedToWindow: Boolean
    ): Boolean = hasExistingView && isAttachedToWindow

    fun shouldCallShow(
        shouldShowGlowNow: Boolean,
        isCurrentlyShowing: Boolean
    ): Boolean = shouldShowGlowNow && !isCurrentlyShowing

    fun shouldCallHide(
        shouldShowGlowNow: Boolean,
        isCurrentlyShowing: Boolean
    ): Boolean = !shouldShowGlowNow && isCurrentlyShowing

    fun shouldAdvanceShowToken(
        alreadyShowingAttached: Boolean,
        durationMs: Long,
        overrideChanged: Boolean
    ): Boolean = !alreadyShowingAttached || durationMs > 0L || overrideChanged

    fun shouldShowWatchingPill(
        isPersistentScreenVision: Boolean,
        isOverlayShowing: Boolean
    ): Boolean = isPersistentScreenVision && isOverlayShowing
}

object EdgeVisionOverlayController {

    private const val TAG = "EdgeVisionOverlay"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val showToken = AtomicLong(0L)
    private var windowManager: WindowManager? = null
    private var edgeView: ComposeView? = null
    private var edgeLayoutParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var appContextRef: Context? = null
    private var configCallbacks: ComponentCallbacks? = null
    private var autoHideJob: Job? = null
    private val screenGeometryFlow = MutableStateFlow(ScreenEdgeGeometry())
    private val previewOverrideStyleIdFlow = MutableStateFlow<String?>(null)
    private val showWatchingPillFlow = MutableStateFlow(false)
    @Volatile
    var lastError: String? = null
        private set

    fun isShowing(): Boolean {
        val view = edgeView ?: return false
        return view.isAttachedToWindow
    }

    /**
     * Persistent 4-side neon edge glow synced strictly with active Screen Vision.
     * Stays smoothly animated around all 4 physical edges until [hide] is called.
     */
    fun showPersistentForScreenVision(context: Context): Boolean {
        showWatchingPillFlow.value = true
        return show(context = context, durationMs = 0L, overrideStyleId = null, forceShow = true)
    }

    fun show(
        context: Context,
        durationMs: Long = 4500L,
        overrideStyleId: String? = null,
        forceShow: Boolean = false
    ): Boolean {
        val appCtx = context.applicationContext
        if (durationMs > 0L || !forceShow) {
            showWatchingPillFlow.value = false
        }
        EdgeVisionRepository.init(appCtx)
        val settings = EdgeVisionRepository.settingsFlow.value
        if (!forceShow && !settings.enabled && overrideStyleId == null) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(appCtx)) {
            return false
        }

        val existing = edgeView
        val alreadyAttached = EdgeGlowStateGuard.shouldReuseAttachedOverlay(
            hasExistingView = existing != null,
            isAttachedToWindow = existing?.isAttachedToWindow == true
        )
        val overrideChanged = previewOverrideStyleIdFlow.value != overrideStyleId
        previewOverrideStyleIdFlow.value = overrideStyleId

        if (!EdgeGlowStateGuard.shouldAdvanceShowToken(alreadyAttached, durationMs, overrideChanged)) {
            return true
        }

        val myToken = showToken.incrementAndGet()
        autoHideJob?.cancel()
        if (durationMs > 0L) {
            autoHideJob = scope.launch {
                delay(durationMs)
                if (showToken.get() == myToken) {
                    hide()
                }
            }
        }

        mainHandler.post {
            // Anti-race lock: ignore stale queued show() calls after hide()
            if (showToken.get() != myToken) return@post
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: run {
                val err = "WindowManager unavailable"
                lastError = err
                android.util.Log.e(TAG, err)
                return@post
            }
            screenGeometryFlow.value = detectScreenGeometry(wm, appCtx)
            val currentView = edgeView
            if (currentView != null) {
                if (currentView.isAttachedToWindow) {
                    lifecycleOwner?.startAndResume()
                    return@post
                }
                // Recover from externally detached/stale overlay view instead of deadlocking forever
                runCatching { wm.removeViewImmediate(currentView) }
                configCallbacks?.let { cb -> appContextRef?.let { ctx -> runCatching { ctx.unregisterComponentCallbacks(cb) } } }
                lifecycleOwner?.onDestroy()
                edgeView = null
                edgeLayoutParams = null
                lifecycleOwner = null
                windowManager = null
                configCallbacks = null
                appContextRef = null
            }

            val owner = OverlayLifecycleOwner().apply { attachCreate() }
            val composeView = ComposeView(appCtx).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent {
                    val cfg by EdgeVisionRepository.settingsFlow.collectAsState()
                    val overrideId by previewOverrideStyleIdFlow.collectAsState()
                    val geometry by screenGeometryFlow.collectAsState()
                    val showPill by showWatchingPillFlow.collectAsState()
                    EdgeNeonOverlayCanvas(
                        settings = cfg,
                        overrideStyleId = overrideId,
                        geometry = geometry,
                        showWatchingPill = EdgeGlowStateGuard.shouldShowWatchingPill(
                            isPersistentScreenVision = showPill,
                            isOverlayShowing = true
                        )
                    )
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
                lastError = null
                windowManager = wm
                edgeView = composeView
                edgeLayoutParams = params
                lifecycleOwner = owner
                appContextRef = appCtx

                val refreshGeometry = {
                    val v = edgeView
                    val w = windowManager
                    if (v != null && w != null && showToken.get() == myToken) {
                        val attachedInsets = v.rootWindowInsets
                        screenGeometryFlow.value = if (attachedInsets != null) {
                            extractGeometryFromInsets(attachedInsets, w, appCtx)
                        } else {
                            detectScreenGeometry(w, appCtx)
                        }
                        edgeLayoutParams?.let { lp ->
                            lp.width = WindowManager.LayoutParams.MATCH_PARENT
                            lp.height = WindowManager.LayoutParams.MATCH_PARENT
                            runCatching { w.updateViewLayout(v, lp) }
                        }
                    }
                }

                // Refresh cutout geometry once attached with real display insets
                composeView.post { refreshGeometry() }

                // Instant orientation / display size change handler (Free Fire, YouTube, landscape games)
                composeView.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                    val newW = right - left
                    val newH = bottom - top
                    val oldW = oldRight - oldLeft
                    val oldH = oldBottom - oldTop
                    if (newW != oldW || newH != oldH) {
                        composeView.post { refreshGeometry() }
                    }
                }

                val callbacks = object : ComponentCallbacks {
                    override fun onConfigurationChanged(newConfig: Configuration) {
                        mainHandler.post { refreshGeometry() }
                    }

                    override fun onLowMemory() {}
                }
                configCallbacks = callbacks
                runCatching { appCtx.registerComponentCallbacks(callbacks) }
            } catch (t: Throwable) {
                lastError = t.message ?: t.javaClass.simpleName
                android.util.Log.e(TAG, "Failed to add/resume 4-side neon edge overlay", t)
                runCatching { wm.removeViewImmediate(composeView) }
                owner.onDestroy()
                edgeView = null
                edgeLayoutParams = null
                lifecycleOwner = null
                windowManager = null
                configCallbacks = null
                appContextRef = null
            }
        }
        return true
    }

    /**
     * Convenience helper for optional Hey Venom / Voice Listening trigger.
     */
    fun showIfVoiceTriggerEnabled(context: Context, durationMs: Long = 3500L): Boolean {
        val appCtx = context.applicationContext
        EdgeVisionRepository.init(appCtx)
        val settings = EdgeVisionRepository.settingsFlow.value
        if (!settings.enabled || !settings.triggerOnVoiceListening) return false
        return show(appCtx, durationMs = durationMs)
    }

    fun hide() {
        showToken.incrementAndGet()
        autoHideJob?.cancel()
        autoHideJob = null
        previewOverrideStyleIdFlow.value = null
        showWatchingPillFlow.value = false
        val removeBlock = Runnable {
            val view = edgeView
            val owner = lifecycleOwner
            val wm = windowManager
            val cb = configCallbacks
            val ctxRef = appContextRef
            edgeView = null
            edgeLayoutParams = null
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
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            removeBlock.run()
        } else {
            mainHandler.post(removeBlock)
        }
    }

    private fun getPhysicalScreenBounds(wm: WindowManager): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            val w = b.width().takeIf { it > 0 } ?: WindowManager.LayoutParams.MATCH_PARENT
            val h = b.height().takeIf { it > 0 } ?: WindowManager.LayoutParams.MATCH_PARENT
            w to h
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay?.getRealMetrics(dm)
            val w = dm.widthPixels.takeIf { it > 0 } ?: WindowManager.LayoutParams.MATCH_PARENT
            val h = dm.heightPixels.takeIf { it > 0 } ?: WindowManager.LayoutParams.MATCH_PARENT
            w to h
        }
    }

    private fun detectScreenGeometry(wm: WindowManager, context: Context): ScreenEdgeGeometry {
        val insets = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { wm.maximumWindowMetrics.windowInsets }.getOrNull()
        } else null
        return extractGeometryFromInsets(insets, wm, context)
    }

    private fun extractGeometryFromInsets(
        insets: android.view.WindowInsets?,
        wm: WindowManager,
        context: Context
    ): ScreenEdgeGeometry {
        val density = context.resources.displayMetrics.density
        val fallbackCorner = 30f * density

        var tl = fallbackCorner
        var tr = fallbackCorner
        var br = fallbackCorner
        var bl = fallbackCorner

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && insets != null) {
            runCatching {
                val rtl = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
                val rtr = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0
                val rbr = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0
                val rbl = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0
                if (rtl > 0 || rtr > 0 || rbr > 0 || rbl > 0) {
                    tl = rtl.toFloat().coerceAtLeast(0f)
                    tr = rtr.toFloat().coerceAtLeast(0f)
                    br = rbr.toFloat().coerceAtLeast(0f)
                    bl = rbl.toFloat().coerceAtLeast(0f)
                }
            }
        }

        var topCutout: Rect? = null
        var isNotchTouching = false
        var isPunchHole = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && insets != null) {
            runCatching {
                val cutout = insets.displayCutout
                if (cutout != null) {
                    val (screenW, screenH) = getPhysicalScreenBounds(wm)
                    val topLimit = (screenH * 0.14f).toInt().coerceAtLeast((64f * density).toInt())
                    val candidate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !cutout.boundingRectTop.isEmpty) {
                        cutout.boundingRectTop
                    } else {
                        cutout.boundingRects.firstOrNull { !it.isEmpty && it.top < topLimit && it.left < screenW }
                    }
                    if (candidate != null && !candidate.isEmpty && candidate.width() > 0 && candidate.height() > 0) {
                        topCutout = Rect(candidate)
                        val touchThreshold = (6f * density).toInt()
                        isNotchTouching = candidate.top <= touchThreshold
                        isPunchHole = !isNotchTouching
                    }
                }
            }
        }

        return ScreenEdgeGeometry(
            cornerTL = tl,
            cornerTR = tr,
            cornerBR = br,
            cornerBL = bl,
            topCutoutRect = topCutout,
            isTopNotchTouchingEdge = isNotchTouching,
            isPunchHoleFloating = isPunchHole
        )
    }
}

/**
 * Builds an exact clockwise perimeter path that hugs all 4 physical edges and individual
 * hardware rounded corners. If a notch/waterdrop touches the top bezel, the path smoothly
 * curves under the cutout so zero light is clipped behind the black camera housing.
 */
private fun buildPerfectFitEdgePath(
    w: Float,
    h: Float,
    inset: Float,
    tlRaw: Float,
    trRaw: Float,
    brRaw: Float,
    blRaw: Float,
    geometry: ScreenEdgeGeometry,
    densityPx: Float,
    notchCurveEnabled: Boolean
): AndroidPath {
    val left = inset
    val top = inset
    val right = (w - inset).coerceAtLeast(left + 2f)
    val bottom = (h - inset).coerceAtLeast(top + 2f)
    val maxR = minOf(right - left, bottom - top) * 0.24f

    val tl = (tlRaw - inset * 0.35f).coerceIn(0f, maxR)
    val tr = (trRaw - inset * 0.35f).coerceIn(0f, maxR)
    val br = (brRaw - inset * 0.35f).coerceIn(0f, maxR)
    val bl = (blRaw - inset * 0.35f).coerceIn(0f, maxR)

    val path = AndroidPath()
    path.moveTo(left + tl, top)

    val notch = geometry.topCutoutRect
    if (notchCurveEnabled && geometry.isTopNotchTouchingEdge && notch != null && notch.width() < (right - left) * 0.55f) {
        val pad = 0.5f * densityPx
        val nLeft = (notch.left - pad).coerceIn(left + tl + 4f, right - tr - 24f)
        val nRight = (notch.right + pad).coerceIn(nLeft + 16f, right - tr - 4f)
        val nBottom = (notch.bottom + pad).coerceIn(top + 6f, bottom * 0.16f)
        val dipRadius = ((nRight - nLeft) * 0.18f).coerceIn(5f * densityPx, (nBottom - top) * 0.72f)

        path.lineTo((nLeft - dipRadius).coerceAtLeast(left + tl), top)
        path.cubicTo(
            nLeft, top,
            nLeft, nBottom,
            nLeft + dipRadius, nBottom
        )
        path.lineTo((nRight - dipRadius).coerceAtLeast(nLeft + dipRadius), nBottom)
        path.cubicTo(
            nRight, nBottom,
            nRight, top,
            (nRight + dipRadius).coerceAtMost(right - tr), top
        )
    }

    // Top-right corner
    path.lineTo(right - tr, top)
    if (tr > 0.5f) {
        path.arcTo(RectF(right - tr * 2f, top, right, top + tr * 2f), -90f, 90f, false)
    }

    // Right edge & Bottom-right corner
    path.lineTo(right, bottom - br)
    if (br > 0.5f) {
        path.arcTo(RectF(right - br * 2f, bottom - br * 2f, right, bottom), 0f, 90f, false)
    }

    // Bottom edge & Bottom-left corner
    path.lineTo(left + bl, bottom)
    if (bl > 0.5f) {
        path.arcTo(RectF(left, bottom - bl * 2f, left + bl * 2f, bottom), 90f, 90f, false)
    }

    // Left edge & Top-left corner
    path.lineTo(left, top + tl)
    if (tl > 0.5f) {
        path.arcTo(RectF(left, top, left + tl * 2f, top + tl * 2f), 180f, 90f, false)
    }

    path.close()
    return path
}

/**
 * Extracts a contiguous sub-path along [measure] with seamless wrap-around
 * across the perimeter seam so traveling beams run infinitely with zero jump.
 */
private fun extractWrapSegment(
    measure: PathMeasure,
    totalLen: Float,
    startDist: Float,
    segLen: Float,
    outPath: AndroidPath
) {
    outPath.reset()
    if (totalLen <= 0f || segLen <= 0f) return
    val clampedLen = segLen.coerceAtMost(totalLen)
    var s = startDist % totalLen
    if (s < 0f) s += totalLen
    val e = s + clampedLen
    if (e <= totalLen) {
        measure.getSegment(s, e, outPath, true)
    } else {
        measure.getSegment(s, totalLen, outPath, true)
        measure.getSegment(0f, e - totalLen, outPath, true)
    }
}

private fun isInfinityMode(mode: EdgeMotionMode): Boolean = when (mode) {
    EdgeMotionMode.INFINITY_PRISM_RUSH,
    EdgeMotionMode.INFINITY_DUAL_BEAM,
    EdgeMotionMode.INFINITY_QUAD_CHASE,
    EdgeMotionMode.INFINITY_HYPER_LASER,
    EdgeMotionMode.INFINITY_LIQUID_RIBBON -> true
    else -> false
}

@Composable
private fun EdgeNeonOverlayCanvas(
    settings: EdgeVisionSettings,
    overrideStyleId: String?,
    geometry: ScreenEdgeGeometry,
    showWatchingPill: Boolean = false
) {
    // Render immediately visible on frame 1 so overlays never stall at alpha=0 on OEM/reduced-motion devices.
    val visible = true

    val style = EdgeStyleRegistry.getOrDefault(overrideStyleId ?: settings.activeStyleId)
    val baseColors = remember(
        style.id,
        overrideStyleId,
        settings.customPrimaryHex,
        settings.customSecondaryHex,
        settings.customTertiaryHex
    ) {
        if (overrideStyleId == null && (settings.customPrimaryHex != null || settings.customSecondaryHex != null || settings.customTertiaryHex != null)) {
            val c1 = settings.customPrimaryHex?.let { Color(it) } ?: style.colors.first()
            val c2 = settings.customSecondaryHex?.let { Color(it) } ?: style.colors.getOrElse(1) { c1 }
            val c3 = settings.customTertiaryHex?.let { Color(it) } ?: style.colors.getOrElse(2) { c2 }
            listOf(c1, c2, c3, c1)
        } else {
            style.colors
        }
    }

    val durationMs = (7800f / settings.speedMultiplier.coerceIn(0.2f, 2.5f)).toInt().coerceIn(1800, 39000)
    val transition = rememberInfiniteTransition(label = "edgeNeonTransition")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "edgeProgress"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.58f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = (durationMs * 0.65f).toInt().coerceAtLeast(420)),
            repeatMode = RepeatMode.Reverse
        ),
        label = "edgePulse"
    )

    val rawPhase = progress * 6.2831855f
    val phase = when (settings.direction) {
        EdgeGlowDirection.CLOCKWISE -> rawPhase
        EdgeGlowDirection.REVERSE -> -rawPhase
        EdgeGlowDirection.DUAL_OPPOSITE -> rawPhase
    }
    val dirSign = if (settings.direction == EdgeGlowDirection.REVERSE) -1f else 1f

    val density = LocalDensity.current
    val densityPx = density.density
    val strokePx = with(density) { settings.thicknessDp.coerceIn(2f, 10f).dp.toPx() }
    val manualCornerPx = if (settings.cornerRadiusOverrideDp >= 0f) {
        with(density) { settings.cornerRadiusOverrideDp.coerceIn(0f, 64f).dp.toPx() }
    } else null

    val reusableSegment = remember { AndroidPath() }
    val headPos = remember { FloatArray(2) }
    val headTan = remember { FloatArray(2) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(220))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val tl = manualCornerPx ?: geometry.cornerTL
            val tr = manualCornerPx ?: geometry.cornerTR
            val br = manualCornerPx ?: geometry.cornerBR
            val bl = manualCornerPx ?: geometry.cornerBL

            val coreInset = strokePx * 0.5f + 1.25f
            val corePathAndroid = buildPerfectFitEdgePath(w, h, coreInset, tl, tr, br, bl, geometry, densityPx, settings.notchCurveEnabled)
            val corePath = corePathAndroid.asComposePath()
            val measure = PathMeasure(corePathAndroid, true)
            val totalLen = measure.length

            val cx = w / 2f
            val cy = h / 2f
            val gradRadius = maxOf(w, h) * 0.72f
            val start = Offset(cx + cos(phase) * gradRadius, cy + sin(phase) * gradRadius)
            val end = Offset(cx - cos(phase) * gradRadius, cy - sin(phase) * gradRadius)

            val primaryBrush = when (style.motionMode) {
                EdgeMotionMode.AURORA_FLOW,
                EdgeMotionMode.LIQUID_RAINBOW,
                EdgeMotionMode.INFINITY_LIQUID_RIBBON -> {
                    val shiftX = cos(phase) * w * 0.35f
                    val shiftY = sin(phase) * h * 0.35f
                    Brush.linearGradient(
                        colors = baseColors,
                        start = Offset(shiftX, shiftY),
                        end = Offset(w - shiftX, h - shiftY)
                    )
                }
                EdgeMotionMode.CORNER_RADAR -> {
                    val rx = cx + cos(phase * 1.5f) * w * 0.65f
                    val ry = cy + sin(phase * 1.5f) * h * 0.65f
                    Brush.radialGradient(
                        colors = baseColors,
                        center = Offset(rx, ry),
                        radius = maxOf(w, h) * 0.78f
                    )
                }
                else -> Brush.linearGradient(colors = baseColors, start = start, end = end)
            }

            val reverseBrush = Brush.linearGradient(
                colors = baseColors.reversed(),
                start = Offset(cx + cos(-rawPhase) * gradRadius, cy + sin(-rawPhase) * gradRadius),
                end = Offset(cx - cos(-rawPhase) * gradRadius, cy - sin(-rawPhase) * gradRadius)
            )

            val alphaMod = when (style.motionMode) {
                EdgeMotionMode.BREATHING_NEON -> pulse
                EdgeMotionMode.PULSE_CHASE -> 0.72f + 0.28f * pulse
                EdgeMotionMode.LIGHTNING_SPARK -> 0.68f + 0.32f * abs(sin(rawPhase * 4f))
                EdgeMotionMode.CYBER_PULSE -> 0.60f + 0.40f * abs(sin(rawPhase * 2f))
                EdgeMotionMode.AURORA_FLOW -> 0.85f + 0.15f * pulse
                else -> 0.98f
            }

            var maxCutoutProximity = 0f
            val punchRect = if (settings.cameraHaloSyncEnabled && geometry.isPunchHoleFloating) geometry.topCutoutRect else null
            val punchCx = punchRect?.exactCenterX()
            val punchCy = punchRect?.exactCenterY()

            if (isInfinityMode(style.motionMode) && totalLen > 10f) {
                // Layer 0: Subtle continuous blended ambient edge ribbon hugging exact hardware bounds
                drawPath(
                    path = corePath,
                    brush = primaryBrush,
                    alpha = 0.20f * settings.glowIntensity,
                    style = Stroke(width = strokePx * 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                val beamCount = when (style.motionMode) {
                    EdgeMotionMode.INFINITY_PRISM_RUSH -> 2
                    EdgeMotionMode.INFINITY_DUAL_BEAM -> 2
                    EdgeMotionMode.INFINITY_QUAD_CHASE -> 4
                    EdgeMotionMode.INFINITY_HYPER_LASER -> 3
                    EdgeMotionMode.INFINITY_LIQUID_RIBBON -> 2
                    else -> 2
                }
                val segFraction = when (style.motionMode) {
                    EdgeMotionMode.INFINITY_PRISM_RUSH -> 0.42f
                    EdgeMotionMode.INFINITY_DUAL_BEAM -> 0.34f
                    EdgeMotionMode.INFINITY_QUAD_CHASE -> 0.16f
                    EdgeMotionMode.INFINITY_HYPER_LASER -> 0.18f
                    EdgeMotionMode.INFINITY_LIQUID_RIBBON -> 0.46f
                    else -> 0.32f
                }
                val segLen = totalLen * segFraction

                for (i in 0 until beamCount) {
                    val beamSign = if (settings.direction == EdgeGlowDirection.DUAL_OPPOSITE && i % 2 == 1) -1f else dirSign
                    val baseOffset = (i.toFloat() / beamCount.toFloat()) * totalLen
                    val startDist = baseOffset + progress * totalLen * beamSign
                    extractWrapSegment(measure, totalLen, startDist, segLen, reusableSegment)
                    val segPath = reusableSegment.asComposePath()
                    val beamBrush = if (beamSign < 0f) reverseBrush else primaryBrush

                    // Wide soft inward neon bloom
                    drawPath(
                        path = segPath,
                        brush = beamBrush,
                        alpha = 0.28f * settings.glowIntensity * alphaMod,
                        style = Stroke(width = strokePx * 4.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    // Medium vibrant halo
                    drawPath(
                        path = segPath,
                        brush = beamBrush,
                        alpha = 0.56f * settings.glowIntensity * alphaMod,
                        style = Stroke(width = strokePx * 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    // Razor-crisp running core
                    drawPath(
                        path = segPath,
                        brush = beamBrush,
                        alpha = alphaMod,
                        style = Stroke(width = strokePx * 1.15f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    // Check proximity of leading beam tip to floating punch-hole camera
                    if (punchCx != null && punchCy != null) {
                        var headDist = (startDist + segLen) % totalLen
                        if (headDist < 0f) headDist += totalLen
                        measure.getPosTan(headDist, headPos, headTan)
                        val dist = hypot(headPos[0] - punchCx, headPos[1] - punchCy)
                        val prox = (1f - (dist / (150f * densityPx))).coerceIn(0f, 1f)
                        if (prox > maxCutoutProximity) maxCutoutProximity = prox
                    }
                }
            } else {
                // Classic 20 modes — upgraded to use exact per-corner hardware path + notch dip!
                val bloomStroke = strokePx * 4.4f
                val bloomPath = buildPerfectFitEdgePath(w, h, bloomStroke * 0.5f + 1f, tl, tr, br, bl, geometry, densityPx, settings.notchCurveEnabled).asComposePath()
                drawPath(
                    path = bloomPath,
                    brush = primaryBrush,
                    alpha = 0.24f * settings.glowIntensity * alphaMod,
                    style = Stroke(width = bloomStroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                val haloStroke = strokePx * 2.2f
                val haloPath = buildPerfectFitEdgePath(w, h, haloStroke * 0.5f + 1f, tl, tr, br, bl, geometry, densityPx, settings.notchCurveEnabled).asComposePath()
                drawPath(
                    path = haloPath,
                    brush = if (settings.direction == EdgeGlowDirection.DUAL_OPPOSITE) reverseBrush else primaryBrush,
                    alpha = 0.46f * settings.glowIntensity * alphaMod,
                    style = Stroke(width = haloStroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                drawPath(
                    path = corePath,
                    brush = primaryBrush,
                    alpha = alphaMod,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                if (punchCx != null && punchCy != null && totalLen > 10f) {
                    val headDist = ((progress * totalLen * dirSign) % totalLen + totalLen) % totalLen
                    measure.getPosTan(headDist, headPos, headTan)
                    val dist = hypot(headPos[0] - punchCx, headPos[1] - punchCy)
                    maxCutoutProximity = (1f - (dist / (150f * densityPx))).coerceIn(0f, 1f)
                }
            }

            // Magic Trick: Synchronized Camera Cutout Halo Ring for Punch-Hole / Pill cameras
            if (punchRect != null) {
                val pad = 2.8f * densityPx
                val rLeft = punchRect.left - pad
                val rTop = punchRect.top - pad
                val rW = punchRect.width() + pad * 2f
                val rH = punchRect.height() + pad * 2f
                val rCorner = CornerRadius(minOf(rW, rH) * 0.5f)
                val ringAlpha = (0.24f + 0.72f * maxCutoutProximity) * settings.glowIntensity

                // Soft camera halo bloom
                drawRoundRect(
                    brush = primaryBrush,
                    topLeft = Offset(rLeft, rTop),
                    size = Size(rW, rH),
                    cornerRadius = rCorner,
                    alpha = ringAlpha * 0.42f,
                    style = Stroke(width = strokePx * 2.4f, cap = StrokeCap.Round)
                )
                // Crisp camera ring core
                drawRoundRect(
                    brush = primaryBrush,
                    topLeft = Offset(rLeft, rTop),
                    size = Size(rW, rH),
                    cornerRadius = rCorner,
                    alpha = ringAlpha,
                    style = Stroke(width = strokePx * 0.85f, cap = StrokeCap.Round)
                )
            }
        }
            if (false && showWatchingPill) { // Pill permanently disabled; 4-side glow active
                val cutoutBottomDp = with(density) {
                    val cBottom = geometry.topCutoutRect?.bottom ?: 0
                    if (cBottom > 0) (cBottom.toDp() + 8.dp) else 10.dp
                }
                val accent = baseColors.firstOrNull() ?: Color(0xFF00E5FF)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = cutoutBottomDp.coerceAtLeast(10.dp))
                    // Pill hidden (4-side edge glow remains active)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xD90A0F1A))
                        .border(1.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF10B981).copy(alpha = pulse.coerceIn(0.45f, 1f)))
                    )
                    Text(
                        text = "", // Watching Screen pill hidden per user preference
                        color = Color(0xFFF1F5F9),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
