package com.venomai.free.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.alarm.VenomAlarmCountdownFormatter
import com.venomai.free.alarm.VenomAlarmEngineLogic
import com.venomai.free.alarm.VenomAlarmRepository
import com.venomai.free.alarm.VenomAlarmScheduler
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay

/**
 * Floating Home Screen Venom Alarm Mini Pill.
 * Reads directly from in-app VenomAlarmRepository (100% inside Venom AI — never external Clock).
 * Renders nothing (zero space, zero ticker) when disabled or when no Venom Alarm is active.
 */
@Composable
fun VenomHomeAlarmPill(
    onOpenAlarmStudio: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        VenomAlarmRepository.init(context)
    }

    val alarms by VenomAlarmRepository.alarmsFlow.collectAsState()
    val settings by VenomAlarmRepository.settingsFlow.collectAsState()

    if (!settings.showHomePill || alarms.none { it.enabled }) return

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(alarms) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val nextPair = remember(alarms, nowMs) {
        VenomAlarmEngineLogic.findNextEnabledAlarm(alarms, nowMs)
    } ?: return

    val nextAlarm = nextPair.first
    val triggerMs = nextPair.second
    val remainingMs = (triggerMs - nowMs).coerceAtLeast(0L)
    if (remainingMs <= 0L) return

    val isDark = VenomColors.isDarkMode
    val cyanAccent = Color(0xFF06B6D4)
    val cyanGlow = Color(0xFF22D3EE)
    val pillShape = RoundedCornerShape(22.dp)

    val bgBrush = if (isDark) {
        Brush.horizontalGradient(
            colors = listOf(Color(0xD9101C32), Color(0xD9142642))
        )
    } else {
        Brush.horizontalGradient(
            colors = listOf(Color(0xF2FFFFFF), Color(0xF2EFF6FF))
        )
    }
    val borderColor = if (isDark) cyanGlow.copy(alpha = 0.42f) else cyanAccent.copy(alpha = 0.34f)
    val primaryTextColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val secondaryTextColor = if (isDark) cyanGlow else Color(0xFF0891B2)

    Box(
        modifier = modifier
            .shadow(
                elevation = if (isDark) 10.dp else 6.dp,
                shape = pillShape,
                ambientColor = cyanAccent.copy(alpha = 0.25f),
                spotColor = cyanAccent.copy(alpha = 0.25f)
            )
            .clip(pillShape)
            .background(bgBrush)
            .border(1.dp, borderColor, pillShape)
            .clickable {
                VenomAlarmScheduler.triggerHapticTick(context)
                onOpenAlarmStudio()
            }
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .widthIn(min = 190.dp, max = 300.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(cyanAccent.copy(alpha = if (isDark) 0.20f else 0.14f))
                    .border(1.dp, cyanGlow.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_alarm_clock),
                    contentDescription = "Venom Alarm",
                    tint = if (isDark) cyanGlow else cyanAccent,
                    modifier = Modifier.size(16.dp)
                )
            }

            Spacer(modifier = Modifier.width(9.dp))

            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = "${nextAlarm.formattedTime12h()} • ${nextAlarm.label}",
                    color = primaryTextColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = VenomAlarmCountdownFormatter.formatCountdownLabel(remainingMs),
                    color = secondaryTextColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                painter = painterResource(id = R.drawable.ic_chevron_right),
                contentDescription = "Open Venom Alarm Studio",
                tint = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
