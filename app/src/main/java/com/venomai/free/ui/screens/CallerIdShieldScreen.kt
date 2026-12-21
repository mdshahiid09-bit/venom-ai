package com.venomai.free.ui.screens

import android.app.role.RoleManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.callerid.CallerIdShieldEvaluator
import com.venomai.free.callerid.CallerIdShieldStore
import com.venomai.free.callerid.CallerRiskLevel
import com.venomai.free.callerid.CallerShieldConfig
import com.venomai.free.callerid.CallerShieldLogEntry
import com.venomai.free.callerid.CallerVoiceAnnouncer
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CallerIdShieldScreen(
    isGirlfriendModeActive: Boolean,
    onBack: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    var config by remember { mutableStateOf(CallerIdShieldStore.loadConfig(context)) }
    var logs by remember { mutableStateOf(CallerIdShieldStore.loadLogs(context)) }
    var safelist by remember { mutableStateOf(CallerIdShieldStore.loadSafelist(context)) }
    var blocklist by remember { mutableStateOf(CallerIdShieldStore.loadBlocklist(context)) }
    var numberInput by remember { mutableStateOf("") }
    var labelInput by remember { mutableStateOf("") }

    fun checkRoleHeld(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val rm = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager ?: return false
        return runCatching { rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) }.getOrDefault(false)
    }

    var isRoleHeld by remember { mutableStateOf(checkRoleHeld()) }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isRoleHeld = checkRoleHeld()
        if (isRoleHeld) {
            onFeedback("Venom AI Caller ID & Scam Shield is now ACTIVE!")
        } else {
            onFeedback("Select 'Venom AI' as Caller ID & Spam App to enable live screening.")
        }
    }

    fun updateConfig(transform: (CallerShieldConfig) -> CallerShieldConfig) {
        val next = transform(config)
        config = next
        CallerIdShieldStore.saveConfig(context, next)
    }

    fun refreshLists() {
        logs = CallerIdShieldStore.loadLogs(context)
        safelist = CallerIdShieldStore.loadSafelist(context)
        blocklist = CallerIdShieldStore.loadBlocklist(context)
    }

    fun runTestCall(sampleNumber: String, sampleName: String, level: CallerRiskLevel, score: Int, reason: String) {
        val ann = CallerIdShieldEvaluator.buildAnnouncementText(
            callerName = sampleName,
            displayNumber = sampleNumber,
            riskLevel = level,
            config = config,
            isGirlfriendModeActive = isGirlfriendModeActive
        )
        CallerIdShieldStore.appendLog(
            context,
            CallerShieldLogEntry(
                phoneNumber = sampleNumber,
                callerName = sampleName,
                riskLevel = level,
                riskScore = score,
                reason = reason,
                actionTaken = "Live Test Announced"
            )
        )
        refreshLists()
        val spokenLive = CallerVoiceAnnouncer.announce(context, ann, config)
        onFeedback(
            if (spokenLive) "Announcing via Gemini Live: $ann"
            else "Live Voice offline — posted high-priority alert notification: $ann"
        )
    }

    SectionScaffold(
        title = "Caller ID & Scam Shield",
        subtitle = "Real-time Fraud/Scam Detection & Live Voice Caller Announcement",
        onBack = onBack
    ) {
        // 1. Master Shield Status & 1-Tap Android Call Screening Role
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = null,
                        tint = if (isRoleHeld && config.enabled) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(
                            text = "Venom Caller ID & Scam Shield",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isRoleHeld) "Android Call Screening Role: ACTIVE"
                            else "Setup needed: Grant Call Screening Role",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isRoleHeld) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                        )
                    }
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = { enabled ->
                        updateConfig { it.copy(enabled = enabled) }
                        onFeedback(if (enabled) "Caller Shield turned ON" else "Caller Shield paused")
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = VenomColors.EmeraldAccent)
                )
            }

            if (!isRoleHeld) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val rm = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                            } else {
                                onFeedback("Call Screening role is not available on this device.")
                            }
                        } else {
                            onFeedback("Requires Android 10 or higher for native Call Screening.")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.VioletAccent,
                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Set Venom AI as Caller ID & Spam App", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            ShieldToggleRow(
                title = "Auto-Reject Confirmed Scam Calls",
                subtitle = "Automatically reject numbers in Scam Blocklist or high-risk fraud calls",
                checked = config.autoRejectScam,
                onCheckedChange = { v -> updateConfig { it.copy(autoRejectScam = v) } }
            )
            Spacer(modifier = Modifier.height(6.dp))
            ShieldToggleRow(
                title = "Auto-Silence TRAI Telemarketer Spam",
                subtitle = "Mute 140-series promotional telemarketer calls automatically",
                checked = config.autoSilenceSpam,
                onCheckedChange = { v -> updateConfig { it.copy(autoSilenceSpam = v) } }
            )
        }

        // 2. Voice Announcement Studio & Live Test
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_speaker),
                    contentDescription = null,
                    tint = VenomColors.CyanAccent,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Live Voice Caller Announcement",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            ShieldToggleRow(
                title = "Announce Incoming Callers Out Loud",
                subtitle = "Speaks caller name + Safe / Spam / Scam verdict when phone rings",
                checked = config.announceEnabled,
                onCheckedChange = { v -> updateConfig { it.copy(announceEnabled = v) } }
            )
            Spacer(modifier = Modifier.height(6.dp))
            ShieldToggleRow(
                title = "Unknown & Scam Calls Only",
                subtitle = "Skip voice announcement for saved contacts",
                checked = config.announceUnknownOnly,
                onCheckedChange = { v -> updateConfig { it.copy(announceUnknownOnly = v) } }
            )
            Spacer(modifier = Modifier.height(6.dp))
            ShieldToggleRow(
                title = "Match Active Persona (Girlfriend Mode)",
                subtitle = if (isGirlfriendModeActive) "Girlfriend Mode ON — will announce in sweet GF style"
                else "Automatically adapts tone when Girlfriend Mode is enabled",
                checked = config.matchActivePersona,
                onCheckedChange = { v -> updateConfig { it.copy(matchActivePersona = v) } }
            )

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Announcement Language",
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextSecondary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Hinglish", "Hindi", "English").forEach { lang ->
                    ShieldOptionChip(
                        label = lang,
                        selected = config.announceLanguage == lang,
                        onClick = { updateConfig { it.copy(announceLanguage = lang) } }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Repeat",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2).forEach { rep ->
                            ShieldOptionChip(
                                label = "${rep}x",
                                selected = config.repeatCount == rep,
                                onClick = { updateConfig { it.copy(repeatCount = rep) } }
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Speech Speed",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(0.85f to "Slow", 1.0f to "Normal", 1.15f to "Fast").forEach { (rate, lbl) ->
                            val selected = kotlin.math.abs(config.speechRate - rate) < 0.05f
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) VenomColors.CyanAccent.copy(alpha = 0.22f) else VenomColors.GlassFill)
                                    .border(
                                        1.dp,
                                        if (selected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { updateConfig { it.copy(speechRate = rate) } },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = lbl,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) VenomColors.CyanAccent else VenomColors.TextPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Instant Live Voice Test",
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextSecondary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        runTestCall("+91 9876543210", "Rahul", CallerRiskLevel.SAFE, 5, "Saved contact test")
                    },
                    modifier = Modifier.weight(1f).height(44.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
                    border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Safe Test",
                        color = VenomColors.EmeraldAccent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = {
                        runTestCall("1409123456", "Telemarketer", CallerRiskLevel.SPAM_TELEMARKETER, 74, "TRAI 140 spam test")
                    },
                    modifier = Modifier.weight(1f).height(44.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
                    border = BorderStroke(1.dp, VenomColors.AmberAccent.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Spam Test",
                        color = VenomColors.AmberAccent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = {
                        runTestCall("+234 809112233", "Fraud Alert", CallerRiskLevel.HIGH_RISK_SCAM, 96, "High-risk scam test")
                    },
                    modifier = Modifier.weight(1f).height(44.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Scam Test",
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // 3. Live Caller Shield History Log (with 1-Tap Mark Safe / Mark Scam)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Screened Calls (${logs.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                if (logs.isNotEmpty()) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            CallerIdShieldStore.clearLogs(context)
                            refreshLists()
                            onFeedback("Call shield log cleared.")
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (logs.isEmpty()) {
                Text(
                    text = "No screened calls yet. Tap a Test button above or receive a real call after enabling the Call Screening Role.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextMuted
                )
            } else {
                val timeFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    logs.take(12).forEach { item ->
                        val riskColor = when (item.riskLevel) {
                            CallerRiskLevel.SAFE -> VenomColors.EmeraldAccent
                            CallerRiskLevel.UNKNOWN -> VenomColors.CyanAccent
                            CallerRiskLevel.SPAM_TELEMARKETER -> VenomColors.AmberAccent
                            CallerRiskLevel.HIGH_RISK_SCAM -> VenomColors.CrimsonAccent
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x14475569))
                                .border(1.dp, riskColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${item.callerName} • ${item.phoneNumber}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = VenomColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${item.riskLevel.label} (${item.riskScore})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = riskColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "${item.reason} • ${item.actionTaken} • ${timeFmt.format(Date(item.timestampMs))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextMuted
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ShieldOptionChip(
                                    label = "Mark Safe",
                                    selected = item.riskLevel == CallerRiskLevel.SAFE,
                                    onClick = {
                                        CallerIdShieldStore.markNumberAsSafe(context, item.phoneNumber, item.callerName)
                                        refreshLists()
                                        onFeedback("Added ${item.phoneNumber} to VIP Safelist")
                                    }
                                )
                                ShieldOptionChip(
                                    label = "Mark Scam",
                                    selected = item.riskLevel == CallerRiskLevel.HIGH_RISK_SCAM,
                                    onClick = {
                                        CallerIdShieldStore.markNumberAsScam(context, item.phoneNumber, "Reported Scam")
                                        refreshLists()
                                        onFeedback("Added ${item.phoneNumber} to Scam Blocklist")
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Custom VIP Safelist & Scam Blocklist Manager
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "VIP Safelist & Scam Blocklist",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = numberInput,
                onValueChange = { numberInput = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Phone number (e.g. +91 9876543210)") },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.VioletAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = labelInput,
                onValueChange = { labelInput = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Optional Name / Label (e.g. Mom, Loan Spam)") },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.VioletAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (numberInput.filter { it.isDigit() }.length < 4) {
                            onFeedback("Enter a valid phone number.")
                        } else {
                            CallerIdShieldStore.addToSafelist(context, numberInput, labelInput)
                            numberInput = ""
                            labelInput = ""
                            refreshLists()
                            onFeedback("Saved to VIP Safelist")
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("+ VIP Safe", color = Color.Black, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        if (numberInput.filter { it.isDigit() }.length < 4) {
                            onFeedback("Enter a valid phone number.")
                        } else {
                            CallerIdShieldStore.addToBlocklist(context, numberInput, labelInput)
                            numberInput = ""
                            labelInput = ""
                            refreshLists()
                            onFeedback("Saved to Scam Blocklist")
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CrimsonAccent),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("+ Block Scam", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            if (safelist.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "VIP Safelist (${safelist.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.EmeraldAccent,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                safelist.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${entry.label} (${entry.displayNumber})",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "Remove",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.CrimsonAccent,
                            modifier = Modifier.clickable {
                                CallerIdShieldStore.removeFromSafelist(context, entry.normalizedDigits)
                                refreshLists()
                            }
                        )
                    }
                }
            }

            if (blocklist.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Scam Blocklist (${blocklist.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.CrimsonAccent,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                blocklist.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${entry.label} (${entry.displayNumber})",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "Remove",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.CyanAccent,
                            modifier = Modifier.clickable {
                                CallerIdShieldStore.removeFromBlocklist(context, entry.normalizedDigits)
                                refreshLists()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShieldToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextMuted
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = VenomColors.VioletAccent)
        )
    }
}

@Composable
private fun ShieldOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) VenomColors.VioletAccent.copy(alpha = 0.24f) else Color(0x14475569))
            .border(
                width = 1.dp,
                color = if (selected) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle,
                shape = RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) VenomColors.TextPrimary else VenomColors.TextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
