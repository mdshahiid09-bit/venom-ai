package com.venomai.free.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuyPlanScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onRefreshSupport: () -> Unit,
    onGoToActivateKey: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val rtdb = uiState.rtdbState.snapshot
    val support = rtdb.supportLinks
    val plans = rtdb.plans

    var selectedTier by remember { mutableStateOf("PRO") }
    val selectedPlanData = plans.firstOrNull { it.id.equals(selectedTier, ignoreCase = true) }

    val orderMessage = remember(selectedTier, selectedPlanData) {
        val pricePart = selectedPlanData?.priceDisplay?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
        "Hi ${DeveloperIdentity.DEVELOPER_NAME}, mujhe ${DeveloperIdentity.APP_NAME} ka $selectedTier Plan$pricePart buy karna hai. Please payment details aur license key share karein."
    }

    fun openContactUrl(rawUrl: String, appendWhatsAppText: Boolean = false) {
        val clean = rawUrl.trim()
        if (!clean.startsWith("https://") && !clean.startsWith("http://") && !clean.startsWith("mailto:")) {
            onFeedback("Invalid contact link configured by admin.")
            return
        }
        val finalUrl = if (appendWhatsAppText && clean.contains("wa.me", ignoreCase = true) && !clean.contains("text=")) {
            val sep = if (clean.contains("?")) "&" else "?"
            "$clean${sep}text=${Uri.encode(orderMessage)}"
        } else {
            clean
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            onFeedback("No app found to open this contact link.")
        }
    }

    fun copyOrderMessage() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Venom AI Plan Request", orderMessage))
        onFeedback("$selectedTier plan request message copied!")
    }

    SectionScaffold(
        title = "Buy / Upgrade Plan",
        subtitle = "Step-by-step purchase guide & official owner contacts",
        onBack = onBack
    ) {
        // 1. Choose Plan Tier (PRO 1 Month vs MAX 1 Year)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "1. Choose Your Plan",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            listOf(
                Triple(
                    "PRO",
                    "1 Month Full Access",
                    "Unlimited daily voice chat + ALL 21 device/memory tools + ALL current features unlocked (Girlfriend Mode, 2500-char Custom Instructions, all 5 models, 8 voices & 8 ORBs)."
                ),
                Triple(
                    "MAX",
                    "1 Year + Future Features",
                    "Includes ALL PRO benefits PLUS all upcoming new Venom AI features free to use for 1 full year."
                )
            ).forEach { (tier, duration, desc) ->
                val isSelected = selectedTier == tier
                val rtdbPlan = plans.firstOrNull { it.id.equals(tier, ignoreCase = true) }
                val priceLabel = rtdbPlan?.priceDisplay?.takeIf { it.isNotBlank() } ?: "Contact Owner for Price"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isSelected) VenomColors.VioletAccent.copy(alpha = 0.14f)
                            else Color(0x0E475569)
                        )
                        .border(
                            width = 1.5.dp,
                            color = if (isSelected) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { selectedTier = tier }
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$tier PLAN • $duration",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = priceLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.EmeraldAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Note: Every plan (Free, Pro & Max) uses your own Gemini API key (BYOK).",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )
        }

        // 2. Contact Admin / Owner Channels (Synced from RTDB /public/support)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.45f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "2. Contact ${DeveloperIdentity.DEVELOPER_NAME} to Buy $selectedTier",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(
                    onClick = onRefreshSupport,
                    border = BorderStroke(1.dp, VenomColors.GlassBorder),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_refresh),
                        contentDescription = "Refresh contacts",
                        tint = VenomColors.VioletAccent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = support.supportNote.ifBlank {
                    "Message ${DeveloperIdentity.DEVELOPER_NAME} on any official channel below with your selected plan ($selectedTier). Payment is verified manually and your license key is generated for that exact plan."
                },
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))

            val hasAnyContact = support.whatsappUrl.isNotBlank() ||
                support.telegramUrl.isNotBlank() ||
                support.instagramUrl.isNotBlank() ||
                support.supportEmail.isNotBlank()

            if (!hasAnyContact) {
                Text(
                    text = "Admin contact links (WhatsApp / Telegram / Instagram) are not published yet in RTDB. Tap Refresh once published.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.AmberAccent
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (support.whatsappUrl.isNotBlank()) {
                        Button(
                            onClick = { openContactUrl(support.whatsappUrl, appendWhatsAppText = true) },
                            colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(painter = painterResource(id = R.drawable.ic_external_link), contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("WhatsApp", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (support.telegramUrl.isNotBlank()) {
                        Button(
                            onClick = { openContactUrl(support.telegramUrl) },
                            colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(painter = painterResource(id = R.drawable.ic_external_link), contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Telegram", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (support.instagramUrl.isNotBlank()) {
                        Button(
                            onClick = { openContactUrl(support.instagramUrl) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEC4899), contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(painter = painterResource(id = R.drawable.ic_external_link), contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Instagram", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (support.supportEmail.isNotBlank()) {
                        OutlinedButton(
                            onClick = { openContactUrl("mailto:${support.supportEmail}") },
                            border = BorderStroke(1.dp, VenomColors.VioletAccent.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Email: ${support.supportEmail}", color = VenomColors.VioletAccent)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = ::copyOrderMessage,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, VenomColors.GlassBorder),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(painter = painterResource(id = R.drawable.ic_copy), contentDescription = null, tint = VenomColors.TextPrimary, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy $selectedTier Plan Request Message", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            }
        }

        // 3. Complete Step-by-Step Guide & Licensing Rules
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "3. Complete Step-by-Step Purchase & Licensing Guide",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Step 1 — Select Plan: Decide between PRO (1 Month, all 21 tools + all current features + unlimited voice) or MAX (1 Year + all upcoming new features).\n\n" +
                    "Step 2 — Contact ${DeveloperIdentity.DEVELOPER_NAME}: Tap WhatsApp, Telegram, Instagram, or Email above and send your selected plan request.\n\n" +
                    "Step 3 — Payment & Verification: Complete payment using the details shared by ${DeveloperIdentity.DEVELOPER_NAME}. Payment is verified manually by the owner (no fake auto-payment).\n\n" +
                    "Step 4 — Receive & Activate Key: You will receive a unique license key matching your plan (PRO or MAX). Open 'Plans & License' -> paste the key -> tap 'Activate / Verify'.\n\n" +
                    "Step 5 — How Licensing Works:\n" +
                    "• Free Plan: 1 hour/day voice chat only (admin-customizable); all 21 tools & advanced features stay locked.\n" +
                    "• PRO Plan: Unlocks all 21 tools & current features with unlimited voice for 30 days.\n" +
                    "• MAX Plan: Unlocks PRO benefits + all future new features for 365 days.\n" +
                    "• Device Limit: 1 authorized device by default (same-device re-verification allowed; transfer needs owner approval).\n" +
                    "• Expiry / Revoke: If expired, suspended, or revoked, the app automatically reverts to Free tier.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onGoToActivateKey,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.VioletAccent, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(painter = painterResource(id = R.drawable.ic_key), contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Already Have a Key? Activate Now", fontWeight = FontWeight.Bold)
            }
        }
    }
}
