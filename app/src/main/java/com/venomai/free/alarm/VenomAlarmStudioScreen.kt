package com.venomai.free.alarm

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
 * Dedicated full-screen Venom Alarm Studio inside Venom Lab.
 * 100% in-app realistic clock alarm with hardware vibration patterns, Task/Call alarm modes,
 * confirmation-guarded delete, Home Pill sync, and direct Venom AI voice control.
 */
@Composable
fun VenomAlarmStudioScreen(
    onShowMessage: (String) -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        VenomAlarmRepository.init(context)
    }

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

    SectionScaffold(
        title = "Venom Alarm Studio",
        subtitle = "In-app real clock alarm, vibration patterns & voice control",
        onBack = onBack
    ) {
        // Exact Alarm permission warning banner (Android 12+)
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
                            text = "Enable Alarms & Reminders so Venom Alarms ring on the exact second even in Doze mode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = { VenomAlarmScheduler.openExactAlarmSettings(context) }) {
                        Text("Allow", color = cyanAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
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
                            "Set alarms manually below or ask Venom by voice"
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

        // Settings Card (Home Screen Mini Pill + Gradual Volume)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Home Screen Alarm Mini Pill",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Show live countdown pill below badge when an alarm is active",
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

        // Alarms Section Header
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
                        text = "Tap Add Alarm above or tell Venom: 'Set an alarm for 7:00 AM'",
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

        Spacer(modifier = Modifier.height(10.dp))

        // Voice Commands Tip Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "VENOM VOICE CONTROL",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = cyanAccent
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Ask Venom to set normal, task, or call alarms, turn alarms ON/OFF, rename them, or delete them (with confirmation) — all inside Venom AI.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }
        }
    }

    // Add / Edit Alarm Modal Dialog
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

    // Confirmation Dialog for Deleting Alarm
    pendingDeleteAlarm?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAlarm = null },
            title = {
                Text(
                    text = "Delete Alarm?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text("Delete '${target.label}' (${target.formattedTime12h()})? This will cancel its schedule immediately.")
            },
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
                    val vibText = if (alarm.vibrate) "Vibrate: ${alarm.vibrationPattern.label}" else "No Vibrate"
                    Text(
                        text = "${VenomAlarmEngineLogic.formatRepeatSummary(alarm.repeatDays)} • $vibText • Snooze ${alarm.snoozeMinutes}m",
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
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_settings),
                                contentDescription = "Edit alarm",
                                tint = VenomColors.TextSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        IconButton(
                            onClick = onRequestDelete,
                            modifier = Modifier.size(34.dp)
                        ) {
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

    var isPm by remember { mutableStateOf(initHour24 >= 12) }
    var hour12 by remember {
        mutableIntStateOf(
            when {
                initHour24 == 0 -> 12
                initHour24 > 12 -> initHour24 - 12
                else -> initHour24
            }
        )
    }
    var minute by remember { mutableIntStateOf(initMin) }
    var label by remember { mutableStateOf(initial?.label ?: "Venom Alarm") }
    var alarmType by remember { mutableStateOf(initial?.alarmType ?: VenomAlarmType.STANDARD) }
    var taskNote by remember { mutableStateOf(initial?.taskNote.orEmpty()) }
    var callName by remember { mutableStateOf(initial?.callName.orEmpty()) }
    var callNumber by remember { mutableStateOf(initial?.callNumber.orEmpty()) }
    var repeatDays by remember { mutableStateOf(initial?.repeatDays ?: emptySet()) }
    var vibrate by remember { mutableStateOf(initial?.vibrate ?: true) }
    var vibrationPattern by remember { mutableStateOf(initial?.vibrationPattern ?: VenomVibrationPattern.STANDARD) }
    var soundEnabled by remember { mutableStateOf(initial?.soundEnabled ?: true) }
    var snoozeMinutes by remember { mutableIntStateOf(initial?.snoozeMinutes ?: 5) }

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

                // Realistic Clock Stepper Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(cyanAccent.copy(alpha = 0.10f))
                        .padding(vertical = 12.dp, horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TimeStepperColumn(
                        label = "HOUR",
                        value = String.format(Locale.US, "%02d", hour12),
                        onPlus = {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            hour12 = if (hour12 >= 12) 1 else hour12 + 1
                        },
                        onMinus = {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            hour12 = if (hour12 <= 1) 12 else hour12 - 1
                        }
                    )
                    Text(
                        text = ":",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = cyanAccent
                    )
                    TimeStepperColumn(
                        label = "MIN",
                        value = String.format(Locale.US, "%02d", minute),
                        onPlus = {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            minute = (minute + 1) % 60
                        },
                        onMinus = {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            minute = if (minute <= 0) 59 else minute - 1
                        }
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        SelectableChip(
                            text = "AM",
                            selected = !isPm,
                            accent = cyanAccent,
                            onClick = {
                                VenomAlarmScheduler.triggerHapticTick(context)
                                isPm = false
                            }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        SelectableChip(
                            text = "PM",
                            selected = isPm,
                            accent = cyanAccent,
                            onClick = {
                                VenomAlarmScheduler.triggerHapticTick(context)
                                isPm = true
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Label
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Alarm Name / Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Alarm Type (Standard / Task / Call)
                Text(
                    text = "ALARM MODE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                        singleLine = false,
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

                // Repeat Days
                Text(
                    text = "REPEAT",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    VenomAlarmEngineLogic.ALL_DAYS_ORDER.forEach { (dow, short) ->
                        val active = dow in repeatDays
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (active) cyanAccent else VenomColors.GlassFill)
                                .border(
                                    1.dp,
                                    if (active) cyanAccent else VenomColors.GlassBorderSubtle,
                                    CircleShape
                                )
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

                // Vibration Toggle + Patterns + Test Vibrate
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Vibration",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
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
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { VenomAlarmScheduler.previewVibration(context, vibrationPattern) }
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_waveform),
                            contentDescription = null,
                            tint = cyanAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Vibration Pattern", color = cyanAccent, fontWeight = FontWeight.SemiBold)
                    }
                }

                // Sound Toggle + Snooze
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Alarm Ringtone Sound",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Switch(
                        checked = soundEnabled,
                        onCheckedChange = {
                            VenomAlarmScheduler.triggerHapticTick(context)
                            soundEnabled = it
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = cyanAccent)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "SNOOZE DURATION",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val h24 = when {
                                !isPm && hour12 == 12 -> 0
                                isPm && hour12 == 12 -> 12
                                isPm -> hour12 + 12
                                else -> hour12
                            }
                            onSave(
                                VenomAlarmItem(
                                    id = initial?.id.orEmpty(),
                                    hour = h24,
                                    minute = minute,
                                    label = label.trim().ifBlank { "Venom Alarm" },
                                    enabled = true,
                                    repeatDays = repeatDays,
                                    vibrate = vibrate,
                                    vibrationPattern = vibrationPattern,
                                    soundEnabled = soundEnabled,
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
private fun TimeStepperColumn(
    label: String,
    value: String,
    onPlus: () -> Unit,
    onMinus: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = VenomColors.TextSecondary
        )
        TextButton(onClick = onPlus) {
            Text("+", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF06B6D4))
        }
        Text(
            text = value,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = VenomColors.TextPrimary
        )
        TextButton(onClick = onMinus) {
            Text("-", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF06B6D4))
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
            .border(
                1.dp,
                if (selected) accent else VenomColors.GlassBorderSubtle,
                RoundedCornerShape(12.dp)
            )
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
