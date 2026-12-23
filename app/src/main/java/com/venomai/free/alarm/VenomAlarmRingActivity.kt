package com.venomai.free.alarm

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.venomai.free.R
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VenomAlarmRingActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenWake()
        VenomAlarmRepository.init(applicationContext)
        VenomTimerRepository.init(applicationContext)

        val alarmId = intent?.getStringExtra(VenomAlarmScheduler.EXTRA_ALARM_ID)
        val isTest = intent?.getBooleanExtra(VenomAlarmScheduler.EXTRA_IS_TEST, false) == true
        val isTimer = intent?.getBooleanExtra(VenomAlarmScheduler.EXTRA_IS_TIMER, false) == true
        val timerLabel = intent?.getStringExtra(VenomAlarmScheduler.EXTRA_TIMER_LABEL).orEmpty().ifBlank { "Venom Timer" }

        val alarm = if (isTimer) {
            VenomAlarmItem(id = "vt_ring", hour = 0, minute = 0, label = timerLabel)
        } else {
            VenomAlarmRepository.findById(applicationContext, alarmId)
                ?: VenomAlarmRepository.ringingAlarmFlow.value
                ?: VenomAlarmItem(id = alarmId ?: "va_ring", hour = 7, minute = 0, label = "Venom Alarm")
        }

        setContent {
            VenomAlarmRingingScreen(
                alarm = alarm,
                isTest = isTest,
                isTimer = isTimer,
                onSnooze = {
                    VenomAlarmScheduler.triggerHapticTick(applicationContext)
                    stopService(Intent(applicationContext, VenomAlarmRingingService::class.java))
                    if (isTimer) {
                        VenomTimerRepository.startTimer(applicationContext, 60_000L, alarm.label)
                    } else if (!isTest) {
                        VenomAlarmRepository.onAlarmSnoozed(applicationContext, alarm.id)
                    }
                    finish()
                },
                onDismiss = {
                    VenomAlarmScheduler.triggerHapticTick(applicationContext)
                    stopService(Intent(applicationContext, VenomAlarmRingingService::class.java))
                    if (isTimer) {
                        VenomTimerRepository.resetTimer(applicationContext)
                    } else if (!isTest) {
                        VenomAlarmRepository.onAlarmDismissed(applicationContext, alarm.id)
                    }
                    finish()
                },
                onCallNow = { phone ->
                    VenomAlarmScheduler.triggerHapticTick(applicationContext)
                    stopService(Intent(applicationContext, VenomAlarmRingingService::class.java))
                    if (!isTest) {
                        VenomAlarmRepository.onAlarmDismissed(applicationContext, alarm.id)
                    }
                    launchPhoneCall(phone)
                    finish()
                }
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun configureLockScreenWake() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.requestDismissKeyguard(this, null)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun launchPhoneCall(number: String) {
        val cleaned = number.trim()
        if (cleaned.isEmpty()) return
        val hasCallPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        runCatching {
            startActivity(Intent(action, Uri.parse("tel:$cleaned")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

@Composable
private fun VenomAlarmRingingScreen(
    alarm: VenomAlarmItem,
    isTest: Boolean,
    isTimer: Boolean,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
    onCallNow: (String) -> Unit
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val clockText = remember(nowMs) { SimpleDateFormat("hh:mm", Locale.US).format(Date(nowMs)) }
    val amPmText = remember(nowMs) { SimpleDateFormat("a", Locale.US).format(Date(nowMs)) }
    val dateText = remember(nowMs) { SimpleDateFormat("EEEE, MMM d", Locale.US).format(Date(nowMs)) }

    val mathProblem = remember { VenomTimerLogic.generateMathProblem(System.currentTimeMillis()) }
    var mathInput by remember { mutableStateOf("") }
    var mathError by remember { mutableStateOf(false) }
    var slideProgress by remember { mutableFloatStateOf(0f) }

    val bgBrush = Brush.verticalGradient(
        colors = listOf(Color(0xFF060B16), Color(0xFF0C172B), Color(0xFF070C18))
    )
    val cyan = Color(0xFF22D3EE)
    val emerald = Color(0xFF10B981)
    val crimson = Color(0xFFFB7185)

    val effectiveChallenge = if (isTest || isTimer) VenomDismissChallenge.NORMAL else alarm.dismissChallenge

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .padding(horizontal = 24.dp, vertical = 36.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top badge
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(cyan.copy(alpha = 0.14f))
                        .border(1.5.dp, cyan.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(
                            id = if (isTimer) R.drawable.ic_pomodoro_timer else R.drawable.ic_alarm_clock
                        ),
                        contentDescription = null,
                        tint = cyan,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = when {
                        isTimer -> "VENOM TIMER • TIME'S UP"
                        isTest -> "VENOM ALARM • TEST RING"
                        else -> "VENOM ALARM • ${alarm.alarmType.label.uppercase(Locale.US)}"
                    },
                    color = cyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp
                )
            }

            // Center clock + label + task/call card
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (isTimer) {
                    Text(
                        text = "00:00",
                        color = Color.White,
                        fontSize = 72.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = clockText,
                            color = Color.White,
                            fontSize = 68.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1).sp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = amPmText,
                            color = cyan,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                    }
                    Text(text = dateText, color = Color(0xFF94A3B8), fontSize = 14.sp)
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = alarm.label,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                if (alarm.vibrate) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Vibration: ${alarm.vibrationPattern.label}",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )
                }

                if (!isTimer && alarm.alarmType == VenomAlarmType.TASK && alarm.taskNote.isNotBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF13223D))
                            .border(1.dp, cyan.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                            .padding(16.dp)
                    ) {
                        Column {
                            Text("SCHEDULED TASK", color = cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(alarm.taskNote, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                if (!isTimer && alarm.alarmType == VenomAlarmType.CALL &&
                    (alarm.callName.isNotBlank() || alarm.callNumber.isNotBlank())
                ) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF0F2B24))
                            .border(1.dp, emerald.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                            .padding(16.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Text("SCHEDULED CALL", color = emerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(alarm.callName.ifBlank { alarm.callNumber }, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            if (alarm.callNumber.isNotBlank()) {
                                Text(alarm.callNumber, color = Color(0xFFA7F3D0), fontSize = 13.sp)
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { onCallNow(alarm.callNumber) },
                                    colors = ButtonDefaults.buttonColors(containerColor = emerald),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(painter = painterResource(id = R.drawable.ic_phone_call), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Call Now", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Bottom controls (Normal / Slide / Math Challenge)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!isTest) {
                    OutlinedButton(
                        onClick = onSnooze,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.2.dp, cyan.copy(alpha = 0.7f))
                    ) {
                        Icon(painter = painterResource(id = R.drawable.ic_pomodoro_timer), contentDescription = null, tint = cyan, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isTimer) "+1 Min Timer" else "Snooze (${alarm.snoozeMinutes} min)",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                when (effectiveChallenge) {
                    VenomDismissChallenge.SLIDE -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFF1A1025))
                                .border(1.dp, crimson.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "SLIDE RIGHT TO DISMISS",
                                    color = crimson,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                )
                                Slider(
                                    value = slideProgress,
                                    onValueChange = { v ->
                                        slideProgress = v
                                        if (v >= 0.92f) onDismiss()
                                    },
                                    onValueChangeFinished = {
                                        if (slideProgress < 0.92f) slideProgress = 0f
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = crimson,
                                        activeTrackColor = crimson,
                                        inactiveTrackColor = Color(0xFF334155)
                                    )
                                )
                            }
                        }
                    }

                    VenomDismissChallenge.MATH -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFF131D33))
                                .border(1.dp, cyan.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                                .padding(14.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "SOLVE TO DISMISS: ${mathProblem.first} + ${mathProblem.second} = ?",
                                    color = cyan,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = mathInput,
                                    onValueChange = {
                                        mathInput = it.filter { ch -> ch.isDigit() }
                                        mathError = false
                                    },
                                    placeholder = { Text("Enter answer", color = Color(0xFF94A3B8)) },
                                    singleLine = true,
                                    isError = mathError,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = cyan,
                                        unfocusedBorderColor = Color(0xFF475569)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = {
                                        if (mathInput.trim().toIntOrNull() == mathProblem.third) {
                                            onDismiss()
                                        } else {
                                            mathError = true
                                            mathInput = ""
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = crimson)
                                ) {
                                    Text("Verify & Dismiss", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    VenomDismissChallenge.NORMAL -> {
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(58.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = crimson)
                        ) {
                            Icon(painter = painterResource(id = R.drawable.ic_close), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isTimer -> "Stop Timer"
                                    isTest -> "Stop Test Ring"
                                    else -> "Dismiss Alarm"
                                },
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
