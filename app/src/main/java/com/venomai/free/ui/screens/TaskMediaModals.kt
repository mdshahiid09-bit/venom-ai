package com.venomai.free.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import java.io.File

@Composable
fun TaskArtifactPreviewDialog(
    artifact: TaskMediaArtifact,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit,
    onRegeneratePrompt: (TaskMediaArtifact, String) -> Unit,
    onModifyFileWithAi: (TaskMediaArtifact, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF50B0E14))
                .padding(16.dp)
        ) {
            // Top bar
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
                TaskMediaType.IMAGE -> {
                    var scale by remember { mutableFloatStateOf(1f) }
                    var offsetX by remember { mutableFloatStateOf(0f) }
                    var offsetY by remember { mutableFloatStateOf(0f) }
                    var editPrompt by remember { mutableStateOf(artifact.promptUsed.orEmpty()) }
                    val bmp = remember(artifact.localPath) {
                        runCatching { BitmapFactory.decodeFile(artifact.localPath)?.asImageBitmap() }.getOrNull()
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF141820))
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 4f)
                                    if (scale > 1f) {
                                        offsetX += pan.x
                                        offsetY += pan.y
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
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
                                    .graphicsLayer(
                                        scaleX = scale,
                                        scaleY = scale,
                                        translationX = offsetX,
                                        translationY = offsetY
                                    )
                            )
                        } else {
                            Text("Image preview unavailable.", color = Color.White)
                        }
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
                            placeholder = { Text("Edit prompt to regenerate...", color = Color(0xFF94A3B8)) },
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
                            Text("Regenerate", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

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
                    var aiModifyInstruction by remember { mutableStateOf("") }

                    LaunchedEffect(artifact.localPath) {
                        isLoading = true
                        val f = File(artifact.localPath)
                        val ext = f.extension.lowercase()
                        isEditableText = ext !in setOf("pdf", "apk", "zip", "png", "jpg", "jpeg", "mp4")
                        val engine = VenomFileManagerEngine(context)
                        val res = engine.readFileSmart(artifact.localPath)
                        fileText = res.contentPreview ?: res.message
                        isLoading = false
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF141820))
                            .padding(12.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.align(Alignment.Center),
                                color = ClayColors.AccentBlue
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

                    if (isEditableText) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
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
                        Spacer(modifier = Modifier.height(8.dp))
                    }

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
                                .background(ClayColors.AccentBlue)
                                .clickable {
                                    if (aiModifyInstruction.isNotBlank()) {
                                        onDismiss()
                                        onModifyFileWithAi(artifact, aiModifyInstruction.trim())
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Text("AI Modify", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
