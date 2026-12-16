package com.venomai.free.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.remote.RtdbConnectionState
import com.venomai.free.ui.theme.VenomColors
import kotlin.math.roundToInt

private val DeepSpaceBg = Color(0xFF050814)
private val CardSurfaceBg = Color(0xFF0B1124)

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
    val activeTier = uiState.licenseState.planTier

    var billingTab by remember { mutableStateOf("PRO") } // "PRO" (Monthly) or "MAX" (Yearly)

    val botHandleDisplay = remember(support) {
        val url = support.effectiveSalesBotUrl()
        val slug = url.substringAfter("t.me/", "").substringBefore("?").trim('/')
        if (slug.isNotBlank()) "@$slug" else "@venom_zbot"
    }

    fun openExternalUrl(rawUrl: String, label: String) {
        val clean = rawUrl.trim()
        if (clean.isEmpty()) {
            onFeedback("$label link is not configured yet.")
            return
        }
        val normalized = if (clean.startsWith("http://") || clean.startsWith("https://") || clean.startsWith("mailto:")) {
            clean
        } else {
            "https://$clean"
        }
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            onFeedback("Unable to open $label. Install Telegram or a browser.")
        }
    }

    fun openTelegramSalesBot(tier: String) {
        openExternalUrl(support.buildSalesBotDeepLink(tier), "Telegram Bot ($botHandleDisplay)")
    }

    fun copyText(text: String, label: String) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            onFeedback("$label copied!")
        }
    }

    val freePlan = plans.firstOrNull { it.id.equals("FREE", ignoreCase = true) }
    val proPlan = plans.firstOrNull { it.id.equals("PRO", ignoreCase = true) }
    val maxPlan = plans.firstOrNull { it.id.equals("MAX", ignoreCase = true) }

    val proEffInr = (proPlan?.effectivePriceInr() ?: 199.0).roundToInt().coerceAtLeast(1)
    val maxEffInr = (maxPlan?.effectivePriceInr() ?: 999.0).roundToInt().coerceAtLeast(1)
    val yearlyCompareInr = proEffInr * 12
    val yearlySavingsPct = if (yearlyCompareInr > maxEffInr && yearlyCompareInr > 0) {
        (((yearlyCompareInr - maxEffInr) * 100.0) / yearlyCompareInr).roundToInt().coerceIn(1, 95)
    } else 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepSpaceBg)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 28.dp)
    ) {
        // 1. Custom Neon Hero Banner (Reference 157384.png style)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(275.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.bg_upgrade_hero_banner),
                contentDescription = "Venom AI Upgrade Hero",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Left + Bottom seamless vignette into #050814
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                DeepSpaceBg.copy(alpha = 0.92f),
                                DeepSpaceBg.copy(alpha = 0.55f),
                                Color.Transparent
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                DeepSpaceBg.copy(alpha = 0.45f),
                                Color.Transparent,
                                DeepSpaceBg
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Bar: Back + Premium Upgrade Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0F172A).copy(alpha = 0.78f))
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

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF1E1B4B).copy(alpha = 0.85f))
                            .border(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Premium Upgrade",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Left Hero Headline + Subtitle + Pill
                Column(
                    modifier = Modifier.fillMaxWidth(0.68f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.ExtraBold)) {
                                append("Upgrade to\nVenom ")
                            }
                            withStyle(
                                SpanStyle(
                                    brush = Brush.horizontalGradient(
                                        listOf(Color(0xFF38BDF8), Color(0xFFC084FC))
                                    ),
                                    fontWeight = FontWeight.ExtraBold
                                )
                            ) {
                                append(if (billingTab == "MAX") "MAX" else "PRO")
                            }
                        },
                        fontSize = 27.sp,
                        lineHeight = 31.sp
                    )
                    Text(
                        text = "Unlock the full power of Venom AI — Your Personal AI Companion",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1),
                        lineHeight = 18.sp
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF0F172A).copy(alpha = 0.85f))
                            .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Premium Experience. No Limits.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE2E8F0),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Main Content Body
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Live Sync Row + Refresh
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
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (isLiveSynced) "● Live RTDB Prices (INR ₹)" else "● Cached Prices (INR ₹)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isLiveSynced) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Text(
                    text = "↻ Sync Prices",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.CyanAccent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onRefreshSupport)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            // 2. Monthly (PRO) vs Yearly (MAX) Switcher Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF0E152B))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val monthlySelected = billingTab == "PRO"
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (monthlySelected) {
                                Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF7C3AED)))
                            } else {
                                Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                            }
                        )
                        .clickable { billingTab = "PRO" }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Monthly (PRO)",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (monthlySelected) Color.White else Color(0xFF94A3B8),
                        fontWeight = FontWeight.Bold
                    )
                }

                val yearlySelected = billingTab == "MAX"
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (yearlySelected) {
                                Brush.horizontalGradient(listOf(Color(0xFFD97706), Color(0xFFF59E0B)))
                            } else {
                                Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                            }
                        )
                        .clickable { billingTab = "MAX" }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Yearly (MAX)",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (yearlySelected) Color(0xFF0F172A) else Color(0xFFE2E8F0),
                            fontWeight = FontWeight.Bold
                        )
                        if (yearlySavingsPct > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0xFFEC4899))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Save $yearlySavingsPct%",
                                    fontSize = 10.sp,
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }

            // 3A. Venom FREE Card
            val freeLimitMinutes = rtdb.freePlanPolicy.dailyVoiceMinutes.coerceIn(1, 1440)
            val freeBenefits = freePlan?.benefits?.takeIf { it.isNotEmpty() } ?: listOf(
                "Chat with Venom AI",
                "${PlanEntitlementEngine.formatMinutesShort(freeLimitMinutes)}/day live talk time",
                "Basic Features & Free Moods"
            )
            NeonPlanTierCard(
                title = freePlan?.name?.ifBlank { "Venom FREE" } ?: "Venom FREE",
                subtitle = "Try before you upgrade",
                badgeText = null,
                badgeColor = Color(0xFF38BDF8),
                borderGradient = listOf(Color(0xFF38BDF8).copy(alpha = 0.55f), Color(0xFF1D4ED8).copy(alpha = 0.35f)),
                orbColor = Color(0xFF38BDF8),
                showCrown = false,
                benefits = freeBenefits,
                priceText = if (activeTier == PlanTier.FREE) "Free" else "₹0",
                strikePriceText = null,
                cycleText = "Forever",
                savingsPillText = null,
                isCurrentPlan = activeTier == PlanTier.FREE,
                ctaLabel = if (activeTier == PlanTier.FREE) "Current Plan" else "Included Free",
                ctaGradient = listOf(Color(0xFF1E293B), Color(0xFF0F172A)),
                ctaTextColor = Color.White,
                onCtaClick = {
                    if (activeTier == PlanTier.FREE) {
                        onFeedback("You are currently on the Free plan.")
                    } else {
                        onGoToActivateKey()
                    }
                }
            )

            // 3B. Venom PRO Card (Most Popular)
            val proBaseInr = (proPlan?.basePriceInr() ?: 199.0).roundToInt().coerceAtLeast(1)
            val proDisc = proPlan?.safeDiscountPercent() ?: 0
            val proCycle = proPlan?.billingCycle?.ifBlank { "Month" } ?: "Month"
            val proBenefits = proPlan?.benefits?.takeIf { it.isNotEmpty() } ?: listOf(
                "Unlimited Daily Voice Chat",
                "All 85+ Device & Memory Tools",
                "Gemini Live Voice & 25+ Moods",
                "Custom Instructions & Telegram Automation",
                "30 ORBs & 12 Premium UI Themes"
            )
            val proOrderedFirst = billingTab == "PRO"
            val maxBaseInr = (maxPlan?.basePriceInr() ?: 999.0).roundToInt().coerceAtLeast(1)
            val maxDisc = maxPlan?.safeDiscountPercent() ?: 0
            val maxCycle = maxPlan?.billingCycle?.ifBlank { "Year" } ?: "Year"
            val maxBenefits = maxPlan?.benefits?.takeIf { it.isNotEmpty() } ?: listOf(
                "Unlimited Voice + Priority Future Features",
                "All PRO Benefits Included (365 Days)",
                "Priority Support & Early Access",
                "All Upcoming VENOM-25 Upgrades"
            )

            val renderProCard: @Composable () -> Unit = {
                NeonPlanTierCard(
                    title = proPlan?.name?.ifBlank { "Venom PRO" } ?: "Venom PRO",
                    subtitle = "Unlock Premium Power",
                    badgeText = "MOST POPULAR",
                    badgeColor = Color(0xFFC084FC),
                    borderGradient = listOf(Color(0xFF38BDF8), Color(0xFFA855F7), Color(0xFFEC4899)),
                    orbColor = Color(0xFFA855F7),
                    showCrown = true,
                    benefits = proBenefits,
                    priceText = "₹$proEffInr",
                    strikePriceText = if (proDisc > 0 && proBaseInr > proEffInr) "₹$proBaseInr / $proCycle" else null,
                    cycleText = proCycle,
                    savingsPillText = if (proDisc > 0) "Save $proDisc% Today" else "Instant Bot Activation",
                    isCurrentPlan = activeTier == PlanTier.PRO,
                    ctaLabel = if (activeTier == PlanTier.PRO) "Current Plan" else "Upgrade Now",
                    ctaGradient = listOf(Color(0xFF38BDF8), Color(0xFF8B5CF6)),
                    ctaTextColor = Color.White,
                    onCtaClick = { openTelegramSalesBot("PRO") }
                )
            }

            val renderMaxCard: @Composable () -> Unit = {
                NeonPlanTierCard(
                    title = maxPlan?.name?.ifBlank { "Venom MAX" } ?: "Venom MAX",
                    subtitle = "The Ultimate Experience",
                    badgeText = "BEST VALUE",
                    badgeColor = Color(0xFFFBBF24),
                    borderGradient = listOf(Color(0xFFF59E0B), Color(0xFFFBBF24), Color(0xFFD97706)),
                    orbColor = Color(0xFFF59E0B),
                    showCrown = true,
                    benefits = maxBenefits,
                    priceText = "₹$maxEffInr",
                    strikePriceText = if (maxDisc > 0 && maxBaseInr > maxEffInr) {
                        "₹$maxBaseInr / $maxCycle"
                    } else if (yearlySavingsPct > 0) {
                        "₹$yearlyCompareInr / Year"
                    } else null,
                    cycleText = maxCycle,
                    savingsPillText = when {
                        maxDisc > 0 -> "Save $maxDisc%"
                        yearlySavingsPct > 0 -> "Save $yearlySavingsPct% vs Monthly"
                        else -> "1 Year Priority Access"
                    },
                    isCurrentPlan = activeTier == PlanTier.MAX,
                    ctaLabel = if (activeTier == PlanTier.MAX) "Current Plan" else "Buy Yearly Plan",
                    ctaGradient = listOf(Color(0xFFFDE047), Color(0xFFF59E0B)),
                    ctaTextColor = Color(0xFF0F172A),
                    onCtaClick = { openTelegramSalesBot("MAX") }
                )
            }

            if (proOrderedFirst) {
                renderProCard()
                renderMaxCard()
            } else {
                renderMaxCard()
                renderProCard()
            }

            // 4. On-Screen Step-by-Step Telegram Sales Bot Guide
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(CardSurfaceBg)
                    .border(
                        1.dp,
                        Brush.horizontalGradient(listOf(Color(0xFF38BDF8).copy(alpha = 0.5f), Color(0xFF8B5CF6).copy(alpha = 0.5f))),
                        RoundedCornerShape(20.dp)
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "How to Buy via Telegram Bot ($botHandleDisplay)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF0EA5E9).copy(alpha = 0.18f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "24×7 Official",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF38BDF8),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Text(
                    text = "Swipe cards left → right to see all 4 steps",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8)
                )
                TelegramPurchaseStepsCarousel(
                    botHandleDisplay = botHandleDisplay,
                    onOpenBot = { openTelegramSalesBot(billingTab) },
                    onActivateKey = onGoToActivateKey
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { openTelegramSalesBot(billingTab) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        Text("Open $botHandleDisplay", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = { copyText(botHandleDisplay, "Bot username") },
                        border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        Text("Copy ID", color = Color(0xFF38BDF8), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                }

                Button(
                    onClick = onGoToActivateKey,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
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

                // Optional owner extra channels if published
                if (support.whatsappUrl.isNotBlank() || support.instagramUrl.isNotBlank()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (support.whatsappUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = { openExternalUrl(support.whatsappUrl, "WhatsApp") },
                                border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("WhatsApp Support", color = VenomColors.EmeraldAccent, fontSize = 12.sp)
                            }
                        }
                        if (support.instagramUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = { openExternalUrl(support.instagramUrl, "Instagram") },
                                border = BorderStroke(1.dp, VenomColors.VioletAccent.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Instagram", color = VenomColors.VioletAccent, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // 5. 4-Column Trust Bar + Creator Footer (matching reference 157384.png)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0A1022))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(18.dp))
                    .padding(vertical = 12.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TrustFeatureItem("01", "Instant\nActivation", Color(0xFF38BDF8), Modifier.weight(1f))
                TrustFeatureItem("02", "Secure &\nPrivate", Color(0xFF60A5FA), Modifier.weight(1f))
                TrustFeatureItem("03", "Priority\nSupport", Color(0xFFA78BFA), Modifier.weight(1f))
                TrustFeatureItem("04", "No\nLimits", Color(0xFF22D3EE), Modifier.weight(1f))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Upgrade Today & Experience the Next Level of AI",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFCBD5E1),
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Created by ${DeveloperIdentity.DEVELOPER_NAME}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF94A3B8),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun NeonPlanTierCard(
    title: String,
    subtitle: String,
    badgeText: String?,
    badgeColor: Color,
    borderGradient: List<Color>,
    orbColor: Color,
    showCrown: Boolean,
    benefits: List<String>,
    priceText: String,
    strikePriceText: String?,
    cycleText: String,
    savingsPillText: String?,
    isCurrentPlan: Boolean,
    ctaLabel: String,
    ctaGradient: List<Color>,
    ctaTextColor: Color,
    onCtaClick: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        var showAllBenefits by remember(title, benefits) { mutableStateOf(false) }
        val totalBenefitChars = remember(benefits) { benefits.sumOf { it.length } }
        val needsExpandToggle = benefits.size > 4 || totalBenefitChars > 360
        val visibleBenefits = if (!needsExpandToggle || showAllBenefits) benefits else benefits.take(3)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (badgeText != null) 10.dp else 0.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            orbColor.copy(alpha = 0.14f),
                            CardSurfaceBg,
                            Color(0xFF070B19)
                        )
                    )
                )
                .border(
                    width = 1.6.dp,
                    brush = Brush.horizontalGradient(borderGradient),
                    shape = RoundedCornerShape(22.dp)
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Header Row: Glowing V-Orb + Title/Subtitle + Price Mini-Card
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        orbColor.copy(alpha = 0.55f),
                                        Color(0xFF0F172A),
                                        Color(0xFF050814)
                                    )
                                )
                            )
                            .border(2.dp, orbColor.copy(alpha = 0.85f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "V",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )
                    if (!savingsPillText.isNullOrBlank()) {
                        Text(
                            text = savingsPillText,
                            fontSize = 10.sp,
                            color = orbColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Dedicated Glowing Price Mini-Card
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF070C1B))
                        .border(1.dp, orbColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = priceText,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isCurrentPlan) VenomColors.EmeraldAccent else orbColor
                        )
                        Text(
                            text = " / $cycleText",
                            fontSize = 10.sp,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                    if (!strikePriceText.isNullOrBlank()) {
                        Text(
                            text = strikePriceText,
                            fontSize = 10.sp,
                            textDecoration = TextDecoration.LineThrough,
                            color = Color(0xFF64748B)
                        )
                    }
                }
            }

            // Full-Width Live RTDB Benefit Mini-Cards (handles 1500-2000+ chars cleanly!)
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                visibleBenefits.forEach { b ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF070C1B))
                            .border(1.dp, orbColor.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(orbColor.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "✓",
                                fontSize = 10.sp,
                                color = orbColor,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text(
                            text = b,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = Color(0xFFE2E8F0),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (needsExpandToggle) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(orbColor.copy(alpha = 0.12f))
                            .border(1.dp, orbColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .clickable { showAllBenefits = !showAllBenefits }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (showAllBenefits) {
                                "▴ Show Fewer Benefits"
                            } else {
                                "▾ View All ${benefits.size} Live Benefits"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = orbColor
                        )
                    }
                }
            }

            // Full-Width Neon CTA Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(ctaGradient))
                    .border(
                        width = if (isCurrentPlan) 1.dp else 0.dp,
                        color = if (isCurrentPlan) Color.White.copy(alpha = 0.25f) else Color.Transparent,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable(onClick = onCtaClick)
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ctaLabel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = ctaTextColor
                )
            }
        }

        // Top-Left Pill Badge (Most Popular / Best Value)
        if (badgeText != null) {
            Box(
                modifier = Modifier
                    .padding(start = 16.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(badgeColor)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badgeText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF0F172A)
                )
            }
        }
    }
}

