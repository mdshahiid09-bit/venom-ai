package com.venomai.free.comms

import android.content.Intent
import android.provider.Settings
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val POPULAR_ALERT_APPS = listOf(
    "com.whatsapp" to "WhatsApp",
    "com.whatsapp.w4b" to "WhatsApp Business",
    "com.instagram.android" to "Instagram",
    "org.telegram.messenger" to "Telegram",
    "com.google.android.apps.messaging" to "Messages (SMS)",
    "com.google.android.gm" to "Gmail"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommsSocialStudioScreen(
    smtpConfig: SmtpEmailConfig,
    alertConfig: MessageAlertConfig,
    socialConfig: SocialMediaConfig,
    scheduledPosts: List<ScheduledPostItem>,
    memoryTexts: List<String>,
    onBack: () -> Unit,
    onSaveSmtp: (SmtpEmailConfig) -> Unit,
    onDeleteSmtp: () -> Unit,
    onSaveAlerts: (MessageAlertConfig) -> Unit,
    onSaveSocial: (SocialMediaConfig) -> Unit,
    onSchedulePost: (ScheduledPostItem) -> Unit,
    onDeleteScheduledPost: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Email, 1 = Messages, 2 = Social

    SectionScaffold(
        title = "Comms & Social Studio",
        subtitle = "Direct TLS Email, silence-only Message Alerts & Daily Story Studio",
        onBack = onBack
    ) {
        // 3-Tab Pill Switcher
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Email", "Messages", "Social").forEachIndexed { idx, label ->
                val selected = activeTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) VenomColors.CyanAccent.copy(alpha = 0.2f) else VenomColors.GlassFill)
                        .border(
                            1.dp,
                            if (selected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { activeTab = idx }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) VenomColors.CyanAccent else VenomColors.TextPrimary
                    )
                }
            }
        }

        when (activeTab) {
            0 -> EmailTabSection(
                smtpConfig = smtpConfig,
                onSaveSmtp = onSaveSmtp,
                onDeleteSmtp = onDeleteSmtp
            )
            1 -> MessagesTabSection(
                alertConfig = alertConfig,
                onSaveAlerts = onSaveAlerts
            )
            else -> SocialTabSection(
                socialConfig = socialConfig,
                scheduledPosts = scheduledPosts,
                memoryTexts = memoryTexts,
                onSaveSocial = onSaveSocial,
                onSchedulePost = onSchedulePost,
                onDeleteScheduledPost = onDeleteScheduledPost
            )
        }
    }
}

