package com.venomai.free.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.venomai.free.R
import com.venomai.free.ui.screens.imagestudio.*
import com.venomai.free.taskagent.TaskMediaArtifact
import com.venomai.free.taskagent.TaskMediaExporter
import com.venomai.free.taskagent.TaskMediaType
import com.venomai.free.terminal.TerminalFormatters
import com.venomai.free.terminal.VenomFileManagerEngine
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.claySurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.webkit.WebView
import java.io.File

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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        if (artifact.mediaType == TaskMediaType.IMAGE) {
            var showControls by remember { mutableStateOf(true) }
            var scale by remember { mutableFloatStateOf(1f) }
            var offsetX by remember { mutableFloatStateOf(0f) }
            var offsetY by remember { mutableFloatStateOf(0f) }
            var dismissDragY by remember { mutableFloatStateOf(0f) }
            var containerSize by remember { mutableStateOf(IntSize.Zero) }
            var editPrompt by remember(artifact.id) { mutableStateOf(artifact.promptUsed.orEmpty()) }
            var activeToolOverlay by remember { mutableStateOf<String?>(null) } // "EDIT","MARKUP","RESIZE","REMOVE"
            var showRegenerateBar by remember { mutableStateOf(false) }
            var pendingEditExtraPath by remember { mutableStateOf<String?>(null) }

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

            // Strict 3-band Column wrapped in system bar safe insets:
            // [Top Bar] -> [Box(weight(1f)) Fit zoomable image] -> [Bottom Action Bar above nav bar]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF05070B))
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .onSizeChanged { containerSize = it }
            ) {
                // Top Bar (never bleeds behind status bar)
                AnimatedVisibility(
                    visible = showControls,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xCC0A0F1A))
                            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = artifact.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color(0xEBFFFFFF),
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
                                color = Color(0xA6FFFFFF),
                                maxLines = 1
                            )
                        }
                        ViewerGlassActionChip(
                            label = "Save",
                            onClick = {
                                scope.launch {
                                    val res = TaskMediaExporter.saveToPublicStorage(context, artifact)
                                    onFeedback(res.getOrElse { "Save failed: ${it.message}" })
                                }
                            }
                        )
                        ViewerGlassActionChip(
                            label = "Share",
                            onClick = {
                                TaskMediaExporter.shareArtifact(context, artifact)
                                    .onFailure { onFeedback("Share failed: ${it.message}") }
                            }
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(0x26FFFFFF))
                                .border(1.dp, Color(0x33FFFFFF), CircleShape)
                                .clickable { showInfoSheet = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_info),
                                contentDescription = "Image Info",
                                tint = Color(0xEBFFFFFF),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(0x26FFFFFF))
                                .border(1.dp, Color(0x33FFFFFF), CircleShape)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_close),
                                contentDescription = "Close Viewer",
                                tint = Color(0xEBFFFFFF),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }

                // Middle zoomable/pannable Fit image viewport (guaranteed visible between top & bottom bars)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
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

                // Bottom Action Bar (strictly above gesture bar & 3-button navigation bar)
                AnimatedVisibility(
                    visible = showControls,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xE60A0F1A))
                            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                            .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (showRegenerateBar) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = editPrompt,
                                    onValueChange = { editPrompt = it },
                                    placeholder = {
                                        Text(
                                            text = "Edit prompt to regenerate...",
                                            color = Color(0x88FFFFFF),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier.weight(1f),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = Color(0x14FFFFFF),
                                        unfocusedContainerColor = Color(0x0DFFFFFF),
                                        focusedTextColor = Color(0xEBFFFFFF),
                                        unfocusedTextColor = Color(0xEBFFFFFF),
                                        focusedBorderColor = Color(0x8860A5FA),
                                        unfocusedBorderColor = Color(0x24FFFFFF),
                                        cursorColor = Color(0xFF60A5FA)
                                    )
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(if (editPrompt.isNotBlank()) Color(0xFF3B82F6) else Color(0x24FFFFFF))
                                        .clickable(enabled = editPrompt.isNotBlank()) {
                                            onDismiss()
                                            onRegeneratePrompt(artifact, editPrompt.trim())
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Regenerate",
                                        color = if (editPrompt.isNotBlank()) Color.White else Color(0x70FFFFFF),
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        // 5-tool row (completely visible above navigation bar)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ViewerGlassActionChip("Edit") { activeToolOverlay = "EDIT" }
                            ViewerGlassActionChip("Markup") { activeToolOverlay = "MARKUP" }
                            ViewerGlassActionChip("Resize") { activeToolOverlay = "RESIZE" }
                            ViewerGlassActionChip("Remove") { activeToolOverlay = "REMOVE" }
                            ViewerGlassActionChip(if (showRegenerateBar) "Hide" else "Regen") {
                                showRegenerateBar = !showRegenerateBar
                            }
                        }
                    }
                }
            }

            // Full-screen Image Studio Tool Overlays
            when (activeToolOverlay) {
                "MARKUP" -> ImageMarkupOverlay(
                    imagePath = artifact.localPath,
                    onDismiss = { activeToolOverlay = null },
                    onSaved = { outFile ->
                        activeToolOverlay = null
                        onFeedback("Markup saved: ${outFile.name}")
                    },
                    onUseForEdit = { outFile ->
                        pendingEditExtraPath = outFile.absolutePath
                        activeToolOverlay = "EDIT"
                    },
                    onError = onFeedback
                )
                "RESIZE" -> ImageResizeOverlay(
                    imagePath = artifact.localPath,
                    onDismiss = { activeToolOverlay = null },
                    onSaved = { outFile ->
                        activeToolOverlay = null
                        onFeedback("Resized copy saved: ${outFile.name}")
                    },
                    onError = onFeedback
                )
                "EDIT" -> ImageAiEditOverlay(
                    imagePath = artifact.localPath,
                    extraAttachedPath = pendingEditExtraPath,
                    onDismiss = { activeToolOverlay = null; pendingEditExtraPath = null },
                    onSendEdit = { instruction, paths ->
                        activeToolOverlay = null
                        pendingEditExtraPath = null
                        onDismiss()
                        onSendImageStudioTask(instruction, paths)
                    }
                )
                "REMOVE" -> ImageAiRemoveOverlay(
                    imagePath = artifact.localPath,
                    onDismiss = { activeToolOverlay = null },
                    onSendRemove = { instruction, paths ->
                        activeToolOverlay = null
                        onDismiss()
                        onSendImageStudioTask(instruction, paths)
                    },
                    onError = onFeedback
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
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x33FFFFFF))
                        .clickable {
                            scope.launch {
                                val res = TaskMediaExporter.saveToPublicStorage(context, artifact)
                                onFeedback(res.getOrElse { "Save failed: ${it.message}" })
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text("Save", style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x33FFFFFF))
                        .clickable {
                            val res = TaskMediaExporter.shareArtifact(context, artifact)
                            res.onFailure { onFeedback("Share failed: ${it.message}") }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text("Share", style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0x33FFFFFF))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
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
private fun ViewerGlassActionChip(
    label: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x26FFFFFF))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xEBFFFFFF),
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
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
                    .navigationBarsPadding()
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(Color(0xFF0E121A))
                    .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .clickable(enabled = false) {}
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Details",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xEBFFFFFF),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0x14FFFFFF))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = "Close Details",
                            tint = Color(0xEBFFFFFF),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!artifact.promptUsed.isNullOrBlank()) {
                            InfoSheetSection(label = "Prompt", value = artifact.promptUsed)
                        }
                        InfoSheetSection(label = "File name", value = artifact.displayName)
                        InfoSheetSection(label = "Format", value = ext)
                        if (resolvedDims != null) {
                            InfoSheetSection(label = "Resolution", value = "${resolvedDims.first} × ${resolvedDims.second} px")
                        }
                        if (artifact.sizeBytes > 0L) {
                            InfoSheetSection(label = "Size", value = TerminalFormatters.formatBytes(artifact.sizeBytes))
                        }
                        if (createdStr != null) {
                            InfoSheetSection(label = "Created", value = createdStr)
                        }
                        if (artifact.localPath.isNotBlank()) {
                            InfoSheetSection(label = "Location", value = artifact.localPath, mono = true)
                        }
                        if (!engineLabel.isNullOrBlank()) {
                            InfoSheetSection(label = "Engine", value = engineLabel)
                        }
                        if (!modelLabel.isNullOrBlank()) {
                            InfoSheetSection(label = "Model", value = modelLabel, mono = true)
                        }
                        if (!effortLabel.isNullOrBlank()) {
                            InfoSheetSection(label = "Effort", value = effortLabel)
                        }
                        if (!modeLabel.isNullOrBlank()) {
                            InfoSheetSection(label = "Mode", value = modeLabel)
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x0DFFFFFF))
            .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0x88FFFFFF),
            fontWeight = FontWeight.Medium
        )
        Text(
            text = value,
            style = if (mono) {
                MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            } else {
                MaterialTheme.typography.bodySmall
            },
            color = Color(0xEBFFFFFF)
        )
    }
}
