package com.venomai.free.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.PlanEntitlementEngine
import com.venomai.free.data.model.VenomPresets
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.haptics.HapticStyle
import com.venomai.free.ui.haptics.VenomHaptics
import com.venomai.free.ui.theme.VenomColors

/**
 * Style B: Ultra-Compact Mini Bento Split-Card Header (v1.0.422).
 * Follows VenomColors.isDarkMode so light/dark always matches the actual in-app background.
 *
 * Row 1: Clean 1-line bar (36dp Menu | Crisp VENOM AI | 36dp Shortcuts, Camera, Settings)
 * Row 2: Two sleek 46dp equal-height mini-cards:
 *   - Left Mini Card (centered): live dot + status/timer | short model name
 *   - Right Mini Card (centered): ADMIN/Plan/Quota label | slim 4dp gradient bar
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
    @Suppress("UNUSED_PARAMETER") onOpenAlarmStudio: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val isDark = VenomColors.isDarkMode

    val cardBg = if (isDark) Color(0xE6111827) else ClayColors.SurfaceWhite
    val cardBorder = if (isDark) Color(0x3338BDF8) else Color(0xFFE2E8F0)
    val titleColor = if (isDark) Color(0xFFF8FAFC) else ClayColors.TextDark
    val accentBlue = if (isDark) Color(0xFF38BDF8) else Color(0xFF1E40AF)
    val iconBtnBg = if (isDark) Color(0xFF1E293B) else ClayColors.SurfaceWhite
    val iconTint = if (isDark) Color(0xFFE2E8F0) else ClayColors.TextDark
    val skyBtnBg = if (isDark) Color(0x332563EB) else Color(0xFFDBEAFE)
    val skyBtnTint = if (isDark) Color(0xFF38BDF8) else Color(0xFF1D4ED8)
    val trackBg = if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val amberFg = if (isDark) Color(0xFFFBBF24) else Color(0xFF92400E)
    val pinkFg = if (isDark) Color(0xFFF472B6) else Color(0xFFBE185D)

    val shownLiveModel = VenomPresets.shortModelDisplayName(
        uiState.activeLiveModelId ?: uiState.settings.modelId
    )
    val isLiveFallback = uiState.isUsingFallbackLiveModel && isLive
    val freeEnt = uiState.currentEntitlements()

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
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Row 1: Clean 1-line top bar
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
                letterSpacing = 1.6.sp,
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

        // Row 2: Two ultra-compact 46dp Mini Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left Mini Card: Centered Status + Short Model
            val ownerActive = freeEnt.ownerVoiceIdAllowed && uiState.ownerVoiceConfig.ownerLockEnabled
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .shadow(
                        elevation = if (isDark) 4.dp else 7.dp,
                        shape = RoundedCornerShape(14.dp),
                        ambientColor = Color(0x1C334155),
                        spotColor = Color(0x22334155)
                    )
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                    .let { mod ->
                        if (ownerActive) {
                            mod.clickable {
                                VenomHaptics.perform(view, HapticStyle.CLICK)
                                onOpenOwnerVoiceId()
                            }
                        } else {
                            mod
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Text(
                        text = if (isLive) "${uiState.statusMessage} · $durationText" else uiState.statusMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = titleColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }

                Text(
                    text = if (isLiveFallback) "$shownLiveModel (Fallback)" else shownLiveModel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLiveFallback) amberFg else accentBlue,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            // Right Mini Card: Centered Plan/ADMIN/GF + slim 4dp progress bar (no duplicate alarm pill)
            val rightText = when {
                uiState.girlfriendMode.enabled && freeEnt.girlfriendModeAllowed -> "GF · ${uiState.girlfriendMode.companionName}"
                hasQuota -> "Quota · ${PlanEntitlementEngine.formatSecondsShort(uiState.dailyVoiceSecondsUsed)}"
                isVerifiedMasterAdmin -> "ADMIN · UNLIMITED"
                else -> "${freeEnt.effectivePlan.name} PLAN"
            }
            val rightColor = when {
                uiState.girlfriendMode.enabled && freeEnt.girlfriendModeAllowed -> pinkFg
                isVerifiedMasterAdmin && !hasQuota -> amberFg
                else -> accentBlue
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .shadow(
                        elevation = if (isDark) 4.dp else 7.dp,
                        shape = RoundedCornerShape(14.dp),
                        ambientColor = Color(0x1C334155),
                        spotColor = Color(0x22334155)
                    )
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                    .let { mod ->
                        if (isVerifiedMasterAdmin && !uiState.girlfriendMode.enabled) {
                            mod.clickable {
                                VenomHaptics.perform(view, HapticStyle.CLICK)
                                onOpenAdminCenter()
                            }
                        } else {
                            mod
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)
            ) {
                Text(
                    text = rightText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = if (isVerifiedMasterAdmin || hasQuota) FontFamily.Monospace else FontFamily.Default
                    ),
                    color = rightColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(trackBg)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedQuotaRatio.coerceAtLeast(0.08f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF2563EB), Color(0xFF38BDF8))
                                )
                            )
                    )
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
            .size(36.dp)
            .shadow(
                elevation = 5.dp,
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
            modifier = Modifier.size(17.dp)
        )
    }
}