@Composable
private fun EmailTabSection(
    smtpConfig: SmtpEmailConfig,
    onSaveSmtp: (SmtpEmailConfig) -> Unit,
    onDeleteSmtp: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var email by remember(smtpConfig) { mutableStateOf(smtpConfig.emailAddress) }
    var appPass by remember(smtpConfig) { mutableStateOf(smtpConfig.appPassword) }
    var senderName by remember(smtpConfig) { mutableStateOf(smtpConfig.senderName) }
    var signature by remember(smtpConfig) { mutableStateOf(smtpConfig.signature) }
    var customHost by remember(smtpConfig) { mutableStateOf(smtpConfig.customHost) }
    var customPortText by remember(smtpConfig) { mutableStateOf(smtpConfig.customPort.toString()) }
    var isTesting by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    fun currentDraft(): SmtpEmailConfig = SmtpEmailConfig(
        emailAddress = email.trim(),
        appPassword = appPass.trim(),
        senderName = senderName.trim(),
        signature = signature.trim(),
        customHost = customHost.trim(),
        customPort = customPortText.toIntOrNull() ?: 465
    )

    GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Direct TLS Email Setup",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = VenomColors.TextPrimary
            )
            Text(
                text = if (smtpConfig.isConfigured) {
                    "Configured: ${smtpConfig.emailAddress} — Venom direct TLS par bhejegi."
                } else {
                    "Setup nahi hai — Venom tumhara Mail app khol degi jab tak SMTP setup nahi karte."
                },
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary
            )
            Text(
                text = "Security: Tumhara password is phone se bahar nahi jata. Venom seedha TLS par tumhare provider se judti hai (beech mein hamara koi server nahi; encryption na ho toh login abort ho jata hai).",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.EmeraldAccent
            )

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Your Email Address") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            OutlinedTextField(
                value = appPass,
                onValueChange = { appPass = it },
                label = { Text("16-Character App Password (Normal password nahi)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            OutlinedTextField(
                value = senderName,
                onValueChange = { senderName = it },
                label = { Text("Bheje gaye mail par naam (Your Name)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            OutlinedTextField(
                value = signature,
                onValueChange = { signature = it },
                label = { Text("Signature (Har email ke end mein judta hai)") },
                placeholder = { Text("Regards, Your Name") },
                singleLine = false,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )

            Text(
                text = "Server (Optional — Gmail, Outlook, Yahoo, Zoho, iCloud ke liye khaali chhodo)",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = customHost,
                    onValueChange = { customHost = it },
                    label = { Text("SMTP Host") },
                    placeholder = { Text("smtp.yourcompany.com") },
                    singleLine = true,
                    modifier = Modifier.weight(2f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CyanAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                OutlinedTextField(
                    value = customPortText,
                    onValueChange = { customPortText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Port") },
                    placeholder = { Text("465") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CyanAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        isTesting = true
                        statusText = null
                        val draft = currentDraft()
                        scope.launch {
                            val res = DirectTlsSmtpClient.checkConnection(draft)
                            isTesting = false
                            res.onSuccess {
                                isError = false
                                statusText = it
                            }.onFailure {
                                isError = true
                                statusText = it.localizedMessage ?: "Connection failed"
                            }
                        }
                    },
                    enabled = !isTesting,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = if (isTesting) "Checking..." else "Check Connection",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.CyanAccent
                    )
                }

                OutlinedButton(
                    onClick = {
                        isTesting = true
                        statusText = null
                        val draft = currentDraft()
                        scope.launch {
                            val res = DirectTlsSmtpClient.sendEmail(
                                config = draft,
                                toEmail = draft.emailAddress,
                                subject = "Venom AI Direct TLS Test Email",
                                body = "This is a real TLS test email sent directly from your phone via Venom AI."
                            )
                            isTesting = false
                            res.onSuccess {
                                isError = false
                                statusText = it
                            }.onFailure {
                                isError = true
                                statusText = it.localizedMessage ?: "Test send failed"
                            }
                        }
                    },
                    enabled = !isTesting,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "Send Test to Self",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.EmeraldAccent
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onSaveSmtp(currentDraft())
                        isError = false
                        statusText = "SMTP Email saved locally (AES-256 encrypted)."
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CyanAccent,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Save Email", fontWeight = FontWeight.Bold)
                }
                if (smtpConfig.isConfigured) {
                    OutlinedButton(
                        onClick = {
                            onDeleteSmtp()
                            email = ""
                            appPass = ""
                            senderName = ""
                            customHost = ""
                            statusText = "Email config deleted — Mail app fallback active."
                            isError = false
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_trash),
                            contentDescription = "Delete Email",
                            tint = VenomColors.CrimsonAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Delete", color = VenomColors.CrimsonAccent)
                    }
                }
            }

            statusText?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isError) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessagesTabSection(
    alertConfig: MessageAlertConfig,
    onSaveAlerts: (MessageAlertConfig) -> Unit
) {
    val context = LocalContext.current
    val hasAccess = remember(alertConfig) { NotificationAlertFilter.isNotificationAccessGranted(context) }

    GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.EmeraldAccent) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "New Messages Alerts",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.TextPrimary
                    )
                    Text(
                        text = "Sirf jab tum 3.5+ sec chup ho — kisi baat ke beech kabhi nahi.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = alertConfig.alertsEnabled,
                    onCheckedChange = { onSaveAlerts(alertConfig.copy(alertsEnabled = it)) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.EmeraldAccent
                    )
                )
            }

            // Notification Access Permission Status Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (hasAccess) VenomColors.EmeraldAccent.copy(alpha = 0.10f)
                        else VenomColors.AmberAccent.copy(alpha = 0.12f)
                    )
                    .border(
                        1.dp,
                        if (hasAccess) VenomColors.EmeraldAccent.copy(alpha = 0.4f) else VenomColors.AmberAccent.copy(alpha = 0.5f),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (hasAccess) "Notification Access: Granted" else "Notification Access Required",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hasAccess) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                    modifier = Modifier.weight(1f)
                )
                if (!hasAccess) {
                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, VenomColors.AmberAccent)
                    ) {
                        Text("Grant", color = VenomColors.AmberAccent, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            val alertTestSpeaker = remember { com.venomai.free.triggers.VenomSpokenAnnouncer(context) }
            androidx.compose.runtime.DisposableEffect(alertTestSpeaker) {
                onDispose { alertTestSpeaker.release() }
            }
            OutlinedButton(
                onClick = {
                    alertTestSpeaker.speak("WhatsApp se test message aaya hai. Venom Messages Alerts bilkul theek kaam kar rahe hain.")
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, VenomColors.CyanAccent)
            ) {
                Text("Test Spoken Message Alert", color = VenomColors.CyanAccent, fontWeight = FontWeight.SemiBold)
            }

            Text(
                text = "In App Notifications Batao (Choose Apps)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = VenomColors.TextPrimary
            )
            if (alertConfig.allowedPackages.isEmpty()) {
                Text(
                    text = "Koi app chuna nahi hai — isliye Venom khud se kuch nahi batati.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextMuted
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                POPULAR_ALERT_APPS.forEach { (pkg, name) ->
                    val selected = pkg in alertConfig.allowedPackages
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) VenomColors.EmeraldAccent.copy(alpha = 0.18f) else VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (selected) VenomColors.EmeraldAccent else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                val next = alertConfig.allowedPackages.toMutableSet()
                                if (selected) next.remove(pkg) else next.add(pkg)
                                onSaveAlerts(alertConfig.copy(allowedPackages = next))
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (selected) "$name ✓" else name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) VenomColors.EmeraldAccent else VenomColors.TextPrimary
                        )
                    }
                }
            }

            Text(
                text = "Built-in Privacy & Anti-Spam Filters: Silent/ongoing notifications (music, downloads), group summaries, calls aur Venom ke apne alerts hamesha skipped rehte hain. OTP aane ki khabar di jati hai par code digits kabhi nahi padhe jate. Max 3 alerts/min per app. \"Mat batao\" bolne par persistent OFF ho jata hai.",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary
            )
        }
    }
}

