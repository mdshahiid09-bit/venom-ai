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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.remote.RemoteWhatsAppAutomationConfig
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
    remoteConfig: RemoteWhatsAppAutomationConfig,
    onBack: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val controller = remember { WhatsAppAutomationController(context) }
    val state by controller.state.collectAsState()

    LaunchedEffect(remoteConfig) {
        controller.applyRemoteConfig(remoteConfig)
    }

    LaunchedEffect(state.statusBanner) {
        val msg = state.statusBanner
        if (!msg.isNullOrBlank()) onFeedback(msg)
    }
    LaunchedEffect(state.errorMessage) {
        val err = state.errorMessage
        if (!err.isNullOrBlank()) onFeedback(err)
    }

    DisposableEffect(controller) {
        onDispose { controller.close() }
    }

    // 9 Dedicated Sections:
    // 0: Accounts, 1: AI Persona, 2: Rules, 3: Memory, 4: Broadcast, 5: Handover, 6: Filters, 7: CRM, 8: Logs
    val sectionTitles = remember {
        listOf(
            "Accounts",
            "AI Persona",
            "Rules",
            "Memory",
            "Broadcast",
            "Handover",
            "Filters",
            "CRM",
            "Logs & Health"
        )
    }
    var selectedSection by remember { mutableIntStateOf(0) }

    var accountLabelInput by remember { mutableStateOf("") }
    var countryCodeInput by remember { mutableStateOf("91") }
    var phoneInput by remember { mutableStateOf("") }

    var testSendTargetAccount by remember { mutableStateOf<WhatsAppAccount?>(null) }
    var logoutConfirmAccount by remember { mutableStateOf<WhatsAppAccount?>(null) }
    var testSendPhone by remember { mutableStateOf("") }
    var testSendMessage by remember { mutableStateOf("Hello from Venom AI WhatsApp Automation!") }

    val planQuotaText = when (planTierName.uppercase()) {
        "ADMIN" -> "ADMIN Unlimited: Unlimited WhatsApp Accounts"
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
        // Header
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
                    text = "24/7 Cloud Multi-Device • Managed via Venom Cloud",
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
            // Master Switch & Cloud Status Card (ZERO Render URL / Auth Token inputs for end users)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                painter = painterResource(if (state.isBridgeVerified) R.drawable.ic_bolt else R.drawable.ic_shield),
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
                                        state.isTestingBridge -> "Connecting to Venom WhatsApp Cloud..."
                                        state.isBridgeVerified -> "Cloud Online • Ready (${state.accounts.size} linked)"
                                        state.killSwitchActive -> "Paused by Admin Panel"
                                        else -> "Cloud Service Unavailable"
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
                    Text(
                        text = planQuotaText,
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.CyanAccent,
                        fontWeight = FontWeight.SemiBold
                    )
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

            // Real Admin-Managed Gate (Zero technical fields for normal users)
            if (!state.isBridgeVerified) {
                EmptyOrLockedStateCard(
                    iconRes = R.drawable.ic_shield,
                    accent = VenomColors.AmberAccent,
                    title = if (state.killSwitchActive) "Paused by Admin" else "WhatsApp Cloud Setup Pending",
                    body = state.remoteConfig.noticeMessage.ifBlank {
                        "WhatsApp Automation is managed centrally by the Venom AI Admin Panel. Once the server is enabled and online, you can link your WhatsApp directly using an 8-digit pairing code — no technical setup required."
                    }
                )
            } else {
                // 9-Section Navigation Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sectionTitles.forEachIndexed { idx, title ->
                        WaTabChip(
                            label = title,
                            selected = selectedSection == idx,
                            onClick = {
                                selectedSection = idx
                                if (idx > 0) controller.refreshAccountDetails()
                            }
                        )
                    }
                }

                // Active Account Switcher (for Screens 2-9)
                val selectedAcc = state.selectedAccount()
                if (selectedSection > 0 && state.accounts.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.accounts.forEach { acc ->
                            WaTabChip(
                                label = "${acc.label} (${acc.status})",
                                selected = acc.accountId == selectedAcc?.accountId,
                                onClick = { controller.selectAccount(acc.accountId) }
                            )
                        }
                    }
                }

                when (selectedSection) {
                    0 -> {
                        // SCREEN 1: CONNECTED ACCOUNTS & 8-DIGIT PAIRING HUB
                        state.activePairing?.let { pairing ->
                            PairingCodeCard(
                                session = pairing,
                                onCopy = {
                                    copyToClipboard(context, pairing.pairingCode)
                                    onFeedback("Pairing code ${pairing.pairingCode} copied.")
                                },
                                onOpenWhatsApp = { openWhatsAppApp(context, onFeedback) },
                                onDismiss = { controller.dismissPairingCard() }
                            )
                        }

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
                                    text = "Enter your WhatsApp number with country code (e.g. 919876543210). No QR scan or server setup required.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextSecondary
                                )
                                OutlinedTextField(
                                    value = accountLabelInput,
                                    onValueChange = { accountLabelInput = it },
                                    label = { Text("Account Name") },
                                    placeholder = { Text("Personal / Business") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = waTextFieldColors()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = countryCodeInput,
                                        onValueChange = { countryCodeInput = it.filter { ch -> ch.isDigit() }.take(4) },
                                        label = { Text("Code") },
                                        prefix = { Text("+") },
                                        singleLine = true,
                                        modifier = Modifier.width(96.dp),
                                        colors = waTextFieldColors()
                                    )
                                    OutlinedTextField(
                                        value = phoneInput,
                                        onValueChange = { phoneInput = it.filter { ch -> ch.isDigit() }.take(15) },
                                        label = { Text("WhatsApp Number") },
                                        placeholder = { Text("9876543210") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                        colors = waTextFieldColors()
                                    )
                                }
                                Button(
                                    onClick = {
                                        val cc = countryCodeInput.filter { it.isDigit() }
                                        val rawNum = phoneInput.filter { it.isDigit() }
                                        val fullPhone = if (rawNum.length >= 11 && cc.isNotEmpty() && rawNum.startsWith(cc)) rawNum else "$cc$rawNum"
                                        controller.requestPairingCode(
                                            label = accountLabelInput,
                                            phoneNumber = fullPhone,
                                            planTier = planTierName
                                        )
                                    },
                                    enabled = !state.isPairingRequesting && state.remoteConfig.pairingEnabled && countryCodeInput.filter { it.isDigit() }.isNotEmpty() && phoneInput.filter { it.isDigit() }.length >= 7,
                                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (state.isPairingRequesting) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Generating 8-Digit Code...", color = Color.White)
                                    } else {
                                        Icon(painter = painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Generate 8-Digit Pairing Code", color = Color.White)
                                    }
                                }
                            }
                        }

                        if (state.accounts.isEmpty()) {
                            EmptyOrLockedStateCard(
                                iconRes = R.drawable.ic_chat,
                                accent = VenomColors.CyanAccent,
                                title = "No WhatsApp Accounts Linked Yet",
                                body = "Enter your WhatsApp number above to get an 8-digit Linked Devices code."
                            )
                        } else {
                            state.accounts.forEach { acc ->
                                AccountItemCard(
                                    account = acc,
                                    onToggleMaster = { enabled -> controller.updateToggles(acc.accountId, acc.toggles.copy(masterEnabled = enabled)) },
                                    onPauseResume = { pause -> controller.setAccountPaused(acc.accountId, pause) },
                                    onLogout = { logoutConfirmAccount = acc },
                                    onDelete = { controller.deleteAccount(acc.accountId) },
                                    onTestSend = {
                                        testSendTargetAccount = acc
                                        testSendPhone = acc.phoneNumber
                                    },
                                    onOpenLogs = {
                                        controller.selectAccount(acc.accountId)
                                        selectedSection = 8
                                    }
                                )
                            }
                        }
                    }

                    1 -> if (selectedAcc == null) NoAccountLinkedPlaceholder() else AiPersonaStudioSection(
                        account = selectedAcc,
                        adminAllowed = state.remoteConfig.aiAutoReplyEnabled,
                        adminVoiceAllowed = state.remoteConfig.liveVoiceSendEnabled,
                        fetchedModels = state.fetchedAiModels,
                        isFetchingModels = state.isFetchingAiModels,
                        onUpdateToggles = { controller.updateToggles(selectedAcc.accountId, it) },
                        onFetchModels = { prov, key -> controller.fetchLiveAiModels(prov, key) },
                        onSave = { prov, mod, key, persona -> controller.savePersonaAndAi(selectedAcc.accountId, prov, mod, key, persona) }
                    )

                    2 -> if (selectedAcc == null) NoAccountLinkedPlaceholder() else SmartRulesSection(
                        account = selectedAcc,
                        adminAllowed = state.remoteConfig.smartRulesEnabled,
                        rules = state.rules,
                        onUpdateToggles = { controller.updateToggles(selectedAcc.accountId, it) },
                        onAddRule = { n, t, p, r -> controller.addRule(selectedAcc.accountId, n, t, p, r) },
                        onToggleRule = { id, en -> controller.toggleRule(selectedAcc.accountId, id, en) },
                        onDeleteRule = { id -> controller.deleteRule(selectedAcc.accountId, id) }
                    )

                    3 -> if (selectedAcc == null) NoAccountLinkedPlaceholder() else ContactMemorySection(
                        account = selectedAcc,
                        adminAllowed = state.remoteConfig.contactMemoryEnabled,
                        memories = state.memories,
                        onUpdateToggles = { controller.updateToggles(selectedAcc.accountId, it) },
                        onAddPinnedNote = { jid, existing, note ->
                            controller.updateContactMemoryOrCrm(selectedAcc.accountId, jid, pinnedNotes = existing + note)
                        },
                        onDeleteMemory = { jid -> controller.deleteContactMemory(selectedAcc.accountId, jid) }
                    )

                    4 -> if (selectedAcc == null) NoAccountLinkedPlaceholder() else SchedulerBroadcastSection(
                        account = selectedAcc,
                        adminAllowed = state.remoteConfig.schedulerEnabled,
                        schedules = state.schedules,
                        onUpdateToggles = { controller.updateToggles(selectedAcc.accountId, it) },
                        onCreateSchedule = { rec, msg, minD, maxD -> controller.createSchedule(selectedAcc.accountId, rec, msg, minD, maxD) },
                        onDeleteSchedule = { id -> controller.deleteSchedule(selectedAcc.accountId, id) }
                    )

                    5 -> if (selectedAcc == null) NoAccountLinkedPlaceholder() else HumanHandoverSection(
                        account = selectedAcc,
                        adminAllowed = state.remoteConfig.humanHandoverEnabled,
                        onUpdateToggles = { controller.updateToggles(selectedAcc.accountId, it) },
                        onSaveHandover = { controller.saveHandover(selectedAcc.accountId, it) }
                    )

                    6 -> if (selectedAcc == null) NoAccountLinkedPlaceholder() else FiltersSection(
                        account = selectedAcc,
                        onSaveFilters = { controller.saveFilters(selectedAcc.accountId, it) }
                    )

                    7 -> if (selectedAcc == null) NoAccountLinkedPlaceholder() else LeadCrmSection(
                        account = selectedAcc,
                        adminAllowed = state.remoteConfig.crmEnabled,
                        memories = state.memories,
                        onUpdateToggles = { controller.updateToggles(selectedAcc.accountId, it) },
                        onUpdateLead = { jid, stage, value ->
                            controller.updateContactMemoryOrCrm(selectedAcc.accountId, jid, leadStage = stage, leadValue = value)
                        }
                    )

                    8 -> if (selectedAcc == null) NoAccountLinkedPlaceholder() else {
                        state.selectedAccountHealth?.let { health ->
                            AntiBanHealthCard(health = health, onRefresh = { controller.refreshAccountDetails(selectedAcc.accountId) })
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
                                body = "Real-time pairing, rules, AI replies, handover, and anti-ban events appear here automatically."
                            )
                        } else {
                            state.logs.forEach { LogEntryCard(it) }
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
                ) { Text("Send") }
            },
            dismissButton = {
                TextButton(onClick = { testSendTargetAccount = null }) { Text("Cancel") }
            }
        )
    }

    logoutConfirmAccount?.let { acc ->
        AlertDialog(
            onDismissRequest = { logoutConfirmAccount = null },
            title = { Text("Logout WhatsApp Device?") },
            text = {
                Text(
                    "This will unlink ${acc.label} (+${acc.phoneNumber}) from your WhatsApp Linked Devices and stop 24/7 automation for this account.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        controller.logoutAccount(acc.accountId)
                        logoutConfirmAccount = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CrimsonAccent)
                ) { Text("Logout & Unlink", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { logoutConfirmAccount = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun NoAccountLinkedPlaceholder() {
    EmptyOrLockedStateCard(
        iconRes = R.drawable.ic_chat,
        accent = VenomColors.CyanAccent,
        title = "Link a WhatsApp Account First",
        body = "Go to the Accounts tab and link your WhatsApp number using an 8-digit pairing code to configure this section."
    )
}

@Composable
private fun EmptyOrLockedStateCard(iconRes: Int, accent: Color, title: String, body: String) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(painter = painterResource(iconRes), contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = VenomColors.TextPrimary)
                Text(text = body, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Your 8-Digit Pairing Code", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = VenomColors.EmeraldAccent)
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(painter = painterResource(R.drawable.ic_close), contentDescription = "Close", tint = VenomColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
            }
            Text(text = session.pairingCode, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, letterSpacing = 3.sp, color = VenomColors.TextPrimary)
            Text(
                text = "1. Copy code  2. Open WhatsApp -> Settings -> Linked Devices -> Link a Device -> Link with phone number instead  3. Paste code and return here.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            if (session.isPolling) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = VenomColors.EmeraldAccent)
                    Text(text = "Waiting for WhatsApp confirmation...", style = MaterialTheme.typography.labelSmall, color = VenomColors.EmeraldAccent)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onCopy, colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent), modifier = Modifier.weight(1f)) {
                    Icon(painter = painterResource(R.drawable.ic_copy), contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Code", color = Color.White)
                }
                OutlinedButton(onClick = onOpenWhatsApp, border = BorderStroke(1.dp, VenomColors.EmeraldAccent), modifier = Modifier.weight(1f)) {
                    Icon(painter = painterResource(R.drawable.ic_external_link), contentDescription = null, modifier = Modifier.size(16.dp), tint = VenomColors.EmeraldAccent)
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
    onDelete: () -> Unit,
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
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(statusColor))
                        Text(text = account.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = VenomColors.TextPrimary)
                        Surface(shape = RoundedCornerShape(8.dp), color = statusColor.copy(alpha = 0.16f)) {
                            Text(text = account.status, style = MaterialTheme.typography.labelSmall, color = statusColor, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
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
                    onCheckedChange = onToggleMaster,
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = VenomColors.EmeraldAccent)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (account.status == "ONLINE" || account.status == "PAUSED") {
                        OutlinedButton(
                            onClick = { onPauseResume(!account.paused) },
                            modifier = Modifier.weight(1f)
                        ) { Text(if (account.paused) "Resume" else "Pause") }
                    }
                    if (account.status == "ONLINE") {
                        OutlinedButton(
                            onClick = onTestSend,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_send), contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Test Send")
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenLogs, modifier = Modifier.weight(1f)) { Text("Logs") }
                    if (account.status == "LOGGED_OUT" || account.status == "ERROR" || account.status == "PAIRING") {
                        OutlinedButton(
                            onClick = onDelete,
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f))
                        ) {
                            Text("Remove", color = VenomColors.CrimsonAccent)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onLogout,
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f))
                        ) {
                            Text("Logout", color = VenomColors.CrimsonAccent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AntiBanHealthCard(health: WhatsAppAntiBanHealth, onRefresh: () -> Unit) {
    val healthColor = when (health.status) {
        "HEALTHY" -> VenomColors.EmeraldAccent
        "CAUTION" -> VenomColors.AmberAccent
        else -> VenomColors.CrimsonAccent
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painter = painterResource(R.drawable.ic_shield), contentDescription = null, tint = healthColor, modifier = Modifier.size(20.dp))
                    Text(text = "Anti-Ban Health: ${health.score}/100 (${health.status})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = healthColor)
                }
                IconButton(onClick = onRefresh, modifier = Modifier.size(28.dp)) {
                    Icon(painter = painterResource(R.drawable.ic_refresh), contentDescription = "Refresh", tint = VenomColors.CyanAccent, modifier = Modifier.size(16.dp))
                }
            }
            LinearProgressIndicator(
                progress = { (health.score / 100f).coerceIn(0f, 1f) },
                color = healthColor,
                trackColor = VenomColors.GlassBorder,
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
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
    Surface(shape = RoundedCornerShape(14.dp), color = VenomColors.GlassFill, border = BorderStroke(1.dp, VenomColors.GlassBorder), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(text = entry.event, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = accent)
                Text(text = entry.createdAt.take(19).replace("T", " "), style = MaterialTheme.typography.labelSmall, color = VenomColors.TextMuted)
            }
            if (!entry.jid.isNullOrBlank()) {
                Text(text = entry.jid, style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
            }
            if (entry.detail.isNotBlank()) {
                Text(text = entry.detail, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun WaTabChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) VenomColors.CyanAccent.copy(alpha = 0.22f) else VenomColors.GlassFill,
        border = BorderStroke(1.dp, if (selected) VenomColors.CyanAccent else VenomColors.GlassBorder),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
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
        runCatching { context.startActivity(intent) }.onFailure { onFeedback("Could not open WhatsApp: ${it.message}") }
    } else {
        Toast.makeText(context, "WhatsApp app not installed on this device.", Toast.LENGTH_SHORT).show()
        onFeedback("WhatsApp app not found on this device.")
    }
}
