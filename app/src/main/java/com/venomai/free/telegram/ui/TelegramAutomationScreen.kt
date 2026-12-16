package com.venomai.free.telegram.ui

import com.venomai.free.R
import com.venomai.free.ui.components.VenomSectionHeroBanner
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.data.tools.VenomNotificationListenerService
import com.venomai.free.telegram.TelegramAutomationConfig
import com.venomai.free.telegram.TelegramAutomationEngine
import com.venomai.free.telegram.TelegramHybridNotificationBridge
import com.venomai.free.telegram.TelegramRuntimeUiState
import com.venomai.free.ui.screens.SectionScaffold

@Composable
fun TelegramAutomationScreen(
    state: TelegramRuntimeUiState,
    isPaidUnlocked: Boolean,
    onBack: () -> Unit,
    onOpenUpgradePlan: () -> Unit,
    onUpdateConfig: ((TelegramAutomationConfig) -> TelegramAutomationConfig) -> Unit,
    onSaveAndVerifyBotToken: (String) -> Unit,
    onClearBotToken: () -> Unit,
    onDiscoverChatsAndUpdates: () -> Unit,
    onAddManualChat: (chatId: String, alias: String) -> Unit,
    onDeleteSavedChat: (chatId: String) -> Unit,
    onSendTestMessage: (chatId: String, message: String) -> Unit
) {
    val context = LocalContext.current
    val notifAccessOn = remember { VenomNotificationListenerService.isNotificationAccessEnabled(context) }

    SectionScaffold(
        title = "Telegram Automation",
        subtitle = "Hybrid: Official Bot API + Telegram Notification Quick-Reply",
        onBack = onBack
    ) {
        VenomSectionHeroBanner(
            imageRes = R.drawable.bg_telegram_automation_hero_banner,
            badgeText = "✈️ HYBRID ENGINE",
            title = "Telegram Automation",
            subtitle = "Official Bot API + instant notification quick-reply bridge.",
            accentColor = Color(0xFF0EA5E9)
        )
        if (!isPaidUnlocked) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF10182B),
                border = BorderStroke(1.2.dp, Color(0xFFF59E0B).copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "🔒 PRO / MAX FEATURE",
                        color = Color(0xFFF59E0B),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Telegram Automation unlocks on PRO, MAX, and Admin plans.",
                        color = Color(0xFFF8FAFC),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Send silent Telegram messages, PDFs & photos via Official Bot API, discover groups/channels, and quick-reply to personal Telegram notifications hands-free with Gemini Live.",
                        color = Color(0xFF94A3B8),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = onOpenUpgradePlan,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B))
                    ) {
                        Text("Upgrade to PRO / MAX", color = Color(0xFF0B1120), fontWeight = FontWeight.Bold)
                    }
                }
            }
            return@SectionScaffold
        }

        val cfg = state.config
        var tokenInput by remember { mutableStateOf("") }
        var showGuide by remember { mutableStateOf(!state.hasBotToken) }
        var showAddChatDialog by remember { mutableStateOf(false) }
        var quickTestChatId by remember { mutableStateOf<String?>(null) }

        // 1. Status & Controls Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0E1629),
            border = BorderStroke(1.dp, Color(0xFF1F3354)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "AUTOMATION CONTROLS",
                    color = Color(0xFF38BDF8),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                TgToggleRow(
                    title = "Enable Telegram Automation",
                    subtitle = if (cfg.botUsername.isNotBlank()) "Connected bot: @${cfg.botUsername}" else "Master ON/OFF switch for Telegram voice & chat tools",
                    checked = cfg.enabled,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(enabled = v) } }
                )
                TgToggleRow(
                    title = "Official Bot API Mode",
                    subtitle = "100% silent send/read for Bot chats, Groups & Admin Channels",
                    checked = cfg.botApiEnabled,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(botApiEnabled = v) } }
                )
                TgToggleRow(
                    title = "Hybrid Notification Quick-Reply",
                    subtitle = if (notifAccessOn) "Notification Access ON — personal Telegram DMs ready" else "Notification Access OFF — tap below to enable",
                    checked = cfg.hybridNotificationEnabled,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(hybridNotificationEnabled = v) } }
                )
                TgToggleRow(
                    title = "Confirm Before Sending",
                    subtitle = "OFF = instant send for saved chats; ON = ask before sending",
                    checked = cfg.confirmBeforeSend,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(confirmBeforeSend = v) } }
                )

                if (!notifAccessOn) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.6f))
                    ) {
                        Text("Enable Notification Access (For Personal DMs)", color = Color(0xFF38BDF8), fontSize = 11.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. Built-In BotFather Setup Guide Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0E1629),
            border = BorderStroke(1.dp, Color(0xFF28456E)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showGuide = !showGuide },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "📖 BOTFATHER TOKEN SETUP GUIDE",
                        color = Color(0xFF38BDF8),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (showGuide) "Hide ▴" else "Show ▾",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                }

                if (showGuide) {
                    Spacer(modifier = Modifier.height(10.dp))
                    TelegramAutomationEngine.BOTFATHER_SETUP_STEPS.forEach { step ->
                        Text(
                            text = step,
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/BotFather"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2AABEE))
                    ) {
                        Text("Open @BotFather in Telegram", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3. Encrypted Bot Token Vault Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0E1629),
            border = BorderStroke(1.dp, Color(0xFF1F3354)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "ENCRYPTED BOT TOKEN VAULT (AES-256)",
                    color = Color(0xFF34D399),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                if (state.hasBotToken) {
                    Text(
                        text = "Saved Token: ${state.maskedTokenPreview}" +
                            if (cfg.botUsername.isNotBlank()) "  •  @${cfg.botUsername}" else "",
                        color = Color(0xFF34D399),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    label = { Text(if (state.hasBotToken) "Replace Bot Token (optional)" else "Paste BotFather Token (123456:AAH...)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (tokenInput.isNotBlank()) {
                                onSaveAndVerifyBotToken(tokenInput.trim())
                                tokenInput = ""
                            } else if (state.hasBotToken) {
                                onDiscoverChatsAndUpdates()
                            }
                        },
                        enabled = !state.isBusy && (tokenInput.isNotBlank() || state.hasBotToken),
                        shape = CircleShape
                    ) {
                        Text(
                            text = if (state.isBusy) "Working..." else if (tokenInput.isNotBlank()) "Save & Verify Bot" else "Discover Chats",
                            fontSize = 12.sp
                        )
                    }
                    if (state.hasBotToken) {
                        OutlinedButton(
                            onClick = onClearBotToken,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, Color(0xFFF43F5E).copy(alpha = 0.6f))
                        ) {
                            Text("Remove", color = Color(0xFFF43F5E), fontSize = 12.sp)
                        }
                    }
                }
                if (state.statusMessage.isNotBlank()) {
                    Text(
                        text = state.statusMessage,
                        color = Color(0xFF38BDF8),
                        fontSize = 12.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 4. Saved Chats, Groups & Channels Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0E1629),
            border = BorderStroke(1.dp, Color(0xFF1F3354)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SAVED CHATS & CHANNELS (${cfg.savedChats.size})",
                        color = Color(0xFF38BDF8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { showAddChatDialog = true }) {
                        Text("+ Add Chat ID", color = Color(0xFF38BDF8), fontSize = 12.sp)
                    }
                }
                if (cfg.savedChats.isEmpty()) {
                    Text(
                        text = "No chats saved yet. Send /start to your bot in Telegram and tap 'Discover Chats', or add a Chat ID manually.",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )
                } else {
                    cfg.savedChats.forEach { chat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF141F38))
                                .border(1.dp, Color(0xFF233559), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = chat.alias,
                                    color = Color(0xFFF8FAFC),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${chat.chatType} • ID: ${chat.chatId}",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp
                                )
                            }
                            TextButton(onClick = { quickTestChatId = chat.chatId }) {
                                Text("Test", color = Color(0xFF34D399), fontSize = 11.sp)
                            }
                            TextButton(onClick = { onDeleteSavedChat(chat.chatId) }) {
                                Text("Delete", color = Color(0xFFF43F5E), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 5. Hybrid Live Notifications Preview
        val liveNotifs = remember(state.recentUpdates) {
            TelegramHybridNotificationBridge.getRecentNotifications(5)
        }
        if (liveNotifs.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF0E1629),
                border = BorderStroke(1.dp, Color(0xFF1F3354)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "RECENT TELEGRAM APP NOTIFICATIONS (${liveNotifs.size})",
                        color = Color(0xFFA855F7),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    liveNotifs.forEach { n ->
                        Text(
                            text = "• ${n.sender}: ${n.text}" + if (n.replyAction != null) " [Quick-Reply Ready]" else "",
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 5.dp)
                        )
                    }
                }
            }
        }

        if (showAddChatDialog) {
            var chatIdInput by remember { mutableStateOf("") }
            var aliasInput by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showAddChatDialog = false },
                containerColor = Color(0xFF0E1629),
                title = { Text("Add Telegram Chat / Channel", color = Color(0xFFF8FAFC), fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = aliasInput,
                            onValueChange = { aliasInput = it },
                            label = { Text("Alias Name (e.g. Dev Group, Mera Channel)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = chatIdInput,
                            onValueChange = { chatIdInput = it },
                            label = { Text("Chat ID or @channel_username") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (chatIdInput.isNotBlank() && aliasInput.isNotBlank()) {
                                onAddManualChat(chatIdInput.trim(), aliasInput.trim())
                                showAddChatDialog = false
                            }
                        },
                        enabled = chatIdInput.isNotBlank() && aliasInput.isNotBlank()
                    ) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { showAddChatDialog = false }) { Text("Cancel") }
                }
            )
        }

        quickTestChatId?.let { targetId ->
            var testMsg by remember { mutableStateOf("Hello from Venom AI Telegram Automation!") }
            AlertDialog(
                onDismissRequest = { quickTestChatId = null },
                containerColor = Color(0xFF0E1629),
                title = { Text("Send Test Message", color = Color(0xFFF8FAFC), fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = testMsg,
                        onValueChange = { testMsg = it },
                        label = { Text("Message") },
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onSendTestMessage(targetId, testMsg)
                            quickTestChatId = null
                        },
                        enabled = testMsg.isNotBlank()
                    ) { Text("Send Now") }
                },
                dismissButton = {
                    TextButton(onClick = { quickTestChatId = null }) { Text("Cancel") }
                }
            )
        }
    }
}

@Composable
private fun TgToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = Color(0xFFF8FAFC), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(text = subtitle, color = Color(0xFF94A3B8), fontSize = 11.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