private data class PurchaseStepCardData(
    val stepTag: String,
    val emoji: String,
    val title: String,
    val detail: String,
    val accent: Color,
    val actionHint: String? = null
)

@Composable
internal fun TelegramPurchaseStepsCarousel(
    botHandleDisplay: String,
    onOpenBot: () -> Unit,
    onActivateKey: () -> Unit
) {
    val steps = remember(botHandleDisplay) {
        listOf(
            PurchaseStepCardData(
                stepTag = "STEP 01",
                emoji = "01",
                title = "Open $botHandleDisplay",
                detail = "Tap Upgrade Now or Open Bot and press Start in Telegram.",
                accent = Color(0xFF38BDF8),
                actionHint = "Tap to open →"
            ),
            PurchaseStepCardData(
                stepTag = "STEP 02",
                emoji = "02",
                title = "Pay via UPI QR",
                detail = "Pick PRO or MAX (apply coupon if any) and scan the 10-min locked UPI QR.",
                accent = Color(0xFFA855F7)
            ),
            PurchaseStepCardData(
                stepTag = "STEP 03",
                emoji = "03",
                title = "Send 12-Digit UTR",
                detail = "Reply with your exact 12-digit UPI UTR / Ref No. inside the bot chat.",
                accent = Color(0xFFF59E0B)
            ),
            PurchaseStepCardData(
                stepTag = "STEP 04",
                emoji = "04",
                title = "Paste & Unlock",
                detail = "Copy your real VENOM key from the bot, tap Paste & Activate!",
                accent = Color(0xFF10B981),
                actionHint = "Activate key →"
            )
        )
    }

    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(steps, key = { it.stepTag }) { step ->
            Column(
                modifier = Modifier
                    .width(210.dp)
                    
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                step.accent.copy(alpha = 0.16f),
                                Color(0xFF0A1022),
                                Color(0xFF070B18)
                            )
                        )
                    )
                    .border(1.2.dp, step.accent.copy(alpha = 0.52f), RoundedCornerShape(16.dp))
                    .clickable(enabled = step.actionHint != null) {
                        if (step.stepTag == "STEP 01") onOpenBot()
                        else if (step.stepTag == "STEP 04") onActivateKey()
                    }
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(step.accent.copy(alpha = 0.2f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = step.stepTag,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = step.accent
                        )
                    }
                    Text(text = step.emoji, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = step.accent.copy(alpha = 0.7f))
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = step.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        softWrap = true
                    )
                    Text(
                        text = step.detail,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = Color(0xFFCBD5E1),
                        softWrap = true
                    )
                }

                if (step.actionHint != null) {
                    Text(
                        text = step.actionHint,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = step.accent
                    )
                } else {
                    Spacer(modifier = Modifier.height(2.dp))
                }
            }
        }
    }
}

@Composable
private fun TrustFeatureItem(icon: String, label: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = icon, fontSize = 16.sp, color = accent)
        Text(
            text = label,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            color = Color(0xFFCBD5E1),
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Medium
        )
    }
}