@Composable
private fun SocialTabSection(
    socialConfig: SocialMediaConfig,
    scheduledPosts: List<ScheduledPostItem>,
    memoryTexts: List<String>,
    onSaveSocial: (SocialMediaConfig) -> Unit,
    onSchedulePost: (ScheduledPostItem) -> Unit,
    onDeleteScheduledPost: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var handle by remember(socialConfig) { mutableStateOf(socialConfig.handleWatermark) }
    var platform by remember(socialConfig) { mutableStateOf(socialConfig.defaultPlatform) }
    var dailyStory by remember(socialConfig) { mutableStateOf(socialConfig.dailyStoryEnabled) }
    var autoPost by remember(socialConfig) { mutableStateOf(socialConfig.autoPostEnabled) }
    var hourText by remember(socialConfig) { mutableStateOf(socialConfig.dailyStoryHour.toString()) }
    var latestPosterFile by remember { mutableStateOf<File?>(null) }
    var latestTopic by remember { mutableStateOf(PrivacyTopicFilter.pickSafeSingleWordTopic(memoryTexts)) }
    var latestQuote by remember { mutableStateOf(PrivacyTopicFilter.quoteForTopic(latestTopic)) }
    var socialStatus by remember { mutableStateOf<String?>(null) }

    GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.VioletAccent) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Social Media & Daily Story Studio",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = VenomColors.TextPrimary
            )

            OutlinedTextField(
                value = handle,
                onValueChange = { handle = it },
                label = { Text("Tumhara Handle (Poster watermark — khaali = no watermark)") },
                placeholder = { Text("@your_name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.VioletAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )

            Text(
                text = "Default Platform (Post kahan jayenge)",
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SocialPlatform.entries.forEach { p ->
                    val active = platform == p
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) VenomColors.VioletAccent.copy(alpha = 0.20f) else VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (active) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { platform = p }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = p.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) VenomColors.VioletAccent else VenomColors.TextPrimary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Daily Story (9:16 Morning Quote Poster)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = VenomColors.TextPrimary
                    )
                    Text(
                        text = "Safe 1-word interest se poster — naam, family, paisa, health, schedule strictly blocked.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = dailyStory,
                    onCheckedChange = { dailyStory = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.VioletAccent
                    )
                )
            }

            OutlinedTextField(
                value = hourText,
                onValueChange = { hourText = it.filter { c -> c.isDigit() }.take(2) },
                label = { Text("Daily Story Morning Hour (0-23, default 8)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.VioletAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto Post (Scheduled Publish)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = VenomColors.TextPrimary
                    )
                    Text(
                        text = "Phone locked ho ya publish fail ho toh Venom kabhi 'posted' nahi bolti — 'Ready (Not Posted)' dikhati hai.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = autoPost,
                    onCheckedChange = { autoPost = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.EmeraldAccent
                    )
                )
            }

            Button(
                onClick = {
                    val cfg = SocialMediaConfig(
                        handleWatermark = handle.trim(),
                        defaultPlatform = platform,
                        dailyStoryEnabled = dailyStory,
                        dailyStoryHour = (hourText.toIntOrNull() ?: 8).coerceIn(0, 23),
                        dailyStoryMinute = 0,
                        autoPostEnabled = autoPost
                    )
                    onSaveSocial(cfg)
                    socialStatus = "Social Media settings saved & Daily Story schedule synced."
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.VioletAccent,
                    contentColor = Color.White
                )
            ) {
                Text("Save Social Settings", fontWeight = FontWeight.Bold)
            }

            // Generate 9:16 Poster Now & Post
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val topic = PrivacyTopicFilter.pickSafeSingleWordTopic(memoryTexts)
                            val quote = PrivacyTopicFilter.quoteForTopic(topic)
                            val file = withContext(Dispatchers.IO) {
                                StoryPosterGenerator.generate9x16Poster(context, topic, quote, handle)
                            }
                            latestTopic = topic
                            latestQuote = quote
                            latestPosterFile = file
                            socialStatus = "9:16 Poster generated for topic '$topic'."
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.6f))
                ) {
                    Text("Generate 9:16 Now", color = VenomColors.CyanAccent, style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = {
                        val file = latestPosterFile
                        if (file == null || !file.exists()) {
                            socialStatus = "Pehle 'Generate 9:16 Now' tap karein."
                        } else {
                            val res = SocialShareLauncher.launchStoryShare(context, file, platform)
                            socialStatus = res.fold(
                                onSuccess = { it },
                                onFailure = { it.localizedMessage ?: "Ready (Not Posted)" }
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.6f))
                ) {
                    Text("Post to ${platform.label}", color = VenomColors.EmeraldAccent, style = MaterialTheme.typography.labelMedium)
                }
            }

            // Schedule Tomorrow 9:00 AM Quick Button
            OutlinedButton(
                onClick = {
                    val tomorrow9am = System.currentTimeMillis() + 24 * 60 * 60 * 1000L
                    onSchedulePost(
                        ScheduledPostItem(
                            topicWord = latestTopic,
                            quoteLine = latestQuote,
                            platform = platform,
                            scheduledAtMs = tomorrow9am,
                            status = "SCHEDULED",
                            posterPath = latestPosterFile?.absolutePath
                        )
                    )
                    socialStatus = "Story scheduled for ${platform.label}."
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, VenomColors.GlassBorder)
            ) {
                Text("Schedule Story (+24h)", color = VenomColors.TextPrimary, style = MaterialTheme.typography.labelMedium)
            }

            latestPosterFile?.takeIf { it.exists() }?.let { posterFile ->
                val bmp = remember(posterFile.absolutePath) {
                    runCatching { BitmapFactory.decodeFile(posterFile.absolutePath) }.getOrNull()
                }
                if (bmp != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.56f)
                            .aspectRatio(9f / 16f)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                            .align(Alignment.CenterHorizontally)
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "9:16 Daily Story Preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            socialStatus?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.EmeraldAccent
                )
            }
        }
    }

    // Scheduled Posts Queue
    GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Scheduled Posts (${scheduledPosts.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = VenomColors.TextPrimary
            )
            if (scheduledPosts.isEmpty()) {
                Text(
                    text = "Kuch scheduled nahi hai — Venom se bolo \"kal subah 9:00 baje ek story laga dena\" ya upar se schedule karo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            } else {
                val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
                scheduledPosts.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(VenomColors.GlassFill)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${item.topicWord} • ${item.platform.label} (${item.status})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.TextPrimary
                            )
                            Text(
                                text = "${fmt.format(Date(item.scheduledAtMs))} — ${item.quoteLine}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_trash),
                            contentDescription = "Delete scheduled post",
                            tint = VenomColors.CrimsonAccent,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { onDeleteScheduledPost(item.id) }
                        )
                    }
                }
            }
        }
    }
}
