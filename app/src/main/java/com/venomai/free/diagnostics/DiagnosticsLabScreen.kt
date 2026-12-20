package com.venomai.free.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import com.venomai.free.voiceguardian.VoiceGuardianUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun DiagnosticsLabScreen(
    uiState: VenomUiState,
    voiceGuardianState: VoiceGuardianUiState,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf<DiagnosticsSnapshot?>(null) }

    LaunchedEffect(refreshTick, uiState.connectionState, uiState.rtdbState.connectionState, voiceGuardianState.isEnabled) {
        snapshot = withContext(Dispatchers.IO) {
            DiagnosticsCollector.collect(context, uiState, voiceGuardianState)
        }
    }

    val snap = snapshot
    val scoreColor = when {
        snap == null -> VenomColors.CyanAccent
        snap.healthScorePercent >= 85 -> VenomColors.EmeraldAccent
        snap.healthScorePercent >= 60 -> VenomColors.AmberAccent
        else -> VenomColors.CrimsonAccent
    }

    SectionScaffold(
        title = "Diagnostics & Health Lab",
        subtitle = "Real device, RTDB, ONNX & R8 self-checks (zero secrets)",
        onBack = onBack,
        extraBottomPadding = 104.dp
    ) {
        // Overall Health Summary Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = scoreColor.copy(alpha = 0.70f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (snap != null) "Health Score: ${snap.healthScorePercent}%" else "Running diagnostics...",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = if (snap != null) "v${snap.appVersion} (code ${snap.versionCode}) • ${snap.deviceModel}" else "Checking hardware & services",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(scoreColor.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = when {
                            snap == null -> "..."
                            snap.healthScorePercent >= 85 -> "GOOD"
                            snap.healthScorePercent >= 60 -> "CHECK"
                            else -> "ATTN"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = scoreColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (snap != null) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { (snap.healthScorePercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = scoreColor,
                    trackColor = VenomColors.GlassBorderSubtle
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { refreshTick++ },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = null,
                            tint = VenomColors.CyanAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Re-Scan", color = VenomColors.CyanAccent, maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("Venom Diagnostics", snap.redactedReport))
                            onShowMessage("Redacted diagnostics report copied.")
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.EmeraldAccent,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy Report", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        if (snap != null) {
            // Hardware Metrics Card
            GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent.copy(alpha = 0.45f)) {
                Text(
                    text = "Device & Thermal Telemetry",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Android ${snap.androidRelease} (API ${snap.sdkInt}) • Battery ${snap.batteryPercent}%${if (snap.isCharging) " (Charging)" else ""} • ${String.format(Locale.US, "%.1f", snap.batteryTempC)}°C",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "RAM Free: ${snap.availableMemoryMb} MB / ${snap.totalMemoryMb} MB • Storage Free: ${snap.availableStorageMb} MB",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }

            // Live System Checks Card
            GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.GlassBorder) {
                Text(
                    text = "System Health Checks (${snap.checks.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    snap.checks.forEach { item ->
                        val tint = when (item.status) {
                            HealthStatus.HEALTHY -> VenomColors.EmeraldAccent
                            HealthStatus.WARN -> VenomColors.AmberAccent
                            HealthStatus.ISSUE -> VenomColors.CrimsonAccent
                            HealthStatus.OFF -> VenomColors.TextSecondary
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(VenomColors.GlassFill)
                                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = VenomColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(tint.copy(alpha = 0.16f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = item.status.badgeLabel,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = tint,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${item.value} • ${item.detail}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Redacted Report Preview Card
            GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.GlassBorderSubtle) {
                Text(
                    text = "Redacted Export Preview",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = snap.redactedReport,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = VenomColors.TextSecondary
                )
            }
        }
    }
}
