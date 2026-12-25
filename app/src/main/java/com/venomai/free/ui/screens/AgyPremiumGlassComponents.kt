package com.venomai.free.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.taskagent.AgyColorScheme
import com.venomai.free.taskagent.AgyPermissionMode
import com.venomai.free.taskagent.AgyPermissionStore
import com.venomai.free.taskagent.AgyProfileInfo
import com.venomai.free.taskagent.AgyReferencePreferences
import com.venomai.free.taskagent.TaskAgentConfig
import com.venomai.free.taskagent.TaskAiProvider
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.theme.VenomColors

/**
 * Shared Material 3 Glass Card container for all Antigravity screens.
 * Live adapts across System | Light | Dark with 22dp radius & hairline border.
 */
@Composable
fun AgyGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    borderColor: Color = VenomColors.GlassBorderSubtle,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val shadowElev = if (VenomColors.isDarkMode) 0.dp else 4.dp
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (shadowElev > 0.dp) Modifier.shadow(
                    elevation = shadowElev,
                    shape = shape,
                    ambientColor = Color(0x140F172A),
                    spotColor = Color(0x180F172A)
                ) else Modifier
            )
            .clip(shape)
            .background(ClayColors.SurfaceWhite)
            .border(1.dp, borderColor, shape)
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

/**
 * Crisp uppercase section header with optional trailing badge.
 */
@Composable
fun AgyGlassSectionHeader(
    title: String,
    trailingText: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 1.0.sp
            ),
            color = VenomColors.TextMuted,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = VenomColors.CyanAccent,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

/**
 * Vector-icon-only Empty State card (ZERO emojis, ZERO triangles).
 * Optional primary action button for clear next steps.
 */
@Composable
fun AgyGlassEmptyState(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    accent: Color = VenomColors.CyanAccent,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    AgyGlassCard(
        modifier = modifier,
        cornerRadius = 24.dp,
        contentPadding = 24.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.30f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = 0.15f))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

data class AgyMenuDashboardRow(
    val id: String,
    val title: String,
    val subtitle: String,
    @DrawableRes val iconRes: Int,
    val accent: Color,
    val tintIcon: Boolean = true,
    val badge: String? = null
)

/**
 * 1. Main Menu Dashboard:
 * - Active Account / Engine / Model summary hero card (100% real data, zero fake stats)
 * - Clean quick-access 2-card dashboard highlight strip (Usage & Appearance)
 * - Clean grouped navigation rows for real core modules (no dead/dummy items)
 */
