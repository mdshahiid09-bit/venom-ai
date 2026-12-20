package com.venomai.free.githubops

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.keyboard.settings.VENOM_GOLD_DEEP
import com.venomai.free.keyboard.settings.VENOM_GOLD_LIGHT
import com.venomai.free.keyboard.settings.VenomLabPremiumBadge
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val OBSIDIAN_TERMINAL_BG = Color(0xFF070A0F)
private val OBSIDIAN_TERMINAL_BORDER = Color(0xFF1F2B3D)

private fun readBatteryTempC(context: Context): Float {
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
    return if (tenths > 0) tenths / 10f else 0f
}

private fun formatClockTime(epochMs: Long): String {
    if (epochMs <= 0L) return "Never"
    val fmt = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())
    return fmt.format(Date(epochMs))
}

@Composable
fun AdminGitHubOpsScreen(
    isAdmin: Boolean,
    onSpeakSummary: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    if (!isAdmin) {
        SectionScaffold(
            title = "Admin GitHub Ops",
            subtitle = "Read-Only CI Monitor • Restricted",
            onBack = onBack
        ) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.CrimsonAccent.copy(alpha = 0.65f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = null,
                        tint = VenomColors.CrimsonAccent,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Admin Access Required",
                            style = MaterialTheme.typography.titleMedium,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Ye dedicated GitHub Ops studio sirf Creator / Admin license ke liye unlocked hai.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                }
            }
        }
        return
    }

    LaunchedEffect(Unit) {
        GitHubOpsRuntime.ensure(context)
        scope.launch(Dispatchers.IO) {
            GitHubOpsRuntime.refreshNow(
                context = context,
                manual = true,
                batteryTempCelsius = readBatteryTempC(context)
            )
        }
    }

    val snapshot by GitHubOpsRuntime.state.collectAsState()
    val cfg = snapshot.config

    var settingsExpanded by remember { mutableStateOf(!snapshot.hasPat && snapshot.runs.isEmpty()) }
    var patInput by remember { mutableStateOf("") }
    var showPatText by remember { mutableStateOf(false) }
    var ownerInput by remember(cfg.owner) { mutableStateOf(cfg.owner) }
    var repoInput by remember(cfg.repo) { mutableStateOf(cfg.repo) }
    var branchInput by remember(cfg.watchBranch) { mutableStateOf(cfg.watchBranch) }
    var logSearch by remember { mutableStateOf("") }

    val pulseTransition = rememberInfiniteTransition(label = "ghops_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ghops_alpha"
    )

    val selectedRun = snapshot.selectedRun
    val statusBadge = when {
        snapshot.isLoading -> "SYNCING"
        selectedRun == null -> "IDLE"
        selectedRun.isRunning -> "LIVE"
        selectedRun.isSuccess -> "GREEN"
        selectedRun.isFailed -> "FAILED"
        else -> (selectedRun.conclusion ?: selectedRun.status).uppercase(Locale.ROOT)
    }
    val statusColor = when (statusBadge) {
        "LIVE" -> VenomColors.CyanAccent
        "GREEN" -> VenomColors.EmeraldAccent
        "FAILED" -> VenomColors.CrimsonAccent
        "SYNCING" -> VenomColors.AmberAccent
        else -> VenomColors.TextSecondary
    }

    SectionScaffold(
        title = "Admin GitHub Ops",
        subtitle = "Read-Only live build watcher & fix advisor",
        onBack = onBack
    ) {
        // 1. Premium Obsidian Hero Control Bar
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = BrushAccentColor(selectedRun)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .alpha(if (selectedRun?.isRunning == true || snapshot.isLoading) pulseAlpha else 1f)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${cfg.owner}/${cfg.repo}",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                VenomLabPremiumBadge("GET ONLY")
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Compact Status Chips Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OpsPillChip(label = statusBadge, color = statusColor)
                OpsPillChip(
                    label = if (cfg.autoPollEnabled) "AUTO ${if (snapshot.thermalThrottled) 60 else cfg.normalizedIntervalSeconds()}s" else "MANUAL",
                    color = if (cfg.autoPollEnabled) VenomColors.CyanAccent else VenomColors.AmberAccent
                )
                if (snapshot.rateLimit.isKnown) {
                    OpsPillChip(
                        label = "API ${snapshot.rateLimit.remaining}/${snapshot.rateLimit.limit}",
                        color = if (snapshot.rateLimit.remaining < 100) VenomColors.AmberAccent else VenomColors.EmeraldAccent
                    )
                }
                if (snapshot.thermalThrottled) {
                    OpsPillChip(
                        label = "THERMAL ${String.format(Locale.US, "%.1f°C", snapshot.batteryTempCelsius)}",
                        color = VenomColors.AmberAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Action Buttons: 1-Tap Manual Refresh + Auto-Live Toggle + Settings Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(VenomColors.CyanAccent.copy(alpha = 0.24f), VENOM_GOLD_DEEP.copy(alpha = 0.18f))
                            )
                        )
                        .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .clickable {
                            scope.launch(Dispatchers.IO) {
                                GitHubOpsRuntime.refreshNow(
                                    context = context,
                                    manual = true,
                                    batteryTempCelsius = readBatteryTempC(context)
                                )
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (snapshot.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = VenomColors.CyanAccent
                        )
                    } else {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_refresh),
                            contentDescription = "Refresh",
                            tint = VenomColors.CyanAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Refresh Now",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.TextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (cfg.autoPollEnabled) VenomColors.EmeraldAccent.copy(alpha = 0.18f)
                            else Color.White.copy(alpha = 0.06f)
                        )
                        .border(
                            1.dp,
                            if (cfg.autoPollEnabled) VenomColors.EmeraldAccent.copy(alpha = 0.55f)
                            else Color.White.copy(alpha = 0.16f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            GitHubOpsRuntime.updateConfig(
                                context,
                                cfg.copy(autoPollEnabled = !cfg.autoPollEnabled)
                            )
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (cfg.autoPollEnabled) "Live ON" else "Live OFF",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (cfg.autoPollEnabled) VenomColors.EmeraldAccent else VenomColors.TextSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (settingsExpanded) VENOM_GOLD_LIGHT.copy(alpha = 0.22f)
                            else Color.White.copy(alpha = 0.06f)
                        )
                        .border(
                            1.dp,
                            if (settingsExpanded) VENOM_GOLD_LIGHT.copy(alpha = 0.65f)
                            else Color.White.copy(alpha = 0.16f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { settingsExpanded = !settingsExpanded },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_settings),
                        contentDescription = "Settings",
                        tint = if (settingsExpanded) VENOM_GOLD_LIGHT else VenomColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Last synced: ${formatClockTime(snapshot.lastCheckedMs)} • Venom AI live monitor ${if (cfg.autoPollEnabled) "active" else "paused"}",
                fontSize = 10.sp,
                color = VenomColors.TextSecondary
            )
            if (snapshot.errorMessage.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "⚠ ${snapshot.errorMessage}",
                    fontSize = 11.sp,
                    color = VenomColors.CrimsonAccent
                )
            }
        }

        // 2. Live `gh run watch`-Style Job & Step Tracker (Mirror of Termux Screenshot)
        if (selectedRun != null) {
            val allSteps = snapshot.jobs.flatMap { it.steps }
            val completedCount = allSteps.count { it.status == "completed" }
            val progress = if (allSteps.isNotEmpty()) completedCount.toFloat() / allSteps.size.toFloat() else 0f
            val elapsed = GitHubOpsLogAnalyzer.formatDuration(
                GitHubOpsLogAnalyzer.computeDurationSeconds(
                    selectedRun.runStartedAt ?: selectedRun.createdAt,
                    if (selectedRun.isRunning) null else selectedRun.updatedAt
                )
            )

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = statusColor.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Run #${selectedRun.runNumber} • ${selectedRun.headBranch}",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    OpsPillChip(label = elapsed, color = VENOM_GOLD_LIGHT)
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "${selectedRun.displayTitle} (${selectedRun.shortSha} • ${selectedRun.event})",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (allSteps.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = statusColor,
                        trackColor = Color.White.copy(alpha = 0.08f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$completedCount / ${allSteps.size} steps completed",
                        fontSize = 10.sp,
                        color = VenomColors.TextSecondary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Obsidian Terminal Step Checklist Container (mirrors `gh run watch`)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(OBSIDIAN_TERMINAL_BG)
                        .border(1.dp, OBSIDIAN_TERMINAL_BORDER, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (snapshot.jobs.isEmpty()) {
                        Text(
                            text = if (snapshot.isLoading) "Fetching job steps..." else "No job steps available yet.",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = VenomColors.TextSecondary
                        )
                    } else {
                        snapshot.jobs.forEach { job ->
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = when {
                                                job.isSuccess -> "✓"
                                                job.isFailed -> "✕"
                                                job.isRunning -> "●"
                                                else -> "○"
                                            },
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = when {
                                                job.isSuccess -> VenomColors.EmeraldAccent
                                                job.isFailed -> VenomColors.CrimsonAccent
                                                job.isRunning -> VenomColors.CyanAccent
                                                else -> VenomColors.TextSecondary
                                            },
                                            modifier = Modifier.alpha(if (job.isRunning) pulseAlpha else 1f)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = job.name,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = VenomColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (job.isFailed) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(VenomColors.CrimsonAccent.copy(alpha = 0.22f))
                                                .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                                .clickable {
                                                    scope.launch(Dispatchers.IO) {
                                                        GitHubOpsRuntime.loadFailedLogs(context, selectedRun.id, job)
                                                    }
                                                }
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = if (snapshot.isLoadingLogs) "Loading..." else "View Log",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = VenomColors.CrimsonAccent,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }

                                job.steps.forEach { step ->
                                    val glyphColor = when {
                                        step.isCompletedSuccess -> VenomColors.EmeraldAccent
                                        step.isCompletedFailure -> VenomColors.CrimsonAccent
                                        step.isRunning -> VenomColors.CyanAccent
                                        step.isCompletedCancelled -> VenomColors.AmberAccent
                                        else -> VenomColors.TextSecondary.copy(alpha = 0.65f)
                                    }
                                    val glyph = when {
                                        step.isCompletedSuccess -> "✓"
                                        step.isCompletedFailure -> "✕"
                                        step.isRunning -> "●"
                                        step.isCompletedCancelled -> "⊘"
                                        else -> "○"
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = glyph,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = glyphColor,
                                            modifier = Modifier
                                                .width(16.dp)
                                                .alpha(if (step.isRunning) pulseAlpha else 1f)
                                        )
                                        Text(
                                            text = step.name,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.5.sp,
                                            color = when {
                                                step.isCompletedFailure -> VenomColors.CrimsonAccent
                                                step.isRunning -> VenomColors.CyanAccent
                                                step.isCompletedSkipped -> VenomColors.TextSecondary.copy(alpha = 0.55f)
                                                else -> VenomColors.TextPrimary.copy(alpha = 0.92f)
                                            },
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = GitHubOpsLogAnalyzer.formatDuration(step.durationSeconds),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            color = VenomColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Failed Log Viewer & Hinglish Fix Advisor
        val logAnalysis = snapshot.activeLogAnalysis
        if (logAnalysis != null) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.CrimsonAccent.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Fix Advisor • ${logAnalysis.jobName}",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = VenomColors.TextSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { GitHubOpsRuntime.clearLogViewer() }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))

                // Hinglish Fix Advisor Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(VENOM_GOLD_DEEP.copy(alpha = 0.14f))
                        .border(1.dp, VENOM_GOLD_LIGHT.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Hinglish Fix Advisor",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = VENOM_GOLD_LIGHT
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(VenomColors.CyanAccent.copy(alpha = 0.18f))
                                .clickable { onSpeakSummary(logAnalysis.spokenSummary) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_speaker),
                                contentDescription = "Speak",
                                tint = VenomColors.CyanAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Speak",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.CyanAccent
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = logAnalysis.fixAdviceHinglish,
                        fontSize = 12.sp,
                        color = VenomColors.TextPrimary
                    )
                }

                if (logAnalysis.errorLines.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Extracted Error Lines (${logAnalysis.errorLines.size})",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.CrimsonAccent
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(OBSIDIAN_TERMINAL_BG)
                            .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        logAnalysis.errorLines.take(8).forEach { line ->
                            Text(
                                text = line,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = VenomColors.CrimsonAccent.copy(alpha = 0.95f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = logSearch,
                        onValueChange = { logSearch = it },
                        placeholder = { Text("Search raw log...", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VenomColors.CyanAccent,
                            unfocusedBorderColor = OBSIDIAN_TERMINAL_BORDER,
                            focusedTextColor = VenomColors.TextPrimary,
                            unfocusedTextColor = VenomColors.TextPrimary
                        )
                    )
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(VenomColors.CyanAccent.copy(alpha = 0.16f))
                            .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("GitHub Log", logAnalysis.rawLog))
                                onShowMessage("Failed log copied (tokens redacted).")
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_copy),
                            contentDescription = "Copy Log",
                            tint = VenomColors.CyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                val filteredLines = remember(logAnalysis.rawLog, logSearch) {
                    val all = logAnalysis.rawLog.lineSequence().toList()
                    val matched = if (logSearch.isBlank()) all else all.filter { it.contains(logSearch, ignoreCase = true) }
                    matched.takeLast(140).joinToString("\n")
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 260.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(OBSIDIAN_TERMINAL_BG)
                        .border(1.dp, OBSIDIAN_TERMINAL_BORDER, RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        text = filteredLines.ifBlank { "No matching log lines." },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = VenomColors.TextPrimary.copy(alpha = 0.88f)
                    )
                }
                if (logAnalysis.truncated) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Note: Log size-cap applied for RAM safety (showing truncated output).",
                        fontSize = 10.sp,
                        color = VenomColors.AmberAccent
                    )
                }
            }
        }

        // 4. Recent Runs History (Manual Inspect Anytime)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = Color.White.copy(alpha = 0.14f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_history),
                        contentDescription = null,
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Recent Runs (${snapshot.runs.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (cfg.watchBranch.isNotBlank()) {
                    OpsPillChip(label = "branch: ${cfg.watchBranch}", color = VenomColors.VioletAccent)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            if (snapshot.runs.isEmpty()) {
                Text(
                    text = "No workflow runs loaded yet. Refresh dabao ya Settings mein Repo/PAT check karo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    snapshot.runs.forEach { run ->
                        val isSelected = selectedRun?.id == run.id
                        val rColor = when {
                            run.isRunning -> VenomColors.CyanAccent
                            run.isSuccess -> VenomColors.EmeraldAccent
                            run.isFailed -> VenomColors.CrimsonAccent
                            else -> VenomColors.TextSecondary
                        }
                        val rGlyph = when {
                            run.isRunning -> "●"
                            run.isSuccess -> "✓"
                            run.isFailed -> "✕"
                            else -> "○"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSelected) rColor.copy(alpha = 0.12f)
                                    else Color.White.copy(alpha = 0.03f)
                                )
                                .border(
                                    1.dp,
                                    if (isSelected) rColor.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.07f),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    scope.launch(Dispatchers.IO) {
                                        GitHubOpsRuntime.selectRun(context, run)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = rGlyph,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = rColor,
                                modifier = Modifier.width(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "#${run.runNumber} • ${run.displayTitle}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = VenomColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${run.headBranch} • ${run.shortSha} • ${run.event}",
                                    fontSize = 10.sp,
                                    color = VenomColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            OpsPillChip(
                                label = if (run.isRunning) "LIVE" else (run.conclusion ?: run.status).uppercase(Locale.ROOT),
                                color = rColor
                            )
                        }
                    }
                }
            }
        }

        // 5. Collapsible Setup & Encrypted Security Settings
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VENOM_GOLD_LIGHT.copy(alpha = if (settingsExpanded) 0.65f else 0.30f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { settingsExpanded = !settingsExpanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_key),
                        contentDescription = null,
                        tint = VENOM_GOLD_LIGHT,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Setup & Encrypted PAT Settings",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                OpsPillChip(
                    label = if (snapshot.hasPat) "ENCRYPTED" else "OPTIONAL PAT",
                    color = if (snapshot.hasPat) VenomColors.EmeraldAccent else VENOM_GOLD_LIGHT
                )
            }

            AnimatedVisibility(visible = settingsExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Strict GET-Only API • Local EncryptedSharedPreferences • Zero RTDB sync",
                        fontSize = 10.5.sp,
                        color = VenomColors.EmeraldAccent
                    )

                    if (snapshot.hasPat) {
                        Text(
                            text = "Saved PAT: ${snapshot.maskedPat}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = VenomColors.TextSecondary
                        )
                    }

                    OutlinedTextField(
                        value = patInput,
                        onValueChange = { patInput = it },
                        label = { Text("GitHub PAT (Actions: Read-Only)", fontSize = 12.sp) },
                        placeholder = { Text("ghp_... or github_pat_...", fontSize = 12.sp) },
                        singleLine = true,
                        visualTransformation = if (showPatText) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            Icon(
                                painter = painterResource(id = if (showPatText) R.drawable.ic_eye_off else R.drawable.ic_eye),
                                contentDescription = "Toggle PAT visibility",
                                tint = VenomColors.TextSecondary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { showPatText = !showPatText }
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VENOM_GOLD_LIGHT,
                            unfocusedBorderColor = OBSIDIAN_TERMINAL_BORDER,
                            focusedTextColor = VenomColors.TextPrimary,
                            unfocusedTextColor = VenomColors.TextPrimary
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmallActionButton(
                            label = "Save PAT",
                            accent = VenomColors.EmeraldAccent,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (patInput.isNotBlank()) {
                                    GitHubOpsRuntime.savePat(context, patInput)
                                    patInput = ""
                                    onShowMessage("PAT encrypted locally.")
                                }
                            }
                        )
                        SmallActionButton(
                            label = if (snapshot.isTestingConnection) "Testing..." else "Test Connection",
                            accent = VenomColors.CyanAccent,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    GitHubOpsRuntime.testConnection(context)
                                }
                            }
                        )
                        if (snapshot.hasPat) {
                            SmallActionButton(
                                label = "Clear",
                                accent = VenomColors.CrimsonAccent,
                                onClick = {
                                    GitHubOpsRuntime.clearPat(context)
                                    onShowMessage("PAT cleared.")
                                }
                            )
                        }
                    }

                    if (snapshot.connectionMessage.isNotBlank()) {
                        Text(
                            text = snapshot.connectionMessage,
                            fontSize = 11.sp,
                            color = if (snapshot.connectionOk == false) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent
                        )
                    }

                    // Owner / Repo / Branch
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = ownerInput,
                            onValueChange = { ownerInput = it },
                            label = { Text("Owner", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VenomColors.CyanAccent,
                                unfocusedBorderColor = OBSIDIAN_TERMINAL_BORDER,
                                focusedTextColor = VenomColors.TextPrimary,
                                unfocusedTextColor = VenomColors.TextPrimary
                            )
                        )
                        OutlinedTextField(
                            value = repoInput,
                            onValueChange = { repoInput = it },
                            label = { Text("Repo", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VenomColors.CyanAccent,
                                unfocusedBorderColor = OBSIDIAN_TERMINAL_BORDER,
                                focusedTextColor = VenomColors.TextPrimary,
                                unfocusedTextColor = VenomColors.TextPrimary
                            )
                        )
                    }
                    OutlinedTextField(
                        value = branchInput,
                        onValueChange = { branchInput = it },
                        label = { Text("Watch Branch (blank = all branches)", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VenomColors.CyanAccent,
                            unfocusedBorderColor = OBSIDIAN_TERMINAL_BORDER,
                            focusedTextColor = VenomColors.TextPrimary,
                            unfocusedTextColor = VenomColors.TextPrimary
                        )
                    )

                    SmallActionButton(
                        label = "Save Repo & Branch",
                        accent = VENOM_GOLD_LIGHT,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            GitHubOpsRuntime.updateConfig(
                                context,
                                cfg.copy(
                                    owner = ownerInput.trim().ifBlank { "mdshahiid09-bit" },
                                    repo = repoInput.trim().ifBlank { "venom-ai" },
                                    watchBranch = branchInput.trim()
                                )
                            )
                            onShowMessage("GitHub Ops target saved.")
                            scope.launch(Dispatchers.IO) {
                                GitHubOpsRuntime.refreshNow(
                                    context = context,
                                    manual = true,
                                    batteryTempCelsius = readBatteryTempC(context)
                                )
                            }
                        }
                    )

                    // Poll Interval Chips
                    Text(
                        text = "Adaptive Poll Interval (Thermal Cap 60s @ 40.5°C)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VenomColors.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 60).forEach { sec ->
                            val selected = cfg.normalizedIntervalSeconds() == sec
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selected) VenomColors.CyanAccent.copy(alpha = 0.22f)
                                        else Color.White.copy(alpha = 0.05f)
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) VenomColors.CyanAccent else Color.White.copy(alpha = 0.14f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        GitHubOpsRuntime.updateConfig(context, cfg.copy(pollIntervalSeconds = sec))
                                    }
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "${sec}s",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) VenomColors.CyanAccent else VenomColors.TextSecondary
                                )
                            }
                        }
                    }

                    // Voice Alert Toggles
                    Text(
                        text = "Venom AI Hinglish Voice Alerts",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VenomColors.TextSecondary
                    )
                    AlertToggleRow("Build Started", cfg.alertBuildStarted) {
                        GitHubOpsRuntime.updateConfig(context, cfg.copy(alertBuildStarted = it))
                    }
                    AlertToggleRow("Build Green", cfg.alertBuildGreen) {
                        GitHubOpsRuntime.updateConfig(context, cfg.copy(alertBuildGreen = it))
                    }
                    AlertToggleRow("Build Failed", cfg.alertBuildFailed) {
                        GitHubOpsRuntime.updateConfig(context, cfg.copy(alertBuildFailed = it))
                    }
                    AlertToggleRow("Step Warning", cfg.alertStepWarning) {
                        GitHubOpsRuntime.updateConfig(context, cfg.copy(alertStepWarning = it))
                    }
                }
            }
        }
    }
}

private fun BrushAccentColor(run: GitHubRunItem?): Color = when {
    run == null -> VENOM_GOLD_LIGHT.copy(alpha = 0.6f)
    run.isRunning -> VenomColors.CyanAccent.copy(alpha = 0.72f)
    run.isSuccess -> VenomColors.EmeraldAccent.copy(alpha = 0.72f)
    run.isFailed -> VenomColors.CrimsonAccent.copy(alpha = 0.72f)
    else -> VENOM_GOLD_LIGHT.copy(alpha = 0.55f)
}

@Composable
private fun OpsPillChip(label: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.42f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun SmallActionButton(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun AlertToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = VenomColors.TextPrimary
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = VenomColors.EmeraldAccent,
                uncheckedThumbColor = VenomColors.TextSecondary,
                uncheckedTrackColor = Color.White.copy(alpha = 0.08f)
            )
        )
    }
}
