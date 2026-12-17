package com.venomai.free.youtube.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.ui.theme.VenomColors
import com.venomai.free.youtube.TrackedYouTubeChannel
import com.venomai.free.youtube.YouTubeAutomationEngine
import com.venomai.free.youtube.YouTubeAutomationState
import com.venomai.free.youtube.YouTubeCommentItem
import com.venomai.free.youtube.YouTubeVideoSummary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YouTubeAutomationScreen(
    state: YouTubeAutomationState,
    isPaidUnlocked: Boolean,
    onBack: () -> Unit,
    onOpenUpgradePlan: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onSaveOAuthToken: (String) -> Unit,
    onClearOAuthToken: () -> Unit,
    onToggleAutoMonitor: (Boolean, Int) -> Unit,
    onAddChannel: (handleOrId: String, isOwn: Boolean) -> Unit,
    onSetOwnChannel: (channelId: String) -> Unit = {},
    onRemoveChannel: (channelId: String) -> Unit,
    onSyncAllChannels: () -> Unit,
    onLoadVideoComments: (videoId: String, videoTitle: String) -> Unit,
    onUpdateCommentDraft: (commentId: String, draft: String, selected: Boolean) -> Unit,
    onPostSingleCommentReply: (commentId: String, replyText: String) -> Unit,
    onPostBatchCommentReplies: () -> Unit,
    onUpdateVideoMetadata: (videoId: String, title: String, description: String, tagsCsv: String) -> Unit
) {
    val context = LocalContext.current
    var apiKeyDraft by remember { mutableStateOf("") }
    var oauthDraft by remember { mutableStateOf("") }
    var handleDraft by remember { mutableStateOf("") }
    var isOwnChannelToggle by remember { mutableStateOf(false) }

    var pendingReplyConfirm by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showBatchReplyConfirm by remember { mutableStateOf(false) }
    var editingVideo by remember { mutableStateOf<YouTubeVideoSummary?>(null) }

    val obsidianBg = Brush.verticalGradient(
        listOf(Color(0xFF040712), Color(0xFF091026), Color(0xFF050815))
    )
    val cardColor = Color(0xCC0D1429)
    val borderColor = Color(0xFF00E5FF).copy(alpha = 0.35f)
    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color(0xFFF8FAFC),
        unfocusedTextColor = Color(0xFFF8FAFC),
        focusedBorderColor = Color(0xFF00E5FF),
        unfocusedBorderColor = Color(0xFF334155),
        cursorColor = Color(0xFF00E5FF)
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(obsidianBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                            tint = Color(0xFFF8FAFC)
                        )
                    }
                    Column {
                        Text(
                            text = "YouTube Automation",
                            color = Color(0xFFF8FAFC),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Data API v3 Monitor, Comments & SEO",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp
                        )
                    }
                }
                if (state.isBusy) {
                    CircularProgressIndicator(
                        color = VenomColors.CyanAccent,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Paid Gate Card
            if (!isPaidUnlocked) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = cardColor,
                    border = BorderStroke(1.2.dp, VenomColors.AmberAccent.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "PRO & MAX Exclusive Feature",
                            color = VenomColors.AmberAccent,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Unlock real YouTube Data API v3 channel monitoring, competitor @handle watchlist, viral spike alerts, comment AI replies, and live video SEO editing with PRO or MAX.",
                            color = Color(0xFFCBD5E1),
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp
                        )
                        Button(
                            onClick = onOpenUpgradePlan,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                        ) {
                            Text("Upgrade to PRO / MAX", color = Color(0xFF040712), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                return@Column
            }

            if (state.statusMessage.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0x2600E5FF),
                    border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.statusMessage,
                        color = Color(0xFFE0F2FE),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            // 1. API Key, OAuth & Auto-Monitor Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = cardColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "YouTube API Connection",
                            color = Color(0xFFF8FAFC),
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Quota ~${state.config.dailyQuotaEstimate}/10000",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.5.sp
                        )
                    }

                    if (state.hasApiKey) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "API Key Active: ${state.apiKeyMasked}",
                                color = VenomColors.EmeraldAccent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            TextButton(onClick = onClearApiKey) {
                                Text("Remove", color = VenomColors.CrimsonAccent, fontSize = 12.sp)
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = apiKeyDraft,
                            onValueChange = { apiKeyDraft = it },
                            label = { Text("YouTube Data API v3 Key", color = Color(0xFF94A3B8)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            colors = textFieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    if (apiKeyDraft.isNotBlank()) {
                                        onSaveApiKey(apiKeyDraft)
                                        apiKeyDraft = ""
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                            ) {
                                Text("Save API Key", color = Color(0xFF040712), fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://console.cloud.google.com/apis/library/youtube.googleapis.com"))
                                        )
                                    }
                                },
                                border = BorderStroke(1.dp, Color(0xFF475569))
                            ) {
                                Text("Get Key", color = Color(0xFFE2E8F0))
                            }
                        }
                    }

                    // Optional OAuth Access Token for Write Actions (Comment Replies & SEO Edit)
                    if (state.hasOAuthToken) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "OAuth Write Access: Connected",
                                color = VenomColors.CyanAccent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            TextButton(onClick = onClearOAuthToken) {
                                Text("Disconnect", color = VenomColors.CrimsonAccent, fontSize = 12.sp)
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = oauthDraft,
                            onValueChange = { oauthDraft = it },
                            label = { Text("OAuth Bearer Token (Optional for Reply/SEO)", color = Color(0xFF94A3B8)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            colors = textFieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                if (oauthDraft.isNotBlank()) {
                                    onSaveOAuthToken(oauthDraft)
                                    oauthDraft = ""
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, VenomColors.VioletAccent.copy(alpha = 0.65f))
                        ) {
                            Text("Save OAuth Token", color = Color(0xFFD8B4FE), fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // Background Auto-Monitor Toggle + Interval Chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Background Channel Monitor",
                                color = Color(0xFFF1F5F9),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Checks uploads & viral spikes automatically",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.5.sp
                            )
                        }
                        Switch(
                            checked = state.config.autoMonitorEnabled,
                            onCheckedChange = { checked ->
                                onToggleAutoMonitor(checked, state.config.monitorIntervalMinutes)
                            }
                        )
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 60).forEach { mins ->
                            FilterChip(
                                selected = state.config.monitorIntervalMinutes == mins,
                                onClick = { onToggleAutoMonitor(state.config.autoMonitorEnabled, mins) },
                                label = { Text("${mins}m", fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = VenomColors.CyanAccent.copy(alpha = 0.22f),
                                    selectedLabelColor = VenomColors.CyanAccent
                                )
                            )
                        }
                    }

                    Button(
                        onClick = onSyncAllChannels,
                        enabled = state.hasApiKey && !state.isBusy && state.trackedChannels.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6366F1))
                    ) {
                        Text("Sync All Tracked Channels Now", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 2. Watchlist & Tracked Channels Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = cardColor,
                border = BorderStroke(1.dp, Color(0xFF334155)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Channel Watchlist (${state.trackedChannels.size}/${YouTubeAutomationEngine.MAX_WATCHLIST_CHANNELS})",
                        color = Color(0xFFF8FAFC),
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextField(
                        value = handleDraft,
                        onValueChange = { handleDraft = it },
                        label = { Text("Enter @handle or YouTube Channel URL", color = Color(0xFF94A3B8)) },
                        singleLine = true,
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = isOwnChannelToggle,
                                onCheckedChange = { isOwnChannelToggle = it }
                            )
                            Text("Mark as My Own Channel", color = Color(0xFFCBD5E1), fontSize = 12.5.sp)
                        }
                        Button(
                            onClick = {
                                if (handleDraft.isNotBlank()) {
                                    onAddChannel(handleDraft, isOwnChannelToggle)
                                    handleDraft = ""
                                }
                            },
                            enabled = state.hasApiKey && !state.isBusy && state.trackedChannels.size < YouTubeAutomationEngine.MAX_WATCHLIST_CHANNELS,
                            colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                        ) {
                            Text("Track", color = Color(0xFF040712), fontWeight = FontWeight.Bold)
                        }
                    }

                    state.trackedChannels.forEach { ch ->
                        TrackedChannelRow(
                            channel = ch,
                            onSetOwn = { onSetOwnChannel(ch.channelId) },
                            onLoadComments = { vid -> onLoadVideoComments(vid.videoId, vid.title) },
                            onEditSeo = { vid -> editingVideo = vid },
                            onRemove = { onRemoveChannel(ch.channelId) }
                        )
                    }
                }
            }

            // 3. Comments & Batch Review Queue Card
            if (state.recentComments.isNotEmpty()) {
                val selectedCount = state.recentComments.count { it.selectedForBatch && it.draftReply.isNotBlank() && !it.replied }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = cardColor,
                    border = BorderStroke(1.dp, VenomColors.VioletAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Comments Queue (${state.recentComments.size})",
                                color = Color(0xFFF8FAFC),
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (selectedCount > 0) {
                                Button(
                                    onClick = { showBatchReplyConfirm = true },
                                    enabled = state.hasOAuthToken && !state.isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent)
                                ) {
                                    Text("Post Selected ($selectedCount)", color = Color(0xFF040712), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        state.recentComments.forEach { item ->
                            CommentQueueCard(
                                item = item,
                                canPost = state.hasOAuthToken && !state.isBusy,
                                onUpdateDraft = { draft, sel -> onUpdateCommentDraft(item.commentId, draft, sel) },
                                onRequestPost = { reply -> pendingReplyConfirm = item.commentId to reply }
                            )
                        }
                    }
                }
            }

            // 4. Monitor Alerts Log Card
            if (state.monitorEvents.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = cardColor,
                    border = BorderStroke(1.dp, Color(0xFF334155)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Monitor Alerts (${state.monitorEvents.size})",
                            color = Color(0xFFF8FAFC),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        state.monitorEvents.take(10).forEach { evt ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF0B1224),
                                border = BorderStroke(1.dp, Color(0xFF1E293B)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = evt.videoId.isNotBlank()) {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${evt.videoId}"))
                                            )
                                        }
                                    }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "${evt.eventType} • ${evt.channelTitle}",
                                        color = VenomColors.CyanAccent,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = evt.message,
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Single Reply Confirmation Dialog
    pendingReplyConfirm?.let { (commentId, replyText) ->
        AlertDialog(
            onDismissRequest = { pendingReplyConfirm = null },
            containerColor = Color(0xFF141C30),
            shape = RoundedCornerShape(22.dp),
            title = { Text("Confirm YouTube Reply", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Post this reply publicly on YouTube?\n\n$replyText",
                    color = Color(0xFFF1F5FF),
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onPostSingleCommentReply(commentId, replyText)
                        pendingReplyConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                ) {
                    Text("Approve & Post", color = Color(0xFF040712), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingReplyConfirm = null }) {
                    Text("Cancel", color = Color(0xFFF1F5FF))
                }
            }
        )
    }

    // Batch Reply Confirmation Dialog
    if (showBatchReplyConfirm) {
        val count = state.recentComments.count { it.selectedForBatch && it.draftReply.isNotBlank() && !it.replied }
        AlertDialog(
            onDismissRequest = { showBatchReplyConfirm = false },
            containerColor = Color(0xFF141C30),
            shape = RoundedCornerShape(22.dp),
            title = { Text("Post $count Selected Replies?", color = VenomColors.EmeraldAccent, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "All $count approved replies will be posted live to YouTube.",
                    color = Color(0xFFF1F5FF),
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBatchReplyConfirm = false
                        onPostBatchCommentReplies()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent)
                ) {
                    Text("Confirm Batch Post", color = Color(0xFF040712), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showBatchReplyConfirm = false }) {
                    Text("Cancel", color = Color(0xFFF1F5FF))
                }
            }
        )
    }

    // Video SEO Metadata Editor Dialog
    editingVideo?.let { vid ->
        var titleDraft by remember(vid.videoId) { mutableStateOf(vid.title) }
        var descDraft by remember(vid.videoId) { mutableStateOf(vid.description) }
        var tagsDraft by remember(vid.videoId) { mutableStateOf(vid.tags.joinToString(", ")) }

        AlertDialog(
            onDismissRequest = { editingVideo = null },
            containerColor = Color(0xFF141C30),
            shape = RoundedCornerShape(22.dp),
            title = { Text("Edit Video SEO Metadata", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = titleDraft,
                        onValueChange = { titleDraft = it },
                        label = { Text("Title", color = Color(0xFF94A3B8)) },
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = descDraft,
                        onValueChange = { descDraft = it },
                        label = { Text("Description", color = Color(0xFF94A3B8)) },
                        minLines = 3,
                        maxLines = 5,
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tagsDraft,
                        onValueChange = { tagsDraft = it },
                        label = { Text("Tags (comma separated)", color = Color(0xFF94A3B8)) },
                        colors = textFieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateVideoMetadata(vid.videoId, titleDraft, descDraft, tagsDraft)
                        editingVideo = null
                    },
                    enabled = state.hasOAuthToken && titleDraft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                ) {
                    Text("Update Live", color = Color(0xFF040712), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { editingVideo = null }) {
                    Text("Cancel", color = Color(0xFFF1F5FF))
                }
            }
        )
    }
}

