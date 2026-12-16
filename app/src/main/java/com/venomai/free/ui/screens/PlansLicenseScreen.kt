package com.venomai.free.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanTier
import com.venomai.free.security.LicenseKeyCryptoVault
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.remote.RtdbConnectionState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.GlassConfirmationDialog
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    var keyDraft by remember(license.licenseKeyId) { mutableStateOf(license.licenseKeyId) }
    var showClearDialog by remember { mutableStateOf(false) }

    val statusColor = when (license.status) {
        LicenseStatus.ACTIVE -> VenomColors.EmeraldAccent
        LicenseStatus.EVALUATION -> VenomColors.AmberAccent
        LicenseStatus.EXPIRED, LicenseStatus.REVOKED, LicenseStatus.SUSPENDED, LicenseStatus.INVALID -> VenomColors.CrimsonAccent
        LicenseStatus.FREE -> VenomColors.CyanAccent
    }

    fun openExternalUrl(url: String) {
        val clean = url.trim()
        if (!clean.startsWith("https://") && !clean.startsWith("http://") && !clean.startsWith("mailto:")) return
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clean)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            // No handler installed
        }
    }

    SectionScaffold(
        title = "Plans & License",
        subtitle = "Free, Pro & Max tiers, key verification & support",
        onBack = onBack,
        extraBottomPadding = 32.dp
    ) {
        // 0A. Verified Creator Master Admin Crown Card (Zero License Key Required)
        val isVerifiedMasterAdmin = com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(authUser)
        if (isVerifiedMasterAdmin && license.isAdminLicense()) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = Color(0xFFF59E0B).copy(alpha = 0.85f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CREATOR ADMIN • LIFETIME UNLIMITED",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFF59E0B)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Aapka verified Google account (${authUser?.email.orEmpty()}) Master Admin hai — koi license key activate karne ki zaroorat nahi. Free, Pro aur Max se bhi zyada exclusive Admin benefits (10,000-char Custom Instructions, 500 Memories Vault, Unlimited Voice & Tools, Admin Command Center + 5 Admin AI Tools) lifetime unlocked hain.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onOpenAdminCenter,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFF59E0B),
                        contentColor = Color(0xFF111827)
                    )
                ) {
                    Text("Open Admin Command Center →", fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        // 0. Signed-In Google Account & Key Ownership Clarity Card
        if (authUser != null) {
            val apiKeyRaw = uiState.settings.apiKey.trim()
            val geminiStatusText = if (apiKeyRaw.length >= 8) {
                "Connected (${apiKeyRaw.take(4)}••••${apiKeyRaw.takeLast(4)})"
            } else {
                "Not Set (Settings -> API Key)"
            }
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.CyanAccent.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = authUser.bestDisplayName(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = authUser.email.ifBlank { "Google Account" },
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.CyanAccent
                        )
                        Text(
                            text = "UID: ${authUser.shortUid()} • Strictly bound to your plan",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.7f))
                    ) {
                        Text(
                            "Sign Out",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.CrimsonAccent
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(VenomColors.GlassFill)
                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Gemini API Key (AIza...)", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                        Text(
                            geminiStatusText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (apiKeyRaw.isNotEmpty()) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Venom License (VNM-...)", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextSecondary)
                        Text(
                            if (license.licenseKeyId.isNotBlank()) "${license.maskedKeyPreview()} (${license.planTier.label})"
                            else "Free Tier (No Key)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = statusColor
                        )
                    }
                }
            }
        }

        // 1. Current Plan & License Status Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = statusColor.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Current Plan: ${license.formattedPlanTitle()}",
                        style = MaterialTheme.typography.titleLarge,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (license.isAdminLicense()) {
                            "Owner Master Access · Lifetime & Unlimited privileges active."
                        } else {
                            "Signed in with Google • Free tier works immediately, or activate Pro/Max key below."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(statusColor.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = license.status.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (license.isEvaluation) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Temporary Evaluation: ${license.evaluationType.label} (not a paid purchase).",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.AmberAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }

            val ent = uiState.currentEntitlements()
            val usageLabel = if (ent.isAdminUnlimited) {
                "ADMIN UNLIMITED (${license.formattedExpiry()}): Unlimited Voice • All ${com.venomai.free.data.live.GeminiLiveClient.getTotalDeclaredToolCount()} Tools, Capacity & Future Features Included Forever"
            } else if (ent.dailyVoiceSecondsLimit < 0) {
                if (ent.futureFeaturesIncluded) {
                    "MAX (1 Year): Unlimited Voice • All ${com.venomai.free.data.live.GeminiLiveClient.getTotalDeclaredToolCount()} Tools & Current + Upcoming New Features INCLUDED"
                } else {
                    "PRO (1 Month): Unlimited Voice • All ${com.venomai.free.data.live.GeminiLiveClient.getTotalDeclaredToolCount()} Tools & All Current Features UNLOCKED"
                }
            } else {
                val usedTxt = PlanEntitlementEngine.formatSecondsShort(uiState.dailyVoiceSecondsUsed)
                val limitTxt = PlanEntitlementEngine.formatMinutesShort(ent.dailyVoiceSecondsLimit / 60)
                val toolsTxt = if (ent.allToolsAllowed) "UNLOCKED" else "LOCKED"
                val premiumTxt = if (rtdb.snapshot.freePlanPolicy.allowPremiumFeaturesOnFree) "UNLOCKED" else "LOCKED"
                "Today's Talk Time: $usedTxt / $limitTxt (Live Talk Only) • Tools: $toolsTxt • Premium: $premiumTxt"
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = usageLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (ent.allToolsAllowed) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "BYOK Notice: Every plan (Free, Pro & Max) uses your own Gemini API key. Paid plans unlock app intelligence, models, and automation limits.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )
            if (license.licenseKeyId.isNotBlank()) {
                val maxDevicesLabel = if (license.isAdminLicense() || license.maxDevices >= 999) {
                    "Unlimited"
                } else {
                    license.maxDevices.toString()
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Key: ${license.maskedKeyPreview()} • Validity: ${license.formattedExpiry()} • Max Devices: $maxDevicesLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextMuted
                )
            }

            if (license.entitlements.isNotEmpty() && license.hasActivePaidOrEvalAccess()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    license.entitlements.forEach { ent ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(VenomColors.EmeraldAccent.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = ent,
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.EmeraldAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onOpenBuyPlan,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.EmeraldAccent,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_spark),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Buy / Upgrade Plan (Guide & Contacts)", fontWeight = FontWeight.Bold)
            }

            if (!license.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = license.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.CrimsonAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 2. Enter & Verify License Key Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Activate or Verify License Key",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Enter the key issued by ${DeveloperIdentity.DEVELOPER_NAME} after manual payment verification. Keys are sealed locally with AES-256-GCM + device-bound HMAC-SHA256 anti-tamper protection.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )
            if (license.licenseKeyId.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                val keyHashShort = remember(license.licenseKeyId) {
                    LicenseKeyCryptoVault.hashLicenseKeySha256(license.licenseKeyId).take(12).uppercase()
                }
                Text(
                    text = "Vault Sealed: ${LicenseKeyCryptoVault.maskLicenseKey(license.licenseKeyId)} • SHA-256: $keyHashShort…",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.EmeraldAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it.trim() },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("e.g. VENOM-PRO-XXXX-XXXX-XXXX") },
                trailingIcon = {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
                                if (clip.isNotBlank()) keyDraft = clip
                            }
                        },
                        modifier = Modifier.padding(end = 6.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Paste", style = MaterialTheme.typography.labelSmall)
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.VioletAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(10.dp))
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
                        containerColor = VenomColors.VioletAccent,
                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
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
                        Text("Verifying...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_key),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Activate / Verify", fontWeight = FontWeight.Bold)
                    }
                }

                if (license.licenseKeyId.isNotBlank()) {
                    OutlinedButton(
                        onClick = onReverifyLicense,
                        enabled = !license.isVerifying,
                        modifier = Modifier.height(48.dp),
                        border = BorderStroke(1.dp, VenomColors.GlassBorder),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_refresh),
                            contentDescription = "Re-verify",
                            tint = VenomColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (license.licenseKeyId.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showClearDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Remove Key & Switch to Free Tier",
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 3. Published Plan Catalog (FREE / PRO / MAX from RTDB — ZERO fake prices)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Published Plan Catalog",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when (rtdb.connectionState) {
                            RtdbConnectionState.ONLINE_SYNCED -> "Live from Firebase RTDB"
                            RtdbConnectionState.OFFLINE_CACHED -> "Cached snapshot (offline fallback)"
                            RtdbConnectionState.SYNCING -> "Syncing published plans..."
                            else -> "Live RTDB catalog unavailable"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextMuted
                    )
                }
                OutlinedButton(
                    onClick = onRefreshPlans,
                    border = BorderStroke(1.dp, VenomColors.GlassBorder),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_refresh),
                        contentDescription = "Refresh",
                        tint = VenomColors.VioletAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Refresh", style = MaterialTheme.typography.labelMedium, color = VenomColors.VioletAccent)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (plans.isEmpty()) {
                Text(
                    text = "Admin-published plan catalog is not available right now. Free tier remains fully usable without login or a paid key. Tap Refresh once plans are published.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    plans.forEach { plan ->
                        val isCurrent = license.planTier.name.equals(plan.id, ignoreCase = true)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isCurrent) VenomColors.VioletAccent.copy(alpha = 0.12f)
                                    else Color(0x0E475569)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isCurrent) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${plan.name} (${plan.id})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = VenomColors.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                val inrLabel = if (plan.id.equals("FREE", ignoreCase = true)) {
                                    "₹0 / Free"
                                } else {
                                    plan.formatInrSummary()
                                }
                                Text(
                                    text = if (plan.available) inrLabel else "Unavailable",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (plan.available) VenomColors.EmeraldAccent else VenomColors.TextMuted,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            val displayLimitNote = if (plan.id.equals("FREE", ignoreCase = true)) {
                                val fp = rtdb.snapshot.freePlanPolicy
                                val fpLimit = PlanEntitlementEngine.formatMinutesShort(fp.dailyVoiceMinutes.coerceIn(1, 1440))
                                val tStatus = if (fp.allowToolsOnFree) "Tools UNLOCKED" else "Tools LOCKED"
                                val pStatus = if (fp.allowPremiumFeaturesOnFree) "Premium UNLOCKED" else "Premium LOCKED"
                                "$fpLimit/day live talk time (Talk-Only) • $tStatus • $pStatus"
                            } else {
                                plan.dailyLimitNote
                            }
                            if (displayLimitNote.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = displayLimitNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextMuted
                                )
                            }
                            if (plan.benefits.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                plan.benefits.forEach { b ->
                                    Text(
                                        text = "• $b",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VenomColors.TextSecondary
                                    )
                                }
                            }
                            if (plan.available && !plan.id.equals("FREE", ignoreCase = true) && !isCurrent) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = onOpenBuyPlan,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VenomColors.VioletAccent,
                                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = "Buy ${plan.name} (${plan.formatInrSummary()})",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Upgrade & Owner Support (Manual Payment Verification Only)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Upgrade & Owner Support",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = support.supportNote.ifBlank {
                    "Pro & Max payments are verified manually by ${DeveloperIdentity.DEVELOPER_NAME}. After verification, you receive a license key to activate above."
                },
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )

            val salesBotUrl = support.effectiveSalesBotUrl()
            val salesBotHandle = salesBotUrl.substringAfter("t.me/", "").substringBefore("?").trim('/').let {
                if (it.isNotBlank()) "@$it" else "@venom_zbot"
            }

            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = { openExternalUrl(salesBotUrl) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF0284C7),
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_external_link),
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Buy via Official Telegram Bot ($salesBotHandle)", fontWeight = FontWeight.Bold)
            }

            val hasSupportLinks = support.whatsappUrl.isNotBlank() ||
                support.telegramUrl.isNotBlank() ||
                support.supportEmail.isNotBlank()

            if (hasSupportLinks) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (support.whatsappUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = { openExternalUrl(support.whatsappUrl) },
                            border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_external_link),
                                contentDescription = null,
                                tint = VenomColors.EmeraldAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("WhatsApp Support", color = VenomColors.EmeraldAccent)
                        }
                    }
                    if (support.telegramUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = { openExternalUrl(support.telegramUrl) },
                            border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_external_link),
                                contentDescription = null,
                                tint = VenomColors.CyanAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Telegram Support", color = VenomColors.CyanAccent)
                        }
                    }
                    if (support.supportEmail.isNotBlank()) {
                        OutlinedButton(
                            onClick = { openExternalUrl("mailto:${support.supportEmail}") },
                            border = BorderStroke(1.dp, VenomColors.VioletAccent.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Email: ${support.supportEmail}", color = VenomColors.VioletAccent)
                        }
                    }
                }
            }
        }

        // 5. License History
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "License Verification History",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (license.history.isEmpty()) {
                Text(
                    text = "No license activations or checks recorded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextMuted
                )
            } else {
                val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    license.history.take(6).forEach { h ->
                        Text(
                            text = "${fmt.format(Date(h.timestampMs))} • ${h.keyPreview} -> ${h.plan} (${h.status})",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                }
            }
        }

        // 6. Help, Guide & Honest Security Notice
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Help & Licensing Guide",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "1. Free Plan: Always usable with zero login or key.\n" +
                    "2. How to Buy (Telegram Bot @venom_zbot): Tap 'Buy / Upgrade Plan' or open @venom_zbot -> tap Start -> pick PRO or MAX -> pay via the locked UPI QR -> send your 12-digit UTR number in the bot chat.\n" +
                    "3. Instant Key Delivery: Once verified, the bot sends your real VENOM-PRO / VENOM-MAX key. Tap 'Paste' above and 'Activate License Key' to unlock immediately.\n" +
                    "4. Device Policy: Default 1 authorized device per paid license. Same-device re-verification is allowed; device transfer requires owner approval.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )
        }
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
