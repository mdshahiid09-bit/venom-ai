package com.venomai.free.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.data.model.ToolChipStatus
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.EmptyStateGlassCard
import com.venomai.free.ui.components.ErrorGlassBanner
import com.venomai.free.ui.components.GlassIconButton
import com.venomai.free.ui.theme.VenomColors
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
    val assistantTitle = uiState.settings.assistantName.trim().ifEmpty { "Venom Ai" }.uppercase()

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
            .padding(top = 12.dp, bottom = 104.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            GlassIconButton(
                iconRes = R.drawable.ic_menu,
                contentDescription = "Open Menu",
                onClick = onOpenMenu,
                tint = VenomColors.CyanAccent,
                size = 42.dp
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Live Transcript",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = uiState.settings.modelId,
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.CyanAccent
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (uiState.transcripts.isNotEmpty()) {
                    GlassIconButton(
                        iconRes = R.drawable.ic_trash,
                        contentDescription = "Clear Transcript",
                        onClick = onRequestClearChat,
                        tint = VenomColors.CrimsonAccent,
                        size = 42.dp
                    )
                }
                GlassIconButton(
                    iconRes = R.drawable.ic_settings,
                    contentDescription = "Open Settings",
                    onClick = onOpenSettings,
                    tint = VenomColors.TextPrimary,
                    size = 42.dp
                )
            }
        }

        if (uiState.errorBanner != null) {
            Spacer(modifier = Modifier.height(10.dp))
            ErrorGlassBanner(message = uiState.errorBanner, onDismiss = onDismissError)
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!hasAnyContent) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateGlassCard(
                    iconRes = R.drawable.ic_waveform,
                    title = "No Live Transcript Yet",
                    subtitle = "Tap the center mic button to start talking. All real-time conversation bubbles and tool execution chips appear here.",
                    actionLabel = "Start Live Voice",
                    onAction = onStartMic
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 6.dp)
            ) {
                items(uiState.transcripts, key = { it.id }) { msg ->
                    AnimatedVisibility(visible = true, enter = fadeIn(tween(240))) {
                        if (msg.role == TranscriptRole.TOOL) {
                            ChatToolChip(
                                toolName = msg.toolName ?: "tool",
                                result = msg.text,
                                status = msg.toolStatus ?: ToolChipStatus.SUCCESS
                            )
                        } else {
                            TranscriptBubble(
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
                        TranscriptBubble(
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
                        TranscriptBubble(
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Send live text...", color = VenomColors.TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary,
                    focusedContainerColor = Color(0x20FFFFFF),
                    unfocusedContainerColor = Color(0x14FFFFFF)
                )
            )

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(VenomColors.CyanAccent, VenomColors.VioletAccent)))
                    .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                    .clickable {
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
                    contentDescription = "Send text message",
                    tint = Color(0xFF041318),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun TranscriptBubble(
    message: TranscriptMessage,
    assistantLabel: String,
    onCopy: () -> Unit
) {
    val isUser = message.role == TranscriptRole.USER
    val accent = if (isUser) VenomColors.CyanAccent else VenomColors.VioletAccent
    val timeLabel = remember(message.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMs))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isUser) "YOU" else assistantLabel,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (message.isFinal) timeLabel else "LIVE...",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextMuted
            )
            if (message.isFinal) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_copy),
                    contentDescription = "Copy text",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier
                        .size(14.dp)
                        .clickable(onClick = onCopy)
                )
            }
        }

        val bubbleShape = RoundedCornerShape(
            topStart = 18.dp,
            topEnd = 18.dp,
            bottomStart = if (isUser) 18.dp else 6.dp,
            bottomEnd = if (isUser) 6.dp else 18.dp
        )

        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(bubbleShape)
                .background(if (isUser) Color(0x1435E0FF) else Color(0x1FFFFFFF))
                .border(
                    width = 1.dp,
                    color = if (isUser) VenomColors.CyanAccent.copy(alpha = 0.72f) else VenomColors.GlassBorderSubtle,
                    shape = bubbleShape
                )
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = VenomColors.TextPrimary
            )
        }
    }
}

@Composable
private fun ChatToolChip(
    toolName: String,
    result: String,
    status: ToolChipStatus
) {
    val accent = when (status) {
        ToolChipStatus.RUNNING -> VenomColors.CyanAccent
        ToolChipStatus.SUCCESS -> VenomColors.EmeraldAccent
        ToolChipStatus.ERROR -> VenomColors.CrimsonAccent
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f))
                .border(1.dp, accent.copy(alpha = 0.55f), CircleShape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            when (status) {
                ToolChipStatus.RUNNING -> CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 1.8.dp,
                    color = VenomColors.CyanAccent
                )
                ToolChipStatus.SUCCESS -> Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = "Success",
                    tint = VenomColors.EmeraldAccent,
                    modifier = Modifier.size(14.dp)
                )
                ToolChipStatus.ERROR -> Icon(
                    painter = painterResource(id = R.drawable.ic_error),
                    contentDescription = "Failed",
                    tint = VenomColors.CrimsonAccent,
                    modifier = Modifier.size(14.dp)
                )
            }

            Text(
                text = "$toolName: $result",
                style = MaterialTheme.typography.labelLarge,
                color = VenomColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
