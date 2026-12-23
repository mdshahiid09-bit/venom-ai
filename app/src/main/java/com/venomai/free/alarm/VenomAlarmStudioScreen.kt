package com.venomai.free.alarm

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.venomai.free.R
import com.venomai.free.keyboard.settings.VenomLabPremiumBadge
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale

/**
 * Full-screen Venom Clock Studio inside Venom Lab (Alarms | Real Timer | Stopwatch).
 * Smooth 3D vertical scroll wheels with haptic ticks, custom phone ringtone picker,
 * Slide/Math wake-up challenges, hardware vibration patterns, and 100% in-app voice control.
 */
@Composable
fun VenomAlarmStudioScreen(
    onShowMessage: (String) -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        VenomAlarmRepository.init(context)
        VenomTimerRepository.init(context)
    }

    val requestedTab by VenomTimerRepository.requestedTabFlow.collectAsState()
    var activeTab by remember { mutableStateOf(VenomTimerRepository.consumeRequestedTab() ?: VenomClockTab.ALARMS) }
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            activeTab = VenomTimerRepository.consumeRequestedTab() ?: activeTab
        }
    }

    val cyanAccent = Color(0xFF06B6D4)

    SectionScaffold(
        title = "Venom Alarm Studio",
        subtitle = "Alarms, Real Timer & Stopwatch — 100% in-app clock engine",
        onBack = onBack
    ) {
        // 3-Tab Segmented Selector (Alarms | Timer | Stopwatch)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VenomClockTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) cyanAccent else VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (selected) cyanAccent else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                VenomAlarmScheduler.triggerHapticTick(context)
                                activeTab = tab
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color.White else VenomColors.TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when (activeTab) {
            VenomClockTab.ALARMS -> AlarmsTabContent(onShowMessage = onShowMessage)
            VenomClockTab.TIMER -> TimerTabContent(onShowMessage = onShowMessage)
            VenomClockTab.STOPWATCH -> StopwatchTabContent()
        }
    }
}

