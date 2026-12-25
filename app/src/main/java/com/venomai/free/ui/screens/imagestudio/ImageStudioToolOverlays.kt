package com.venomai.free.ui.screens.imagestudio

import android.app.Activity
import android.graphics.Color as AndroidColor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.venomai.free.R
import com.venomai.free.terminal.TerminalFormatters
import com.venomai.free.ui.theme.LocalVenomDarkMode
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val StudioBg = Color(0xFF06090F)
private val StudioGlass = Color(0x14FFFFFF)
private val StudioBorder = Color(0x22FFFFFF)
private val StudioBlue = Color(0xFF60A5FA)
private val StudioText = Color(0xEBFFFFFF)
private val StudioMuted = Color(0x9EFFFFFF)

/**
 * 4.1 LOCAL MARKUP OVERLAY (Pen, Rect, Circle, Arrow, Eraser, Colors, Undo, Save new copy, Use for Edit)
 */
@Composable
fun ImageMarkupOverlay(
    imagePath: String,
    onDismiss: () -> Unit,
    onSaved: (File) -> Unit,
    onUseForEdit: (File) -> Unit,
    onError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val bmp = remember(imagePath) { ImageStudioBitmapOps.decodeSampled(imagePath, 1600)?.asImageBitmap() }
    val bounds = remember(imagePath) { ImageStudioBitmapOps.readBounds(imagePath) ?: (1 to 1) }
    val imgRatio = (bounds.first.toFloat() / bounds.second.toFloat()).coerceIn(0.45f, 2.2f)

    var activeTool by remember { mutableStateOf(MarkupTool.PEN) }
    var activeColor by remember { mutableStateOf(Color(0xFF60A5FA)) }
    var strokeWidth by remember { mutableFloatStateOf(7f) }
    var strokes by remember { mutableStateOf(listOf<MarkupStroke>()) }
    var redoStack by remember { mutableStateOf(listOf<MarkupStroke>()) }
    var currentPoints by remember { mutableStateOf(listOf<Pair<Float, Float>>()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var saving by remember { mutableStateOf(false) }

    val palette = listOf(
        Color.White, Color.Black, Color(0xFF94A3B8), Color(0xFFF87171),
        Color(0xFFFB923C), Color(0xFFFACC15), Color(0xFF4ADE80), Color(0xFF60A5FA)
    )

    BackHandler(onBack = onDismiss)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioBg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioCircleBtn(R.drawable.ic_close, "Close", onDismiss)
                Text("Markup", color = StudioText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StudioTextPill("Use for Edit", enabled = !saving) {
                    scope.launch {
                        saving = true
                        val res = withContext(Dispatchers.IO) { ImageStudioBitmapOps.saveMarkupCopy(imagePath, strokes, "_markup_edit") }
                        saving = false
                        res.onSuccess(onUseForEdit).onFailure { onError("Markup export failed: ${it.message}") }
                    }
                }
                StudioTextPill(if (saving) "Saving..." else "Save", accent = true, enabled = !saving) {
                    scope.launch {
                        saving = true
                        val res = withContext(Dispatchers.IO) { ImageStudioBitmapOps.saveMarkupCopy(imagePath, strokes) }
                        saving = false
                        res.onSuccess(onSaved).onFailure { onError("Save failed: ${it.message}") }
                    }
                }
            }

            // Tool selector row
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    MarkupTool.PEN to "Pen",
                    MarkupTool.RECT to "Rect",
                    MarkupTool.CIRCLE to "Circle",
                    MarkupTool.ARROW to "Arrow",
                    MarkupTool.ERASER to "Eraser"
                ).forEach { (tool, label) ->
                    StudioFilterChip(label, selected = activeTool == tool) { activeTool = tool }
                }
                Spacer(modifier = Modifier.width(6.dp))
                StudioFilterChip("Undo", selected = false) {
                    if (strokes.isNotEmpty()) {
                        redoStack = redoStack + strokes.last()
                        strokes = strokes.dropLast(1)
                    }
                }
                StudioFilterChip("Redo", selected = false) {
                    if (redoStack.isNotEmpty()) {
                        strokes = strokes + redoStack.last()
                        redoStack = redoStack.dropLast(1)
                    }
                }
            }

            // Drawing area
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .aspectRatio(imgRatio)
                        .clip(RoundedCornerShape(14.dp))
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(activeTool, activeColor, strokeWidth) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    if (canvasSize.width > 0 && canvasSize.height > 0) {
                                        currentPoints = listOf(
                                            (offset.x / canvasSize.width).coerceIn(0f, 1f) to
                                                (offset.y / canvasSize.height).coerceIn(0f, 1f)
                                        )
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    if (canvasSize.width > 0 && canvasSize.height > 0) {
                                        val nx = (change.position.x / canvasSize.width).coerceIn(0f, 1f)
                                        val ny = (change.position.y / canvasSize.height).coerceIn(0f, 1f)
                                        currentPoints = if (activeTool == MarkupTool.PEN || activeTool == MarkupTool.ERASER) {
                                            currentPoints + (nx to ny)
                                        } else {
                                            listOf(currentPoints.firstOrNull() ?: (nx to ny), nx to ny)
                                        }
                                    }
                                },
                                onDragEnd = {
                                    if (currentPoints.isNotEmpty()) {
                                        strokes = strokes + MarkupStroke(
                                            tool = activeTool,
                                            colorArgb = if (activeTool == MarkupTool.ERASER) AndroidColor.WHITE else activeColor.toArgb(),
                                            widthPx = strokeWidth,
                                            points = currentPoints
                                        )
                                        redoStack = emptyList()
                                        currentPoints = emptyList()
                                    }
                                },
                                onDragCancel = { currentPoints = emptyList() }
                            )
                        }
                ) {
                    if (bmp != null) {
                        Image(bitmap = bmp, contentDescription = "Markup canvas", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val allStrokes = if (currentPoints.isNotEmpty()) {
                            strokes + MarkupStroke(activeTool, if (activeTool == MarkupTool.ERASER) AndroidColor.WHITE else activeColor.toArgb(), strokeWidth, currentPoints)
                        } else strokes

                        allStrokes.forEach { st ->
                            if (st.points.isEmpty()) return@forEach
                            val col = Color(st.colorArgb).copy(alpha = if (st.tool == MarkupTool.ERASER) 0.78f else 1f)
                            val f = st.points.first()
                            val l = st.points.last()
                            when (st.tool) {
                                MarkupTool.PEN, MarkupTool.ERASER -> {
                                    val p = Path().apply {
                                        moveTo(f.first * size.width, f.second * size.height)
                                        st.points.drop(1).forEach { pt -> lineTo(pt.first * size.width, pt.second * size.height) }
                                    }
                                    drawPath(p, color = col, style = Stroke(width = st.widthPx.dp.toPx() * 0.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                                MarkupTool.RECT -> drawRect(
                                    color = col,
                                    topLeft = Offset(minOf(f.first, l.first) * size.width, minOf(f.second, l.second) * size.height),
                                    size = Size(kotlin.math.abs(l.first - f.first) * size.width, kotlin.math.abs(l.second - f.second) * size.height),
                                    style = Stroke(width = st.widthPx.dp.toPx() * 0.45f)
                                )
                                MarkupTool.CIRCLE -> drawOval(
                                    color = col,
                                    topLeft = Offset(minOf(f.first, l.first) * size.width, minOf(f.second, l.second) * size.height),
                                    size = Size(kotlin.math.abs(l.first - f.first) * size.width, kotlin.math.abs(l.second - f.second) * size.height),
                                    style = Stroke(width = st.widthPx.dp.toPx() * 0.45f)
                                )
                                MarkupTool.ARROW -> {
                                    val x1 = f.first * size.width; val y1 = f.second * size.height
                                    val x2 = l.first * size.width; val y2 = l.second * size.height
                                    val sw = st.widthPx.dp.toPx() * 0.45f
                                    drawLine(col, Offset(x1, y1), Offset(x2, y2), strokeWidth = sw, cap = StrokeCap.Round)
                                    val ang = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
                                    val hl = sw * 4f
                                    drawLine(col, Offset(x2, y2), Offset(x2 + (hl * cos(ang + Math.toRadians(150.0))).toFloat(), y2 + (hl * sin(ang + Math.toRadians(150.0))).toFloat()), strokeWidth = sw, cap = StrokeCap.Round)
                                    drawLine(col, Offset(x2, y2), Offset(x2 + (hl * cos(ang - Math.toRadians(150.0))).toFloat(), y2 + (hl * sin(ang - Math.toRadians(150.0))).toFloat()), strokeWidth = sw, cap = StrokeCap.Round)
                                }
                            }
                        }
                    }
                }
            }

            // Bottom colors + stroke slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                palette.forEach { col ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(col)
                            .border(if (activeColor == col) 2.dp else 1.dp, if (activeColor == col) StudioBlue else StudioBorder, CircleShape)
                            .clickable { activeColor = col }
                    )
                }
            }
            Slider(
                value = strokeWidth,
                onValueChange = { strokeWidth = it },
                valueRange = 3f..22f,
                colors = SliderDefaults.colors(thumbColor = StudioBlue, activeTrackColor = StudioBlue)
            )
        }
    }
}

