package com.venomai.free.whatsapp.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import com.venomai.free.whatsapp.WhatsAppAccount
import com.venomai.free.whatsapp.WhatsAppAntiBanHealth
import com.venomai.free.whatsapp.WhatsAppAutomationController
import com.venomai.free.whatsapp.WhatsAppLogEntry
import com.venomai.free.whatsapp.WhatsAppPairingSession

@Composable
fun WhatsAppAutomationScreen(
    planTierName: String,
    onBack: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val controller = remember { WhatsAppAutomationController(context) }
    val state by controller.state.collectAsState()

    DisposableEffect(controller) {
        onDispose { controller.close() }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Accounts & Pairing, 1 = Live Logs & Health
    var showBridgeConfig by remember { mutableStateOf(!state.isBridgeVerified) }
    var bridgeUrlInput by remember(state.config.bridgeBaseUrl) { mutableStateOf(state.config.bridgeBaseUrl) }
    var bridgeTokenInput by remember(state.config.bridgeAuthToken) { mutableStateOf(state.config.bridgeAuthToken) }
    var showTokenPlain by remember { mutableStateOf(false) }

    var accountLabelInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }

    var testSendTargetAccount by remember { mutableStateOf<WhatsAppAccount?>(null) }
    var testSendPhone by remember { mutableStateOf("") }
    var testSendMessage by remember { mutableStateOf("Hello from Venom AI WhatsApp Automation!") }

    val planQuotaText = when (planTierName.uppercase()) {
        "MAX" -> "MAX Plan: Unlimited WhatsApp Accounts"
        "PRO" -> "PRO Plan: Up to 3 WhatsApp Accounts"
        else -> "FREE Plan: 1 WhatsApp Account"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VenomColors.DeepSpace)
            .statusBarsPadding()
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = "Back",
                    tint = VenomColors.TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "WhatsApp Automation",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "100% Free 24/7 Bridge • Pairing Hub & Live Health",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }
            IconButton(
                onClick = { controller.refreshAll() },
                enabled = !state.isTestingBridge
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = "Refresh",
                    tint = VenomColors.CyanAccent
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Owner Admin Kill-Switch Warning
            if (state.isBridgeVerified && state.killSwitchActive) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = VenomColors.CrimsonAccent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_warning),
                            contentDescription = null,
                            tint = VenomColors.CrimsonAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Owner Admin Global Kill-Switch is ON. All WhatsApp automations are paused from the Admin Panel.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextPrimary
                        )
                    }
                }
            }

            // Global Master Control + Verified Bridge Connection Card
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                painter = painterResource(if (state.isBridgeVerified) R.drawable.ic_bolt else R.drawable.ic_warning),
                                contentDescription = null,
                                tint = when {
                                    state.isBridgeVerified && state.config.masterEnabled -> VenomColors.EmeraldAccent
                                    state.isBridgeVerified -> VenomColors.AmberAccent
                                    else -> VenomColors.CrimsonAccent
                                },
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = "Master Automation Switch",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = VenomColors.TextPrimary
                                )
                                Text(
                                    text = when {
                                        state.isTestingBridge -> "Verifying Bridge URL, MongoDB & Auth Token..."
                                        state.isBridgeVerified -> "Verified Online • MongoDB OK • ${state.bridgeHealth.activeSessions} active"
                                        state.config.isConfigured() -> "Connection Failed — Check Bridge URL & Auth Token"
                                        else -> "Not Connected — Enter your real Render Bridge URL & Token"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when {
                                        state.isTestingBridge -> VenomColors.CyanAccent
                                        state.isBridgeVerified -> VenomColors.EmeraldAccent
                                        else -> VenomColors.CrimsonAccent
                                    }
                                )
                            }
                        }
                        Switch(
                            checked = state.isBridgeVerified && state.config.masterEnabled,
                            enabled = state.isBridgeVerified,
                            onCheckedChange = { controller.toggleGlobalMaster(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = VenomColors.EmeraldAccent
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = planQuotaText,
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.CyanAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(onClick = { showBridgeConfig = !showBridgeConfig }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_key),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = VenomColors.CyanAccent
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (showBridgeConfig) "Hide Setup" else "Bridge Setup",
                                color = VenomColors.CyanAccent
                            )
                        }
                    }

                    if (showBridgeConfig || !state.isBridgeVerified) {
                        OutlinedTextField(
                            value = bridgeUrlInput,
                            onValueChange = { bridgeUrlInput = it },
                            label = { Text("Render Free Bridge URL") },
                            placeholder = { Text("https://venom-whatsapp-bridge.onrender.com") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = waTextFieldColors()
                        )
                        OutlinedTextField(
                            value = bridgeTokenInput,
                            onValueChange = { bridgeTokenInput = it },
                            label = { Text("Bridge Auth Token") },
                            placeholder = { Text("Exact BRIDGE_AUTH_TOKEN from Render") },
                            singleLine = true,
                            visualTransformation = if (showTokenPlain) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showTokenPlain = !showTokenPlain }) {
                                    Icon(
                                        painter = painterResource(if (showTokenPlain) R.drawable.ic_eye_off else R.drawable.ic_eye),
                                        contentDescription = "Toggle token visibility",
                                        tint = VenomColors.TextSecondary
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = waTextFieldColors()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    controller.saveAndVerifyBridgeConfig(
                                        baseUrl = bridgeUrlInput,
                                        authToken = bridgeTokenInput,
                                        onVerified = { showBridgeConfig = false }
                                    )
                                },
                                enabled = !state.isTestingBridge,
                                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (state.isTestingBridge) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Verifying...", color = Color.White)
                                } else {
                                    Text("Verify & Connect", color = Color.White)
                                }
                            }
                            if (state.config.isConfigured() || bridgeUrlInput.isNotBlank() || bridgeTokenInput.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        bridgeUrlInput = ""
                                        bridgeTokenInput = ""
                                        controller.clearBridgeConfig()
                                    },
                                    enabled = !state.isTestingBridge
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                    }
                }
            }

            // Real Error / Status Banner
            if (!state.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VenomColors.CrimsonAccent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_error),
                            contentDescription = null,
                            tint = VenomColors.CrimsonAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.CrimsonAccent
                        )
                    }
                }
            } else if (!state.statusBanner.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VenomColors.EmeraldAccent.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            tint = VenomColors.EmeraldAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = state.statusBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.EmeraldAccent
                        )
                    }
                }
            }

            // Strict Gate: Do NOT show fake/empty pairing or health controls until Bridge + MongoDB + Auth Token are genuinely verified
            if (!state.isBridgeVerified) {
                EmptyOrLockedStateCard(
                    iconRes = R.drawable.ic_shield,
                    accent = VenomColors.AmberAccent,
                    title = "Bridge Verification Required",
                    body = "Enter your real Render Free Bridge URL and BRIDGE_AUTH_TOKEN above, then tap Verify & Connect. Venom AI verifies /health, MongoDB Atlas status, and your Bearer token before unlocking WhatsApp pairing and live logs."
                )
            } else {
                // Tab Switcher (Screen 1: Accounts & Pairing | Screen 9: Live Logs & Anti-Ban Health)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WaTabChip(
                        label = "Accounts & Pairing (${state.accounts.size})",
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    WaTabChip(
                        label = "Live Logs & Health",
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            controller.refreshLogsAndHealth()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (selectedTab == 0) {
                    // Active 8-Digit Pairing Code Card
                    state.activePairing?.let { pairing ->
                        PairingCodeCard(
                            session = pairing,
                            onCopy = {
                                copyToClipboard(context, pairing.pairingCode)
                                onFeedback("Pairing code ${pairing.pairingCode} copied.")
                            },
                            onOpenWhatsApp = {
                                openWhatsAppApp(context, onFeedback)
                            },
                            onDismiss = { controller.dismissPairingCard() }
                        )
                    }

                    // Add New WhatsApp Account (8-Digit Pairing)
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Link New WhatsApp Account (8-Digit Code)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.TextPrimary
                            )
                            Text(
                                text = "Enter your WhatsApp number with country code (10–15 digits, e.g. 919876543210) to request an official 8-digit Linked Devices code from WhatsApp.",
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextSecondary
                            )
                            OutlinedTextField(
                                value = accountLabelInput,
                                onValueChange = { accountLabelInput = it },
                                label = { Text("Account Label") },
                                placeholder = { Text("Personal / Business Support") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = waTextFieldColors()
                            )
                            OutlinedTextField(
                                value = phoneInput,
                                onValueChange = { phoneInput = it },
                                label = { Text("WhatsApp Number (with Country Code)") },
                                placeholder = { Text("919876543210") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = waTextFieldColors()
                            )
                            Button(
                                onClick = {
                                    controller.requestPairingCode(
                                        label = accountLabelInput,
                                        phoneNumber = phoneInput,
                                        planTier = planTierName
                                    )
                                },
                                enabled = !state.isPairingRequesting && !state.killSwitchActive && phoneInput.filter { it.isDigit() }.length >= 10,
                                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (state.isPairingRequesting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Requesting Real 8-Digit Code...", color = Color.White)
                                } else {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_add),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Generate 8-Digit Pairing Code", color = Color.White)
                                }
                            }
                        }
                    }

                    // Connected Accounts List
                    Text(
                        text = "Connected Accounts",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.TextPrimary
                    )

                    if (state.isLoading && state.accounts.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = VenomColors.CyanAccent)
                        }
                    } else if (state.accounts.isEmpty()) {
                        EmptyOrLockedStateCard(
                            iconRes = R.drawable.ic_chat,
                            accent = VenomColors.CyanAccent,
                            title = "No WhatsApp Accounts Linked Yet",
                            body = "Your bridge is verified and ready. Enter your WhatsApp number above to generate an 8-digit Linked Devices pairing code."
                        )
                    } else {
                        state.accounts.forEach { acc ->
                            AccountItemCard(
                                account = acc,
                                onToggleMaster = { enabled -> controller.toggleAccountMaster(acc.accountId, enabled) },
                                onPauseResume = { pause -> controller.setAccountPaused(acc.accountId, pause) },
                                onLogout = { controller.logoutAccount(acc.accountId) },
                                onTestSend = {
                                    testSendTargetAccount = acc
                                    testSendPhone = acc.phoneNumber
                                },
                                onOpenLogs = {
                                    controller.selectAccountForLogs(acc.accountId)
                                    selectedTab = 1
                                }
                            )
                        }
                    }
                } else {
                    // TAB 2: LIVE ACTIVITY LOGS & ANTI-BAN HEALTH DASHBOARD (Screen 9)
                    if (state.accounts.isEmpty()) {
                        EmptyOrLockedStateCard(
                            iconRes = R.drawable.ic_shield,
                            accent = VenomColors.CyanAccent,
                            title = "No Account Selected",
                            body = "Link at least one WhatsApp account first to view real Anti-Ban Health metrics and live activity logs."
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            state.accounts.forEach { acc ->
                                WaTabChip(
                                    label = "${acc.label} (${acc.status})",
                                    selected = acc.accountId == state.selectedLogAccountId,
                                    onClick = { controller.selectAccountForLogs(acc.accountId) }
                                )
                            }
                        }

                        if (!state.logsErrorMessage.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = VenomColors.CrimsonAccent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Failed to load live health/logs: ${state.logsErrorMessage}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.CrimsonAccent,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        if (state.isLoadingLogs && state.selectedAccountHealth == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = VenomColors.CyanAccent)
                            }
                        } else if (state.selectedAccountHealth != null) {
                            AntiBanHealthCard(
                                health = state.selectedAccountHealth!!,
                                onRefresh = { controller.refreshLogsAndHealth() }
                            )
                        }

                        Text(
                            text = "Live Activity Logs (${state.logs.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )

                        if (state.logs.isEmpty()) {
                            EmptyOrLockedStateCard(
                                iconRes = R.drawable.ic_info,
                                accent = VenomColors.TextSecondary,
                                title = "No Activity Logs Yet",
                                body = "Real-time events (pairing, incoming messages, rules, AI replies, human handover, and anti-ban limits) will appear here automatically."
                            )
                        } else {
                            state.logs.forEach { entry ->
                                LogEntryCard(entry = entry)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // Quick Test Send Dialog
    testSendTargetAccount?.let { acc ->
        AlertDialog(
            onDismissRequest = { testSendTargetAccount = null },
            title = { Text("Send Test WhatsApp Message") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "From: ${acc.label} (+${acc.phoneNumber})",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = testSendPhone,
                        onValueChange = { testSendPhone = it },
                        label = { Text("Recipient Phone (with country code)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = testSendMessage,
                        onValueChange = { testSendMessage = it },
                        label = { Text("Message") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        controller.sendTestMessage(acc.accountId, testSendPhone, testSendMessage)
                        testSendTargetAccount = null
                    },
                    enabled = testSendPhone.filter { it.isDigit() }.length >= 10 && testSendMessage.isNotBlank()
                ) {
                    Text("Send")
                }
            },
            dismissButton = {
                TextButton(onClick = { testSendTargetAccount = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun EmptyOrLockedStateCard(
    iconRes: Int,
    accent: Color,
    title: String,
    body: String
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun PairingCodeCard(
    session: WhatsAppPairingSession,
    onCopy: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = VenomColors.EmeraldAccent.copy(alpha = 0.12f),
        border = BorderStroke(1.5.dp, VenomColors.EmeraldAccent.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Your 8-Digit Pairing Code",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.EmeraldAccent
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = VenomColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Text(
                text = session.pairingCode,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 3.sp,
                color = VenomColors.TextPrimary
            )

            Text(
                text = "1. Copy code  2. Open WhatsApp -> Settings -> Linked Devices -> Link a Device -> Link with phone number instead  3. Paste code and return here.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )

            if (session.isPolling) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = VenomColors.EmeraldAccent
                    )
                    Text(
                        text = "Waiting for WhatsApp confirmation (auto-detecting)...",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.EmeraldAccent
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCopy,
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = Color.White
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Code", color = Color.White)
                }
                OutlinedButton(
                    onClick = onOpenWhatsApp,
                    border = BorderStroke(1.dp, VenomColors.EmeraldAccent),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_external_link),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = VenomColors.EmeraldAccent
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open WhatsApp", color = VenomColors.EmeraldAccent)
                }
            }
        }
    }
}

@Composable
private fun AccountItemCard(
    account: WhatsAppAccount,
    onToggleMaster: (Boolean) -> Unit,
    onPauseResume: (Boolean) -> Unit,
    onLogout: () -> Unit,
    onTestSend: () -> Unit,
    onOpenLogs: () -> Unit
) {
    val statusColor = when (account.status) {
        "ONLINE" -> VenomColors.EmeraldAccent
        "PAIRING" -> VenomColors.CyanAccent
        "PAUSED" -> VenomColors.AmberAccent
        else -> VenomColors.CrimsonAccent
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = account.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = statusColor.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = account.status,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "+${account.phoneNumber} • In: ${account.totalIncoming} • Auto: ${account.totalAutoReplies} • Sent: ${account.totalManualSends}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = account.toggles.masterEnabled && !account.paused,
                    onCheckedChange = { onToggleMaster(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.EmeraldAccent
                    )
                )
            }

            if (!account.lastError.isNullOrBlank()) {
                Text(
                    text = "Last notice: ${account.lastError}",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.AmberAccent
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onPauseResume(!account.paused) },
                    contentPadding = ButtonDefaults.ContentPadding
                ) {
                    Text(if (account.paused) "Resume" else "Pause")
                }
                if (account.status == "ONLINE") {
                    OutlinedButton(onClick = onTestSend) {
                        Icon(
                            painter = painterResource(R.drawable.ic_send),
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Test Send")
                    }
                }
                OutlinedButton(onClick = onOpenLogs) {
                    Text("Logs")
                }
                OutlinedButton(
                    onClick = onLogout,
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f))
                ) {
                    Text("Logout", color = VenomColors.CrimsonAccent)
                }
            }
        }
    }
}

@Composable
private fun AntiBanHealthCard(
    health: WhatsAppAntiBanHealth,
    onRefresh: () -> Unit
) {
    val healthColor = when (health.status) {
        "HEALTHY" -> VenomColors.EmeraldAccent
        "CAUTION" -> VenomColors.AmberAccent
        else -> VenomColors.CrimsonAccent
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_shield),
                        contentDescription = null,
                        tint = healthColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Anti-Ban Health: ${health.score}/100 (${health.status})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = healthColor
                    )
                }
                IconButton(onClick = onRefresh, modifier = Modifier.size(28.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh),
                        contentDescription = "Refresh Health",
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            LinearProgressIndicator(
                progress = { (health.score / 100f).coerceIn(0f, 1f) },
                color = healthColor,
                trackColor = VenomColors.GlassBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            Text(
                text = "Rate usage: ${health.sentLastMinute}/${health.maxPerMinute} per min • ${health.sentLastDay}/${health.maxPerDay} today • Throttled: ${health.throttledEvents}",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        }
    }
}

@Composable
private fun LogEntryCard(entry: WhatsAppLogEntry) {
    val accent = when (entry.level.lowercase()) {
        "error" -> VenomColors.CrimsonAccent
        "warn" -> VenomColors.AmberAccent
        else -> VenomColors.CyanAccent
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VenomColors.GlassFill,
        border = BorderStroke(1.dp, VenomColors.GlassBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = entry.event,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = entry.createdAt.take(19).replace("T", " "),
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextMuted
                )
            }
            if (!entry.jid.isNullOrBlank()) {
                Text(
                    text = entry.jid,
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )
            }
            if (entry.detail.isNotBlank()) {
                Text(
                    text = entry.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextPrimary
                )
            }
        }
    }
}

@Composable
private fun WaTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) VenomColors.CyanAccent.copy(alpha = 0.22f) else VenomColors.GlassFill,
        border = BorderStroke(
            1.dp,
            if (selected) VenomColors.CyanAccent else VenomColors.GlassBorder
        ),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) VenomColors.CyanAccent else VenomColors.TextSecondary
            )
        }
    }
}

@Composable
private fun waTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = VenomColors.CyanAccent,
    unfocusedBorderColor = VenomColors.GlassBorder,
    focusedTextColor = VenomColors.TextPrimary,
    unfocusedTextColor = VenomColors.TextPrimary,
    focusedLabelColor = VenomColors.CyanAccent,
    unfocusedLabelColor = VenomColors.TextSecondary
)

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("WhatsApp Pairing Code", text))
}

private fun openWhatsAppApp(context: Context, onFeedback: (String) -> Unit) {
    val pm = context.packageManager
    val intent = pm.getLaunchIntentForPackage("com.whatsapp")
        ?: pm.getLaunchIntentForPackage("com.whatsapp.w4b")
    if (intent != null) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { onFeedback("Could not open WhatsApp: ${it.message}") }
    } else {
        Toast.makeText(context, "WhatsApp app not installed on this device.", Toast.LENGTH_SHORT).show()
        onFeedback("WhatsApp app not found on this device.")
    }
}
