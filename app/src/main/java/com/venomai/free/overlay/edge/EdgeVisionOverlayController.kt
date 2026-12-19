package com.venomai.free.overlay.edge

import android.content.Context
import android.graphics.PixelFormat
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
import androidx.compose.foundation.layout.fillMaxSize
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Displays a touch-pass-through 4-side animated neon border with rich inward glow
 * fitted pixel-perfectly to the physical screen bounds & rounded corners of any Android phone.
 * Supports 10 futuristic motion modes, 3 directions, manual/auto corner radius, and multi-color gradients.
 */
object EdgeVisionOverlayController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var edgeView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var autoHideJob: Job? = null
    private val cornerRadiusPxFlow = MutableStateFlow(56f)
    private val previewOverrideStyleIdFlow = MutableStateFlow<String?>(null)
    @Volatile
    private var showToken: Long = 0L

    fun isShowing(): Boolean = edgeView != null

    /**
     * Persistent 4-side neon edge glow synced strictly with active Screen Vision.
     * Stays smoothly animated around all 4 physical edges until [hide] is called.
     * NEVER displays if Screen Vision is OFF or manually locked OFF.
     */
    fun showPersistentForScreenVision(context: Context): Boolean {
        if (!com.venomai.free.automation.ScreenVisionPrivacyGuard.userScreenVisionEnabled ||
            com.venomai.free.automation.ScreenVisionPrivacyGuard.userManualOffLock
        ) {
            hide()
            return false
        }
        return show(context = context, durationMs = 0L, overrideStyleId = null, forceShow = true)
    }

    fun show(
        context: Context,
        durationMs: Long = 4500L,
        overrideStyleId: String? = null,
        forceShow: Boolean = false
    ): Boolean {
        val appCtx = context.applicationContext
        EdgeVisionRepository.init(appCtx)
        val settings = EdgeVisionRepository.settingsFlow.value
        if (!forceShow && !settings.enabled && overrideStyleId == null) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(appCtx)) {
            return false
        }

        previewOverrideStyleIdFlow.value = overrideStyleId
        autoHideJob?.cancel()
        if (durationMs > 0L) {
            autoHideJob = scope.launch {
                delay(durationMs)
                hide()
            }
        }

        val myToken = ++showToken
        mainHandler.post {
            if (myToken != showToken) return@post
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            cornerRadiusPxFlow.value = detectDeviceCornerRadiusPx(wm, appCtx)
            if (edgeView != null) return@post

            val (realW, realH) = getPhysicalScreenBounds(wm)

            val owner = OverlayLifecycleOwner().apply { onCreate() }
            val composeView = ComposeView(appCtx).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent {
                    val cfg by EdgeVisionRepository.settingsFlow.collectAsState()
                    val overrideId by previewOverrideStyleIdFlow.collectAsState()
                    val cornerPx by cornerRadiusPxFlow.collectAsState()
                    EdgeNeonOverlayCanvas(
                        settings = cfg,
                        overrideStyleId = overrideId,
                        deviceCornerRadiusPx = cornerPx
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
                realW,
                realH,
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
                windowManager = wm
                edgeView = composeView
                lifecycleOwner = owner
            } catch (_: Throwable) {
                owner.onDestroy()
                edgeView = null
                lifecycleOwner = null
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
        showToken++
        autoHideJob?.cancel()
        autoHideJob = null
        previewOverrideStyleIdFlow.value = null
        mainHandler.post {
            val view = edgeView
            val owner = lifecycleOwner
            val wm = windowManager
            edgeView = null
            lifecycleOwner = null
            windowManager = null
            if (view != null) {
                runCatching { wm?.removeViewImmediate(view) }
                    .onFailure { runCatching { wm?.removeView(view) } }
                owner?.onDestroy()
            }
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

    private fun detectDeviceCornerRadiusPx(wm: WindowManager, context: Context): Float {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val insets = wm.maximumWindowMetrics.windowInsets
                val tl = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
                val tr = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0
                val bl = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0
                val br = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0
                val best = maxOf(tl, tr, bl, br)
                if (best > 0) return best.toFloat()
            }
        }
        return 30f * context.resources.displayMetrics.density
    }
}

@Composable
private fun EdgeNeonOverlayCanvas(
    settings: EdgeVisionSettings,
    overrideStyleId: String?,
    deviceCornerRadiusPx: Float
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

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

    val durationMs = (2400f / settings.speedMultiplier.coerceIn(0.4f, 2.5f)).toInt().coerceIn(650, 6000)
    val transition = rememberInfiniteTransition(label = "edgeNeonTransition")
    val rawPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.2831855f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "edgePhase"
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

    val phase = when (settings.direction) {
        EdgeGlowDirection.CLOCKWISE -> rawPhase
        EdgeGlowDirection.REVERSE -> -rawPhase
        EdgeGlowDirection.DUAL_OPPOSITE -> rawPhase
    }

    val density = LocalDensity.current
    val strokePx = with(density) { settings.thicknessDp.coerceIn(2f, 10f).dp.toPx() }
    val manualCornerPx = if (settings.cornerRadiusOverrideDp >= 0f) {
        with(density) { settings.cornerRadiusOverrideDp.coerceIn(0f, 64f).dp.toPx() }
    } else {
        deviceCornerRadiusPx
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(220))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val cx = w / 2f
            val cy = h / 2f
            val radius = maxOf(w, h) * 0.72f
            val start = Offset(cx + cos(phase) * radius, cy + sin(phase) * radius)
            val end = Offset(cx - cos(phase) * radius, cy - sin(phase) * radius)

            val primaryBrush = when (style.motionMode) {
                EdgeMotionMode.AURORA_FLOW, EdgeMotionMode.LIQUID_RAINBOW -> {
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

            val secondaryBrush = if (settings.direction == EdgeGlowDirection.DUAL_OPPOSITE) {
                val revStart = Offset(cx + cos(-rawPhase) * radius, cy + sin(-rawPhase) * radius)
                val revEnd = Offset(cx - cos(-rawPhase) * radius, cy - sin(-rawPhase) * radius)
                Brush.linearGradient(colors = baseColors.reversed(), start = revStart, end = revEnd)
            } else null

            val alphaMod = when (style.motionMode) {
                EdgeMotionMode.BREATHING_NEON -> pulse
                EdgeMotionMode.PULSE_CHASE -> 0.72f + 0.28f * pulse
                EdgeMotionMode.LIGHTNING_SPARK -> 0.68f + 0.32f * abs(sin(rawPhase * 4f))
                EdgeMotionMode.CYBER_PULSE -> 0.60f + 0.40f * abs(sin(rawPhase * 2f))
                EdgeMotionMode.AURORA_FLOW -> 0.85f + 0.15f * pulse
                else -> 0.98f
            }

            val maxCorner = minOf(w, h) * 0.22f
            val baseCorner = manualCornerPx.coerceIn(0f, maxCorner)

            // Layer 1: Wide soft inward neon bloom
            val bloomStroke = strokePx * 4.4f
            val bloomInset = bloomStroke * 0.5f + 1f
            drawRoundRect(
                brush = primaryBrush,
                topLeft = Offset(bloomInset, bloomInset),
                size = Size((w - bloomInset * 2f).coerceAtLeast(1f), (h - bloomInset * 2f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius((baseCorner - bloomInset * 0.45f).coerceAtLeast(0f)),
                alpha = 0.24f * settings.glowIntensity * alphaMod,
                style = Stroke(width = bloomStroke, cap = StrokeCap.Round)
            )

            // Layer 2: Medium vibrant neon halo
            val haloStroke = strokePx * 2.2f
            val haloInset = haloStroke * 0.5f + 1f
            drawRoundRect(
                brush = secondaryBrush ?: primaryBrush,
                topLeft = Offset(haloInset, haloInset),
                size = Size((w - haloInset * 2f).coerceAtLeast(1f), (h - haloInset * 2f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius((baseCorner - haloInset * 0.35f).coerceAtLeast(0f)),
                alpha = 0.46f * settings.glowIntensity * alphaMod,
                style = Stroke(width = haloStroke, cap = StrokeCap.Round)
            )

            // Layer 3: Crisp running neon core along all 4 physical edges
            val coreInset = strokePx * 0.5f + 1.5f
            drawRoundRect(
                brush = primaryBrush,
                topLeft = Offset(coreInset, coreInset),
                size = Size((w - coreInset * 2f).coerceAtLeast(1f), (h - coreInset * 2f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius((baseCorner - coreInset * 0.25f).coerceAtLeast(0f)),
                alpha = alphaMod,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
    }
}