/**
 * 4.2 LOCAL RESIZE & CROP OVERLAY (Presets, custom WxH with lock, JPG/PNG, quality, expected size)
 */
@Composable
fun ImageResizeOverlay(
    imagePath: String,
    onDismiss: () -> Unit,
    onSaved: (File) -> Unit,
    onError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val origBounds = remember(imagePath) { ImageStudioBitmapOps.readBounds(imagePath) ?: (1024 to 1024) }
    val bmp = remember(imagePath) { ImageStudioBitmapOps.decodeSampled(imagePath, 1400) }

    val presets = listOf<Pair<String, Float?>>(
        "Original" to null,
        "1:1" to 1f,
        "4:5" to 0.8f,
        "9:16" to (9f / 16f),
        "16:9" to (16f / 9f)
    )
    var selectedPreset by remember { mutableStateOf("Original") }
    var targetW by remember { mutableStateOf(origBounds.first.toString()) }
    var targetH by remember { mutableStateOf(origBounds.second.toString()) }
    var lockAspect by remember { mutableStateOf(true) }
    var isPng by remember { mutableStateOf(false) }
    var quality by remember { mutableFloatStateOf(90f) }
    var saving by remember { mutableStateOf(false) }

    val activeRatio = presets.firstOrNull { it.first == selectedPreset }?.second
    val parsedW = targetW.toIntOrNull()?.coerceIn(64, 4096) ?: origBounds.first
    val parsedH = targetH.toIntOrNull()?.coerceIn(64, 4096) ?: origBounds.second
    val estBytes = remember(parsedW, parsedH, isPng, quality, bmp) {
        if (bmp != null) ImageStudioBitmapOps.estimateEncodedBytes(bmp, parsedW, parsedH, isPng, quality.toInt()) else 0L
    }

    BackHandler(onBack = onDismiss)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioBg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioCircleBtn(R.drawable.ic_close, "Close", onDismiss)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Resize & Crop", color = StudioText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("Pixel scale/crop only (not AI upscale)", color = StudioMuted, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp))
                }
                StudioTextPill(if (saving) "Saving..." else "Save", accent = true, enabled = !saving) {
                    scope.launch {
                        saving = true
                        val res = withContext(Dispatchers.IO) {
                            ImageStudioBitmapOps.saveResizedCopy(imagePath, parsedW, parsedH, activeRatio, isPng, quality.toInt())
                        }
                        saving = false
                        res.onSuccess(onSaved).onFailure { onError("Resize failed: ${it.message}") }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Resize preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.forEach { (name, ratio) ->
                    StudioFilterChip(name, selected = selectedPreset == name) {
                        selectedPreset = name
                        if (ratio != null) {
                            val h = (parsedW / ratio).roundToInt().coerceIn(64, 4096)
                            targetH = h.toString()
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = targetW,
                    onValueChange = { v ->
                        targetW = v.filter { it.isDigit() }.take(4)
                        val w = targetW.toIntOrNull()
                        if (lockAspect && w != null && origBounds.first > 0) {
                            val r = activeRatio ?: (origBounds.first.toFloat() / origBounds.second.toFloat())
                            targetH = (w / r).roundToInt().coerceIn(64, 4096).toString()
                        }
                    },
                    label = { Text("Width") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = StudioText, unfocusedTextColor = StudioText, focusedBorderColor = StudioBlue, unfocusedBorderColor = StudioBorder)
                )
                OutlinedTextField(
                    value = targetH,
                    onValueChange = { v ->
                        targetH = v.filter { it.isDigit() }.take(4)
                        val h = targetH.toIntOrNull()
                        if (lockAspect && h != null && origBounds.second > 0) {
                            val r = activeRatio ?: (origBounds.first.toFloat() / origBounds.second.toFloat())
                            targetW = (h * r).roundToInt().coerceIn(64, 4096).toString()
                        }
                    },
                    label = { Text("Height") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = StudioText, unfocusedTextColor = StudioText, focusedBorderColor = StudioBlue, unfocusedBorderColor = StudioBorder)
                )
                StudioFilterChip(if (lockAspect) "Locked" else "Free", selected = lockAspect) { lockAspect = !lockAspect }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StudioFilterChip("JPG", selected = !isPng) { isPng = false }
                StudioFilterChip("PNG", selected = isPng) { isPng = true }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "Est. ${TerminalFormatters.formatBytes(estBytes)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = StudioMuted
                )
            }
            if (!isPng) {
                Slider(
                    value = quality,
                    onValueChange = { quality = it },
                    valueRange = 40f..100f,
                    colors = SliderDefaults.colors(thumbColor = StudioBlue, activeTrackColor = StudioBlue)
                )
            }
        }
    }
}