@Composable
private fun TrackedChannelRow(
    channel: TrackedYouTubeChannel,
    onSetOwn: () -> Unit,
    onLoadComments: (YouTubeVideoSummary) -> Unit,
    onEditSeo: (YouTubeVideoSummary) -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0B1224),
        border = BorderStroke(
            1.dp,
            if (channel.isOwnChannel) VenomColors.CyanAccent.copy(alpha = 0.55f) else Color(0xFF1E293B)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel.title.ifBlank { channel.handle },
                        color = Color(0xFFF8FAFC),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${channel.handle}${if (channel.isOwnChannel) " • My Channel" else " • Watchlist"}",
                        color = if (channel.isOwnChannel) VenomColors.CyanAccent else Color(0xFF94A3B8),
                        fontSize = 11.5.sp
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (channel.isOwnChannel) {
                        Text(
                            text = "OWN",
                            color = VenomColors.CyanAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    } else {
                        TextButton(onClick = onSetOwn) {
                            Text("Set Own", color = VenomColors.CyanAccent, fontSize = 11.5.sp)
                        }
                    }
                    TextButton(onClick = onRemove) {
                        Text("Remove", color = VenomColors.CrimsonAccent, fontSize = 11.5.sp)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Subs: ${YouTubeAutomationEngine.formatCompactNumber(channel.subscriberCount)}",
                    color = Color(0xFFE2E8F0),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Views: ${YouTubeAutomationEngine.formatCompactNumber(channel.viewCount)}",
                    color = Color(0xFFE2E8F0),
                    fontSize = 12.sp
                )
                Text(
                    text = "Videos: ${channel.videoCount}",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp
                )
            }

            val latest = channel.recentVideos.firstOrNull()
            if (latest != null) {
                Text(
                    text = "Latest: ${latest.title} (${YouTubeAutomationEngine.formatCompactNumber(latest.viewCount)} views)",
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onLoadComments(latest) },
                        border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.5f))
                    ) {
                        Text("Load Comments", color = VenomColors.CyanAccent, fontSize = 11.5.sp)
                    }
                    if (channel.isOwnChannel) {
                        OutlinedButton(
                            onClick = { onEditSeo(latest) },
                            border = BorderStroke(1.dp, VenomColors.VioletAccent.copy(alpha = 0.5f))
                        ) {
                            Text("Edit SEO", color = Color(0xFFD8B4FE), fontSize = 11.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentQueueCard(
    item: YouTubeCommentItem,
    canPost: Boolean,
    onUpdateDraft: (String, Boolean) -> Unit,
    onRequestPost: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0B1224),
        border = BorderStroke(1.dp, Color(0xFF1E293B)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.authorName.ifBlank { "Viewer" },
                    color = VenomColors.CyanAccent,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
                if (item.replied) {
                    Text("Replied", color = VenomColors.EmeraldAccent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                } else {
                    Checkbox(
                        checked = item.selectedForBatch,
                        onCheckedChange = { checked -> onUpdateDraft(item.draftReply, checked) }
                    )
                }
            }
            Text(
                text = item.text,
                color = Color(0xFFE2E8F0),
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            if (!item.replied) {
                OutlinedTextField(
                    value = item.draftReply,
                    onValueChange = { onUpdateDraft(it, item.selectedForBatch) },
                    label = { Text("Reply draft", color = Color(0xFF94A3B8)) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color(0xFFF8FAFC),
                        unfocusedTextColor = Color(0xFFF8FAFC),
                        focusedBorderColor = Color(0xFF00E5FF),
                        unfocusedBorderColor = Color(0xFF334155)
                    )
                )
                Button(
                    onClick = { onRequestPost(item.draftReply) },
                    enabled = canPost && item.draftReply.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                ) {
                    Text("Post Reply", color = Color(0xFF040712), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
