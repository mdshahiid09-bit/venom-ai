package com.venomai.free.cursor

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.venomai.free.overlay.OverlayLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure-JVM state reducer for the Floating Mission Control Popup.
 */
object MissionControlStateReducer {

    fun appendHistory(existing: List<String>, line: String): List<String> {
        val clean = line.trim()
        if (clean.isEmpty()) return existing
        return (existing + clean).takeLast(CursorSmartYieldController.MAX_HISTORY_LINES)
    }

    fun formatBadgeText(badge: CursorControlBadge, yieldRemainingSec: Int): String {
        return if (badge == CursorControlBadge.YIELDING && yieldRemainingSec > 0) {
            "Yielding · ${yieldRemainingSec}s"
        } else {
            badge.label
        }
    }

    fun formatStepCounter(currentStep: Int, totalSteps: Int): String {
        val safeTotal = totalSteps.coerceAtLeast(1)
        val safeCur = currentStep.coerceIn(0, safeTotal)
        return "Step $safeCur / $safeTotal"
    }

    fun applyPause(state: CursorMissionSnapshot, reason: String = "Paused"): CursorMissionSnapshot {
        return state.copy(
            isPaused = true,
            controlBadge = CursorControlBadge.PAUSED,
            currentAction = reason,
            historyLines = appendHistory(state.historyLines, "Paused: $reason")
        )
    }

    fun applyResume(state: CursorMissionSnapshot): CursorMissionSnapshot {
        return state.copy(
            isPaused = false,
            controlBadge = CursorControlBadge.VENOM_ACTIVE,
            currentAction = "Resuming",
            historyLines = appendHistory(state.historyLines, "Resumed by user")
        )
    }

    fun applyStop(state: CursorMissionSnapshot): CursorMissionSnapshot {
        return state.copy(
            visible = false,
            isPaused = false,
            controlBadge = CursorControlBadge.IDLE,
            currentAction = "Stopped",
            historyLines = appendHistory(state.historyLines, "Stopped")
        )
    }

    fun toggleCollapse(state: CursorMissionSnapshot): CursorMissionSnapshot {
        return state.copy(collapsed = !state.collapsed)
    }
}

/**
 * Draggable, collapsible Floating Mission Control Popup using Venom cyan/violet neon theme.
 * Uses FLAG_NOT_FOCUSABLE so keyboard typing stays unbroken; touchable ONLY inside its compact card bounds.
 */
object LiveCursorMissionPopupController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var popupView: ComposeView? = null
    private var popupParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null

    private var savedPosX: Int = Int.MIN_VALUE
    private var savedPosY: Int = Int.MIN_VALUE

    private val _missionFlow = MutableStateFlow(CursorMissionSnapshot())
    val missionFlow: StateFlow<CursorMissionSnapshot> = _missionFlow.asStateFlow()

    @Volatile
    private var stopCallback: (() -> Unit)? = null

    fun setOnStopCallback(cb: (() -> Unit)?) {
        stopCallback = cb
    }

    fun canDrawOverlay(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    fun updateState(context: Context, transform: (CursorMissionSnapshot) -> CursorMissionSnapshot) {
        val next = transform(_missionFlow.value)
        _missionFlow.value = next
        if (next.visible) {
            attachIfNeeded(context.applicationContext)
        } else {
            detach()
        }
    }

    fun recordActionHistory(context: Context, line: String) {
        _missionFlow.value = _missionFlow.value.copy(
            historyLines = MissionControlStateReducer.appendHistory(_missionFlow.value.historyLines, line)
        )
        if (_missionFlow.value.visible) {
            attachIfNeeded(context.applicationContext)
        }
    }

    fun updateCursorCoords(x: Float, y: Float, action: String) {
        _missionFlow.value = _missionFlow.value.copy(
            cursorX = x.toInt(),
            cursorY = y.toInt(),
            currentAction = action.take(20)
        )
    }

    fun pauseFromPopup() {
        _missionFlow.value = MissionControlStateReducer.applyPause(_missionFlow.value, "Paused")
        LiveCursorOverlayController.pauseFromEmergencyStop("Paused")
    }

    fun resumeFromPopup() {
        _missionFlow.value = MissionControlStateReducer.applyResume(_missionFlow.value)
        LiveCursorOverlayController.clearEmergencyPause()
    }

    fun stopFromPopup() {
        _missionFlow.value = MissionControlStateReducer.applyStop(_missionFlow.value)
        LiveCursorOverlayController.pauseFromEmergencyStop("Stopped")
        stopCallback?.invoke()
        detach()
    }

    fun toggleCollapsed() {
        _missionFlow.value = MissionControlStateReducer.toggleCollapse(_missionFlow.value)
    }

    fun dragBy(context: Context, dx: Float, dy: Float) {
        val appCtx = context.applicationContext
        mainHandler.post {
            val wm = windowManager ?: return@post
            val view = popupView ?: return@post
            val params = popupParams ?: return@post
            if (!view.isAttachedToWindow) return@post
            val dm: DisplayMetrics = appCtx.resources.displayMetrics
            val maxX = (dm.widthPixels - (view.width.takeIf { it > 0 } ?: (220 * dm.density).toInt())).coerceAtLeast(0)
            val maxY = (dm.heightPixels - (view.height.takeIf { it > 0 } ?: (120 * dm.density).toInt())).coerceAtLeast(0)
            params.x = (params.x + dx.toInt()).coerceIn(0, maxX)
            params.y = (params.y + dy.toInt()).coerceIn((28 * dm.density).toInt(), maxY)
            savedPosX = params.x
            savedPosY = params.y
            runCatching { wm.updateViewLayout(view, params) }
        }
    }

    private fun attachIfNeeded(appCtx: Context) {
        // Pure clean neon arrow mode (default): NEVER auto-show overlapping popup card.
        if (!CursorSettingsStore.init(appCtx).showMissionPopup) {
            detach()
            return
        }
        if (!canDrawOverlay(appCtx)) return
        mainHandler.post {
            val existing = popupView
            if (existing != null && existing.isAttachedToWindow) {
                lifecycleOwner?.startAndResume()
                return@post
            }
            if (existing != null) detachOnMain()

            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            val dm = appCtx.resources.displayMetrics
            val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = if (savedPosX != Int.MIN_VALUE) savedPosX else (14 * dm.density).toInt()
                y = if (savedPosY != Int.MIN_VALUE) savedPosY else (88 * dm.density).toInt()
            }

            val owner = OverlayLifecycleOwner().apply { attachCreate() }
            val composeView = ComposeView(appCtx).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent {
                    val snap by missionFlow.collectAsState()
                    MissionControlPopupCard(
                        snapshot = snap,
                        onDrag = { dx, dy -> dragBy(appCtx, dx, dy) },
                        onToggleCollapse = { toggleCollapsed() },
                        onPause = { pauseFromPopup() },
                        onResume = { resumeFromPopup() },
                        onStop = { stopFromPopup() }
                    )
                }
            }

            try {
                wm.addView(composeView, params)
                owner.startAndResume()
                windowManager = wm
                popupView = composeView
                popupParams = params
                lifecycleOwner = owner
            } catch (_: Throwable) {
                runCatching { wm.removeViewImmediate(composeView) }
                owner.onDestroy()
            }
        }
    }

    fun detach() {
        mainHandler.post { detachOnMain() }
    }

    fun release() {
        _missionFlow.value = CursorMissionSnapshot(visible = false)
        stopCallback = null
        detach()
    }

    private fun detachOnMain() {
        val view = popupView
        val owner = lifecycleOwner
        val wm = windowManager
        popupView = null
        popupParams = null
        lifecycleOwner = null
        windowManager = null
        if (view != null) {
            runCatching { wm?.removeViewImmediate(view) }
                .onFailure { runCatching { wm?.removeView(view) } }
            owner?.onDestroy()
        }
    }
}

