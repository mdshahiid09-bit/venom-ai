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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit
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
    val scope = rememberCoroutineScope()
    val rtdb = uiState.rtdbState.snapshot
    val support = rtdb.supportLinks
    val plans = rtdb.plans

    var selectedTier by remember { mutableStateOf("PRO") }
    var showInrPrimary by remember { mutableStateOf(false) }

    val rtdbRate = plans.firstOrNull { it.usdToInrRate > 0.0 }?.usdToInrRate ?: 85.0
    var usdToInrRate by remember(rtdbRate) { mutableDoubleStateOf(rtdbRate) }
    var rateSourceLabel by remember { mutableStateOf("Admin / Default Rate") }
    var customUsdInput by remember { mutableStateOf("10") }

    suspend fun fetchLiveUsdInrRate() {
        val fetched = withContext(Dispatchers.IO) {
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(6, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder()
                    .url("https://api.frankfurter.app/latest?from=USD&to=INR")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val body = resp.body?.string().orEmpty()
                    val obj = Json.parseToJsonElement(body).jsonObject
                    obj["rates"]?.jsonObject?.get("INR")?.jsonPrimitive?.doubleOrNull
                }
            } catch (_: Exception) {
                null
            }
        }
        if (fetched != null && fetched > 10.0) {
            usdToInrRate = fetched
            rateSourceLabel = "Live Market Rate (1 USD = Rs ${String.format(Locale.US, "%.2f", fetched)} INR)"
        }
    }

    LaunchedEffect(Unit) {
        fetchLiveUsdInrRate()
    }

    val selectedPlanData = plans.firstOrNull { it.id.equals(selectedTier, ignoreCase = true) }
    val selectedDuration = if (selectedTier == "MAX") "1 Year (365 Days)" else "1 Month (30 Days)"

    val priceSummaryForGreeting = remember(selectedPlanData, usdToInrRate) {
        val p = selectedPlanData
        if (p != null && p.priceUsd > 0.0) {
            val effUsd = p.effectivePriceUsd()
            val effInr = p.effectivePriceInr(usdToInrRate).roundToInt()
            val discPart = if (p.safeDiscountPercent() > 0) " (${p.safeDiscountPercent()}% OFF)" else ""
            "$${String.format(Locale.US, "%.2f", effUsd)} USD (~Rs $effInr INR)$discPart"
        } else if (p != null && p.priceDisplay.isNotBlank()) {
            p.priceDisplay
        } else {
            "Current Official Price"
        }
    }

    val orderGreetingMessage = remember(selectedTier, selectedDuration, priceSummaryForGreeting) {
        "Assalamu Alaikum / Hello ${DeveloperIdentity.DEVELOPER_NAME} Bhai,\n" +
            "Umeed hai aap theek honge! Main ${DeveloperIdentity.APP_NAME} app use kar raha hoon aur mujhe **$selectedTier Plan** ($selectedDuration - $priceSummaryForGreeting) buy karke activate karwana hai.\n" +
            "Please mujhe payment details aur mera license key process bata dein. Shukriya!"
    }

    fun openContactUrl(rawUrl: String, appendWhatsAppText: Boolean = false) {
        val clean = rawUrl.trim()
        if (!clean.startsWith("https://") && !clean.startsWith("http://") && !clean.startsWith("mailto:")) {
            onFeedback("Invalid contact link configured by admin.")
            return
        }
        val finalUrl = if (appendWhatsAppText && clean.contains("wa.me", ignoreCase = true) && !clean.contains("text=")) {
            val sep = if (clean.contains("?")) "&" else "?"
            "$clean${sep}text=${Uri.encode(orderGreetingMessage)}"
        } else {
            clean
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            onFeedback("No app found to open this contact link.")
        }
    }

    fun copyGreetingMessage() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Venom AI Plan Greeting", orderGreetingMessage))
        onFeedback("$selectedTier greeting message copied!")
    }

    SectionScaffold(
        title = "Buy / Upgrade Plan",
        subtitle = "USD & INR pricing, live converter, guide & owner contacts",
        onBack = onBack,
        extraBottomPadding = 32.dp
    ) {
        // 1. Choose Plan Tier (Zero Text Clipping + USD / Discount% / INR)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "1. Choose Plan",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CurrencyToggleChip(
                        label = "$ USD",
                        selected = !showInrPrimary,
                        onClick = { showInrPrimary = false }
                    )
                    CurrencyToggleChip(
                        label = "INR",
                        selected = showInrPrimary,
                        onClick = { showInrPrimary = true }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            listOf(
                Triple(
                    "PRO",
                    "1 Month (30 Days)",
                    "Unlimited daily voice chat + ALL ${com.venomai.free.data.live.GeminiLiveClient.getTotalDeclaredToolCount()} device/app/gateway tools + ALL current features unlocked (Girlfriend Mode, 2500-char Custom Instructions, all ${com.venomai.free.data.model.VenomPresets.models.size} models, ${com.venomai.free.data.model.VoiceCatalog.allVoices.size} voices & ${com.venomai.free.data.model.OrbStyle.entries.size} ORBs)."
                ),
                Triple(
                    "MAX",
                    "1 Year (365 Days)",
                    "Includes ALL PRO benefits PLUS all upcoming new Venom AI features free to use for 1 full year."
                )
            ).forEach { (tier, duration, desc) ->
                val isSelected = selectedTier == tier
                val rtdbPlan = plans.firstOrNull { it.id.equals(tier, ignoreCase = true) }
                val baseUsd = rtdbPlan?.priceUsd ?: 0.0
                val discountPct = rtdbPlan?.safeDiscountPercent() ?: 0
                val effUsd = rtdbPlan?.effectivePriceUsd() ?: 0.0
                val effInr = rtdbPlan?.effectivePriceInr(usdToInrRate)?.roundToInt() ?: 0

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isSelected) VenomColors.VioletAccent.copy(alpha = 0.14f)
                            else Color(0x0E475569)
                        )
                        .border(
                            width = 1.5.dp,
                            color = if (isSelected) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable { selectedTier = tier }
                        .padding(14.dp)
                ) {
                    // Clean non-squeezed title + badge row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$tier PLAN",
                                style = MaterialTheme.typography.titleMedium,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = duration,
                                style = MaterialTheme.typography.labelMedium,
                                color = VenomColors.VioletAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (discountPct > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(VenomColors.EmeraldAccent.copy(alpha = 0.18f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "$discountPct% OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.EmeraldAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Price Row (Never clips or wraps into title)
                    if (baseUsd > 0.0) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            if (discountPct > 0) {
                                Text(
                                    text = "$${String.format(Locale.US, "%.2f", baseUsd)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = VenomColors.TextMuted,
                                    textDecoration = TextDecoration.LineThrough
                                )
                            }
                            if (showInrPrimary) {
                                Text(
                                    text = "Rs $effInr INR",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VenomColors.EmeraldAccent,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "($${String.format(Locale.US, "%.2f", effUsd)} USD)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextSecondary
                                )
                            } else {
                                Text(
                                    text = "$${String.format(Locale.US, "%.2f", effUsd)} USD",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VenomColors.EmeraldAccent,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "(~Rs $effInr INR)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextSecondary
                                )
                            }
                        }
                    } else if (rtdbPlan != null && rtdbPlan.priceDisplay.isNotBlank()) {
                        Text(
                            text = rtdbPlan.priceDisplay,
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.EmeraldAccent,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Text(
                            text = "Price: Set in Admin Panel (USD / Discount%)",
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.EmeraldAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "BYOK Note: Every plan (Free, Pro & Max) uses your own Gemini API key.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )
        }

        // 2. Live 100% Working USD ($) to INR Converter Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live USD ($) to INR Converter",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(
                    onClick = { scope.launch { fetchLiveUsdInrRate() } },
                    border = BorderStroke(1.dp, VenomColors.GlassBorder),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Live Rate", style = MaterialTheme.typography.labelSmall, color = VenomColors.VioletAccent)
                }
            }
            Text(
                text = rateSourceLabel,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )
            Spacer(modifier = Modifier.height(8.dp))
            val parsedUsd = customUsdInput.trim().toDoubleOrNull() ?: 0.0
            val convertedInr = (parsedUsd * usdToInrRate).roundToInt()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = customUsdInput,
                    onValueChange = { next ->
                        if (next.length <= 8 && next.all { it.isDigit() || it == '.' }) {
                            customUsdInput = next
                        }
                    },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Amount ($ USD)") },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.VioletAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.EmeraldAccent.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "Approx. INR",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextMuted
                    )
                    Text(
                        text = "Rs $convertedInr",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.EmeraldAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 3. Contact Owner Channels (Synced Live from RTDB /public/support)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.45f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "2. Contact ${DeveloperIdentity.DEVELOPER_NAME} ($selectedTier)",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Live-synced from Admin Panel (/public/support)",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextMuted
                    )
                }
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

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = support.supportNote.ifBlank {
                    "Apna chosen plan ($selectedTier) ke saath neeche diye official channel par message bhejein. Payment owner verify karega aur aapko license key milegi."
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(VenomColors.AmberAccent.copy(alpha = 0.10f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "No Admin Contact Links Published Yet",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.AmberAccent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Jab Admin Panel se /public/support mein whatsappUrl, instagramUrl, telegramUrl, ya supportEmail add hoga, tab har channel ka direct button yahan live show hoga.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (support.whatsappUrl.isNotBlank()) {
                        ContactChannelCard(
                            title = "WhatsApp Support",
                            subtitle = support.whatsappUrl,
                            accent = VenomColors.EmeraldAccent,
                            onClick = { openContactUrl(support.whatsappUrl, appendWhatsAppText = true) }
                        )
                    }
                    if (support.instagramUrl.isNotBlank()) {
                        ContactChannelCard(
                            title = "Instagram Support",
                            subtitle = support.instagramUrl,
                            accent = Color(0xFFEC4899),
                            onClick = { openContactUrl(support.instagramUrl) }
                        )
                    }
                    if (support.telegramUrl.isNotBlank()) {
                        ContactChannelCard(
                            title = "Telegram Support",
                            subtitle = support.telegramUrl,
                            accent = VenomColors.CyanAccent,
                            onClick = { openContactUrl(support.telegramUrl) }
                        )
                    }
                    if (support.supportEmail.isNotBlank()) {
                        ContactChannelCard(
                            title = "Email Support",
                            subtitle = support.supportEmail,
                            accent = VenomColors.VioletAccent,
                            onClick = { openContactUrl("mailto:${support.supportEmail}") }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x0E475569))
                    .padding(10.dp)
            ) {
                Text(
                    text = orderGreetingMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = ::copyGreetingMessage,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, VenomColors.VioletAccent.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(painter = painterResource(id = R.drawable.ic_copy), contentDescription = null, tint = VenomColors.VioletAccent, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy Greeting Message for $selectedTier", color = VenomColors.VioletAccent, fontWeight = FontWeight.Bold)
            }
        }

        // 4. Complete Step-by-Step Guide & Licensing Rules
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "3. Complete Step-by-Step Purchase & Licensing Guide",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Step 1 - Select Plan: Choose PRO (1 Month, all ${com.venomai.free.data.live.GeminiLiveClient.getTotalDeclaredToolCount()} tools + all current features + unlimited voice) or MAX (1 Year + all upcoming new features).\n\n" +
                    "Step 2 - Check USD / INR Price: Live USD price & admin discount% update in real time; use the converter above for INR.\n\n" +
                    "Step 3 - Contact ${DeveloperIdentity.DEVELOPER_NAME}: Copy the greeting message or tap WhatsApp / Instagram / Telegram above.\n\n" +
                    "Step 4 - Manual Verification & Key: After owner verifies payment, you receive a plan-specific license key (PRO or MAX).\n\n" +
                    "Step 5 - Activate & Enjoy:\n" +
                    "- Free Plan: 1 hour/day voice chat only; tools & advanced features locked.\n" +
                    "- PRO Plan: Unlocks all ${com.venomai.free.data.live.GeminiLiveClient.getTotalDeclaredToolCount()} tools & current features for 30 days (unlimited voice).\n" +
                    "- MAX Plan: PRO benefits + all future new features for 365 days.\n" +
                    "- Device Policy: 1 authorized device by default (transfer needs owner approval).",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onGoToActivateKey,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.VioletAccent, contentColor = VenomColors.onAccent(VenomColors.VioletAccent)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(painter = painterResource(id = R.drawable.ic_key), contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Already Have a Key? Activate Now", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CurrencyToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) VenomColors.VioletAccent.copy(alpha = 0.16f) else Color(0x12475569))
            .border(
                width = 1.dp,
                color = if (selected) VenomColors.VioletAccent else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) VenomColors.VioletAccent else VenomColors.TextSecondary,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ContactChannelCard(
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.10f))
            .border(1.dp, accent.copy(alpha = 0.40f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Open",
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Icon(
                painter = painterResource(id = R.drawable.ic_external_link),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
