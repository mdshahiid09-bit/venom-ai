package com.venomai.free.overlay.edge

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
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
import kotlin.math.cos
import kotlin.math.sin

/**
 * Displays a touch-pass-through 4-side thin running neon border across the entire phone screen
 * while Venom AI is actively viewing/scanning the screen (or during live style preview).
 */
object EdgeVisionOverlayController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var edgeView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var autoHideJob: Job? = null
    private val cornerRadiusPxFlow = MutableStateFlow(44f)
    private val previewOverrideStyleIdFlow = MutableStateFlow<String?>(null)

    fun show(
        context: Context,
        durationMs: Long = 3500L,
        overrideStyleId: String? = null
    ): Boolean {
        val appCtx = context.applicationContext
        EdgeVisionRepository.init(appCtx)
        val settings = EdgeVisionRepository.settingsFlow.value
        if (!settings.enabled && overrideStyleId == null) return false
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

        mainHandler.post {
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            cornerRadiusPxFlow.value = detectDeviceCornerRadiusPx(wm, appCtx)
            if (edgeView != null) return@post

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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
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

    fun hide() {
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

    private fun detectDeviceCornerRadiusPx(wm: WindowManager, context: Context): Float {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val insets = wm.currentWindowMetrics.windowInsets
                val tl = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
                val tr = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0
                val bl = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0
                val br = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0
                val best = maxOf(tl, tr, bl, br)
                if (best > 0) return best.toFloat()
            }
        }
        return 26f * context.resources.displayMetrics.density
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
    val baseColors = remember(style.id, settings.customPrimaryHex) {
        val customHex = settings.customPrimaryHex
        if (customHex != null && overrideStyleId == null) {
            val primary = Color(customHex)
            listOf(primary, style.colors.getOrElse(1) { primary }, primary.copy(alpha = 0.75f), primary)
        } else {
            style.colors
        }
    }

    val durationMs = (2400f / settings.speedMultiplier.coerceIn(0.4f, 2.5f)).toInt().coerceIn(700, 6000)
    val transition = rememberInfiniteTransition(label = "edgeNeonTransition")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.2831855f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "edgePhase"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = (durationMs * 0.65f).toInt().coerceAtLeast(450)),
            repeatMode = RepeatMode.Reverse
        ),
        label = "edgePulse"
    )

    val density = LocalDensity.current
    val strokePx = with(density) { settings.thicknessDp.coerceIn(2f, 8f).dp.toPx() }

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

            val brush = Brush.linearGradient(
                colors = baseColors,
                start = start,
                end = end
            )

            val alphaMod = when (style.motionMode) {
                EdgeMotionMode.BREATHING_NEON -> pulse
                EdgeMotionMode.PULSE_CHASE -> 0.7f + 0.3f * pulse
                else -> 0.96f
            }

            val inset = strokePx * 0.55f
            val corner = (deviceCornerRadiusPx - inset).coerceAtLeast(12f)
            val rectSize = Size(w - inset * 2f, h - inset * 2f)

            // Outer soft neon glow halo
            drawRoundRect(
                brush = brush,
                topLeft = Offset(inset, inset),
                size = rectSize,
                cornerRadius = CornerRadius(corner, corner),
                alpha = 0.34f * settings.glowIntensity * alphaMod,
                style = Stroke(width = strokePx * 3.1f, cap = StrokeCap.Round)
            )

            // Crisp thin inner neon core line
            drawRoundRect(
                brush = brush,
                topLeft = Offset(inset, inset),
                size = rectSize,
                cornerRadius = CornerRadius(corner, corner),
                alpha = alphaMod,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
    }
}
