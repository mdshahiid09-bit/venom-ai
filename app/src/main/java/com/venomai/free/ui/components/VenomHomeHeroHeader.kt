package com.venomai.free.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.alarm.VenomAlarmRepository
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.VenomPresets
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.haptics.HapticStyle
import com.venomai.free.ui.haptics.VenomHaptics
import com.venomai.free.ui.theme.ClayColors

/**
 * Style B: Bento Split-Card Dashboard Header for Venom AI Home Screen.
 * Auto-adapts to System/App theme (Light Clay Pastel <-> Dark Obsidian Glass).
 *
 * Row 1: Clean 1-line bar (40dp Menu | VENOM AI | 3 compact 40dp buttons: Shortcuts, Camera, Settings)
 * Row 2: 2 symmetrical Bento mini-cards (Left: Live Status + Model + Lock | Right: Quota Bar + Mode Tags)
 */
@Composable
fun VenomHomeHeroHeader(
    uiState: VenomUiState,
    assistantTitle: String,
    isLive: Boolean,
    durationText: String,
    statusDotColor: Color,
    isVerifiedMasterAdmin: Boolean,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenShortcuts: () -> Unit,
    onToggleCamera: () -> Unit,
    onOpenAdminCenter: () -> Unit,
    onOpenOwnerVoiceId: () -> Unit,
    onOpenAlarmStudio: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val isDark = isSystemInDarkTheme()

    // Adaptive Auto Light + Dark palette
    val cardBg = if (isDark) Color(0xE6111827) else ClayColors.SurfaceWhite
    val cardBorder = if (isDark) Color(0x3338BDF8) else Color(0xFFE2E8F0)
    val titleColor = if (isDark) Color(0xFFF8FAFC) else ClayColors.TextDark
    val mutedColor = if (isDark) Color(0xFF94A3B8) else ClayColors.TextMuted
    val accentBlue = if (isDark) Color(0xFF38BDF8) else Color(0xFF1E40AF)
    val accentGreen = if (isDark) Color(0xFF34D399) else Color(0xFF047857)
    val iconBtnBg = if (isDark) Color(0xFF1E293B) else ClayColors.SurfaceWhite
    val iconTint = if (isDark) Color(0xFFE2E8F0) else ClayColors.TextDark
    val skyBtnBg = if (isDark) Color(0x332563EB) else Color(0xFFDBEAFE)
    val skyBtnTint = if (isDark) Color(0xFF38BDF8) else Color(0xFF1D4ED8)
    val trackBg = if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val pinkBg = if (isDark) Color(0x33EC4899) else Color(0xFFFDF2F8)
    val pinkFg = if (isDark) Color(0xFFF472B6) else Color(0xFFBE185D)
    val blueChipBg = if (isDark) Color(0x2E38BDF8) else Color(0xFFEFF6FF)
    val amberBg = if (isDark) Color(0x33F59E0B) else Color(0xFFFEF3C7)
    val amberFg = if (isDark) Color(0xFFFBBF24) else Color(0xFF92400E)

    val shownLiveModel = VenomPresets.shortModelDisplayName(
        uiState.activeLiveModelId ?: uiState.settings.modelId
    )
    val isLiveFallback = uiState.isUsingFallbackLiveModel && isLive
    val freeEnt = uiState.currentEntitlements()
    val alarms by VenomAlarmRepository.alarmsFlow.collectAsState()
    val nextAlarm = alarms.firstOrNull { it.enabled }

    val hasQuota = freeEnt.dailyVoiceSecondsLimit > 0
    val rawRatio = if (hasQuota) {
        (uiState.dailyVoiceSecondsUsed.toFloat() / freeEnt.dailyVoiceSecondsLimit.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }
    val animatedQuotaRatio by animateFloatAsState(
        targetValue = rawRatio,
        animationSpec = tween(durationMillis = 360),
        label = "quotaFill"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Row 1: Clean 1-line top bar (Menu | VENOM AI | Shortcuts, Camera, Settings)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BentoCircleIcon(
                iconRes = R.drawable.ic_menu,
                contentDescription = "Command Modules",
                bg = iconBtnBg,
                tint = iconTint,
                border = cardBorder,
                onClick = {
                    VenomHaptics.perform(view, HapticStyle.CLICK)
                    onOpenMenu()
                }
            )

            Spacer(modifier = Modifier.width(2.dp))

            Text(
                text = assistantTitle,
                style = MaterialTheme.typography.titleMedium,
                color = titleColor,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            BentoCircleIcon(
                iconRes = R.drawable.ic_shortcuts_grid,
                contentDescription = "Shortcuts",
                bg = skyBtnBg,
                tint = skyBtnTint,
                border = if (isDark) Color(0x4438BDF8) else Color(0xFFBFDBFE),
                onClick = {
                    VenomHaptics.perform(view, HapticStyle.CLICK)
                    onOpenShortcuts()
                }
            )

            BentoCircleIcon(
                iconRes = R.drawable.ic_spark,
                contentDescription = if (uiState.isLiveCameraEnabled) "Turn Off Live Camera" else "Turn On Live Camera",
                bg = iconBtnBg,
                tint = if (uiState.isLiveCameraEnabled) Color(0xFF10B981) else iconTint,
                border = if (uiState.isLiveCameraEnabled) Color(0x6610B981) else cardBorder,
                onClick = {
                    VenomHaptics.perform(view, HapticStyle.TOGGLE)
                    onToggleCamera()
                }
            )

            BentoCircleIcon(
                iconRes = R.drawable.ic_settings,
                contentDescription = "Settings",
                bg = iconBtnBg,
                tint = iconTint,
                border = cardBorder,
                onClick = {
                    VenomHaptics.perform(view, HapticStyle.CLICK)
                    onOpenSettings()
                }
            )
        }

        // Row 2: Two symmetrical Bento mini-cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left Bento Card: Live Status + Active Model + Owner Lock / Barge-In
            Column(
                modifier = Modifier
                    .weight(1f)
                    .shadow(
                        elevation = if (isDark) 6.dp else 10.dp,
                        shape = RoundedCornerShape(20.dp),
                        ambientColor = Color(0x1F334155),
                        spotColor = Color(0x26334155)
                    )
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Text(
                        text = if (isLive) "${uiState.statusMessage} · $durationText" else uiState.statusMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = titleColor,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = if (isLiveFallback) "$shownLiveModel (Fallback)" else shownLiveModel,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isLiveFallback) amberFg else accentBlue,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val ownerActive = freeEnt.ownerVoiceIdAllowed && uiState.ownerVoiceConfig.ownerLockEnabled
                val thirdLabel = when {
                    ownerActive && uiState.ownerVoiceConfig.isTemporarilyPaused() -> "Owner Lock Paused"
                    ownerActive -> "Owner Lock ON"
                    uiState.isBargeInEnabled -> "Barge-In Active"
                    else -> "Voice Ready"
                }
                val thirdColor = when {
                    ownerActive && uiState.ownerVoiceConfig.isTemporarilyPaused() -> amberFg
                    ownerActive || uiState.isBargeInEnabled -> accentGreen
                    else -> mutedColor
                }
                Text(
                    text = thirdLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = thirdColor,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (ownerActive) {
                        Modifier.clickable {
                            VenomHaptics.perform(view, HapticStyle.CLICK)
                            onOpenOwnerVoiceId()
                        }
                    } else {
                        Modifier
                    }
                )
            }

            // Right Bento Card: Quota Meter Bar + Compact Mode Tags (GF / Alarm / Admin)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .shadow(
                        elevation = if (isDark) 6.dp else 10.dp,
                        shape = RoundedCornerShape(20.dp),
                        ambientColor = Color(0x1F334155),
                        spotColor = Color(0x26334155)
                    )
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (hasQuota) "Quota" else "Plan",
                        style = MaterialTheme.typography.labelSmall,
                        color = titleColor,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    val rightMetric = if (hasQuota) {
                        PlanEntitlementEngine.formatSecondsShort(uiState.dailyVoiceSecondsUsed)
                    } else if (isVerifiedMasterAdmin) {
                        "UNLIMITED"
                    } else {
                        freeEnt.effectivePlan.name
                    }
                    Text(
                        text = rightMetric,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (isVerifiedMasterAdmin && !hasQuota) amberFg else accentBlue,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                // Real horizontal gradient progress bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(CircleShape)
                        .background(trackBg)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedQuotaRatio.coerceAtLeast(0.06f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF2563EB), Color(0xFF38BDF8))
                                )
                            )
                    )
                }

                // Compact tags row (Girlfriend Mode / Next Alarm / Admin)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.girlfriendMode.enabled && freeEnt.girlfriendModeAllowed) {
                        BentoMiniTag(
                            text = "GF ${uiState.girlfriendMode.companionName}",
                            bg = pinkBg,
                            fg = pinkFg,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    } else if (isVerifiedMasterAdmin) {
                        BentoMiniTag(
                            text = "ADMIN",
                            bg = amberBg,
                            fg = amberFg,
                            onClick = {
                                VenomHaptics.perform(view, HapticStyle.CLICK)
                                onOpenAdminCenter()
                            }
                        )
                    }

                    if (nextAlarm != null) {
                        val h12 = ((nextAlarm.hour % 12).let { if (it == 0) 12 else it })
                        val formatted = String.format(java.util.Locale.US, "%02d:%02d", h12, nextAlarm.minute)
                        BentoMiniTag(
                            text = formatted,
                            bg = blueChipBg,
                            fg = accentBlue,
                            onClick = {
                                VenomHaptics.perform(view, HapticStyle.CLICK)
                                onOpenAlarmStudio()
                            }
                        )
                    } else if (!uiState.girlfriendMode.enabled && !isVerifiedMasterAdmin) {
                        BentoMiniTag(
                            text = "Alarm",
                            bg = blueChipBg,
                            fg = accentBlue,
                            onClick = {
                                VenomHaptics.perform(view, HapticStyle.CLICK)
                                onOpenAlarmStudio()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoCircleIcon(
    iconRes: Int,
    contentDescription: String,
    bg: Color,
    tint: Color,
    border: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .shadow(
                elevation = 6.dp,
                shape = CircleShape,
                ambientColor = Color(0x1C334155),
                spotColor = Color(0x22334155)
            )
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun BentoMiniTag(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
