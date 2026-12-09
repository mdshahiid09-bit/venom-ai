package com.venomai.free.ui.screens
import com.venomai.free.config.DeveloperIdentity

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.venomai.free.data.chat.ChatAttachment
import java.io.ByteArrayOutputStream
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.ToolChipStatus
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.claySurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    uiState: VenomUiState,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onSendText: (String) -> Unit,
    onSendTextWithAttachments: (String, List<ChatAttachment>) -> Unit = { txt, _ -> onSendText(txt) },
    onRequestClearChat: () -> Unit,
    onStartMic: () -> Unit,
    onDismissError: () -> Unit,
    onCopiedFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var inputText by remember { mutableStateOf("") }
    var pendingAttachments by remember { mutableStateOf<List<ChatAttachment>>(emptyList()) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var attachNotice by remember { mutableStateOf<String?>(null) }
    val appContext = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        showAttachMenu = false
        if (uri != null) {
            val loaded = loadChatAttachmentFromUri(appContext, uri, forceImage = true)
            if (loaded != null) {
                pendingAttachments = (pendingAttachments + loaded).takeLast(4)
                attachNotice = null
            } else {
                attachNotice = "Could not load selected image."
            }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        showAttachMenu = false
        if (uri != null) {
            val loaded = loadChatAttachmentFromUri(appContext, uri, forceImage = false)
            if (loaded != null) {
                pendingAttachments = (pendingAttachments + loaded).takeLast(4)
                attachNotice = null
            } else {
                attachNotice = "File could not be read (max 4 MB for PDF/images)."
            }
        }
    }
    val assistantTitle = DeveloperIdentity.ASSISTANT_NAME.uppercase()

    val hasAnyContent = uiState.transcripts.isNotEmpty() ||
        uiState.liveInputPreview.isNotBlank() ||
        uiState.liveOutputPreview.isNotBlank()

    LaunchedEffect(uiState.transcripts.size, uiState.liveInputPreview, uiState.liveOutputPreview) {
        val totalItems = uiState.transcripts.size +
            (if (uiState.liveInputPreview.isNotBlank()) 1 else 0) +
            (if (uiState.liveOutputPreview.isNotBlank()) 1 else 0)
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .padding(horizontal = 18.dp)
            .padding(top = 12.dp, bottom = 108.dp)
    ) {
        // Clay Header (center title column weighted so right-corner Trash & Settings icons NEVER squish)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClayCircleIconButton(
                iconRes = R.drawable.ic_menu,
                contentDescription = "Open Menu",
                tint = ClayColors.TextDark,
                onClick = onOpenMenu
            )

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Live Transcript",
                    style = MaterialTheme.typography.titleLarge,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val isLiveHeader = uiState.connectionState != LiveConnectionState.IDLE &&
                    uiState.connectionState != LiveConnectionState.ERROR
                val activeHeaderModel = if (isLiveHeader) {
                    val m = com.venomai.free.data.model.VenomPresets.shortModelDisplayName(
                        uiState.activeLiveModelId ?: uiState.settings.modelId
                    )
                    if (uiState.isUsingFallbackLiveModel) "$m (Fallback)" else m
                } else {
                    val m = com.venomai.free.data.model.VenomPresets.shortModelDisplayName(
                        uiState.activeChatModelId ?: com.venomai.free.data.chat.GeminiChatClient.DEFAULT_CHAT_MODEL
                    )
                    if (uiState.isUsingFallbackChatModel) "$m (Fallback)" else m
                }
                val isFallbackShown = if (isLiveHeader) {
                    uiState.isUsingFallbackLiveModel
                } else {
                    uiState.isUsingFallbackChatModel
                }
                Text(
                    text = activeHeaderModel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isFallbackShown) Color(0xFFD97706) else ClayColors.AccentBlue,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (uiState.transcripts.isNotEmpty()) {
                    ClayCircleIconButton(
                        iconRes = R.drawable.ic_trash,
                        contentDescription = "Clear Transcript",
                        tint = Color(0xFFBE123C),
                        color = ClayColors.ChipErrorPink,
                        onClick = onRequestClearChat
                    )
                }
                ClayCircleIconButton(
                    iconRes = R.drawable.ic_settings,
                    contentDescription = "Open Settings",
                    tint = ClayColors.TextDark,
                    onClick = onOpenSettings
                )
            }
        }

        if (uiState.errorBanner != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .claySurface(color = ClayColors.ChipErrorPink, cornerRadius = 28.dp, depth = 7.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = uiState.errorBanner,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ClayColors.TextDark,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "Dismiss",
                    tint = ClayColors.TextMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onDismissError)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!hasAnyContent) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 30.dp, depth = 10.dp)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_waveform),
                        contentDescription = null,
                        tint = ClayColors.AccentBlue,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No Live Transcript Yet",
                        style = MaterialTheme.typography.titleLarge,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Tap the center mic button to talk. Your live conversation bubbles and clay tool chips appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ClayColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    val startInteraction = remember { MutableInteractionSource() }
                    val startPressed by startInteraction.collectIsPressedAsState()
                    Box(
                        modifier = Modifier
                            .claySurface(
                                color = ClayColors.UserBubbleSky,
                                cornerRadius = 28.dp,
                                depth = 7.dp,
                                isPressed = startPressed
                            )
                            .clickable(
                                interactionSource = startInteraction,
                                indication = null,
                                onClick = onStartMic
                            )
                            .padding(horizontal = 22.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "Start Live Voice",
                            style = MaterialTheme.typography.labelLarge,
                            color = ClayColors.TextDark,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(uiState.transcripts, key = { it.id }) { msg ->
                    AnimatedVisibility(visible = true, enter = fadeIn(tween(240))) {
                        if (msg.role == TranscriptRole.TOOL) {
                            ClayToolChip(
                                toolName = msg.toolName ?: "tool",
                                result = msg.text,
                                status = msg.toolStatus ?: ToolChipStatus.SUCCESS
                            )
                        } else {
                            ClayTranscriptBubble(
                                message = msg,
                                assistantLabel = assistantTitle,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(msg.text))
                                    onCopiedFeedback()
                                }
                            )
                        }
                    }
                }

                if (uiState.liveInputPreview.isNotBlank()) {
                    item(key = "live_input") {
                        ClayTranscriptBubble(
                            message = TranscriptMessage(
                                id = "live_input",
                                role = TranscriptRole.USER,
                                text = uiState.liveInputPreview,
                                timestampMs = System.currentTimeMillis(),
                                isFinal = false
                            ),
                            assistantLabel = assistantTitle,
                            onCopy = {}
                        )
                    }
                }

                if (uiState.liveOutputPreview.isNotBlank()) {
                    item(key = "live_output") {
                        ClayTranscriptBubble(
                            message = TranscriptMessage(
                                id = "live_output",
                                role = TranscriptRole.VENOM,
                                text = uiState.liveOutputPreview,
                                timestampMs = System.currentTimeMillis(),
                                isFinal = false
                            ),
                            assistantLabel = assistantTitle,
                            onCopy = {}
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Attachment Picker Menu (Images & Files) triggered by '+' button
        AnimatedVisibility(visible = showAttachMenu) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 8.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ClayColors.AccentBlue.copy(alpha = 0.14f))
                        .border(1.dp, ClayColors.AccentBlue.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .clickable { imagePickerLauncher.launch("image/*") }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "🖼️ Photo / Image",
                        style = MaterialTheme.typography.labelLarge,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x1F10B981))
                        .border(1.dp, Color(0x5510B981), RoundedCornerShape(16.dp))
                        .clickable { filePickerLauncher.launch(arrayOf("*/*")) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "📎 Upload File",
                        style = MaterialTheme.typography.labelLarge,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (!attachNotice.isNullOrBlank()) {
            Text(
                text = attachNotice!!,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFEF4444),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }

        // Pending Attachments Preview Strip
        if (pendingAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pendingAttachments.forEachIndexed { idx, att ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(ClayColors.UserBubbleSky)
                            .border(1.dp, ClayColors.AccentBlue.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${if (att.isImage) "🖼️" else "📎"} ${att.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ClayColors.TextDark,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "✕",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFEF4444),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                pendingAttachments = pendingAttachments.filterIndexed { i, _ -> i != idx }
                            }
                        )
                    }
                }
            }
        }

        // Clay Live Text Input Bar with '+' Attachment Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val plusInteraction = remember { MutableInteractionSource() }
            val plusPressed by plusInteraction.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .claySurface(
                        color = if (showAttachMenu) ClayColors.AccentCyan else ClayColors.SurfaceWhite,
                        cornerRadius = 24.dp,
                        depth = 7.dp,
                        isPressed = plusPressed
                    )
                    .clickable(
                        interactionSource = plusInteraction,
                        indication = null
                    ) { showAttachMenu = !showAttachMenu },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (showAttachMenu) "×" else "+",
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (showAttachMenu) com.venomai.free.ui.theme.VenomColors.onAccent(ClayColors.AccentCyan) else ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 28.dp, depth = 7.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            text = if (pendingAttachments.isNotEmpty()) "Ask about attached image/file..." else "Ask Venom AI or send command...",
                            color = ClayColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedTextColor = ClayColors.TextDark,
                        unfocusedTextColor = ClayColors.TextDark,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent
                    )
                )
            }

            val sendInteraction = remember { MutableInteractionSource() }
            val sendPressed by sendInteraction.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .claySurface(
                        color = ClayColors.AccentCyan,
                        cornerRadius = 24.dp,
                        depth = 8.dp,
                        isPressed = sendPressed
                    )
                    .clickable(
                        interactionSource = sendInteraction,
                        indication = null
                    ) {
                        val trimmed = inputText.trim()
                        if (trimmed.isNotEmpty() || pendingAttachments.isNotEmpty()) {
                            val toSend = pendingAttachments
                            pendingAttachments = emptyList()
                            showAttachMenu = false
                            inputText = ""
                            if (toSend.isNotEmpty()) {
                                onSendTextWithAttachments(trimmed, toSend)
                            } else {
                                onSendText(trimmed)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_send),
                    contentDescription = "Send text",
                    tint = com.venomai.free.ui.theme.VenomColors.onAccent(ClayColors.AccentCyan),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ClayTranscriptBubble(
    message: TranscriptMessage,
    assistantLabel: String,
    onCopy: () -> Unit
) {
    val isUser = message.role == TranscriptRole.USER
    val bubbleColor = if (isUser) ClayColors.UserBubbleSky else ClayColors.AssistantBubbleWhite
    val timeLabel = remember(message.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMs))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isUser) "YOU" else assistantLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (isUser) ClayColors.AccentBlue else ClayColors.TextMuted,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (message.isFinal) timeLabel else "LIVE...",
                style = MaterialTheme.typography.labelSmall,
                color = ClayColors.TextMuted
            )
            if (message.isFinal) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_copy),
                    contentDescription = "Copy text",
                    tint = ClayColors.TextMuted,
                    modifier = Modifier
                        .size(14.dp)
                        .clickable(onClick = onCopy)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .claySurface(color = bubbleColor, cornerRadius = 28.dp, depth = 8.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = ClayColors.TextDark
                )
                if (!message.searchQuery.isNullOrBlank()) {
                    val context = LocalContext.current
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(ClayColors.AccentBlue.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Searched: ${message.searchQuery}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ClayColors.AccentBlue,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (message.searchSources.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                message.searchSources.forEach { src ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color(0x1A0EA5E9))
                                            .clickable {
                                                runCatching {
                                                    context.startActivity(
                                                        android.content.Intent(
                                                            android.content.Intent.ACTION_VIEW,
                                                            android.net.Uri.parse(src.url)
                                                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    )
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = src.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ClayColors.AccentBlue,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClayToolChip(
    toolName: String,
    result: String,
    status: ToolChipStatus
) {
    val chipColor = when (status) {
        ToolChipStatus.RUNNING -> ClayColors.ChipRunningYellow
        ToolChipStatus.SUCCESS -> ClayColors.ChipSuccessGreen
        ToolChipStatus.ERROR -> ClayColors.ChipErrorPink
    }
    val iconTint = when (status) {
        ToolChipStatus.RUNNING -> Color(0xFFA16207)
        ToolChipStatus.SUCCESS -> Color(0xFF15803D)
        ToolChipStatus.ERROR -> Color(0xFFBE123C)
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .claySurface(color = chipColor, cornerRadius = 28.dp, depth = 6.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            when (status) {
                ToolChipStatus.RUNNING -> CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 2.dp,
                    color = iconTint
                )
                ToolChipStatus.SUCCESS -> Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = "Success",
                    tint = iconTint,
                    modifier = Modifier.size(15.dp)
                )
                ToolChipStatus.ERROR -> Icon(
                    painter = painterResource(id = R.drawable.ic_error),
                    contentDescription = "Failed",
                    tint = iconTint,
                    modifier = Modifier.size(15.dp)
                )
            }

            Text(
                text = "$toolName: $result",
                style = MaterialTheme.typography.labelLarge,
                color = ClayColors.TextDark,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun loadChatAttachmentFromUri(
    context: Context,
    uri: Uri,
    forceImage: Boolean
): ChatAttachment? = runCatching {
    val resolver = context.contentResolver
    val detectedMime = resolver.getType(uri).orEmpty().ifBlank {
        if (forceImage) "image/jpeg" else "application/octet-stream"
    }
    var displayName = if (forceImage) "image.jpg" else "file"
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) {
                cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
            }
        }
    }

    val isImage = forceImage || detectedMime.startsWith("image/", ignoreCase = true)
    if (isImage) {
        val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@runCatching null
        val maxDim = 1024
        val scale = minOf(1f, maxDim.toFloat() / maxOf(bmp.width, bmp.height).toFloat())
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * scale).toInt().coerceAtLeast(1),
                (bmp.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bmp
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
        if (scaled !== bmp) scaled.recycle()
        bmp.recycle()
        val jpegBytes = out.toByteArray()
        return@runCatching ChatAttachment(
            displayName = displayName,
            mimeType = "image/jpeg",
            base64Data = Base64.encodeToString(jpegBytes, Base64.NO_WRAP),
            isImage = true,
            sizeBytes = jpegBytes.size.toLong()
        )
    }

    val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
    if (rawBytes.isEmpty()) return@runCatching null

    val lowerName = displayName.lowercase()
    val isTextLike = detectedMime.startsWith("text/", ignoreCase = true) ||
        detectedMime.contains("json", ignoreCase = true) ||
        detectedMime.contains("xml", ignoreCase = true) ||
        detectedMime.contains("csv", ignoreCase = true) ||
        lowerName.endsWith(".txt") || lowerName.endsWith(".md") ||
        lowerName.endsWith(".json") || lowerName.endsWith(".csv") ||
        lowerName.endsWith(".kt") || lowerName.endsWith(".java") ||
        lowerName.endsWith(".py") || lowerName.endsWith(".js") ||
        lowerName.endsWith(".ts") || lowerName.endsWith(".html") ||
        lowerName.endsWith(".css") || lowerName.endsWith(".xml") ||
        lowerName.endsWith(".log") || lowerName.endsWith(".yaml") ||
        lowerName.endsWith(".yml") || lowerName.endsWith(".gradle")

    if (isTextLike) {
        val text = rawBytes.decodeToString().take(48_000)
        return@runCatching ChatAttachment(
            displayName = displayName,
            mimeType = detectedMime,
            extractedText = text,
            isImage = false,
            sizeBytes = rawBytes.size.toLong()
        )
    }

    // Binary documents (PDF, audio, etc.) up to 4 MB via Gemini inlineData
    if (rawBytes.size > 4 * 1024 * 1024) return@runCatching null
    val finalMime = if (lowerName.endsWith(".pdf")) "application/pdf" else detectedMime
    ChatAttachment(
        displayName = displayName,
        mimeType = finalMime,
        base64Data = Base64.encodeToString(rawBytes, Base64.NO_WRAP),
        isImage = false,
        sizeBytes = rawBytes.size.toLong()
    )
}.getOrNull()
