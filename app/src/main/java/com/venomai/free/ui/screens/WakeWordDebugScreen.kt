package com.venomai.free.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.venomai.free.data.chat.GeminiChatClient
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.storage.SecurePreferences
import com.venomai.free.data.wakeword.DebugStageState
import com.venomai.free.data.wakeword.WakeWordDebugTracker
import com.venomai.free.data.wakeword.WakeWordForegroundService
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonArray

@Composable
fun WakeWordDebugScreen(
    uiState: VenomUiState,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val debugState by WakeWordDebugTracker.snapshot.collectAsState()
    val serviceSnap by com.venomai.free.data.wakeword.WakeWordServiceBus.state.collectAsState()

    fun refreshLocalChecks() {
        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val overlayGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
        WakeWordDebugTracker.updateStage(
            "S2",
            if (micGranted) DebugStageState.OK else DebugStageState.FAIL,
            "RECORD_AUDIO=$micGranted, POST_NOTIFICATIONS=$notifGranted"
        )
        WakeWordDebugTracker.updateStage(
            "S3",
            if (overlayGranted) DebugStageState.OK else DebugStageState.FAIL,
            "canDrawOverlays=$overlayGranted"
        )
    }

    LaunchedEffect(Unit) {
        refreshLocalChecks()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VenomColors.DeepSpace)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "← Back",
                color = VenomColors.CyanAccent,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onBack() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            Text(
                text = "Wake Word Debug (S1–S12)",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Refresh",
                color = VenomColors.VioletAccent,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { refreshLocalChecks() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // Engine Status Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(VenomColors.GlassFillStrong)
                .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Wake Engine Status: ${debugState.engineStatus}",
                    color = when {
                        debugState.engineStatus == "RUNNING" -> VenomColors.EmeraldAccent
                        debugState.engineStatus.startsWith("ERROR") -> VenomColors.CrimsonAccent
                        else -> VenomColors.AmberAccent
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = "Service Running: ${serviceSnap.isServiceRunning} • Listening: ${serviceSnap.listeningStatus.label}",
                    color = VenomColors.TextSecondary,
                    fontSize = 12.sp
                )
                if (serviceSnap.lastError.isNotBlank()) {
                    Text(
                        text = "Last Error: ${serviceSnap.lastError}",
                        color = VenomColors.CrimsonAccent,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Step 2 Test Buttons
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { WakeWordForegroundService.triggerTestOverlay(context) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                ) {
                    Text("Test overlay", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Button(
                    onClick = {
                        if (debugState.aiTestRunning) return@Button
                        WakeWordDebugTracker.setAiTestState(true, "Sending 'Hello Venom'...")
                        WakeWordDebugTracker.updateStage("S11", DebugStageState.ACTIVE, "Testing Gemini API...")
                        scope.launch {
                            val settings = SecurePreferences(context).loadSettings()
                            val key = settings.apiKey.ifBlank { uiState.settings.apiKey }.trim()
                            if (key.isEmpty()) {
                                val msg = "Gemini API key missing in Settings."
                                WakeWordDebugTracker.updateStage("S11", DebugStageState.FAIL, msg)
                                WakeWordDebugTracker.setAiTestState(false, "FAIL: $msg")
                                return@launch
                            }
                            val outcome = withTimeoutOrNull(20_000L) {
                                GeminiChatClient().sendMessage(
                                    apiKey = key,
                                    systemInstruction = settings.systemInstruction,
                                    recentContext = emptyList(),
                                    userText = "Hello Venom",
                                    attachments = emptyList(),
                                    toolsArray = buildJsonArray { },
                                    onExecuteTools = { emptyList() }
                                )
                            }
                            if (outcome?.replyText != null) {
                                val r = outcome.replyText.trim()
                                WakeWordDebugTracker.updateStage("S11", DebugStageState.OK, "Test AI OK (${outcome.usedModelId})")
                                WakeWordDebugTracker.setAiTestState(false, "OK (${outcome.usedModelId}): $r")
                            } else {
                                val err = outcome?.errorMessage ?: "Timeout (20s)"
                                WakeWordDebugTracker.updateStage("S11", DebugStageState.FAIL, err)
                                WakeWordDebugTracker.setAiTestState(false, "FAIL: $err")
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.VioletAccent)
                ) {
                    Text(
                        if (debugState.aiTestRunning) "Testing AI..." else "Test AI",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { WakeWordForegroundService.triggerSimulateWake(context) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent)
                ) {
                    Text("Simulate wake word", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Overlay Perm", color = VenomColors.TextPrimary, fontSize = 12.sp)
                }
            }
        }

        if (debugState.aiTestResult.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF141C30))
                    .border(1.dp, VenomColors.VioletAccent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = "Test AI Result: ${debugState.aiTestResult}",
                    color = VenomColors.TextPrimary,
                    fontSize = 12.sp
                )
            }
        }

        // OEM Autostart Note
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x22FBBF24))
                .border(1.dp, VenomColors.AmberAccent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(10.dp)
        ) {
            Text(
                text = "Xiaomi / Realme / Vivo / Oppo users: Enable 'Autostart' & 'Display pop-up windows while running in background' + Battery 'Unrestricted' in App Info.",
                color = VenomColors.AmberAccent,
                fontSize = 11.5.sp
            )
        }

        // S1 - S12 Checklist
        Text(
            text = "Pipeline Stages (S1–S12)",
            style = MaterialTheme.typography.titleSmall,
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.Bold
        )
        debugState.stages.forEach { st ->
            val badgeColor = when (st.state) {
                DebugStageState.OK -> VenomColors.EmeraldAccent
                DebugStageState.FAIL -> VenomColors.CrimsonAccent
                DebugStageState.ACTIVE -> VenomColors.CyanAccent
                DebugStageState.PENDING -> VenomColors.TextMuted
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(VenomColors.GlassFillStrong)
                    .border(1.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = st.id,
                    color = badgeColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.width(34.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = st.title,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp
                    )
                    Text(
                        text = st.detail + if (st.updatedAt.isNotBlank()) " (${st.updatedAt})" else "",
                        color = if (st.state == DebugStageState.FAIL) VenomColors.CrimsonAccent else VenomColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }
                Text(
                    text = st.state.name,
                    color = badgeColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
        }

        // Vosk Final Results History
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Vosk Final Results (${debugState.voskResults.size})",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Clear",
                color = VenomColors.CrimsonAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { WakeWordDebugTracker.clearLogs() }
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0B101D))
                .padding(10.dp)
        ) {
            Text(
                text = if (debugState.voskResults.isEmpty()) {
                    "No final Vosk results yet."
                } else {
                    debugState.voskResults.joinToString("\n")
                },
                color = VenomColors.CyanAccent,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
        }

        // Live VenomWake Logs
        Text(
            text = "VenomWake Logs (${debugState.logs.size})",
            style = MaterialTheme.typography.titleSmall,
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.Bold
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0B101D))
                .padding(10.dp)
        ) {
            Text(
                text = if (debugState.logs.isEmpty()) {
                    "No logs yet."
                } else {
                    debugState.logs.joinToString("\n")
                },
                color = VenomColors.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
