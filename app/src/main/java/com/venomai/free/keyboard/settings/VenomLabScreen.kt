package com.venomai.free.keyboard.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.venomai.free.automation.HumanAccessibilityControlDialog
import com.venomai.free.automation.HumanAccessibilityControlStore
import com.venomai.free.data.tools.VenomAccessibilityService
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.keyboard.VenomKeyboardBridge
import com.venomai.free.keyboard.VenomKeyboardRepository
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors

val VENOM_GOLD_LIGHT = Color(0xFFFFD54F)
val VENOM_GOLD_DEEP = Color(0xFFFFB300)

@Composable
fun VenomLabPremiumBadge(label: String = "PREMIUM") {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.horizontalGradient(listOf(VENOM_GOLD_LIGHT, VENOM_GOLD_DEEP)))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color(0xFF1A1300),
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Venom Lab — dedicated Advance Section holding all new power tools and studios.
 * Displays the Golden Premium Badge and launches Venom Keyboard Studio.
 */
@Composable
fun VenomLabScreen(
    isPaidPlan: Boolean,
    isAdmin: Boolean = false,
    onOpenKeyboardStudio: () -> Unit,
    onOpenSkillsStudio: () -> Unit,
    onOpenAdminGitHubOps: () -> Unit = {},
    onOpenNotesStudio: () -> Unit = {},
    onOpenDiagnosticsLab: () -> Unit = {},
    onOpenVoiceMacros: () -> Unit = {},
    onOpenJarvisHudStudio: () -> Unit = {},
    onOpenAlarmStudio: () -> Unit = {},
    onOpenGamesHub: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var showHumanControlStudio by remember { mutableStateOf(false) }
    var showLiveCursorStudio by remember { mutableStateOf(false) }
    val cursorSettings by com.venomai.free.cursor.CursorSettingsStore.settingsFlow.collectAsState()
    val humanConfig by HumanAccessibilityControlStore.config.collectAsState()
    var a11yEnabled by remember { mutableStateOf(false) }
    var hudCanOverlay by remember { mutableStateOf(false) }
    var isEnabled by remember { mutableStateOf(false) }
    var isDefault by remember { mutableStateOf(false) }
    LaunchedEffect(showHumanControlStudio) {
        val statusSnapshot = withContext(Dispatchers.IO) {
            VenomKeyboardRepository.init(context)
            com.venomai.free.jarvishud.JarvisHudRepository.init(context)
            com.venomai.free.alarm.VenomAlarmRepository.init(context)
            listOf(
                VenomAccessibilityService.isServiceEnabled(context),
                com.venomai.free.jarvishud.JarvisHudOverlayController.canDrawOverlay(context),
                VenomKeyboardBridge.isKeyboardEnabledInSystem(context),
                VenomKeyboardBridge.isKeyboardSelectedAsDefault(context)
            )
        }
        a11yEnabled = statusSnapshot[0]
        hudCanOverlay = statusSnapshot[1]
        isEnabled = statusSnapshot[2]
        isDefault = statusSnapshot[3]
    }
    val venomAlarms by com.venomai.free.alarm.VenomAlarmRepository.alarmsFlow.collectAsState()

    val settings by VenomKeyboardRepository.settingsFlow.collectAsState()
    val hudConfig by com.venomai.free.jarvishud.JarvisHudRepository.configFlow.collectAsState()

    val statusText = when {
        !isPaidPlan -> "PRO / MAX"
        !settings.liveTypingEnabled -> "OFF"
        isDefault -> "ACTIVE"
        isEnabled -> "ENABLED"
        else -> "SETUP"
    }
    val statusColor = when (statusText) {
        "ACTIVE" -> VenomColors.EmeraldAccent
        "ENABLED" -> VenomColors.CyanAccent
        "PRO / MAX" -> VENOM_GOLD_LIGHT
        else -> VenomColors.AmberAccent
    }

    SectionScaffold(
        title = "Venom Lab",
        subtitle = "Next-gen AI power tools & experimental studios",
        onBack = onBack
    ) {
        // Golden Header Banner
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VENOM_GOLD_LIGHT.copy(alpha = 0.72f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_spark),
                        contentDescription = null,
                        tint = VENOM_GOLD_LIGHT,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Venom Lab",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                VenomLabPremiumBadge("GOLDEN PREMIUM")
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "All new advanced tools & studios live here so your main menu stays clean.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        }

        // Flagship Module: Venom Games Hub (Golden Premium)
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenGamesHub() },
            borderAccent = VENOM_GOLD_LIGHT.copy(alpha = 0.78f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VENOM_GOLD_LIGHT.copy(alpha = 0.16f))
                        .border(1.dp, VENOM_GOLD_LIGHT.copy(alpha = 0.65f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_spark),
                        contentDescription = null,
                        tint = VENOM_GOLD_LIGHT,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Venom Games",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        VenomLabPremiumBadge(if (isPaidPlan || isAdmin) "NEW" else "PRO / MAX")
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Tic-Tac-Toe 1v1 • Minimax AI & Offline Pass & Play",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Flagship Module: Venom Keyboard Studio
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenKeyboardStudio() },
            borderAccent = if (isPaidPlan) VenomColors.CyanAccent.copy(alpha = 0.65f) else VENOM_GOLD_LIGHT.copy(alpha = 0.55f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.CyanAccent.copy(alpha = 0.16f))
                        .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_bolt),
                        contentDescription = null,
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Venom Keyboard Studio",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(statusColor.copy(alpha = 0.18f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = statusText,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Gboard-style keyboard with real live neon AI typing, speed presets & privacy lock",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_chevron_right),
                    contentDescription = "Open",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Flagship Module: Venom Skills + Custom Skills Studio
        var activeSkillCount by remember { mutableIntStateOf(0) }
        LaunchedEffect(context) {
            activeSkillCount = withContext(Dispatchers.IO) {
                runCatching {
                    com.venomai.free.skills.SkillRuntime.store(context).listAll().count { it.enabled }
                }.getOrDefault(0)
            }
        }
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenSkillsStudio() },
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.EmeraldAccent.copy(alpha = 0.16f))
                        .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_layers),
                        contentDescription = null,
                        tint = VenomColors.EmeraldAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Venom Skills Studio",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(VenomColors.EmeraldAccent.copy(alpha = 0.18f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "$activeSkillCount ACTIVE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.EmeraldAccent,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Built-in & custom SKILL.md library, .md/.zip import/export, secret scanner & permission guard",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_chevron_right),
                    contentDescription = "Open",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Admin-Only Flagship Module: Admin GitHub Ops (Read-Only)
        if (isAdmin) {
            val ghOpsSnap by com.venomai.free.githubops.GitHubOpsRuntime.state.collectAsState()
            val ghRun = ghOpsSnap.selectedRun
            val ghStatusText = when {
                ghOpsSnap.isLoading -> "SYNC"
                ghRun == null -> "GET ONLY"
                ghRun.isRunning -> "LIVE"
                ghRun.isSuccess -> "GREEN"
                ghRun.isFailed -> "FAILED"
                else -> "READY"
            }
            val ghStatusColor = when (ghStatusText) {
                "LIVE" -> VenomColors.CyanAccent
                "GREEN" -> VenomColors.EmeraldAccent
                "FAILED" -> VenomColors.CrimsonAccent
                "SYNC" -> VenomColors.AmberAccent
                else -> VENOM_GOLD_LIGHT
            }
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenAdminGitHubOps() },
                borderAccent = VENOM_GOLD_LIGHT.copy(alpha = 0.72f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(VENOM_GOLD_DEEP.copy(alpha = 0.16f))
                            .border(1.dp, VENOM_GOLD_LIGHT.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_shield),
                            contentDescription = null,
                            tint = VENOM_GOLD_LIGHT,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Admin GitHub Ops",
                                style = MaterialTheme.typography.titleSmall,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(ghStatusColor.copy(alpha = 0.18f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = ghStatusText,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ghStatusColor,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Live gh run watch step tracker, manual refresh, encrypted PAT, failed log viewer & Hinglish fix advisor",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    Icon(
                        painter = painterResource(id = R.drawable.ic_chevron_right),
                        contentDescription = "Open",
                        tint = VenomColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Flagship Module: Venom Notes Studio
        val notesStore = androidx.compose.runtime.remember { com.venomai.free.notes.VenomNotesRuntime.store(context) }
        val notesList by notesStore.notesFlow.collectAsState()
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenNotesStudio() },
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.VioletAccent.copy(alpha = 0.16f))
                        .border(1.dp, VenomColors.VioletAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_document),
                        contentDescription = null,
                        tint = VenomColors.VioletAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Venom Notes Studio",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(VenomColors.VioletAccent.copy(alpha = 0.18f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${notesList.size} SAVED",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.VioletAccent,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Clean offline notes & Master Prompts, auto-format (zero ** / ##) & 1-tap Venom Keyboard live typing",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_chevron_right),
                    contentDescription = "Open",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Flagship Module: Diagnostics & Health Lab
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenDiagnosticsLab() },
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.CyanAccent.copy(alpha = 0.16f))
                        .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = null,
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Diagnostics & Health Lab",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(VenomColors.CyanAccent.copy(alpha = 0.18f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "FREE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.CyanAccent,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Live thermal, RAM, RTDB sync, ONNX & R8 serialization checks with redacted report copy",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_chevron_right),
                    contentDescription = "Open",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Flagship Module: Voice Macros & Routine Studio
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenVoiceMacros() },
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.VioletAccent.copy(alpha = 0.16f))
                        .border(1.dp, VenomColors.VioletAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_bolt),
                        contentDescription = null,
                        tint = VenomColors.VioletAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Voice Macros Studio",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(VenomColors.VioletAccent.copy(alpha = 0.18f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "ROUTINES",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.VioletAccent,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "1-tap & voice-phrase multi-step device routines (Night, Focus, Driving & custom)",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_chevron_right),
                    contentDescription = "Open",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Flagship Module #7: JARVIS Holographic HUD Studio (Ref Images 1 & 2)
        val hudCyan = Color(0xFF00E5FF)
        val hudViolet = Color(0xFF9333FF)
        val hudStatusText = when {
            !hudConfig.hudEnabled -> "OFF"
            !hudCanOverlay -> "SETUP"
            else -> "ACTIVE"
        }
        val hudStatusColor = when (hudStatusText) {
            "ACTIVE" -> VenomColors.EmeraldAccent
            "OFF" -> VenomColors.TextSecondary
            else -> VenomColors.AmberAccent
        }
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenJarvisHudStudio() },
            borderAccent = hudCyan.copy(alpha = 0.72f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(hudCyan.copy(alpha = 0.18f), hudViolet.copy(alpha = 0.22f))))
                        .border(1.dp, Brush.linearGradient(listOf(hudCyan, hudViolet)), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_layers),
                        contentDescription = null,
                        tint = hudCyan,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "JARVIS HUD Studio",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        VenomLabPremiumBadge(label = hudStatusText)
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "3D cyan-violet holographic overlay, Arc Reactor core, live globe radar, weather & telemetry HUD",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Toggle: ${if (hudConfig.hudEnabled) "ON" else "OFF"} • ${hudConfig.displayMode.label}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = hudStatusColor,
                        maxLines = 1
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_chevron_right),
                    contentDescription = "Open",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Spacer(modifier = Modifier.height(12.dp))
        val alarmCyan = Color(0xFF06B6D4)
        val activeAlarmCount = venomAlarms.count { it.enabled }
        val nextAlarmPair = com.venomai.free.alarm.VenomAlarmEngineLogic.findNextEnabledAlarm(
            venomAlarms,
            System.currentTimeMillis()
        )
        val alarmBadgeText = if (activeAlarmCount > 0) "$activeAlarmCount ACTIVE" else "IN-APP"
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenAlarmStudio() },
            borderAccent = alarmCyan.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(alarmCyan.copy(alpha = 0.16f))
                        .border(1.dp, alarmCyan.copy(alpha = 0.65f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_alarm_clock),
                        contentDescription = null,
                        tint = alarmCyan,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Venom Alarm Studio",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        VenomLabPremiumBadge(label = alarmBadgeText)
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Real in-app clock alarm, custom vibration patterns, task/call alarms & full Venom voice control",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = nextAlarmPair?.let { "Next: ${it.first.formattedTime12h()} • ${it.first.label}" }
                            ?: "No active alarm • Tap to create or ask Venom",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (nextAlarmPair != null) alarmCyan else VenomColors.TextMuted,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_chevron_right),
                    contentDescription = "Open",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Flagship Module: Live Visual AI Cursor (PRO / MAX + Admin exclusive)
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showLiveCursorStudio = true },
            borderAccent = VENOM_GOLD_LIGHT.copy(alpha = 0.72f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                        .border(1.dp, VENOM_GOLD_LIGHT.copy(alpha = 0.65f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_bolt),
                        contentDescription = null,
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Live Visual AI Cursor",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        VenomLabPremiumBadge(if (isPaidPlan || isAdmin) "READY" else "PRO / MAX")
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Click-through neon Bezier pointer, tap ripple, 'Ruko'/'Stop' pause & banking guard",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "${if (cursorSettings.masterEnabled) "ON" else "OFF"} • ${cursorSettings.speedPreset.label} • ${cursorSettings.idleVisibility.label}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (cursorSettings.masterEnabled) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                        maxLines = 1
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_chevron_right),
                    contentDescription = "Open",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        val emeraldAccent = Color(0xFF10B981)
        val amberAccent = Color(0xFFFFB300)
        val humanStatusColor = if (a11yEnabled) emeraldAccent else amberAccent
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showHumanControlStudio = true }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(humanStatusColor.copy(alpha = 0.16f))
                        .border(1.dp, humanStatusColor.copy(alpha = 0.65f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = null,
                        tint = humanStatusColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Human Screen Control",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(emeraldAccent.copy(alpha = 0.16f))
                                .border(1.dp, emeraldAccent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "ALL USERS",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = emeraldAccent
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Live Eyes, smooth human gestures, 4 voice-confirmed safety guardrails & per-app Allow/Ask/Block list",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "${if (a11yEnabled) "ACTIVE" else "DISABLED"} • ${humanConfig.speedMode.label} • ${humanConfig.categoryEnabled.values.count { it }}/4 Guards ON",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = humanStatusColor,
                        maxLines = 1
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_chevron_right),
                    contentDescription = "Open",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
    if (showHumanControlStudio) {
        HumanAccessibilityControlDialog(onDismiss = { showHumanControlStudio = false })
    }
    if (showLiveCursorStudio) {
        com.venomai.free.cursor.LiveCursorSettingsDialog(
            isPaidPlan = isPaidPlan,
            isAdmin = isAdmin,
            onDismiss = { showLiveCursorStudio = false }
        )
    }
}
