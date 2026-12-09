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
import androidx.compose.foundation.shape.RoundedCornerShape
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
    onRequestClearChat: () -> Unit,
    onStartMic: () -> Unit,
    onDismissError: () -> Unit,
    onCopiedFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var inputText by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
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

        // Clay Live Text Input Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 28.dp, depth = 7.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Ask Venom AI or send command...", color = ClayColors.TextMuted) },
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
                    .size(50.dp)
                    .claySurface(
                        color = ClayColors.AccentCyan,
                        cornerRadius = 28.dp,
                        depth = 8.dp,
                        isPressed = sendPressed
                    )
                    .clickable(
                        interactionSource = sendInteraction,
                        indication = null
                    ) {
                        val trimmed = inputText.trim()
                        if (trimmed.isNotEmpty()) {
                            onSendText(trimmed)
                            inputText = ""
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_send),
                    contentDescription = "Send text",
                    tint = ClayColors.TextDark,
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
