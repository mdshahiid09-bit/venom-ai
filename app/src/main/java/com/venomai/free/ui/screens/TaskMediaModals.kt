package com.venomai.free.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.WebView
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.venomai.free.R
import com.venomai.free.taskagent.TaskMediaArtifact
import com.venomai.free.taskagent.TaskMediaExporter
import com.venomai.free.taskagent.TaskMediaType
import com.venomai.free.terminal.TerminalFormatters
import com.venomai.free.terminal.VenomFileManagerEngine
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.screens.imagestudio.*
import com.venomai.free.ui.theme.LocalVenomDarkMode
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ViewerSuccessGreen = Color(0xFF22C55E)

private enum class ViewerActionState {
    IDLE,
    LOADING,
    SUCCESS
}

private data class ViewerSavedBanner(
    val message: String,
    val uri: Uri?,
    val alreadySaved: Boolean
)

@Composable
private fun ConfigureEdgeToEdgeDialogWindow(isDarkIcons: Boolean) {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.Transparent.toArgb()
        window.navigationBarColor = Color.Transparent.toArgb()
        val controller = WindowInsetsControllerCompat(window, view)
        controller.isAppearanceLightStatusBars = isDarkIcons
        controller.isAppearanceLightNavigationBars = isDarkIcons
    }
}

@Composable
private fun rememberRealSystemBarInsets(): Pair<Dp, Dp> {
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current

    val composeTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val composeNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val composeTappableBottom = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding()

    val dialogRootInsets = ViewCompat.getRootWindowInsets(view)
    val activityRootInsets = (context as? Activity)?.window?.decorView?.let { ViewCompat.getRootWindowInsets(it) }

    val compatTopPx = maxOf(
        dialogRootInsets?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0,
        activityRootInsets?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
    )
    val compatNavBottomPx = maxOf(
        dialogRootInsets?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0,
        activityRootInsets?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
    )
    val compatGestureBottomPx = maxOf(
        dialogRootInsets?.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())?.bottom ?: 0,
        activityRootInsets?.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())?.bottom ?: 0
    )

    val topDp = maxOf(composeTop, with(density) { compatTopPx.toDp() })
    val navBottomDp = maxOf(composeNavBottom, composeTappableBottom, with(density) { compatNavBottomPx.toDp() })
    val finalBottomDp = if (navBottomDp > 0.dp) navBottomDp else with(density) { compatGestureBottomPx.toDp() }
    return topDp to finalBottomDp
}

