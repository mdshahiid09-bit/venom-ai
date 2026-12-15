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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.remote.RtdbConnectionState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import kotlin.math.roundToInt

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
    val isLiveSynced = uiState.rtdbState.connectionState == RtdbConnectionState.ONLINE_SYNCED

    var selectedTier by remember { mutableStateOf("PRO") }

    fun openExternalUrl(rawUrl: String, label: String, prefilledMsg: String? = null) {
        val clean = rawUrl.trim()
        if (clean.isEmpty()) {
            onFeedback("$label link is not configured by owner yet.")
            return
        }
        val finalUrl = if (prefilledMsg != null && clean.contains("wa.me", ignoreCase = true) && !clean.contains("text=")) {
            val sep = if (clean.contains("?")) "&" else "?"
            "$clean${sep}text=${Uri.encode(prefilledMsg)}"
        } else clean
        val normalized = if (finalUrl.startsWith("http://") || finalUrl.startsWith("https://") || finalUrl.startsWith("mailto:")) {
            finalUrl
        } else "https://$finalUrl"
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            onFeedback("Unable to open $label.")
        }
    }

    fun copyText(text: String, label: String) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            onFeedback("$label copied!")
        }
    }

    val selectedPlan = plans.firstOrNull { it.id.equals(selectedTier, ignoreCase = true) }
    val selectedSummary = selectedPlan?.formatInrSummary()
        ?: if (selectedTier == "MAX") "₹499 / 365 Days" else "₹99 / 30 Days"
    val buyMessage = "Hi ${DeveloperIdentity.DEVELOPER_NAME}, I want to buy Venom AI $selectedTier Plan ($selectedSummary)."

    SectionScaffold(
        title = "Buy Venom AI Plan",
        subtitle = "100% Pure INR (₹) pricing • Live Firebase RTDB sync",
        onBack = onBack
    ) {
        // Live Sync Status Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isLiveSynced) VenomColors.EmeraldAccent.copy(alpha = 0.16f)
                        else VenomColors.AmberAccent.copy(alpha = 0.16f)
                    )
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (isLiveSynced) "● Live Synced (INR ₹)" else "● Offline Cache (INR ₹)",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isLiveSynced) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }
            OutlinedButton(
                onClick = onRefreshSupport,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Refresh Prices", style = MaterialTheme.typography.labelMedium)
            }
        }

        // Stacked Sleek INR Plan Cards
        listOf("PRO", "MAX").forEach { tierId ->
            val rtdbPlan = plans.firstOrNull { it.id.equals(tierId, ignoreCase = true) }
            val isSelected = selectedTier == tierId
            val accent = if (tierId == "MAX") VenomColors.AmberAccent else VenomColors.CyanAccent
            val badge = if (tierId == "MAX") "BEST VALUE" else "MOST POPULAR"
            val baseInr = (rtdbPlan?.basePriceInr() ?: if (tierId == "MAX") 499.0 else 99.0).roundToInt()
            val effInr = (rtdbPlan?.effectivePriceInr() ?: baseInr.toDouble()).roundToInt()
            val disc = rtdbPlan?.safeDiscountPercent() ?: 0
            val cycle = rtdbPlan?.billingCycle?.ifBlank { if (tierId == "MAX") "365 Days" else "30 Days" }
                ?: if (tierId == "MAX") "365 Days" else "30 Days"
            val benefits = rtdbPlan?.benefits?.takeIf { it.isNotEmpty() } ?: if (tierId == "MAX") {
                listOf(
                    "Unlimited Live Voice + Priority Models",
                    "All HD Voices, 3D Clay ORBs & Girlfriend Mode",
                    "Full Multi-Action Engine & Antigravity CLI Studio"
                )
            } else {
                listOf(
                    "Unlimited Daily Voice Minutes",
                    "All HD Voices & Girlfriend Mode",
                    "Cross-App Automation & Priority Support"
                )
            }

            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { selectedTier = tierId }
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) accent else VenomColors.GlassBorderSubtle,
                        shape = RoundedCornerShape(20.dp)
                    ),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = rtdbPlan?.name?.ifBlank { "Venom $tierId" } ?: "Venom $tierId",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (disc > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(VenomColors.EmeraldAccent.copy(alpha = 0.2f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "SAVE $disc%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VenomColors.EmeraldAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(accent.copy(alpha = 0.18f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "₹$effInr",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = accent
                        )
                        if (disc > 0 && baseInr > effInr) {
                            Text(
                                text = "₹$baseInr",
                                style = MaterialTheme.typography.bodyMedium,
                                textDecoration = TextDecoration.LineThrough,
                                color = VenomColors.TextMuted
                            )
                        }
                        Text(
                            text = "/ $cycle",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VenomColors.TextSecondary
                        )
                    }

                    benefits.forEach { b ->
                        Text(
                            text = "✓  $b",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                }
            }
        }

        // Dynamic Owner Contact / Purchase Card
        GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Complete Purchase — $selectedTier ($selectedSummary)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "Contact ${DeveloperIdentity.DEVELOPER_NAME} via WhatsApp, Telegram, or Instagram to receive your AES-256 encrypted license key.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (support.whatsappUrl.isNotBlank()) {
                        Button(
                            onClick = { openExternalUrl(support.whatsappUrl, "WhatsApp", buyMessage) },
                            colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Buy on WhatsApp", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (support.telegramUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = { openExternalUrl(support.telegramUrl, "Telegram") },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Telegram")
                        }
                    }
                    if (support.instagramUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = { openExternalUrl(support.instagramUrl, "Instagram") },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Instagram")
                        }
                    }
                    OutlinedButton(
                        onClick = { copyText(buyMessage, "Order message") },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Copy Message")
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onGoToActivateKey,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.VioletAccent),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_key),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = Color.White
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Already have a key? Activate Now", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