@Composable
private fun MissionControlPopupCard(
    snapshot: CursorMissionSnapshot,
    onDrag: (Float, Float) -> Unit,
    onToggleCollapse: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit
) {
    if (!snapshot.visible) return

    val cyan = Color(0xFF00E5FF)
    val violet = Color(0xFF8B5CF6)
    val amber = Color(0xFFFFB300)
    val crimson = Color(0xFFFF3B6B)
    val emerald = Color(0xFF10F5A0)

    val badgeColor = when (snapshot.controlBadge) {
        CursorControlBadge.VENOM_ACTIVE -> emerald
        CursorControlBadge.YIELDING -> amber
        CursorControlBadge.PAUSED -> amber
        CursorControlBadge.SENSITIVE -> crimson
        CursorControlBadge.IDLE -> cyan
    }
    val badgeText = MissionControlStateReducer.formatBadgeText(snapshot.controlBadge, snapshot.yieldRemainingSec)

    Column(
        modifier = Modifier
            .width(if (snapshot.collapsed) 196.dp else 238.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xE6091020))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(cyan.copy(alpha = 0.85f), violet.copy(alpha = 0.85f))),
                shape = RoundedCornerShape(16.dp)
            )
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Header row: status dot + badge + collapse toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(badgeColor))
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = badgeText,
                    color = badgeColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = if (snapshot.collapsed) "Expand" else "Min",
                color = cyan,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(cyan.copy(alpha = 0.14f))
                    .clickable(onClick = onToggleCollapse)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        // Compact live readout visible in BOTH collapsed & expanded states
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "(${snapshot.cursorX}, ${snapshot.cursorY}) • ${snapshot.currentAction}",
                color = Color(0xFFEAF6FF),
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = MissionControlStateReducer.formatStepCounter(snapshot.currentStep, snapshot.totalSteps),
                color = violet,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (!snapshot.collapsed) {
            Text(
                text = snapshot.foregroundApp.ifBlank { "Idle" },
                color = Color(0xFF9FB9D6),
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = snapshot.taskTitle.ifBlank { "Ready" },
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Done ${snapshot.completedCount} • Pending ${snapshot.pendingCount}",
                color = Color(0xFF8EEAD0),
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )

            if (snapshot.historyLines.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x55040A15))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    snapshot.historyLines.takeLast(5).forEach { line ->
                        Text(
                            text = "• $line",
                            color = Color(0xFFCDE2F7),
                            fontSize = 8.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(1.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PopupActionBtn(
                    label = if (snapshot.isPaused) "Resume" else "Pause",
                    accent = if (snapshot.isPaused) emerald else amber,
                    modifier = Modifier.weight(1f),
                    onClick = if (snapshot.isPaused) onResume else onPause
                )
                PopupActionBtn(
                    label = "Stop",
                    accent = crimson,
                    modifier = Modifier.weight(1f),
                    onClick = onStop
                )
            }
        }
    }
}

@Composable
private fun PopupActionBtn(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.20f))
            .border(0.8.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
    }
}