@Composable
private fun AlarmsTabContent(
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val alarms by VenomAlarmRepository.alarmsFlow.collectAsState()
    val settings by VenomAlarmRepository.settingsFlow.collectAsState()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var editingAlarm by remember { mutableStateOf<VenomAlarmItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var pendingDeleteAlarm by remember { mutableStateOf<VenomAlarmItem?>(null) }
    var exactAllowed by remember { mutableStateOf(VenomAlarmScheduler.canScheduleExactAlarms(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            exactAllowed = VenomAlarmScheduler.canScheduleExactAlarms(context)
            delay(1000L)
        }
    }

    val nextPair = remember(alarms, nowMs) {
        VenomAlarmEngineLogic.findNextEnabledAlarm(alarms, nowMs)
    }
    val cyanAccent = Color(0xFF06B6D4)
    val emeraldAccent = VenomColors.EmeraldAccent
    val crimsonAccent = VenomColors.CrimsonAccent

    if (!exactAllowed) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.AmberAccent.copy(alpha = 0.7f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_warning),
                    contentDescription = null,
                    tint = VenomColors.AmberAccent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Exact Alarm Permission Recommended",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Allow Alarms & Reminders so Venom Alarms and Timers ring on the exact second.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                TextButton(onClick = { VenomAlarmScheduler.openExactAlarmSettings(context) }) {
                    Text("Allow", color = cyanAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }

    // Next Alarm Hero Card
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderAccent = cyanAccent.copy(alpha = 0.65f)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(cyanAccent.copy(alpha = 0.16f))
                        .border(1.dp, cyanAccent.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_alarm_clock),
                        contentDescription = null,
                        tint = cyanAccent,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = nextPair?.first?.formattedTime12h() ?: "No Active Alarm",
                            style = MaterialTheme.typography.titleLarge,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        VenomLabPremiumBadge(label = if (nextPair != null) "ACTIVE" else "READY")
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    val subtitleText = if (nextPair != null) {
                        val remaining = (nextPair.second - nowMs).coerceAtLeast(0L)
                        "${nextPair.first.label} • ${VenomAlarmCountdownFormatter.formatCountdownLabel(remaining)}"
                    } else {
                        "Set alarms with 3D wheel below or ask Venom by voice"
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (nextPair != null) cyanAccent else VenomColors.TextSecondary,
                        fontWeight = if (nextPair != null) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        VenomAlarmScheduler.triggerHapticTick(context)
                        editingAlarm = null
                        showEditor = true
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = cyanAccent)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_add),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Alarm", color = Color.White, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        VenomAlarmScheduler.triggerHapticTick(context)
                        val sample = nextPair?.first ?: VenomAlarmItem(
                            id = "va_test_preview",
                            hour = 7,
                            minute = 0,
                            label = "Venom Alarm Sound & Vibration Test",
                            vibrate = true,
                            vibrationPattern = VenomVibrationPattern.STANDARD
                        )
                        VenomAlarmRingingService.startTestRing(context, sample)
                        onShowMessage("Test alarm ringing for 5 seconds")
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, cyanAccent.copy(alpha = 0.6f))
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_speaker),
                        contentDescription = null,
                        tint = cyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test Ring", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    // Settings Card
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Home Screen Live Pill (Alarm & Timer)",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Show live countdown pill below badge when an alarm or timer is active",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = settings.showHomePill,
                    onCheckedChange = { checked ->
                        VenomAlarmScheduler.triggerHapticTick(context)
                        VenomAlarmRepository.setShowHomePill(context, checked)
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = cyanAccent)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gradual Volume Fade-In",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Smoothly ramps alarm audio from soft to full volume over 8 seconds",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = settings.gradualVolume,
                    onCheckedChange = { checked ->
                        VenomAlarmScheduler.triggerHapticTick(context)
                        VenomAlarmRepository.setGradualVolume(context, checked)
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = cyanAccent)
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "MY VENOM ALARMS (${alarms.size})",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = VenomColors.TextSecondary
        )
        Text(
            text = "100% In-App Engine",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = emeraldAccent
        )
    }

    Spacer(modifier = Modifier.height(8.dp))

    if (alarms.isEmpty()) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_alarm_clock),
                    contentDescription = null,
                    tint = VenomColors.TextMuted,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "No alarms created yet",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tap Add Alarm above or ask Venom by voice",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }
        }
    } else {
        alarms.forEach { alarm ->
            VenomAlarmListCard(
                alarm = alarm,
                onToggle = { enabled ->
                    VenomAlarmScheduler.triggerHapticTick(context)
                    VenomAlarmRepository.toggleAlarm(context, alarm.id, enabled)
                    onShowMessage(
                        if (enabled) "Alarm ${alarm.formattedTime12h()} ON"
                        else "Alarm ${alarm.formattedTime12h()} OFF"
                    )
                },
                onEdit = {
                    VenomAlarmScheduler.triggerHapticTick(context)
                    editingAlarm = alarm
                    showEditor = true
                },
                onRequestDelete = {
                    VenomAlarmScheduler.triggerHapticTick(context)
                    pendingDeleteAlarm = alarm
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }

    if (showEditor) {
        VenomAlarmEditorDialog(
            initial = editingAlarm,
            onDismiss = { showEditor = false },
            onSave = { item ->
                VenomAlarmScheduler.triggerHapticTick(context)
                val saved = VenomAlarmRepository.upsertAlarm(context, item)
                showEditor = false
                onShowMessage("Saved ${saved.formattedTime12h()} (${saved.label})")
            }
        )
    }

    pendingDeleteAlarm?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAlarm = null },
            title = { Text("Delete Alarm?", fontWeight = FontWeight.Bold) },
            text = { Text("Delete '${target.label}' (${target.formattedTime12h()})? This will cancel its schedule immediately.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        VenomAlarmScheduler.triggerHapticTick(context)
                        VenomAlarmRepository.deleteAlarm(context, target.id)
                        pendingDeleteAlarm = null
                        onShowMessage("Deleted alarm ${target.formattedTime12h()}")
                    }
                ) {
                    Text("Delete", color = crimsonAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAlarm = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimerTabContent(
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val timerState by VenomTimerRepository.timerFlow.collectAsState()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    var pickHours by remember { mutableIntStateOf(0) }
    var pickMinutes by remember { mutableIntStateOf(5) }
    var pickSeconds by remember { mutableIntStateOf(0) }
    var timerLabel by remember { mutableStateOf("Venom Timer") }

    val hourItems = remember { (0..23).map { String.format(Locale.US, "%02d", it) } }
    val minSecItems = remember { (0..59).map { String.format(Locale.US, "%02d", it) } }

    LaunchedEffect(timerState.isRunning) {
        while (timerState.isRunning) {
            nowMs = System.currentTimeMillis()
            delay(250L)
        }
    }

    val cyanAccent = Color(0xFF06B6D4)
    val violetAccent = VenomColors.VioletAccent
    val crimsonAccent = VenomColors.CrimsonAccent

    if (timerState.isActive) {
        val liveRem = timerState.liveRemainingMs(nowMs)
        val total = timerState.totalDurationMs.coerceAtLeast(1L)
        val progress = (liveRem.toFloat() / total.toFloat()).coerceIn(0f, 1f)

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = cyanAccent.copy(alpha = 0.65f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = timerState.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(18.dp))

                Box(
                    modifier = Modifier.size(210.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(200.dp)) {
                        drawArc(
                            color = cyanAccent.copy(alpha = 0.16f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = if (timerState.isRunning) cyanAccent else violetAccent,
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = VenomTimerLogic.formatTimerHms(liveRem),
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = if (timerState.isRunning) "RUNNING" else "PAUSED",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            color = if (timerState.isRunning) cyanAccent else VenomColors.AmberAccent
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            if (timerState.isRunning) {
                                VenomTimerRepository.pauseTimer(context)
                            } else {
                                VenomTimerRepository.resumeTimer(context)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = cyanAccent)
                    ) {
                        Text(
                            text = if (timerState.isRunning) "Pause" else "Resume",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            VenomTimerRepository.addOneMinute(context)
                            onShowMessage("+1 min added to timer")
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, cyanAccent.copy(alpha = 0.6f))
                    ) {
                        Text("+1m", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            VenomTimerRepository.resetTimer(context)
                            onShowMessage("Timer reset")
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, crimsonAccent.copy(alpha = 0.6f))
                    ) {
                        Text("Reset", color = crimsonAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    } else {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = cyanAccent.copy(alpha = 0.55f)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "SCROLL TO SET DURATION",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = cyanAccent
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("HRS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = VenomColors.TextSecondary)
                        VenomScrollWheelPicker(
                            items = hourItems,
                            selectedIndex = pickHours,
                            onSelectedIndexChanged = { pickHours = it },
                            width = 78.dp
                        )
                    }
                    Text(":", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = cyanAccent)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("MIN", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = VenomColors.TextSecondary)
                        VenomScrollWheelPicker(
                            items = minSecItems,
                            selectedIndex = pickMinutes,
                            onSelectedIndexChanged = { pickMinutes = it },
                            width = 78.dp
                        )
                    }
                    Text(":", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = cyanAccent)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("SEC", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = VenomColors.TextSecondary)
                        VenomScrollWheelPicker(
                            items = minSecItems,
                            selectedIndex = pickSeconds,
                            onSelectedIndexChanged = { pickSeconds = it },
                            width = 78.dp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Quick presets
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "1m" to Triple(0, 1, 0),
                        "5m" to Triple(0, 5, 0),
                        "10m" to Triple(0, 10, 0),
                        "15m" to Triple(0, 15, 0),
                        "30m" to Triple(0, 30, 0)
                    ).forEach { (txt, t) ->
                        SelectableChip(
                            text = txt,
                            selected = pickHours == t.first && pickMinutes == t.second && pickSeconds == t.third,
                            accent = cyanAccent,
                            onClick = {
                                VenomAlarmScheduler.triggerHapticTick(context)
                                pickHours = t.first
                                pickMinutes = t.second
                                pickSeconds = t.third
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = timerLabel,
                    onValueChange = { timerLabel = it },
                    label = { Text("Timer Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = {
                        val totalMs = ((pickHours * 3600L) + (pickMinutes * 60L) + pickSeconds) * 1000L
                        if (totalMs <= 0L) {
                            onShowMessage("Select at least 1 second for timer")
                        } else {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            VenomTimerRepository.startTimer(context, totalMs, timerLabel)
                            onShowMessage("Timer started for ${VenomTimerLogic.formatTimerHms(totalMs)}")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = cyanAccent)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_pomodoro_play),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Start Timer", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun StopwatchTabContent() {
    val context = LocalContext.current
    var isRunning by remember { mutableStateOf(false) }
    var accumulatedMs by remember { mutableLongStateOf(0L) }
    var startedElapsedMs by remember { mutableLongStateOf(0L) }
    var displayMs by remember { mutableLongStateOf(0L) }
    var laps by remember { mutableStateOf<List<StopwatchLap>>(emptyList()) }

    LaunchedEffect(isRunning, startedElapsedMs) {
        while (isRunning) {
            displayMs = accumulatedMs + (SystemClock.elapsedRealtime() - startedElapsedMs)
            delay(33L)
        }
    }

    val cyanAccent = Color(0xFF06B6D4)
    val crimsonAccent = VenomColors.CrimsonAccent

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderAccent = cyanAccent.copy(alpha = 0.6f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "STOPWATCH",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                color = cyanAccent
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = VenomTimerLogic.formatStopwatchMs(displayMs),
                fontSize = 52.sp,
                fontWeight = FontWeight.Bold,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        VenomAlarmScheduler.triggerHapticTick(context)
                        if (isRunning) {
                            accumulatedMs = displayMs
                            isRunning = false
                        } else {
                            startedElapsedMs = SystemClock.elapsedRealtime()
                            isRunning = true
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = cyanAccent)
                ) {
                    Text(
                        text = if (isRunning) "Pause" else if (displayMs > 0L) "Resume" else "Start",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = {
                        if (displayMs > 0L) {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            val prevTotal = laps.firstOrNull()?.totalMs ?: 0L
                            val newLap = StopwatchLap(
                                lapNumber = laps.size + 1,
                                splitMs = (displayMs - prevTotal).coerceAtLeast(0L),
                                totalMs = displayMs
                            )
                            laps = listOf(newLap) + laps
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, cyanAccent.copy(alpha = 0.6f))
                ) {
                    Text("Lap", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        VenomAlarmScheduler.triggerHapticTick(context)
                        isRunning = false
                        accumulatedMs = 0L
                        displayMs = 0L
                        laps = emptyList()
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, crimsonAccent.copy(alpha = 0.6f))
                ) {
                    Text("Reset", color = crimsonAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (laps.isNotEmpty()) {
        Spacer(modifier = Modifier.height(12.dp))
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "LAPS (${laps.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                laps.forEach { lap ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Lap ${lap.lapNumber}",
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "+${VenomTimerLogic.formatStopwatchMs(lap.splitMs)}",
                            color = cyanAccent,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp
                        )
                        Text(
                            text = VenomTimerLogic.formatStopwatchMs(lap.totalMs),
                            color = VenomColors.TextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VenomAlarmListCard(
    alarm: VenomAlarmItem,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val cyanAccent = Color(0xFF06B6D4)
    val emeraldAccent = VenomColors.EmeraldAccent
    val typeAccent = when (alarm.alarmType) {
        VenomAlarmType.CALL -> emeraldAccent
        VenomAlarmType.TASK -> VenomColors.VioletAccent
        VenomAlarmType.STANDARD -> cyanAccent
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit() },
        borderAccent = if (alarm.enabled) typeAccent.copy(alpha = 0.5f) else VenomColors.GlassBorder
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = alarm.formattedTime12h(),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (alarm.enabled) VenomColors.TextPrimary else VenomColors.TextMuted
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(typeAccent.copy(alpha = 0.16f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = alarm.alarmType.label.uppercase(Locale.US),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = typeAccent
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = alarm.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (alarm.enabled) VenomColors.TextPrimary else VenomColors.TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (alarm.alarmType == VenomAlarmType.TASK && alarm.taskNote.isNotBlank()) {
                        Text(
                            text = "Task: ${alarm.taskNote}",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.VioletAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (alarm.alarmType == VenomAlarmType.CALL &&
                        (alarm.callName.isNotBlank() || alarm.callNumber.isNotBlank())
                    ) {
                        Text(
                            text = "Call: ${alarm.callName.ifBlank { alarm.callNumber }} ${if (alarm.callName.isNotBlank() && alarm.callNumber.isNotBlank()) "(${alarm.callNumber})" else ""}".trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = emeraldAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    val vibText = if (alarm.vibrate) alarm.vibrationPattern.label else "No Vibrate"
                    val challengeTag = if (alarm.dismissChallenge != VenomDismissChallenge.NORMAL) " • ${alarm.dismissChallenge.label}" else ""
                    Text(
                        text = "${VenomAlarmEngineLogic.formatRepeatSummary(alarm.repeatDays)} • $vibText • ${alarm.ringtoneTitle}$challengeTag",
                        fontSize = 11.sp,
                        color = VenomColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Switch(
                        checked = alarm.enabled,
                        onCheckedChange = onToggle,
                        colors = SwitchDefaults.colors(checkedTrackColor = typeAccent)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_settings),
                                contentDescription = "Edit alarm",
                                tint = VenomColors.TextSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        IconButton(onClick = onRequestDelete, modifier = Modifier.size(34.dp)) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_trash),
                                contentDescription = "Delete alarm",
                                tint = VenomColors.CrimsonAccent,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VenomAlarmEditorDialog(
    initial: VenomAlarmItem?,
    onDismiss: () -> Unit,
    onSave: (VenomAlarmItem) -> Unit
) {
    val context = LocalContext.current
    val nowCal = remember { Calendar.getInstance().apply { add(Calendar.MINUTE, 5) } }
    val initHour24 = initial?.hour ?: nowCal.get(Calendar.HOUR_OF_DAY)
    val initMin = initial?.minute ?: nowCal.get(Calendar.MINUTE)

    val hourItems = remember { (1..12).map { String.format(Locale.US, "%02d", it) } }
    val minuteItems = remember { (0..59).map { String.format(Locale.US, "%02d", it) } }
    val amPmItems = remember { listOf("AM", "PM") }

    val initHour12 = when {
        initHour24 == 0 -> 12
        initHour24 > 12 -> initHour24 - 12
        else -> initHour24
    }
    var hourIndex by remember { mutableIntStateOf((initHour12 - 1).coerceIn(0, 11)) }
    var minuteIndex by remember { mutableIntStateOf(initMin.coerceIn(0, 59)) }
    var amPmIndex by remember { mutableIntStateOf(if (initHour24 >= 12) 1 else 0) }

    var label by remember { mutableStateOf(initial?.label ?: "Venom Alarm") }
    var alarmType by remember { mutableStateOf(initial?.alarmType ?: VenomAlarmType.STANDARD) }
    var taskNote by remember { mutableStateOf(initial?.taskNote.orEmpty()) }
    var callName by remember { mutableStateOf(initial?.callName.orEmpty()) }
    var callNumber by remember { mutableStateOf(initial?.callNumber.orEmpty()) }
    var repeatDays by remember { mutableStateOf(initial?.repeatDays ?: emptySet()) }
    var vibrate by remember { mutableStateOf(initial?.vibrate ?: true) }
    var vibrationPattern by remember { mutableStateOf(initial?.vibrationPattern ?: VenomVibrationPattern.STANDARD) }
    var soundEnabled by remember { mutableStateOf(initial?.soundEnabled ?: true) }
    var ringtoneUri by remember { mutableStateOf(initial?.ringtoneUri.orEmpty()) }
    var ringtoneTitle by remember { mutableStateOf(initial?.ringtoneTitle ?: "Default Alarm") }
    var dismissChallenge by remember { mutableStateOf(initial?.dismissChallenge ?: VenomDismissChallenge.NORMAL) }
    var snoozeMinutes by remember { mutableIntStateOf(initial?.snoozeMinutes ?: 5) }

    val ringtoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            @Suppress("DEPRECATION")
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (pickedUri != null) {
                ringtoneUri = pickedUri.toString()
                ringtoneTitle = runCatching {
                    RingtoneManager.getRingtone(context, pickedUri)?.getTitle(context)
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Custom Ringtone"
                soundEnabled = true
            } else {
                ringtoneUri = ""
                ringtoneTitle = "Silent"
                soundEnabled = false
            }
        }
    }

    val cyanAccent = Color(0xFF06B6D4)
    val surfaceBg = if (VenomColors.isDarkMode) Color(0xFF0E1729) else Color(0xFFF4F8FC)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clip(RoundedCornerShape(24.dp))
                .background(surfaceBg)
                .border(1.dp, cyanAccent.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                .padding(18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (initial == null) "New Venom Alarm" else "Edit Venom Alarm",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = "Close",
                            tint = VenomColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Smooth 3D Vertical Scroll Wheel Picker (Zero +/- buttons!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(cyanAccent.copy(alpha = 0.08f))
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VenomScrollWheelPicker(
                        items = hourItems,
                        selectedIndex = hourIndex,
                        onSelectedIndexChanged = { hourIndex = it },
                        width = 78.dp
                    )
                    Text(":", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = cyanAccent)
                    VenomScrollWheelPicker(
                        items = minuteItems,
                        selectedIndex = minuteIndex,
                        onSelectedIndexChanged = { minuteIndex = it },
                        width = 78.dp
                    )
                    VenomScrollWheelPicker(
                        items = amPmItems,
                        selectedIndex = amPmIndex,
                        onSelectedIndexChanged = { amPmIndex = it },
                        width = 72.dp
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Alarm Name / Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text("ALARM MODE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = VenomColors.TextSecondary)
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VenomAlarmType.entries.forEach { t ->
                        SelectableChip(
                            text = t.label,
                            selected = alarmType == t,
                            accent = cyanAccent,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                VenomAlarmScheduler.triggerHapticTick(context)
                                alarmType = t
                            }
                        )
                    }
                }

                if (alarmType == VenomAlarmType.TASK) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = taskNote,
                        onValueChange = { taskNote = it },
                        label = { Text("Task to Display on Ring") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (alarmType == VenomAlarmType.CALL) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = callName,
                        onValueChange = { callName = it },
                        label = { Text("Contact Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = callNumber,
                        onValueChange = { callNumber = it },
                        label = { Text("Phone Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text("REPEAT", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = VenomColors.TextSecondary)
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    VenomAlarmEngineLogic.ALL_DAYS_ORDER.forEach { (dow, short) ->
                        val active = dow in repeatDays
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (active) cyanAccent else VenomColors.GlassFill)
                                .border(1.dp, if (active) cyanAccent else VenomColors.GlassBorderSubtle, CircleShape)
                                .clickable {
                                    VenomAlarmScheduler.triggerHapticTick(context)
                                    repeatDays = if (active) repeatDays - dow else repeatDays + dow
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = short.take(1),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color.White else VenomColors.TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Custom Phone Ringtone Picker Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.GlassFill)
                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
                        .clickable {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            val pickerIntent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Select Alarm Sound")
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                                val existingUri = ringtoneUri.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
                                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
                            }
                            runCatching { ringtoneLauncher.launch(pickerIntent) }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_speaker),
                        contentDescription = null,
                        tint = cyanAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Alarm Sound", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = VenomColors.TextSecondary)
                        Text(
                            text = ringtoneTitle,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VenomColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        painter = painterResource(id = R.drawable.ic_chevron_right),
                        contentDescription = "Choose ringtone",
                        tint = VenomColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Wake-Up Dismiss Challenge
                Text("WAKE-UP DISMISS MODE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = VenomColors.TextSecondary)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VenomDismissChallenge.entries.forEach { ch ->
                        SelectableChip(
                            text = ch.label,
                            selected = dismissChallenge == ch,
                            accent = cyanAccent,
                            onClick = {
                                VenomAlarmScheduler.triggerHapticTick(context)
                                dismissChallenge = ch
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Vibration Toggle + Patterns
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Vibration", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    Switch(
                        checked = vibrate,
                        onCheckedChange = {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            vibrate = it
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = cyanAccent)
                    )
                }

                if (vibrate) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VenomVibrationPattern.entries.forEach { pattern ->
                            SelectableChip(
                                text = pattern.label,
                                selected = vibrationPattern == pattern,
                                accent = cyanAccent,
                                onClick = {
                                    vibrationPattern = pattern
                                    VenomAlarmScheduler.previewVibration(context, pattern)
                                }
                            )
                        }
                    }
                    TextButton(onClick = { VenomAlarmScheduler.previewVibration(context, vibrationPattern) }) {
                        Icon(painter = painterResource(id = R.drawable.ic_waveform), contentDescription = null, tint = cyanAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Vibration Pattern", color = cyanAccent, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text("SNOOZE DURATION", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = VenomColors.TextSecondary)
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15).forEach { mins ->
                        SelectableChip(
                            text = "${mins} min",
                            selected = snoozeMinutes == mins,
                            accent = cyanAccent,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                VenomAlarmScheduler.triggerHapticTick(context)
                                snoozeMinutes = mins
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val h12 = hourIndex + 1
                            val isPm = amPmIndex == 1
                            val h24 = when {
                                !isPm && h12 == 12 -> 0
                                isPm && h12 == 12 -> 12
                                isPm -> h12 + 12
                                else -> h12
                            }
                            onSave(
                                VenomAlarmItem(
                                    id = initial?.id.orEmpty(),
                                    hour = h24,
                                    minute = minuteIndex,
                                    label = label.trim().ifBlank { "Venom Alarm" },
                                    enabled = true,
                                    repeatDays = repeatDays,
                                    vibrate = vibrate,
                                    vibrationPattern = vibrationPattern,
                                    soundEnabled = soundEnabled,
                                    ringtoneUri = ringtoneUri,
                                    ringtoneTitle = ringtoneTitle,
                                    dismissChallenge = dismissChallenge,
                                    snoozeMinutes = snoozeMinutes,
                                    alarmType = alarmType,
                                    taskNote = taskNote.trim(),
                                    callName = callName.trim(),
                                    callNumber = callNumber.trim(),
                                    createdAtMs = initial?.createdAtMs ?: System.currentTimeMillis()
                                )
                            )
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = cyanAccent)
                    ) {
                        Text("Save Alarm", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectableChip(
    text: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else VenomColors.GlassFill)
            .border(1.dp, if (selected) accent else VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) accent else VenomColors.TextSecondary,
            maxLines = 1
        )
    }
}