@Composable
fun AgyPremiumMenuHub(
    profile: AgyProfileInfo,
    authenticated: Boolean,
    bridgeOnline: Boolean,
    activeModelShort: String,
    runningSessionCount: Int,
    currentSchemeLabel: String,
    currentPermLabel: String,
    onOpenAccount: () -> Unit,
    onOpenUsage: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenRules: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Active Account & Session Summary Hero Card
        val statusColor = when {
            authenticated && bridgeOnline -> VenomColors.EmeraldAccent
            authenticated -> VenomColors.CyanAccent
            bridgeOnline -> VenomColors.AmberAccent
            else -> VenomColors.TextMuted
        }
        val statusLabel = when {
            authenticated && bridgeOnline -> "Connected"
            authenticated -> "Signed in"
            bridgeOnline -> "Sign in needed"
            else -> "Offline"
        }

        AgyGlassCard(
            modifier = Modifier.clickable(onClick = onOpenAccount),
            cornerRadius = 24.dp,
            borderColor = if (authenticated) VenomColors.CyanAccent.copy(alpha = 0.30f) else VenomColors.GlassBorderSubtle,
            contentPadding = 16.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AgyProfileAvatar(
                    pictureUrl = profile.pictureUrl,
                    displayName = profile.bestDisplayName,
                    email = profile.email,
                    authenticated = authenticated,
                    size = 50.dp
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = profile.bestDisplayName.ifBlank {
                            if (authenticated) "Signed in" else "Not signed in"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            profile.email.isNotBlank() -> profile.email
                            authenticated -> "Tap to manage account"
                            else -> "Tap to sign in with Google"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_arc_chevron_right),
                    contentDescription = null,
                    tint = VenomColors.TextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }

            // Real status pills row (zero fake numbers)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AgyStatusPill(
                    dotColor = statusColor,
                    text = statusLabel
                )
                if (activeModelShort.isNotBlank()) {
                    AgyStatusPill(
                        dotColor = VenomColors.VioletAccent,
                        text = activeModelShort,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (runningSessionCount > 0) {
                    AgyStatusPill(
                        dotColor = VenomColors.EmeraldAccent,
                        text = "$runningSessionCount active"
                    )
                }
            }
        }

        // Quick Dashboard Pair (Usage + Appearance)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AgyQuickTileCard(
                iconRes = R.drawable.ic_bolt,
                title = "Usage",
                value = profile.plan.ifBlank { "Live limits" },
                accent = VenomColors.EmeraldAccent,
                onClick = onOpenUsage,
                modifier = Modifier.weight(1f)
            )
            AgyQuickTileCard(
                iconRes = R.drawable.ic_spark,
                title = "Appearance",
                value = currentSchemeLabel,
                accent = VenomColors.CyanAccent,
                onClick = onOpenAppearance,
                modifier = Modifier.weight(1f)
            )
        }

        // Grouped Navigation Rows
        AgyGlassSectionHeader(title = "Workspace & Controls")
        val rows = listOf(
            AgyMenuDashboardRow(
                id = "account",
                title = "Account Profile",
                subtitle = if (authenticated) "Manage sign-in & switch account" else "Connect your Google account",
                iconRes = R.drawable.ic_google_logo,
                accent = VenomColors.CyanAccent,
                tintIcon = false,
                badge = profile.plan.takeIf { it.isNotBlank() }
            ),
            AgyMenuDashboardRow(
                id = "permissions",
                title = "Permissions",
                subtitle = "Safety guards & execution mode",
                iconRes = R.drawable.ic_shield,
                accent = VenomColors.EmeraldAccent,
                badge = currentPermLabel
            ),
            AgyMenuDashboardRow(
                id = "rules",
                title = "Rules",
                subtitle = "Custom instructions for Antigravity",
                iconRes = R.drawable.ic_document,
                accent = VenomColors.VioletAccent
            )
        )

        val shape = RoundedCornerShape(22.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!VenomColors.isDarkMode) Modifier.shadow(
                        elevation = 4.dp,
                        shape = shape,
                        ambientColor = Color(0x140F172A),
                        spotColor = Color(0x180F172A)
                    ) else Modifier
                )
                .clip(shape)
                .background(ClayColors.SurfaceWhite)
                .border(1.dp, VenomColors.GlassBorderSubtle, shape)
        ) {
            rows.forEachIndexed { idx, row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            when (row.id) {
                                "account" -> onOpenAccount()
                                "permissions" -> onOpenPermissions()
                                "rules" -> onOpenRules()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(row.accent.copy(alpha = 0.14f))
                            .border(1.dp, row.accent.copy(alpha = 0.28f), RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = row.iconRes),
                            contentDescription = null,
                            tint = if (row.tintIcon) row.accent else Color.Unspecified,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = row.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = row.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!row.badge.isNullOrBlank()) {
                        Text(
                            text = row.badge,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = row.accent,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(row.accent.copy(alpha = 0.13f))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Icon(
                        painter = painterResource(id = R.drawable.ic_arc_chevron_right),
                        contentDescription = null,
                        tint = VenomColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (idx < rows.lastIndex) {
                    HorizontalDivider(
                        color = VenomColors.GlassBorderSubtle,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AgyStatusPill(
    dotColor: Color,
    text: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(ClayColors.SurfaceSoft)
            .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = VenomColors.TextSecondary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AgyQuickTileCard(
    @DrawableRes iconRes: Int,
    title: String,
    value: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AgyGlassCard(
        modifier = modifier.clickable(onClick = onClick),
        cornerRadius = 20.dp,
        contentPadding = 14.dp
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.14f))
                .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 4. Appearance Screen with Mini Live Preview Cards (System | Light | Dark).
 * Selecting a card immediately switches the entire app theme + system bar contrast.
 */
@Composable
fun AgyPremiumAppearanceScreen(
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val selectedScheme by AgyReferencePreferences.colorSchemeFlow.collectAsState()

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AgyGlassSectionHeader(
            title = "Color Scheme",
            trailingText = selectedScheme.label
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AgyColorScheme.entries.forEach { scheme ->
                val active = selectedScheme == scheme
                AgyThemePreviewCard(
                    scheme = scheme,
                    selected = active,
                    onClick = {
                        AgyReferencePreferences.setColorScheme(context, scheme)
                        onFeedback("Theme: ${scheme.label}")
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        AgyGlassCard(cornerRadius = 20.dp, contentPadding = 14.dp) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(VenomColors.CyanAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_info),
                        contentDescription = null,
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = when (selectedScheme) {
                        AgyColorScheme.SYSTEM -> "Follows your Android device appearance automatically."
                        AgyColorScheme.LIGHT -> "Bright clay-pastel surfaces with dark status bar icons."
                        AgyColorScheme.DARK -> "Deep obsidian glass surfaces with crisp light contrast."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun AgyThemePreviewCard(
    scheme: AgyColorScheme,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
        animationSpec = tween(200),
        label = "themePreviewBorder"
    )
    val shape = RoundedCornerShape(20.dp)

    Column(
        modifier = modifier
            .clip(shape)
            .background(ClayColors.SurfaceWhite)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Mini UI mock thumbnail
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
        ) {
            when (scheme) {
                AgyColorScheme.LIGHT -> MiniUiMockCanvas(
                    bg = Color(0xFFEEF1FB),
                    card = Color(0xFFFFFFFF),
                    lineStrong = Color(0xFF2B3350),
                    lineSoft = Color(0xFF94A3B8),
                    accent = Color(0xFF0EA5E9)
                )
                AgyColorScheme.DARK -> MiniUiMockCanvas(
                    bg = Color(0xFF0B1020),
                    card = Color(0xFF18223A),
                    lineStrong = Color(0xFFE2E8F0),
                    lineSoft = Color(0xFF64748B),
                    accent = Color(0xFF38BDF8)
                )
                AgyColorScheme.SYSTEM -> Row(modifier = Modifier.matchParentSize()) {
                    MiniUiMockCanvas(
                        bg = Color(0xFFEEF1FB),
                        card = Color(0xFFFFFFFF),
                        lineStrong = Color(0xFF2B3350),
                        lineSoft = Color(0xFF94A3B8),
                        accent = Color(0xFF0EA5E9),
                        modifier = Modifier.weight(1f)
                    )
                    MiniUiMockCanvas(
                        bg = Color(0xFF0B1020),
                        card = Color(0xFF18223A),
                        lineStrong = Color(0xFFE2E8F0),
                        lineSoft = Color(0xFF64748B),
                        accent = Color(0xFF38BDF8),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Active checkmark pill
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(VenomColors.CyanAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_check),
                        contentDescription = "Selected",
                        tint = VenomColors.onAccent(VenomColors.CyanAccent),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }

        Text(
            text = scheme.label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) VenomColors.TextPrimary else VenomColors.TextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun MiniUiMockCanvas(
    bg: Color,
    card: Color,
    lineStrong: Color,
    lineSoft: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(bg)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Mini header dot + bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Box(
                modifier = Modifier
                    .width(22.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(lineStrong.copy(alpha = 0.55f))
            )
        }
        // Mini reply card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(card)
                .padding(5.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(lineStrong.copy(alpha = 0.45f))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(lineSoft.copy(alpha = 0.45f))
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        // Mini composer pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(CircleShape)
                .background(card)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.7f)))
                    )
            )
        }
    }
}

/**
 * 5. Permissions Security Dashboard:
 * - Honest live security status banner
 * - Execution Mode selector synced 2-way to ~/.gemini/antigravity-cli/settings.json
 * - Full Access warning toggle with confirmation dialog
 * - Grouped Safety Guards wired directly to TaskAgentConfig
 */
@Composable
fun AgyPremiumPermissionsScreen(
    cfg: TaskAgentConfig,
    onUpdateConfig: ((TaskAgentConfig) -> TaskAgentConfig) -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(context) { AgyPermissionStore.init(context) }
    val currentMode by AgyPermissionStore.modeFlow.collectAsState()
    val savedRules by AgyPermissionStore.rulesFlow.collectAsState()
    val bridgeUrlNow = cfg.effectiveBaseUrl(TaskAiProvider.ANTIGRAVITY_CLI)
    var showFullAccessConfirm by remember { mutableStateOf(false) }
    val isFullAccessOn = currentMode == AgyPermissionMode.FULL_ACCESS

    val applyMode: (AgyPermissionMode) -> Unit = { mode ->
        AgyPermissionStore.setBridgeUrl(bridgeUrlNow)
        AgyPermissionStore.setMode(context, mode, syncToBridge = true)
        onUpdateConfig { it.copy(agyMode = mode.agyCliMode) }
    }

    val statusColor = when (currentMode) {
        AgyPermissionMode.FULL_ACCESS -> VenomColors.AmberAccent
        AgyPermissionMode.AUTO_EDIT -> VenomColors.EmeraldAccent
        AgyPermissionMode.ASK -> VenomColors.CyanAccent
    }
    val statusTitle = when (currentMode) {
        AgyPermissionMode.FULL_ACCESS -> "Full Access ON (Zero Prompts)"
        AgyPermissionMode.AUTO_EDIT -> "Auto-Edit Files"
        AgyPermissionMode.ASK -> "Ask Every Time"
    }
    val statusSubtitle = currentMode.subtitle

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Security Status Header Card
        AgyGlassCard(
            cornerRadius = 22.dp,
            borderColor = statusColor.copy(alpha = 0.35f),
            contentPadding = 16.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(statusColor.copy(alpha = 0.14f))
                        .border(1.dp, statusColor.copy(alpha = 0.32f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(
                            id = if (isFullAccessOn) R.drawable.ic_warning else R.drawable.ic_shield
                        ),
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = statusTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = statusSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
            }
        }

        // Execution Mode Card (Single Source of Truth: AgyPermissionStore)
        AgyGlassSectionHeader(title = "Execution Mode")
        AgyGlassCard(cornerRadius = 22.dp, contentPadding = 12.dp) {
            AgyPermissionMode.entries.forEach { mode ->
                val selected = currentMode == mode
                val accent = when (mode) {
                    AgyPermissionMode.FULL_ACCESS -> VenomColors.AmberAccent
                    AgyPermissionMode.AUTO_EDIT -> VenomColors.EmeraldAccent
                    AgyPermissionMode.ASK -> VenomColors.CyanAccent
                }
                PermissionModeOptionRow(
                    title = mode.label,
                    subtitle = mode.subtitle,
                    selected = selected,
                    accent = accent,
                    onClick = {
                        if (mode == AgyPermissionMode.FULL_ACCESS && !isFullAccessOn) {
                            showFullAccessConfirm = true
                        } else {
                            applyMode(mode)
                        }
                    }
                )
            }

            Text(
                text = "Synced live to Android storage, bridge (/v1/permissions/mode), PreToolUse hook & settings.json — no restart needed.",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextMuted,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
            )
        }

        // Always Allow Rules Card (view & revoke persistent rules)
        AgyGlassSectionHeader(title = "Always Allow Rules (${savedRules.size})")
        AgyGlassCard(cornerRadius = 22.dp, contentPadding = 14.dp) {
            if (savedRules.isEmpty()) {
                Text(
                    text = "No saved Always Allow rules yet. Tap \"Always allow\" on an approval card to save a rule here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextMuted
                )
            } else {
                savedRules.forEach { rule ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ClayColors.SurfaceSoft)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = rule.toolName,
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.CyanAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = rule.pattern,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = VenomColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (rule.cwd.isNotBlank()) {
                                Text(
                                    text = rule.cwd,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(VenomColors.CrimsonAccent.copy(alpha = 0.12f))
                                .clickable {
                                    AgyPermissionStore.setBridgeUrl(bridgeUrlNow)
                                    AgyPermissionStore.removeAlwaysAllowRule(context, rule.id, syncToBridge = true)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_trash),
                                contentDescription = "Revoke rule",
                                tint = VenomColors.CrimsonAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                TextButton(
                    onClick = {
                        AgyPermissionStore.setBridgeUrl(bridgeUrlNow)
                        AgyPermissionStore.clearAllRules(context, syncToBridge = true)
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(
                        text = "Clear all saved rules",
                        color = VenomColors.CrimsonAccent,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Grouped Safety Guards Card
        AgyGlassSectionHeader(title = "Safety Guards")
        AgyGlassCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
            AgySecurityToggleRow(
                title = "Confirm Before Delete",
                subtitle = "Shows exact file name and size before deleting",
                checked = cfg.requireDeleteConfirmation,
                onCheckedChange = { v -> onUpdateConfig { it.copy(requireDeleteConfirmation = v) } }
            )
            HorizontalDivider(color = VenomColors.GlassBorderSubtle)
            AgySecurityToggleRow(
                title = "Confirm Before Overwrite",
                subtitle = "Asks before replacing existing files",
                checked = cfg.requireOverwriteConfirmation,
                onCheckedChange = { v -> onUpdateConfig { it.copy(requireOverwriteConfirmation = v) } }
            )
            HorizontalDivider(color = VenomColors.GlassBorderSubtle)
            AgySecurityToggleRow(
                title = "Block Destructive Commands",
                subtitle = "Protects against wipe, format, and force-reset commands",
                checked = cfg.blockDestructiveShell,
                onCheckedChange = { v -> onUpdateConfig { it.copy(blockDestructiveShell = v) } }
            )
            HorizontalDivider(color = VenomColors.GlassBorderSubtle)
            OutlinedTextField(
                value = cfg.customBlockedKeywords.joinToString(", "),
                onValueChange = { raw ->
                    onUpdateConfig {
                        it.copy(
                            customBlockedKeywords = raw.split(",").map { s -> s.trim() }.filter { s -> s.isNotBlank() }
                        )
                    }
                },
                label = { Text("Extra Blocked Keywords", color = VenomColors.TextSecondary) },
                placeholder = { Text("format, wipe, factory", color = VenomColors.TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ClayColors.SurfaceSoft,
                    unfocusedContainerColor = ClayColors.SurfaceSoft,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary,
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    cursorColor = VenomColors.CyanAccent
                )
            )
        }
    }

    if (showFullAccessConfirm) {
        AlertDialog(
            onDismissRequest = { showFullAccessConfirm = false },
            containerColor = ClayColors.SurfaceWhite,
            title = {
                Text("Enable Full Access?", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "Antigravity will run edits and shell commands without asking. Built-in protection against catastrophic commands stays active.",
                    color = VenomColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showFullAccessConfirm = false
                    applyMode(AgyPermissionMode.FULL_ACCESS)
                }) {
                    Text("Enable", color = VenomColors.AmberAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFullAccessConfirm = false }) {
                    Text("Cancel", color = VenomColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun PermissionModeOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(if (selected) accent.copy(alpha = 0.12f) else ClayColors.SurfaceSoft)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent.copy(alpha = 0.55f) else VenomColors.GlassBorderSubtle,
                shape = RoundedCornerShape(15.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary
            )
        }
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) accent else Color.Transparent)
                .border(
                    width = if (selected) 0.dp else 1.5.dp,
                    color = if (selected) Color.Transparent else VenomColors.GlassBorder,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = "Selected",
                    tint = VenomColors.onAccent(accent),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun AgySecurityToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = VenomColors.VioletAccent,
                uncheckedThumbColor = VenomColors.TextSecondary,
                uncheckedTrackColor = VenomColors.GlassFillStrong,
                uncheckedBorderColor = VenomColors.GlassBorder
            )
        )
    }
}

/**
 * Clean monospace pill badge helper used by Account/Usage cards.
 */
@Composable
fun AgyMiniMetaChip(
    text: String,
    accent: Color = VenomColors.CyanAccent,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp
        ),
        color = accent,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.12f))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    )
}
