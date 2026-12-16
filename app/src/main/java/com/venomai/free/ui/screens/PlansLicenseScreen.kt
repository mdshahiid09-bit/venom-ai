package com.venomai.free.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.remote.RtdbConnectionState
import com.venomai.free.security.LicenseKeyCryptoVault
import com.venomai.free.ui.components.GlassConfirmationDialog
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val LicenseObsidianBg = Color(0xFF050814)
private val LicenseCardBg = Color(0xFF0B1124)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlansLicenseScreen(
    uiState: VenomUiState,
    authUser: com.venomai.free.auth.VenomAuthUser? = null,
    onSignOut: () -> Unit = {},
    onBack: () -> Unit,
    onRefreshPlans: () -> Unit,
    onActivateLicense: (String) -> Unit,
    onReverifyLicense: () -> Unit,
    onClearLicense: () -> Unit,
    onOpenBuyPlan: () -> Unit,
    onOpenAdminCenter: () -> Unit = {}
) {
    val context = LocalContext.current
    val license = uiState.licenseState
    val rtdb = uiState.rtdbState
    val plans = rtdb.snapshot.plans
    val support = rtdb.snapshot.supportLinks
    val isLiveSynced = rtdb.connectionState == RtdbConnectionState.ONLINE_SYNCED

    var keyDraft by remember(license.licenseKeyId) { mutableStateOf(license.licenseKeyId) }
    var showClearDialog by remember { mutableStateOf(false) }
    var expandSupport by remember { mutableStateOf(false) }
    var expandHistory by remember { mutableStateOf(false) }
    var expandGuide by remember { mutableStateOf(false) }

    val statusColor = when (license.status) {
        LicenseStatus.ACTIVE -> VenomColors.EmeraldAccent
        LicenseStatus.EVALUATION -> VenomColors.AmberAccent
        LicenseStatus.EXPIRED, LicenseStatus.REVOKED, LicenseStatus.SUSPENDED, LicenseStatus.INVALID -> VenomColors.CrimsonAccent
        LicenseStatus.FREE -> VenomColors.CyanAccent
    }

    val salesBotUrl = remember(support) { support.effectiveSalesBotUrl() }
    val salesBotHandle = remember(salesBotUrl) {
        val slug = salesBotUrl.substringAfter("t.me/", "").substringBefore("?").trim('/')
        if (slug.isNotBlank()) "@$slug" else "@venom_zbot"
    }

    fun openExternalUrl(url: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        val normalized = if (clean.startsWith("https://") || clean.startsWith("http://") || clean.startsWith("mailto:")) {
            clean
        } else {
            "https://$clean"
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "Unable to open link.", Toast.LENGTH_SHORT).show()
        }
    }

    fun copyToClipboard(text: String, label: String) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            Toast.makeText(context, "$label copied!", Toast.LENGTH_SHORT).show()
        }
    }

    val proPlan = plans.firstOrNull { it.id.equals("PRO", ignoreCase = true) }
    val maxPlan = plans.firstOrNull { it.id.equals("MAX", ignoreCase = true) }
    val proInr = (proPlan?.effectivePriceInr() ?: 199.0).roundToInt().coerceAtLeast(1)
    val maxInr = (maxPlan?.effectivePriceInr() ?: 999.0).roundToInt().coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LicenseObsidianBg)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Obsidian Neon Header + Live RTDB Sync Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0F172A))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_arrow_back),
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = "Plans & License",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        text = "Account, vault verification & upgrades",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isLiveSynced) VenomColors.EmeraldAccent.copy(alpha = 0.15f)
                        else VenomColors.AmberAccent.copy(alpha = 0.15f)
                    )
                    .border(
                        1.dp,
                        if (isLiveSynced) VenomColors.EmeraldAccent.copy(alpha = 0.45f)
                        else VenomColors.AmberAccent.copy(alpha = 0.45f),
                        RoundedCornerShape(999.dp)
                    )
                    .clickable(onClick = onRefreshPlans)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = if (isLiveSynced) "● Live" else "● Sync",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isLiveSynced) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                )
                Icon(
                    painter = painterResource(id = R.drawable.ic_refresh),
                    contentDescription = "Sync RTDB",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        // 2. Verified Creator Master Admin Crown Card (100% Preserved)
        val isVerifiedMasterAdmin = com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(authUser)
        if (isVerifiedMasterAdmin && license.isAdminLicense()) {
            NeonSectionCard(
                borderColors = listOf(Color(0xFFF59E0B), Color(0xFFFDE047)),
                glowTint = Color(0xFFF59E0B)
            ) {
                Text(
                    text = "CREATOR ADMIN • LIFETIME UNLIMITED",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFFFBBF24)
                )
                Text(
                    text = "Verified Google account (${authUser?.email.orEmpty()}) has Master Admin lifetime access with Admin Command Center & all tools unlocked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFCBD5E1)
                )
                Button(
                    onClick = onOpenAdminCenter,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFF59E0B),
                        contentColor = Color(0xFF0F172A)
                    )
                ) {
                    Text("Open Admin Command Center →", fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        // 3. Account & Security Vault Card
        if (authUser != null) {
            val apiKeyRaw = uiState.settings.apiKey.trim()
            val geminiConnected = apiKeyRaw.length >= 8
            val geminiStatusText = if (geminiConnected) {
                "${apiKeyRaw.take(4)}••••${apiKeyRaw.takeLast(4)}"
            } else {
                "Not Set"
            }

            NeonSectionCard(
                borderColors = listOf(Color(0xFF38BDF8).copy(alpha = 0.65f), Color(0xFF6366F1).copy(alpha = 0.45f)),
                glowTint = Color(0xFF38BDF8)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = authUser.bestDisplayName(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = authUser.email.ifBlank { "Google Account" },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF38BDF8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "UID: ${authUser.shortUid()} • Bound to your plan",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Sign Out",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.CrimsonAccent
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF070C1B))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Gemini API Key", fontSize = 10.sp, color = Color(0xFF94A3B8))
                        Text(
                            text = if (geminiConnected) "● $geminiStatusText" else "● Not Set",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (geminiConnected) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(Color.White.copy(alpha = 0.1f))
                    )

                    Row(
                        modifier = Modifier.weight(1.15f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Venom License", fontSize = 10.sp, color = Color(0xFF94A3B8))
                            Text(
                                text = if (license.licenseKeyId.isNotBlank()) license.maskedKeyPreview() else "Free Tier",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor,
                                softWrap = true
                            )
                        }
                        if (license.licenseKeyId.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1E293B))
                                    .clickable { copyToClipboard(license.licenseKeyId, "License key") },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_copy),
                                    contentDescription = "Copy Key",
                                    tint = Color(0xFF38BDF8),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Current Plan Hero Status Card + Daily Talk-Time Visual Progress Bar
        NeonSectionCard(
            borderColors = listOf(statusColor.copy(alpha = 0.85f), Color(0xFF8B5CF6).copy(alpha = 0.45f)),
            glowTint = statusColor
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CURRENT PLAN",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF94A3B8),
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = license.formattedPlanTitle(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(statusColor.copy(alpha = 0.18f))
                        .border(1.dp, statusColor.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = license.status.name,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = statusColor
                    )
                }
            }

            if (license.isEvaluation) {
                Text(
                    text = "Temporary Evaluation: ${license.evaluationType.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.AmberAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Daily Talk-Time Visual Progress Bar (Real Data Only)
            val ent = uiState.currentEntitlements()
            val totalTools = com.venomai.free.data.live.GeminiLiveClient.getTotalDeclaredToolCount()
            if (ent.isAdminUnlimited || ent.dailyVoiceSecondsLimit < 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(VenomColors.EmeraldAccent.copy(alpha = 0.14f))
                        .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("∞", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = VenomColors.EmeraldAccent)
                    Text(
                        text = if (ent.isAdminUnlimited) {
                            "Unlimited Voice • All $totalTools Tools & Future Features (Lifetime)"
                        } else if (ent.futureFeaturesIncluded) {
                            "MAX Unlimited Voice • All $totalTools Tools + Upcoming Upgrades"
                        } else {
                            "PRO Unlimited Voice • All $totalTools Tools Unlocked"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFE2E8F0),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                val limitSec = ent.dailyVoiceSecondsLimit.coerceAtLeast(60)
                val usedSec = uiState.dailyVoiceSecondsUsed.coerceIn(0, limitSec)
                val progress = (usedSec.toFloat() / limitSec.toFloat()).coerceIn(0f, 1f)
                val usedTxt = PlanEntitlementEngine.formatSecondsShort(usedSec)
                val limitTxt = PlanEntitlementEngine.formatMinutesShort(limitSec / 60)
                val toolsTxt = if (ent.allToolsAllowed) "Unlocked" else "Locked"
                val premTxt = if (rtdb.snapshot.freePlanPolicy.allowPremiumFeaturesOnFree) "Unlocked" else "Locked"

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF070C1B))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Today's Live Talk Time",
                            fontSize = 11.sp,
                            color = Color(0xFF94A3B8),
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "$usedTxt / $limitTxt",
                            fontSize = 11.sp,
                            color = Color(0xFF38BDF8),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF1E293B))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceAtLeast(0.03f))
                                .height(7.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        if (progress > 0.85f) listOf(Color(0xFFF59E0B), Color(0xFFEF4444))
                                        else listOf(Color(0xFF38BDF8), Color(0xFF8B5CF6))
                                    )
                                )
                        )
                    }
                    Text(
                        text = "Tools: $toolsTxt • Premium Features: $premTxt",
                        fontSize = 11.sp,
                        color = Color(0xFFCBD5E1)
                    )
                }
            }

            if (license.licenseKeyId.isNotBlank()) {
                val maxDevicesLabel = if (license.isAdminLicense() || license.maxDevices >= 999) {
                    "Unlimited"
                } else {
                    license.maxDevices.toString()
                }
                Text(
                    text = "Validity: ${license.formattedExpiry()}  •  Max Devices: $maxDevicesLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )
            }

            if (license.entitlements.isNotEmpty() && license.hasActivePaidOrEvalAccess()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    license.entitlements.forEach { badge ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(VenomColors.EmeraldAccent.copy(alpha = 0.14f))
                                .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = badge,
                                fontSize = 11.sp,
                                color = VenomColors.EmeraldAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (!license.errorMessage.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(VenomColors.CrimsonAccent.copy(alpha = 0.14f))
                        .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = license.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 5. Activate or Verify License Key Vault (Paste + Clear + Zero Clipping)
        NeonSectionCard(
            borderColors = listOf(Color(0xFF8B5CF6).copy(alpha = 0.7f), Color(0xFFEC4899).copy(alpha = 0.45f)),
            glowTint = Color(0xFF8B5CF6)
        ) {
            Text(
                text = "Activate or Verify License Key",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
            Text(
                text = "Paste your VENOM-PRO / VENOM-MAX key from $salesBotHandle. Sealed locally with AES-256-GCM + device-bound HMAC.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF94A3B8)
            )

            if (license.licenseKeyId.isNotBlank()) {
                val keyHashShort = remember(license.licenseKeyId) {
                    LicenseKeyCryptoVault.hashLicenseKeySha256(license.licenseKeyId).take(12).uppercase()
                }
                Text(
                    text = "Vault Sealed: ${LicenseKeyCryptoVault.maskLicenseKey(license.licenseKeyId)} • SHA-256: $keyHashShort…",
                    fontSize = 11.sp,
                    color = VenomColors.EmeraldAccent,
                    fontWeight = FontWeight.SemiBold,
                    softWrap = true
                )
            }

            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it.trim() },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("VENOM-PRO-XXXX-XXXX-XXXX", color = Color(0xFF64748B), fontSize = 13.sp) },
                trailingIcon = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        if (keyDraft.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1E293B))
                                    .clickable { keyDraft = "" },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("✕", fontSize = 11.sp, color = Color(0xFFCBD5E1), fontWeight = FontWeight.Bold)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF38BDF8).copy(alpha = 0.18f))
                                .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .clickable {
                                    runCatching {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        val clip = cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
                                        if (clip.isNotBlank()) keyDraft = clip
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Paste", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8))
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFFA855F7),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color(0xFF070C1B),
                    unfocusedContainerColor = Color(0xFF070C1B)
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onActivateLicense(LicenseKeyCryptoVault.normalizeLicenseKey(keyDraft)) },
                    enabled = keyDraft.isNotBlank() && !license.isVerifying,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF8B5CF6),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (license.isVerifying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Verifying...", fontWeight = FontWeight.Bold, maxLines = 1)
                    } else {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_key),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Activate / Verify", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }

                if (license.licenseKeyId.isNotBlank()) {
                    OutlinedButton(
                        onClick = onReverifyLicense,
                        enabled = !license.isVerifying,
                        modifier = Modifier.height(48.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_refresh),
                            contentDescription = "Re-verify",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (license.licenseKeyId.isNotBlank()) {
                OutlinedButton(
                    onClick = { showClearDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Remove Key & Switch to Free Tier",
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.SemiBold,
                        softWrap = true
                    )
                }
            }
        }

        // 6. Single Big Glowing Upgrade / View Plans Showcase Card (No Duplicate Catalog!)
        NeonSectionCard(
            borderColors = listOf(Color(0xFF38BDF8), Color(0xFFA855F7), Color(0xFFF59E0B)),
            glowTint = Color(0xFFA855F7)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Upgrade to Venom PRO / MAX",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        text = "Unlimited Voice, all 85+ Tools, 25+ Moods & Telegram Automation",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1)
                    )
                }
            }

            // Live RTDB Price & Highlight Mini-Cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF070C1B))
                        .border(1.2.dp, Color(0xFFA855F7).copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenBuyPlan)
                        .padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Venom PRO", fontSize = 12.sp, color = Color(0xFFD8B4FE), fontWeight = FontWeight.ExtraBold)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFA855F7).copy(alpha = 0.2f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("₹$proInr / Month", fontSize = 14.sp, color = Color.White, fontWeight = FontWeight.ExtraBold)
                    }
                    val proMiniList = proPlan?.benefits?.takeIf { it.isNotEmpty() }?.take(3)
                        ?: listOf("Unlimited Live Voice", "All 85+ Tools & Moods")
                    proMiniList.forEach { item ->
                        Text(
                            text = "✓ $item",
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            color = Color(0xFFCBD5E1),
                            softWrap = true
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF070C1B))
                        .border(1.2.dp, Color(0xFFF59E0B).copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenBuyPlan)
                        .padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Venom MAX", fontSize = 12.sp, color = Color(0xFFFDE68A), fontWeight = FontWeight.ExtraBold)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFF59E0B).copy(alpha = 0.2f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("₹$maxInr / Year", fontSize = 14.sp, color = Color.White, fontWeight = FontWeight.ExtraBold)
                    }
                    val maxMiniList = maxPlan?.benefits?.takeIf { it.isNotEmpty() }?.take(3)
                        ?: listOf("365 Days Full Access", "All Future Upgrades")
                    maxMiniList.forEach { item ->
                        Text(
                            text = "✓ $item",
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            color = Color(0xFFCBD5E1),
                            softWrap = true
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFF8B5CF6))))
                    .clickable(onClick = onOpenBuyPlan)
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Explore Plans & Upgrade",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            }

            OutlinedButton(
                onClick = { openExternalUrl(salesBotUrl) },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.55f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "Buy Direct on Telegram Bot ($salesBotHandle)",
                    color = Color(0xFF38BDF8),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    softWrap = true
                )
            }
        }

        // 7A. Collapsible: 4-Step Telegram Licensing Guide (Horizontal Swipeable Cards)
        CollapsibleNeonAccordion(
            title = "How to Buy & Activate (4 Steps)",
            subtitle = "Swipeable Telegram Bot & UPI QR guide",
            expanded = expandGuide,
            onToggle = { expandGuide = !expandGuide }
        ) {
            TelegramPurchaseStepsCarousel(
                botHandleDisplay = salesBotHandle,
                onOpenBot = { openExternalUrl(salesBotUrl) },
                onActivateKey = { expandGuide = false }
            )
            Text(
                text = "Device Policy: Default 1 authorized device per paid key. BYOK Notice: Every plan uses your own Gemini API key.",
                fontSize = 11.sp,
                color = Color(0xFF94A3B8)
            )
        }

        // 7B. Collapsible: Owner Support Channels
        CollapsibleNeonAccordion(
            title = "Owner Support & Contact Links",
            subtitle = "Telegram, WhatsApp & Email",
            expanded = expandSupport,
            onToggle = { expandSupport = !expandSupport }
        ) {
            Text(
                text = support.supportNote.ifBlank {
                    "Need help with your license or device transfer? Reach out via official support channels below."
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFCBD5E1)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { openExternalUrl(salesBotUrl) },
                    border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Telegram Bot ($salesBotHandle)", color = Color(0xFF38BDF8), fontSize = 12.sp)
                }
                if (support.whatsappUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = { openExternalUrl(support.whatsappUrl) },
                        border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("WhatsApp Support", color = VenomColors.EmeraldAccent, fontSize = 12.sp)
                    }
                }
                if (support.telegramUrl.isNotBlank() && !support.telegramUrl.equals(salesBotUrl, ignoreCase = true)) {
                    OutlinedButton(
                        onClick = { openExternalUrl(support.telegramUrl) },
                        border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Telegram Support", color = Color(0xFF38BDF8), fontSize = 12.sp)
                    }
                }
                if (support.supportEmail.isNotBlank()) {
                    OutlinedButton(
                        onClick = { openExternalUrl("mailto:${support.supportEmail}") },
                        border = BorderStroke(1.dp, Color(0xFFA855F7).copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Email Support", color = Color(0xFFC084FC), fontSize = 12.sp)
                    }
                }
            }
        }

        // 7C. Collapsible: License Verification History
        CollapsibleNeonAccordion(
            title = "License Verification History",
            subtitle = "${license.history.size} recorded check(s)",
            expanded = expandHistory,
            onToggle = { expandHistory = !expandHistory }
        ) {
            if (license.history.isEmpty()) {
                Text(
                    text = "No license activations or checks recorded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )
            } else {
                val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    license.history.take(6).forEach { h ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF070C1B))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${fmt.format(Date(h.timestampMs))} • ${h.keyPreview}",
                                fontSize = 11.sp,
                                color = Color(0xFFCBD5E1),
                                softWrap = true,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${h.plan} (${h.status})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF38BDF8)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
    }

    if (showClearDialog) {
        GlassConfirmationDialog(
            iconRes = R.drawable.ic_trash,
            title = "Remove Active Key?",
            message = "This clears the stored license key on this device and switches back to the Free tier.",
            confirmText = "Remove Key",
            accentColor = VenomColors.CrimsonAccent,
            onConfirm = {
                showClearDialog = false
                keyDraft = ""
                onClearLicense()
            },
            onDismiss = { showClearDialog = false }
        )
    }
}

@Composable
private fun NeonSectionCard(
    borderColors: List<Color>,
    glowTint: Color,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        glowTint.copy(alpha = 0.12f),
                        LicenseCardBg,
                        Color(0xFF070B18)
                    )
                )
            )
            .border(1.3.dp, Brush.horizontalGradient(borderColors), RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        content()
    }
}

@Composable
private fun CollapsibleNeonAccordion(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(LicenseCardBg)
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = Color(0xFF94A3B8)
                )
            }
            Text(
                text = if (expanded) "▲" else "▼",
                fontSize = 12.sp,
                color = Color(0xFF38BDF8),
                fontWeight = FontWeight.Bold
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
            }
        }
    }
}