/**
 * 4.3 AI EDIT OVERLAY (Tap to drop numbered pins + edit notes + send via existing agy pipeline)
 */
@Composable
fun ImageAiEditOverlay(
    imagePath: String,
    extraAttachedPath: String? = null,
    onDismiss: () -> Unit,
    onSendEdit: (instruction: String, paths: List<String>) -> Unit
) {
    val bmp = remember(imagePath) { ImageStudioBitmapOps.decodeSampled(imagePath, 1400)?.asImageBitmap() }
    val bounds = remember(imagePath) { ImageStudioBitmapOps.readBounds(imagePath) ?: (1 to 1) }
    val imgRatio = (bounds.first.toFloat() / bounds.second.toFloat()).coerceIn(0.45f, 2.2f)

    var pins by remember { mutableStateOf(listOf<EditPin>()) }
    var activePinId by remember { mutableStateOf<Int?>(null) }
    var nextPinId by remember { mutableIntStateOf(1) }
    var generalPrompt by remember { mutableStateOf("") }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var isSending by remember(imagePath) { mutableStateOf(false) }

    val isDarkTheme = LocalVenomDarkMode.current
    val accentColor = VenomColors.CyanAccent
    val composerSurface = if (isDarkTheme) VenomColors.MidnightSurface.copy(alpha = 0.88f) else Color(0xF2F8FAFF)
    val composerBorder = if (isDarkTheme) Color(0x2EFFFFFF) else Color(0x260F172A)
    val composerText = if (isDarkTheme) Color(0xF0FFFFFF) else Color(0xFF0F172A)
    val composerPlaceholder = if (isDarkTheme) Color(0x88FFFFFF) else Color(0xFF64748B)
    val sendDisabledBg = if (isDarkTheme) Color(0x22FFFFFF) else Color(0x180F172A)
    val sendDisabledIcon = if (isDarkTheme) Color(0x70FFFFFF) else Color(0xFF94A3B8)
    val sendEnabledIcon = VenomColors.onAccent(accentColor)

    BackHandler(onBack = onDismiss)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val view = LocalView.current
        val context = LocalContext.current
        val density = LocalDensity.current

        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            val controller = WindowInsetsControllerCompat(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }

        val composeTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val composeNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val composeTappableBottom = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding()
        val composeImeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()

        val dialogInsets = ViewCompat.getRootWindowInsets(view)
        val activityInsets = (context as? Activity)?.window?.decorView?.let { ViewCompat.getRootWindowInsets(it) }

        val compatTopDp = with(density) {
            maxOf(
                dialogInsets?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0,
                activityInsets?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
            ).toDp()
        }
        val compatNavBottomDp = with(density) {
            maxOf(
                dialogInsets?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0,
                activityInsets?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            ).toDp()
        }
        val compatGestureBottomDp = with(density) {
            maxOf(
                dialogInsets?.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())?.bottom ?: 0,
                activityInsets?.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())?.bottom ?: 0
            ).toDp()
        }
        val compatImeBottomDp = with(density) {
            maxOf(
                dialogInsets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0,
                activityInsets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
            ).toDp()
        }

        val realTopDp = maxOf(composeTop, compatTopDp)
        val navCandidateDp = maxOf(composeNavBottom, composeTappableBottom, compatNavBottomDp)
        val realNavBottomDp = if (navCandidateDp > 0.dp) navCandidateDp else compatGestureBottomDp
        val realImeBottomDp = maxOf(composeImeBottom, compatImeBottomDp)
        val bottomClearanceDp = maxOf(realImeBottomDp, realNavBottomDp) + 12.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioBg)
                .padding(
                    start = 14.dp,
                    end = 14.dp,
                    top = realTopDp + 10.dp,
                    bottom = bottomClearanceDp
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioCircleBtn(R.drawable.ic_close, "Close", onDismiss)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Edit Image (AI)", color = StudioText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("Tap on image to add precise edit notes", color = StudioMuted, style = MaterialTheme.typography.labelSmall)
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .aspectRatio(imgRatio)
                        .clip(RoundedCornerShape(14.dp))
                        .onSizeChanged { boxSize = it }
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                if (boxSize.width > 0 && boxSize.height > 0) {
                                    val pin = EditPin(
                                        id = nextPinId++,
                                        xFrac = (offset.x / boxSize.width).coerceIn(0f, 1f),
                                        yFrac = (offset.y / boxSize.height).coerceIn(0f, 1f),
                                        note = ""
                                    )
                                    pins = pins + pin
                                    activePinId = pin.id
                                }
                            }
                        }
                ) {
                    if (bmp != null) {
                        Image(bitmap = bmp, contentDescription = "Edit image", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    pins.forEach { pin ->
                        val px = (pin.xFrac * boxSize.width).roundToInt() - 32
                        val py = (pin.yFrac * boxSize.height).roundToInt() - 32
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(px.coerceAtLeast(0), py.coerceAtLeast(0)) }
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(if (activePinId == pin.id) StudioBlue else Color(0xCC0F172A))
                                .border(1.5.dp, Color.White, CircleShape)
                                .clickable { activePinId = pin.id },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${pin.id}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Active pin note editor
            val selPin = pins.firstOrNull { it.id == activePinId }
            if (selPin != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = selPin.note,
                        onValueChange = { txt -> pins = pins.map { if (it.id == selPin.id) it.copy(note = txt) else it } },
                        placeholder = { Text("Note for pin #${selPin.id}...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = StudioText, unfocusedTextColor = StudioText, focusedBorderColor = StudioBlue, unfocusedBorderColor = StudioBorder)
                    )
                    StudioFilterChip("Del", selected = false) {
                        pins = pins.filterNot { it.id == selPin.id }
                        activePinId = null
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                OutlinedTextField(
                    value = generalPrompt,
                    onValueChange = { generalPrompt = it },
                    placeholder = {
                        Text(
                            text = "Describe general edits...",
                            color = composerPlaceholder,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = false,
                    minLines = 1,
                    maxLines = 4,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = composerSurface,
                        unfocusedContainerColor = composerSurface,
                        focusedTextColor = composerText,
                        unfocusedTextColor = composerText,
                        focusedBorderColor = accentColor.copy(alpha = 0.72f),
                        unfocusedBorderColor = composerBorder,
                        cursorColor = accentColor
                    )
                )
                val canSend = (generalPrompt.isNotBlank() || pins.any { it.note.isNotBlank() }) && !isSending
                Box(
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (canSend || isSending) accentColor else sendDisabledBg)
                        .border(
                            1.dp,
                            if (canSend || isSending) accentColor.copy(alpha = 0.35f) else composerBorder,
                            CircleShape
                        )
                        .clickable(enabled = canSend) {
                            if (isSending) return@clickable
                            isSending = true
                            val instruction = buildString {
                                append("Edit the attached image while keeping the original file untouched. Save the new edited version as a separate file in generated_images/.\n")
                                if (generalPrompt.isNotBlank()) append("General edit: ${generalPrompt.trim()}\n")
                                pins.filter { it.note.isNotBlank() }.forEach { pin ->
                                    val xp = (pin.xFrac * 100).roundToInt()
                                    val yp = (pin.yFrac * 100).roundToInt()
                                    append("- Pin #${pin.id} at (${xp}%, ${yp}%): ${pin.note.trim()}\n")
                                }
                                append("Note: Edit quality depends on the image model; confirm exact saved path in plain text.")
                            }
                            val paths = buildList {
                                add(imagePath)
                                if (!extraAttachedPath.isNullOrBlank() && extraAttachedPath != imagePath) add(extraAttachedPath)
                            }
                            onSendEdit(instruction, paths)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = isSending,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                        label = "ai_edit_send_state"
                    ) { sending ->
                        if (sending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = sendEnabledIcon
                            )
                        } else {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_arrow_up_send),
                                contentDescription = "Send edit",
                                tint = if (canSend) sendEnabledIcon else sendDisabledIcon,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 4.4 AI REMOVE OVERLAY (Brush mask -> save masked copy -> send via existing agy pipeline)
 */
@Composable
fun ImageAiRemoveOverlay(
    imagePath: String,
    onDismiss: () -> Unit,
    onSendRemove: (instruction: String, paths: List<String>) -> Unit,
    onError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val bmp = remember(imagePath) { ImageStudioBitmapOps.decodeSampled(imagePath, 1400)?.asImageBitmap() }
    val bounds = remember(imagePath) { ImageStudioBitmapOps.readBounds(imagePath) ?: (1 to 1) }
    val imgRatio = (bounds.first.toFloat() / bounds.second.toFloat()).coerceIn(0.45f, 2.2f)

    var brushSize by remember { mutableFloatStateOf(24f) }
    var strokes by remember { mutableStateOf(listOf<MarkupStroke>()) }
    var currentPts by remember { mutableStateOf(listOf<Pair<Float, Float>>()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var exporting by remember { mutableStateOf(false) }

    BackHandler(onBack = onDismiss)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioBg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioCircleBtn(R.drawable.ic_close, "Close", onDismiss)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Remove Object (AI)", color = StudioText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("Brush over the area to remove", color = StudioMuted, style = MaterialTheme.typography.labelSmall)
                }
                StudioFilterChip("Clear", selected = false) { strokes = emptyList() }
                StudioTextPill(if (exporting) "Sending..." else "Remove", accent = true, enabled = strokes.isNotEmpty() && !exporting) {
                    scope.launch {
                        exporting = true
                        val res = withContext(Dispatchers.IO) {
                            ImageStudioBitmapOps.saveMarkupCopy(imagePath, strokes, "_remove_mask")
                        }
                        exporting = false
                        res.onSuccess { maskFile ->
                            val instruction = "Remove the object inside the red highlighted area of the attached masked image, keeping the rest of the original image consistent. Save the new clean version as a separate file in generated_images/ (do not overwrite the original). Reply with the exact saved path in plain text."
                            onSendRemove(instruction, listOf(imagePath, maskFile.absolutePath))
                        }.onFailure { onError("Mask export failed: ${it.message}") }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .aspectRatio(imgRatio)
                        .clip(RoundedCornerShape(14.dp))
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(brushSize) {
                            detectDragGestures(
                                onDragStart = { off ->
                                    if (canvasSize.width > 0 && canvasSize.height > 0) {
                                        currentPts = listOf((off.x / canvasSize.width).coerceIn(0f, 1f) to (off.y / canvasSize.height).coerceIn(0f, 1f))
                                    }
                                },
                                onDrag = { ch, _ ->
                                    ch.consume()
                                    if (canvasSize.width > 0 && canvasSize.height > 0) {
                                        currentPts = currentPts + ((ch.position.x / canvasSize.width).coerceIn(0f, 1f) to (ch.position.y / canvasSize.height).coerceIn(0f, 1f))
                                    }
                                },
                                onDragEnd = {
                                    if (currentPts.isNotEmpty()) {
                                        strokes = strokes + MarkupStroke(MarkupTool.PEN, AndroidColor.argb(145, 248, 113, 113), brushSize, currentPts)
                                        currentPts = emptyList()
                                    }
                                },
                                onDragCancel = { currentPts = emptyList() }
                            )
                        }
                ) {
                    if (bmp != null) {
                        Image(bitmap = bmp, contentDescription = "Remove mask canvas", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val all = if (currentPts.isNotEmpty()) strokes + MarkupStroke(MarkupTool.PEN, AndroidColor.argb(145, 248, 113, 113), brushSize, currentPts) else strokes
                        all.forEach { st ->
                            if (st.points.isEmpty()) return@forEach
                            val p = Path().apply {
                                moveTo(st.points.first().first * size.width, st.points.first().second * size.height)
                                st.points.drop(1).forEach { pt -> lineTo(pt.first * size.width, pt.second * size.height) }
                            }
                            drawPath(p, color = Color(st.colorArgb), style = Stroke(width = st.widthPx.dp.toPx() * 0.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Brush", color = StudioMuted, style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = brushSize,
                    onValueChange = { brushSize = it },
                    valueRange = 12f..54f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = Color(0xFFF87171), activeTrackColor = Color(0xFFF87171))
                )
            }
        }
    }
}

@Composable
private fun StudioCircleBtn(iconRes: Int, desc: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(StudioGlass)
            .border(1.dp, StudioBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(painter = painterResource(id = iconRes), contentDescription = desc, tint = StudioText, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun StudioTextPill(label: String, accent: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (accent && enabled) Color(0xFF3B82F6) else StudioGlass)
            .border(1.dp, if (accent && enabled) Color(0x8893C5FD) else StudioBorder, RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (enabled) StudioText else Color(0x66FFFFFF),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun StudioFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color(0x2E60A5FA) else StudioGlass)
            .border(1.dp, if (selected) StudioBlue else StudioBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp)
    ) {
        Text(label, color = if (selected) StudioText else StudioMuted, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
