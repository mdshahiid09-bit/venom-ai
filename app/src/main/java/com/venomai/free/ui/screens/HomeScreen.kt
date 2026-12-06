package com.venomai.free.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.ToolChipStatus
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.ErrorGlassBanner
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.VenomOrb
import com.venomai.free.ui.theme.VenomColors
import com.venomai.free.ui.theme.VenomDimens

@Composable
fun HomeScreen(
    uiState: VenomUiState,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onOrbTap: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val orbDp = (screenWidthDp * 0.58f).coerceIn(185f, 255f).dp
    val listState = rememberLazyListState()

    val assistantTitle = uiState.settings.assistantName.trim().ifEmpty { "Jarvis" }.uppercase()
    val statusColor = when (uiState.connectionState) {
        LiveConnectionState.LISTENING -> VenomColors.CyanAccent
        LiveConnectionState.THINKING, LiveConnectionState.CONNECTING -> VenomColors.VioletAccent
        LiveConnectionState.SPEAKING -> VenomColors.EmeraldAccent
        LiveConnectionState.ERROR -> VenomColors.CrimsonAccent
        LiveConnectionState.IDLE -> VenomColors.TextSecondary
    }

    LaunchedEffect(uiState.transcripts.size, uiState.liveInputPreview, uiState.liveOutputPreview) {
        val total = uiState.transcripts.size +
            (if (uiState.liveInputPreview.isNotBlank()) 1 else 0) +
            (if (uiState.liveOutputPreview.isNotBlank()) 1 else 0)
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = VenomDimens.ScreenHorizontalPadding)
            .padding(top = 10.dp, bottom = 106.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Slim HUD Header: Left = Menu + wide-spaced JARVIS & status line | Right = Circular Settings Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(VenomColors.GlassFill)
                        .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                        .clickable(onClick = onOpenMenu),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_menu),
                        contentDescription = "Modules Menu",
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Column {
                    Text(
                        text = assistantTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = VenomColors.TextPrimary,
                        letterSpacing = 5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = uiState.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(VenomColors.GlassFill)
                    .border(1.dp, VenomColors.GlassBorder, CircleShape)
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_settings),
                    contentDescription = "Settings",
                    tint = VenomColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = uiState.errorBanner != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            uiState.errorBanner?.let { err ->
                Column {
                    Spacer(modifier = Modifier.height(10.dp))
                    ErrorGlassBanner(
                        message = err,
                        onDismiss = onDismissError,
                        actionLabel = if (!uiState.settings.hasApiKey) "Configure Key" else null,
                        onAction = if (!uiState.settings.hasApiKey) onOpenSettings else null
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Center Large Reactive HUD Orb (~60% screen width)
        VenomOrb(
            connectionState = uiState.connectionState,
            inputAmplitude = uiState.inputAmplitude,
            outputAmplitude = uiState.outputAmplitude,
            onTap = onOrbTap,
            orbSize = orbDp
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (!uiState.settings.hasApiKey) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                borderAccent = VenomColors.AmberAccent.copy(alpha = 0.65f),
                padding = 12.dp,
                onClick = onOpenSettings
            ) {
                Text(
                    text = "Gemini API Key Required",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.AmberAccent
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Tap to open Settings and configure your free Google AI Studio key.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Live Chat + Tool Chips directly below Orb
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 6.dp)
        ) {
            items(uiState.transcripts, key = { it.id }) { msg ->
                AnimatedVisibility(visible = true, enter = fadeIn(tween(260))) {
                    HudChatItem(
                        message = msg,
                        assistantLabel = assistantTitle
                    )
                }
            }

            if (uiState.liveInputPreview.isNotBlank()) {
                item(key = "live_in") {
                    HudChatBubble(
                        label = "YOU • LIVE",
                        text = uiState.liveInputPreview,
                        isUser = true
                    )
                }
            }

            if (uiState.liveOutputPreview.isNotBlank()) {
                item(key = "live_out") {
                    HudChatBubble(
                        label = "$assistantTitle • LIVE",
                        text = uiState.liveOutputPreview,
                        isUser = false
                    )
                }
            }
        }
    }
}

@Composable
private fun HudChatItem(
    message: TranscriptMessage,
    assistantLabel: String
) {
    when (message.role) {
        TranscriptRole.TOOL -> HudToolChip(
            toolName = message.toolName ?: "tool",
            result = message.text,
            status = message.toolStatus ?: ToolChipStatus.SUCCESS
        )
        TranscriptRole.USER -> HudChatBubble(
            label = "YOU",
            text = message.text,
            isUser = true
        )
        TranscriptRole.VENOM -> HudChatBubble(
            label = assistantLabel,
            text = message.text,
            isUser = false
        )
    }
}

@Composable
private fun HudChatBubble(
    label: String,
    text: String,
    isUser: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isUser) VenomColors.CyanAccent else VenomColors.VioletAccent,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (isUser) 18.dp else 6.dp,
                        bottomEnd = if (isUser) 6.dp else 18.dp
                    )
                )
                .background(if (isUser) Color(0x1235E0FF) else Color(0x1EFFFFFF))
                .border(
                    width = 1.dp,
                    color = if (isUser) VenomColors.CyanAccent.copy(alpha = 0.72f) else VenomColors.GlassBorderSubtle,
                    shape = RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (isUser) 18.dp else 6.dp,
                        bottomEnd = if (isUser) 6.dp else 18.dp
                    )
                )
                .padding(horizontal = 13.dp, vertical = 10.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = VenomColors.TextPrimary
            )
        }
    }
}

@Composable
private fun HudToolChip(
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
                ToolChipStatus.RUNNING -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 1.8.dp,
                        color = VenomColors.CyanAccent
                    )
                }
                ToolChipStatus.SUCCESS -> {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_check),
                        contentDescription = "Success",
                        tint = VenomColors.EmeraldAccent,
                        modifier = Modifier.size(14.dp)
                    )
                }
                ToolChipStatus.ERROR -> {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_error),
                        contentDescription = "Failed",
                        tint = VenomColors.CrimsonAccent,
                        modifier = Modifier.size(14.dp)
                    )
                }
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