@Composable
fun TaskArtifactPreviewDialog(
    artifact: TaskMediaArtifact,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit,
    onRegeneratePrompt: (TaskMediaArtifact, String) -> Unit,
    onModifyFileWithAi: (TaskMediaArtifact, String) -> Unit,
    engineLabel: String? = null,
    modelLabel: String? = null,
    effortLabel: String? = null,
    modeLabel: String? = null,
    onSendImageStudioTask: (String, List<String>) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showInfoSheet by remember { mutableStateOf(false) }

    val isDarkTheme = LocalVenomDarkMode.current
    val accentColor = VenomColors.CyanAccent
    val dockSurface = if (isDarkTheme) {
        VenomColors.MidnightSurface.copy(alpha = 0.80f)
    } else {
        Color(0xE8F8FAFF)
    }
    val dockBorder = if (isDarkTheme) {
        Color(0x33FFFFFF)
    } else {
        Color(0x280F172A)
    }
    val dockIconTint = if (isDarkTheme) {
        Color(0xF0FFFFFF)
    } else {
        Color(0xFF1E293B)
    }
    val topBarSurface = if (isDarkTheme) {
        Color(0xCC0A0F1A)
    } else {
        Color(0xE6F8FAFF)
    }
    val topBarBorder = if (isDarkTheme) {
        Color(0x1FFFFFFF)
    } else {
        Color(0x1F0F172A)
    }
    val topPrimaryText = if (isDarkTheme) Color(0xEBFFFFFF) else Color(0xFF0F172A)
    val topMutedText = if (isDarkTheme) Color(0xA6FFFFFF) else Color(0xFF475569)
    val topBtnBg = if (isDarkTheme) Color(0x26FFFFFF) else Color(0x140F172A)
    val topBtnBorder = if (isDarkTheme) Color(0x33FFFFFF) else Color(0x240F172A)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val isImageArtifact = artifact.mediaType == TaskMediaType.IMAGE
        var showControls by remember { mutableStateOf(true) }
        ConfigureEdgeToEdgeDialogWindow(isDarkIcons = isImageArtifact && !isDarkTheme && showControls)
        val (topInsetDp, bottomInsetDp) = rememberRealSystemBarInsets()

        if (isImageArtifact) {
            var scale by remember { mutableFloatStateOf(1f) }
            var offsetX by remember { mutableFloatStateOf(0f) }
            var offsetY by remember { mutableFloatStateOf(0f) }
            var dismissDragY by remember { mutableFloatStateOf(0f) }
            var containerSize by remember { mutableStateOf(IntSize.Zero) }
            var editPrompt by remember(artifact.id) { mutableStateOf(artifact.promptUsed.orEmpty()) }
            var activeToolOverlay by remember { mutableStateOf<String?>(null) } // "EDIT","MARKUP","RESIZE","REMOVE"
            var showRegenerateBar by remember { mutableStateOf(false) }
            var pendingEditExtraPath by remember { mutableStateOf<String?>(null) }

            // Universal spinner -> 2.5s green checkmark states + double-tap lock
            var downloadState by remember(artifact.id) { mutableStateOf(ViewerActionState.IDLE) }
            var shareState by remember(artifact.id) { mutableStateOf(ViewerActionState.IDLE) }
            var editState by remember(artifact.id) { mutableStateOf(ViewerActionState.IDLE) }
            var markupState by remember(artifact.id) { mutableStateOf(ViewerActionState.IDLE) }
            var resizeState by remember(artifact.id) { mutableStateOf(ViewerActionState.IDLE) }
            var removeState by remember(artifact.id) { mutableStateOf(ViewerActionState.IDLE) }
            var regenState by remember(artifact.id) { mutableStateOf(ViewerActionState.IDLE) }
            var regenSubmitState by remember(artifact.id) { mutableStateOf(ViewerActionState.IDLE) }
            var savedBanner by remember(artifact.id) { mutableStateOf<ViewerSavedBanner?>(null) }

            // Auto-reset green checkmark back to idle icon after 2.5s
            LaunchedEffect(downloadState) {
                if (downloadState == ViewerActionState.SUCCESS) { delay(2500L); downloadState = ViewerActionState.IDLE }
            }
            LaunchedEffect(shareState) {
                if (shareState == ViewerActionState.SUCCESS) { delay(2500L); shareState = ViewerActionState.IDLE }
            }
            LaunchedEffect(editState) {
                if (editState == ViewerActionState.SUCCESS) { delay(2500L); editState = ViewerActionState.IDLE }
            }
            LaunchedEffect(markupState) {
                if (markupState == ViewerActionState.SUCCESS) { delay(2500L); markupState = ViewerActionState.IDLE }
            }
            LaunchedEffect(resizeState) {
                if (resizeState == ViewerActionState.SUCCESS) { delay(2500L); resizeState = ViewerActionState.IDLE }
            }
            LaunchedEffect(removeState) {
                if (removeState == ViewerActionState.SUCCESS) { delay(2500L); removeState = ViewerActionState.IDLE }
            }
            LaunchedEffect(regenState) {
                if (regenState == ViewerActionState.SUCCESS) { delay(2500L); regenState = ViewerActionState.IDLE }
            }
            LaunchedEffect(savedBanner) {
                if (savedBanner != null) {
                    delay(3500L)
                    savedBanner = null
                }
            }

            val bmp = remember(artifact.localPath) {
                runCatching { BitmapFactory.decodeFile(artifact.localPath)?.asImageBitmap() }.getOrNull()
            }
            val dims = remember(artifact.localPath) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(artifact.localPath, opts)
                    if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
                }.getOrNull()
            }

            // Full-bleed dark photo canvas with floating top chrome & Floating Glass Pill Dock
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF05070B))
                    .onSizeChanged { containerSize = it }
            ) {
                // Full-screen zoomable/pannable Fit image viewport
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topInsetDp + 60.dp, bottom = bottomInsetDp + 96.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { showControls = !showControls },
                                onDoubleTap = {
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offsetX = 0f
                                        offsetY = 0f
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = nextScale
                                if (nextScale > 1.01f) {
                                    val maxX = (containerSize.width * (nextScale - 1f)) / 2f
                                    val maxY = (containerSize.height * (nextScale - 1f)) / 2f
                                    offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                                    offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                                    dismissDragY = 0f
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        }
                        .pointerInput(scale) {
                            if (scale <= 1.02f) {
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        if (dismissDragY > 180f) {
                                            onDismiss()
                                        }
                                        dismissDragY = 0f
                                    },
                                    onDragCancel = { dismissDragY = 0f },
                                    onVerticalDrag = { _, dragAmount ->
                                        dismissDragY = (dismissDragY + dragAmount).coerceAtLeast(0f)
                                    }
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = artifact.displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offsetX
                                    translationY = offsetY + dismissDragY
                                    alpha = (1f - (dismissDragY / 700f)).coerceIn(0.45f, 1f)
                                }
                        )
                    } else {
                        Text(
                            text = "Image preview unavailable.",
                            color = Color(0xA6FFFFFF),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                // Top Bar (matching circular Download, Share, Info, Close buttons)
                AnimatedVisibility(
                    visible = showControls,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(160)),
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(topBarSurface)
                            .border(1.dp, topBarBorder, RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp))
                            .padding(top = topInsetDp + 8.dp, bottom = 10.dp, start = 14.dp, end = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = artifact.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = topPrimaryText,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val metaText = buildString {
                                if (dims != null) append("${dims.first}×${dims.second} • ")
                                append(TerminalFormatters.formatBytes(artifact.sizeBytes))
                            }
                            Text(
                                text = metaText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp
                                ),
                                color = topMutedText,
                                maxLines = 1
                            )
                        }
                        ViewerCircularIconButton(
                            iconRes = R.drawable.ic_download,
                            contentDescription = "Save to Gallery",
                            actionState = downloadState,
                            containerColor = topBtnBg,
                            borderColor = topBtnBorder,
                            iconTint = topPrimaryText,
                            accentColor = accentColor,
                            onClick = {
                                if (downloadState == ViewerActionState.LOADING) return@ViewerCircularIconButton
                                downloadState = ViewerActionState.LOADING
                                scope.launch {
                                    val res = TaskMediaExporter.saveImageToGalleryWithDedup(context, artifact)
                                    res.onSuccess { outcome ->
                                        downloadState = ViewerActionState.SUCCESS
                                        savedBanner = ViewerSavedBanner(
                                            message = if (outcome.alreadySaved) "Already saved in Gallery" else "Saved to Pictures/VenomAI",
                                            uri = outcome.uri,
                                            alreadySaved = outcome.alreadySaved
                                        )
                                    }.onFailure { err ->
                                        downloadState = ViewerActionState.IDLE
                                        onFeedback("Save failed: ${err.message}")
                                    }
                                }
                            }
                        )
                        ViewerCircularIconButton(
                            iconRes = R.drawable.ic_share,
                            contentDescription = "Share",
                            actionState = shareState,
                            containerColor = topBtnBg,
                            borderColor = topBtnBorder,
                            iconTint = topPrimaryText,
                            accentColor = accentColor,
                            onClick = {
                                if (shareState == ViewerActionState.LOADING) return@ViewerCircularIconButton
                                shareState = ViewerActionState.LOADING
                                scope.launch {
                                    val res = TaskMediaExporter.prepareShareIntent(context, artifact)
                                    res.onSuccess { chooser ->
                                        runCatching { context.startActivity(chooser) }
                                            .onSuccess { shareState = ViewerActionState.SUCCESS }
                                            .onFailure { err ->
                                                shareState = ViewerActionState.IDLE
                                                onFeedback("Share failed: ${err.message}")
                                            }
                                    }.onFailure { err ->
                                        shareState = ViewerActionState.IDLE
                                        onFeedback("Share failed: ${err.message}")
                                    }
                                }
                            }
                        )
                        ViewerCircularIconButton(
                            iconRes = R.drawable.ic_info,
                            contentDescription = "Image Info",
                            containerColor = topBtnBg,
                            borderColor = topBtnBorder,
                            iconTint = topPrimaryText,
                            accentColor = accentColor,
                            onClick = { showInfoSheet = true }
                        )
                        ViewerCircularIconButton(
                            iconRes = R.drawable.ic_close,
                            contentDescription = "Close Viewer",
                            containerColor = topBtnBg,
                            borderColor = topBtnBorder,
                            iconTint = topPrimaryText,
                            accentColor = accentColor,
                            onClick = onDismiss
                        )
                    }
                }

                // Bottom Floating Chrome: Optional Saved Banner + Optional Regen Prompt + 01 Floating Glass Pill Dock
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .imePadding()
                        .padding(bottom = bottomInsetDp + 24.dp, start = 16.dp, end = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Already-saved / Saved toast banner with clickable "Open" action
                    AnimatedVisibility(
                        visible = savedBanner != null,
                        enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
                        exit = fadeOut(tween(160)) + slideOutVertically { it / 2 }
                    ) {
                        val banner = savedBanner
                        if (banner != null) {
                            ViewerAlreadySavedToast(
                                message = banner.message,
                                showOpenAction = banner.uri != null,
                                surfaceColor = dockSurface,
                                borderColor = dockBorder,
                                textColor = dockIconTint,
                                accentColor = accentColor,
                                onOpen = {
                                    val targetUri = banner.uri
                                    savedBanner = null
                                    if (targetUri != null) {
                                        TaskMediaExporter.openGalleryUri(context, targetUri)
                                            .onFailure { onFeedback("Could not open Gallery: ${it.message}") }
                                    }
                                }
                            )
                        }
                    }

                    // Expandable Regenerate Prompt bar above the floating dock
                    AnimatedVisibility(
                        visible = showControls && showRegenerateBar,
                        enter = fadeIn(tween(180)) + slideInVertically { it / 3 },
                        exit = fadeOut(tween(150)) + slideOutVertically { it / 3 }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .shadow(12.dp, RoundedCornerShape(28.dp), clip = false)
                                .clip(RoundedCornerShape(28.dp))
                                .background(dockSurface)
                                .border(1.dp, dockBorder, RoundedCornerShape(28.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = editPrompt,
                                onValueChange = { editPrompt = it },
                                placeholder = {
                                    Text(
                                        text = "Edit prompt to regenerate...",
                                        color = topMutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedTextColor = dockIconTint,
                                    unfocusedTextColor = dockIconTint,
                                    focusedBorderColor = accentColor.copy(alpha = 0.65f),
                                    unfocusedBorderColor = Color.Transparent,
                                    cursorColor = accentColor
                                )
                            )
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(if (editPrompt.isNotBlank()) accentColor else topBtnBg)
                                    .clickable(enabled = editPrompt.isNotBlank() && regenSubmitState != ViewerActionState.LOADING) {
                                        regenSubmitState = ViewerActionState.LOADING
                                        onDismiss()
                                        onRegeneratePrompt(artifact, editPrompt.trim())
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                ViewerAnimatedActionIcon(
                                    iconRes = R.drawable.ic_arrow_up_send,
                                    contentDescription = "Run Regenerate",
                                    state = regenSubmitState,
                                    idleTint = if (editPrompt.isNotBlank()) VenomColors.onAccent(accentColor) else topMutedText,
                                    accentColor = VenomColors.onAccent(accentColor),
                                    iconSize = 18.dp
                                )
                            }
                        }
                    }

                    // 01 — Floating Glass Pill Dock (5 crisp icon-only buttons, 48dp touch targets)
                    AnimatedVisibility(
                        visible = showControls,
                        enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
                        exit = fadeOut(tween(160)) + slideOutVertically { it / 2 }
                    ) {
                        Row(
                            modifier = Modifier
                                .shadow(elevation = 16.dp, shape = RoundedCornerShape(50), clip = false)
                                .clip(RoundedCornerShape(50))
                                .background(dockSurface)
                                .border(1.dp, dockBorder, RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ViewerFloatingDockButton(
                                iconRes = R.drawable.ic_auto_fix_high,
                                contentDescription = "Edit",
                                actionState = editState,
                                iconTint = dockIconTint,
                                accentColor = accentColor,
                                isActive = activeToolOverlay == "EDIT",
                                onClick = {
                                    if (editState == ViewerActionState.LOADING || activeToolOverlay != null) return@ViewerFloatingDockButton
                                    editState = ViewerActionState.LOADING
                                    activeToolOverlay = "EDIT"
                                }
                            )
                            ViewerFloatingDockButton(
                                iconRes = R.drawable.ic_brush,
                                contentDescription = "Markup",
                                actionState = markupState,
                                iconTint = dockIconTint,
                                accentColor = accentColor,
                                isActive = activeToolOverlay == "MARKUP",
                                onClick = {
                                    if (markupState == ViewerActionState.LOADING || activeToolOverlay != null) return@ViewerFloatingDockButton
                                    markupState = ViewerActionState.LOADING
                                    activeToolOverlay = "MARKUP"
                                }
                            )
                            ViewerFloatingDockButton(
                                iconRes = R.drawable.ic_crop,
                                contentDescription = "Resize",
                                actionState = resizeState,
                                iconTint = dockIconTint,
                                accentColor = accentColor,
                                isActive = activeToolOverlay == "RESIZE",
                                onClick = {
                                    if (resizeState == ViewerActionState.LOADING || activeToolOverlay != null) return@ViewerFloatingDockButton
                                    resizeState = ViewerActionState.LOADING
                                    activeToolOverlay = "RESIZE"
                                }
                            )
                            ViewerFloatingDockButton(
                                iconRes = R.drawable.ic_eraser_remove,
                                contentDescription = "Remove",
                                actionState = removeState,
                                iconTint = dockIconTint,
                                accentColor = accentColor,
                                isActive = activeToolOverlay == "REMOVE",
                                onClick = {
                                    if (removeState == ViewerActionState.LOADING || activeToolOverlay != null) return@ViewerFloatingDockButton
                                    removeState = ViewerActionState.LOADING
                                    activeToolOverlay = "REMOVE"
                                }
                            )
                            ViewerFloatingDockButton(
                                iconRes = R.drawable.ic_refresh,
                                contentDescription = "Regenerate",
                                actionState = regenState,
                                iconTint = dockIconTint,
                                accentColor = accentColor,
                                isActive = showRegenerateBar,
                                onClick = {
                                    if (regenState == ViewerActionState.LOADING) return@ViewerFloatingDockButton
                                    showRegenerateBar = !showRegenerateBar
                                }
                            )
                        }
                    }
                }
            }

            // Full-screen Image Studio Tool Overlays
            when (activeToolOverlay) {
                "MARKUP" -> ImageMarkupOverlay(
                    imagePath = artifact.localPath,
                    onDismiss = {
                        activeToolOverlay = null
                        markupState = ViewerActionState.IDLE
                    },
                    onSaved = { outFile ->
                        activeToolOverlay = null
                        markupState = ViewerActionState.SUCCESS
                        onFeedback("Markup saved: ${outFile.name}")
                    },
                    onUseForEdit = { outFile ->
                        markupState = ViewerActionState.SUCCESS
                        pendingEditExtraPath = outFile.absolutePath
                        editState = ViewerActionState.LOADING
                        activeToolOverlay = "EDIT"
                    },
                    onError = { err ->
                        markupState = ViewerActionState.IDLE
                        onFeedback(err)
                    }
                )
                "RESIZE" -> ImageResizeOverlay(
                    imagePath = artifact.localPath,
                    onDismiss = {
                        activeToolOverlay = null
                        resizeState = ViewerActionState.IDLE
                    },
                    onSaved = { outFile ->
                        activeToolOverlay = null
                        resizeState = ViewerActionState.SUCCESS
                        onFeedback("Resized copy saved: ${outFile.name}")
                    },
                    onError = { err ->
                        resizeState = ViewerActionState.IDLE
                        onFeedback(err)
                    }
                )
                "EDIT" -> ImageAiEditOverlay(
                    imagePath = artifact.localPath,
                    extraAttachedPath = pendingEditExtraPath,
                    onDismiss = {
                        activeToolOverlay = null
                        pendingEditExtraPath = null
                        editState = ViewerActionState.IDLE
                    },
                    onSendEdit = { instruction, paths ->
                        activeToolOverlay = null
                        pendingEditExtraPath = null
                        editState = ViewerActionState.SUCCESS
                        onDismiss()
                        onSendImageStudioTask(instruction, paths)
                    }
                )
                "REMOVE" -> ImageAiRemoveOverlay(
                    imagePath = artifact.localPath,
                    onDismiss = {
                        activeToolOverlay = null
                        removeState = ViewerActionState.IDLE
                    },
                    onSendRemove = { instruction, paths ->
                        activeToolOverlay = null
                        removeState = ViewerActionState.SUCCESS
                        onDismiss()
                        onSendImageStudioTask(instruction, paths)
                    },
                    onError = { err ->
                        removeState = ViewerActionState.IDLE
                        onFeedback(err)
                    }
                )
            }

            if (showInfoSheet) {
                TaskArtifactInfoDialog(
                    artifact = artifact,
                    dimensions = dims,
                    engineLabel = engineLabel,
                    modelLabel = modelLabel,
                    effortLabel = effortLabel,
                    modeLabel = modeLabel,
                    onDismiss = { showInfoSheet = false }
                )
            }
            return@Dialog
        }

        var fileDownloadState by remember(artifact.id) { mutableStateOf(ViewerActionState.IDLE) }
        var fileShareState by remember(artifact.id) { mutableStateOf(ViewerActionState.IDLE) }
        LaunchedEffect(fileDownloadState) {
            if (fileDownloadState == ViewerActionState.SUCCESS) { delay(2500L); fileDownloadState = ViewerActionState.IDLE }
        }
        LaunchedEffect(fileShareState) {
            if (fileShareState == ViewerActionState.SUCCESS) { delay(2500L); fileShareState = ViewerActionState.IDLE }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF70B0E14))
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // Top bar for video / document / file previews
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artifact.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${artifact.mediaType.name} • ${TerminalFormatters.formatBytes(artifact.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB0B8C5)
                    )
                }
                ViewerCircularIconButton(
                    iconRes = R.drawable.ic_download,
                    contentDescription = "Save to Gallery",
                    actionState = fileDownloadState,
                    accentColor = accentColor,
                    onClick = {
                        if (fileDownloadState == ViewerActionState.LOADING) return@ViewerCircularIconButton
                        fileDownloadState = ViewerActionState.LOADING
                        scope.launch {
                            val res = TaskMediaExporter.saveToPublicStorage(context, artifact)
                            res.onSuccess { msg ->
                                fileDownloadState = ViewerActionState.SUCCESS
                                onFeedback(msg)
                            }.onFailure { err ->
                                fileDownloadState = ViewerActionState.IDLE
                                onFeedback("Save failed: ${err.message}")
                            }
                        }
                    }
                )
                ViewerCircularIconButton(
                    iconRes = R.drawable.ic_share,
                    contentDescription = "Share",
                    actionState = fileShareState,
                    accentColor = accentColor,
                    onClick = {
                        if (fileShareState == ViewerActionState.LOADING) return@ViewerCircularIconButton
                        fileShareState = ViewerActionState.LOADING
                        scope.launch {
                            val res = TaskMediaExporter.prepareShareIntent(context, artifact)
                            res.onSuccess { chooser ->
                                runCatching { context.startActivity(chooser) }
                                    .onSuccess { fileShareState = ViewerActionState.SUCCESS }
                                    .onFailure { err ->
                                        fileShareState = ViewerActionState.IDLE
                                        onFeedback("Share failed: ${err.message}")
                                    }
                            }.onFailure { err ->
                                fileShareState = ViewerActionState.IDLE
                                onFeedback("Share failed: ${err.message}")
                            }
                        }
                    }
                )
                ViewerCircularIconButton(
                    iconRes = R.drawable.ic_close,
                    contentDescription = "Close",
                    accentColor = accentColor,
                    onClick = onDismiss
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (artifact.mediaType) {
                TaskMediaType.IMAGE -> Unit
                TaskMediaType.VIDEO -> {
                    var editPrompt by remember { mutableStateOf(artifact.promptUsed.orEmpty()) }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    val mc = MediaController(ctx)
                                    mc.setAnchorView(this)
                                    setMediaController(mc)
                                    setVideoURI(Uri.fromFile(File(artifact.localPath)))
                                    setOnPreparedListener { mp ->
                                        mp.isLooping = true
                                        start()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = editPrompt,
                            onValueChange = { editPrompt = it },
                            placeholder = { Text("Edit video prompt to re-run...", color = Color(0xFF94A3B8)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = ClayColors.AccentBlue,
                                unfocusedBorderColor = Color(0x55FFFFFF)
                            )
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(ClayColors.AccentBlue)
                                .clickable {
                                    if (editPrompt.isNotBlank()) {
                                        onDismiss()
                                        onRegeneratePrompt(artifact, editPrompt.trim())
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Text("Re-run", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                TaskMediaType.PDF, TaskMediaType.FILE -> {
                    var isLoading by remember { mutableStateOf(true) }
                    var fileText by remember { mutableStateOf("") }
                    var isEditableText by remember { mutableStateOf(false) }
                    var isPdfFile by remember { mutableStateOf(false) }
                    var isHtmlFile by remember { mutableStateOf(false) }
                    var showHtmlLivePreview by remember { mutableStateOf(true) }
                    var pdfPages by remember { mutableStateOf<List<androidx.compose.ui.graphics.ImageBitmap>>(emptyList()) }
                    var aiModifyInstruction by remember { mutableStateOf("") }

                    LaunchedEffect(artifact.localPath) {
                        isLoading = true
                        val f = File(artifact.localPath)
                        val ext = f.extension.lowercase()
                        isPdfFile = ext == "pdf"
                        isHtmlFile = ext == "html" || ext == "htm"
                        isEditableText = ext !in setOf("pdf", "apk", "zip", "png", "jpg", "jpeg", "mp4")
                        if (isPdfFile && f.exists()) {
                            pdfPages = withContext(Dispatchers.IO) {
                                runCatching {
                                    val rendered = mutableListOf<androidx.compose.ui.graphics.ImageBitmap>()
                                    ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                                        PdfRenderer(pfd).use { renderer ->
                                            val count = renderer.pageCount.coerceAtMost(12)
                                            for (i in 0 until count) {
                                                renderer.openPage(i).use { page ->
                                                    val scale = 2
                                                    val bmp = Bitmap.createBitmap(
                                                        (page.width * scale).coerceAtMost(1200),
                                                        (page.height * scale).coerceAtMost(1700),
                                                        Bitmap.Config.ARGB_8888
                                                    )
                                                    bmp.eraseColor(android.graphics.Color.WHITE)
                                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                                    rendered += bmp.asImageBitmap()
                                                }
                                            }
                                        }
                                    }
                                    rendered
                                }.getOrDefault(emptyList())
                            }
                        }
                        val engine = VenomFileManagerEngine(context)
                        val res = engine.readFileSmart(artifact.localPath)
                        fileText = res.contentPreview ?: res.message
                        isLoading = false
                    }

                    if (isHtmlFile) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (showHtmlLivePreview) ClayColors.AccentBlue else Color(0x33FFFFFF))
                                    .clickable { showHtmlLivePreview = true }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Live HTML Preview", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (!showHtmlLivePreview) ClayColors.AccentBlue else Color(0x33FFFFFF))
                                    .clickable { showHtmlLivePreview = false }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Source Code", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF141820))
                            .padding(10.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.align(Alignment.Center),
                                color = ClayColors.AccentBlue
                            )
                        } else if (isPdfFile && pdfPages.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pdfPages.forEachIndexed { idx, img ->
                                    Text(
                                        text = "Page ${idx + 1} of ${pdfPages.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8)
                                    )
                                    Image(
                                        bitmap = img,
                                        contentDescription = "PDF Page ${idx + 1}",
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                }
                            }
                        } else if (isHtmlFile && showHtmlLivePreview) {
                            AndroidView(
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        settings.javaScriptEnabled = true
                                        settings.allowFileAccess = false
                                        settings.allowContentAccess = false
                                        loadDataWithBaseURL(null, fileText, "text/html", "UTF-8", null)
                                    }
                                },
                                update = { webView ->
                                    webView.loadDataWithBaseURL(null, fileText, "text/html", "UTF-8", null)
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        } else if (isEditableText) {
                            OutlinedTextField(
                                value = fileText,
                                onValueChange = { fileText = it },
                                modifier = Modifier.fillMaxSize(),
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ClayColors.AccentBlue,
                                    unfocusedBorderColor = Color(0x33FFFFFF)
                                )
                            )
                        } else {
                            Text(
                                text = fileText,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0x33E11D48))
                                .clickable {
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            runCatching { File(artifact.localPath).delete() }.getOrDefault(false)
                                        }
                                        onFeedback(if (ok) "Deleted ${artifact.displayName} from Sandbox" else "Could not delete file.")
                                        if (ok) onDismiss()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text("Delete from Sandbox", color = Color(0xFFFB7185), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                        if (isEditableText) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF10B981))
                                    .clickable {
                                        scope.launch {
                                            val ok = withContext(Dispatchers.IO) {
                                                runCatching { File(artifact.localPath).writeText(fileText) }.isSuccess
                                            }
                                            onFeedback(if (ok) "Saved changes to ${artifact.displayName}" else "Could not save file.")
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text("Save Manual Edit", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = aiModifyInstruction,
                            onValueChange = { aiModifyInstruction = it },
                            placeholder = { Text("AI se file modify karwayein...", color = Color(0xFF94A3B8)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = ClayColors.AccentBlue,
                                unfocusedBorderColor = Color(0x55FFFFFF)
                            )
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF2563EB))
                                .clickable {
                                    if (aiModifyInstruction.isNotBlank()) {
                                        onDismiss()
                                        onModifyFileWithAi(artifact, aiModifyInstruction.trim())
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Text("AI Modify", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun ViewerAnimatedActionIcon(
    iconRes: Int,
    contentDescription: String,
    state: ViewerActionState,
    idleTint: Color,
    accentColor: Color,
    iconSize: Dp
) {
    AnimatedContent(
        targetState = state,
        transitionSpec = {
            (fadeIn(tween(180)) + scaleIn(initialScale = 0.8f, animationSpec = tween(180))) togetherWith
                (fadeOut(tween(140)) + scaleOut(targetScale = 0.8f, animationSpec = tween(140)))
        },
        label = "viewer_action_icon"
    ) { target ->
        when (target) {
            ViewerActionState.IDLE -> Icon(
                painter = painterResource(id = iconRes),
                contentDescription = contentDescription,
                tint = idleTint,
                modifier = Modifier.size(iconSize)
            )
            ViewerActionState.LOADING -> CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = accentColor
            )
            ViewerActionState.SUCCESS -> Icon(
                painter = painterResource(id = R.drawable.ic_check),
                contentDescription = "$contentDescription completed",
                tint = ViewerSuccessGreen,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun ViewerCircularIconButton(
    iconRes: Int,
    contentDescription: String,
    actionState: ViewerActionState = ViewerActionState.IDLE,
    containerColor: Color = Color(0x26FFFFFF),
    borderColor: Color = Color(0x33FFFFFF),
    iconTint: Color = Color(0xEBFFFFFF),
    accentColor: Color = VenomColors.CyanAccent,
    onClick: () -> Unit
) {
    val isBusy = actionState == ViewerActionState.LOADING
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(containerColor)
            .border(
                1.dp,
                if (actionState == ViewerActionState.SUCCESS) ViewerSuccessGreen.copy(alpha = 0.65f) else borderColor,
                CircleShape
            )
            .clickable(
                enabled = !isBusy,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        ViewerAnimatedActionIcon(
            iconRes = iconRes,
            contentDescription = contentDescription,
            state = actionState,
            idleTint = iconTint,
            accentColor = accentColor,
            iconSize = 17.dp
        )
    }
}

@Composable
private fun ViewerFloatingDockButton(
    iconRes: Int,
    contentDescription: String,
    actionState: ViewerActionState,
    iconTint: Color,
    accentColor: Color,
    isActive: Boolean = false,
    onClick: () -> Unit
) {
    val isBusy = actionState == ViewerActionState.LOADING
    val activeBg = when {
        actionState == ViewerActionState.SUCCESS -> ViewerSuccessGreen.copy(alpha = 0.16f)
        isActive -> accentColor.copy(alpha = 0.20f)
        else -> Color.Transparent
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(activeBg)
            .clickable(
                enabled = !isBusy,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, radius = 24.dp),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        ViewerAnimatedActionIcon(
            iconRes = iconRes,
            contentDescription = contentDescription,
            state = actionState,
            idleTint = if (isActive) accentColor else iconTint,
            accentColor = accentColor,
            iconSize = 21.dp
        )
    }
}

@Composable
private fun ViewerAlreadySavedToast(
    message: String,
    showOpenAction: Boolean,
    surfaceColor: Color,
    borderColor: Color,
    textColor: Color,
    accentColor: Color,
    onOpen: () -> Unit
) {
    Row(
        modifier = Modifier
            .shadow(12.dp, RoundedCornerShape(50), clip = false)
            .clip(RoundedCornerShape(50))
            .background(surfaceColor)
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .padding(start = 14.dp, end = if (showOpenAction) 8.dp else 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_check),
            contentDescription = null,
            tint = ViewerSuccessGreen,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (showOpenAction) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accentColor.copy(alpha = 0.16f))
                    .clickable(onClick = onOpen)
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "Open",
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun TaskArtifactInfoDialog(
    artifact: TaskMediaArtifact,
    dimensions: Pair<Int, Int>? = null,
    engineLabel: String? = null,
    modelLabel: String? = null,
    effortLabel: String? = null,
    modeLabel: String? = null,
    onDismiss: () -> Unit
) {
    val resolvedDims = dimensions ?: remember(artifact.localPath) {
        if (artifact.mediaType == TaskMediaType.IMAGE) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(artifact.localPath, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
            }.getOrNull()
        } else null
    }
    val ext = remember(artifact.displayName) {
        artifact.displayName.substringAfterLast('.', artifact.mediaType.name).uppercase()
    }
    val createdStr = remember(artifact.createdAtMs) {
        if (artifact.createdAtMs > 0L) {
            SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(artifact.createdAtMs))
        } else null
    }

    val isDark = LocalVenomDarkMode.current
    val sheetBg = if (isDark) Color(0xFF0E121A) else ClayColors.SurfaceWhite
    val sheetBorder = if (isDark) Color(0x1EFFFFFF) else VenomColors.GlassBorderSubtle
    val titleColor = if (isDark) Color(0xEBFFFFFF) else VenomColors.TextPrimary
    val closeBg = if (isDark) Color(0x14FFFFFF) else ClayColors.SurfaceSoft
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.80f).dp
    val aspectRatioText = remember(resolvedDims) {
        if (resolvedDims != null && resolvedDims.first > 0 && resolvedDims.second > 0) {
            fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
            val d = gcd(resolvedDims.first, resolvedDims.second)
            val rw = resolvedDims.first / d
            val rh = resolvedDims.second / d
            if (rw <= 32 && rh <= 32) "$rw:$rh"
            else String.format(Locale.US, "%.2f:1", resolvedDims.first.toFloat() / resolvedDims.second.toFloat())
        } else null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        ConfigureEdgeToEdgeDialogWindow(isDarkIcons = !isDark)
        val (_, bottomInsetDp) = rememberRealSystemBarInsets()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x88000000))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxSheetHeight)
                    .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .background(sheetBg)
                    .border(1.dp, sheetBorder, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .clickable(enabled = false) {}
                    .padding(top = 12.dp)
            ) {
                // Drag handle
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 10.dp)
                        .size(width = 38.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0x33FFFFFF) else VenomColors.GlassBorderSubtle)
                )

                // Fixed Header Row (OUTSIDE scrollable body)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Details",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                        color = titleColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(closeBg)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = "Close Details",
                            tint = titleColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Hairline divider separating fixed header from scroll body
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(sheetBorder)
                )

                // Scrollable Body inside constrained height
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(
                            start = 20.dp,
                            end = 20.dp,
                            top = 14.dp,
                            bottom = maxOf(bottomInsetDp, 0.dp) + 16.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!artifact.promptUsed.isNullOrBlank()) {
                                InfoSheetSection(label = "Prompt", value = artifact.promptUsed)
                            }
                            if (!modeLabel.isNullOrBlank()) {
                                InfoSheetSection(label = "Mode", value = modeLabel)
                            }
                            if (!modelLabel.isNullOrBlank()) {
                                InfoSheetSection(label = "Model", value = modelLabel, mono = true)
                            }
                            if (!aspectRatioText.isNullOrBlank()) {
                                InfoSheetSection(label = "Aspect Ratio", value = aspectRatioText)
                            }
                            if (resolvedDims != null) {
                                InfoSheetSection(label = "Resolution", value = "${resolvedDims.first} × ${resolvedDims.second} px")
                            }
                            if (artifact.sizeBytes > 0L) {
                                InfoSheetSection(label = "File Size", value = TerminalFormatters.formatBytes(artifact.sizeBytes))
                            }
                            if (createdStr != null) {
                                InfoSheetSection(label = "Date", value = createdStr)
                            }
                            InfoSheetSection(label = "Format", value = ext)
                            InfoSheetSection(label = "File name", value = artifact.displayName)
                            if (!engineLabel.isNullOrBlank()) {
                                InfoSheetSection(label = "Engine", value = engineLabel)
                            }
                            if (!effortLabel.isNullOrBlank()) {
                                InfoSheetSection(label = "Effort", value = effortLabel)
                            }
                            if (artifact.localPath.isNotBlank()) {
                                InfoSheetSection(label = "Location", value = artifact.localPath, mono = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoSheetSection(
    label: String,
    value: String,
    mono: Boolean = false
) {
    val isDark = LocalVenomDarkMode.current
    val sectionBg = if (isDark) Color(0x0DFFFFFF) else ClayColors.SurfaceSoft
    val sectionBorder = if (isDark) Color(0x14FFFFFF) else VenomColors.GlassBorderSubtle
    val labelColor = if (isDark) Color(0x88FFFFFF) else VenomColors.TextMuted
    val valueColor = if (isDark) Color(0xEBFFFFFF) else VenomColors.TextPrimary

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(sectionBg)
            .border(1.dp, sectionBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = labelColor,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = value,
            style = if (mono) {
                MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            } else {
                MaterialTheme.typography.bodySmall
            },
            color = valueColor
        )
    }
}
