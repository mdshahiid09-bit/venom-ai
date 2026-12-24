package com.venomai.free.wavoice

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.venomai.free.R
import com.venomai.free.data.tools.VenomAccessibilityService
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WhatsAppVoiceNoteScreen(
    isPaidOrAdmin: Boolean,
    isAdminToggleEnabled: Boolean = true,
    onBack: () -> Unit,
    onFeedback: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val store = remember { WhatsAppVoiceNoteStore(context) }
    var config by remember { mutableStateOf(store.loadConfig()) }
    var history by remember { mutableStateOf(store.loadHistory()) }
    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val safetyStatus = remember(refreshTick, isPaidOrAdmin, isAdminToggleEnabled) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val headphones = outputs.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val bluetooth = outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }
        val callActive = am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION
        val silent = am.ringerMode == AudioManager.RINGER_MODE_SILENT
        WhatsAppVoiceNoteEngine.evaluateSafety(
            isPaidOrAdmin = isPaidOrAdmin,
            isAdminToggleEnabled = isAdminToggleEnabled,
            isAccessibilityEnabled = VenomAccessibilityService.isServiceEnabled(context),
            isCallActive = callActive,
            isHeadphonesConnected = headphones,
            isBluetoothAudioConnected = bluetooth,
            isSilentOrMuted = silent
        )
    }

    fun updateConfig(next: WhatsAppVoiceNoteConfig) {
        val clean = next.clamped()
        config = clean
        store.saveConfig(clean)
    }

    SectionScaffold(
        title = "AI Voice Note Studio",
        subtitle = "WhatsApp mic-hold voice messages spoken by Venom AI",
        onBack = onBack
    ) {
        // 1. Live Readiness Banner
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (safetyStatus.allowed) VenomColors.EmeraldAccent.copy(alpha = 0.6f)
            else VenomColors.AmberAccent.copy(alpha = 0.65f)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (safetyStatus.allowed) "READY • ACOUSTIC HOLD" else "CHECK REQUIRED",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (safetyStatus.allowed) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                    )
                    Text(
                        text = if (isPaidOrAdmin) "PRO / MAX" else "LOCKED",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isPaidOrAdmin) VenomColors.CyanAccent else VenomColors.CrimsonAccent
                    )
                }
                Text(
                    text = safetyStatus.userMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "Tip: For clearest voice quality, use a quiet room with loudspeaker ON and no headphones or Bluetooth audio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }
        }

        // 2. Master Toggle & Direct-Send Keyword
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable AI Voice Notes",
                            style = MaterialTheme.typography.titleMedium,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "Venom holds mic, locks, speaks with its own HD voice & auto-sends.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = config.enabled,
                        enabled = isPaidOrAdmin,
                        onCheckedChange = { updateConfig(config.copy(enabled = it)) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VenomColors.EmeraldAccent
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Direct Send on Keyword",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "Skip confirm when you say 'turant', 'direct', or 'seedha bhej do'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = config.allowDirectSendKeyword,
                        enabled = isPaidOrAdmin,
                        onCheckedChange = { updateConfig(config.copy(allowDirectSendKeyword = it)) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VenomColors.CyanAccent
                        )
                    )
                }
            }
        }

        // 3. Tone & Language Mode
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Voice Tone Mode",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WhatsAppVoiceNoteToneMode.entries.forEach { mode ->
                        FilterChip(
                            selected = config.defaultToneMode == mode,
                            onClick = { updateConfig(config.copy(defaultToneMode = mode)) },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VenomColors.CyanAccent.copy(alpha = 0.22f),
                                selectedLabelColor = VenomColors.CyanAccent
                            )
                        )
                    }
                }
                Text(
                    text = config.defaultToneMode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }
        }

        // 4. Temp Volume & Duration Cap
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Temp Speaker Volume",
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary
                    )
                    Text(
                        text = "${config.tempVolumePercent}%",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.CyanAccent
                    )
                }
                Slider(
                    value = config.tempVolumePercent.toFloat(),
                    onValueChange = { updateConfig(config.copy(tempVolumePercent = it.toInt())) },
                    valueRange = 50f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = VenomColors.CyanAccent,
                        activeTrackColor = VenomColors.CyanAccent
                    )
                )
                Text(
                    text = "Auto-restores your original volume immediately after Send or Cancel.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Max Voice Note Length",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10, 15, 20, 30).forEach { sec ->
                        FilterChip(
                            selected = config.maxDurationSeconds == sec,
                            onClick = { updateConfig(config.copy(maxDurationSeconds = sec)) },
                            label = { Text("${sec}s") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VenomColors.VioletAccent.copy(alpha = 0.25f),
                                selectedLabelColor = VenomColors.TextPrimary
                            )
                        )
                    }
                }
            }
        }

        // 5. Metadata-Only Last 20 History
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent AI Voice Notes (${history.size}/20)",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary
                    )
                    if (history.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                store.clearHistory()
                                history = emptyList()
                                onFeedback("AI Voice Note history cleared")
                            },
                            border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Clear", color = VenomColors.CrimsonAccent)
                        }
                    }
                }
                Text(
                    text = "Privacy-first: No audio files saved on device — WhatsApp keeps the sent voice note. Only metadata is listed here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
                if (history.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_speaker),
                            contentDescription = null,
                            tint = VenomColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "No AI voice notes sent yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                } else {
                    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
                    history.forEach { item ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            borderAccent = VenomColors.GlassBorder
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = item.contactName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = VenomColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${item.durationSeconds}s • ${item.status}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VenomColors.EmeraldAccent
                                    )
                                }
                                Text(
                                    text = item.spokenScript,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextSecondary
                                )
                                Text(
                                    text = "${item.toneLabel} • ${fmt.format(Date(item.timestampMs))}",
                                    style = MaterialTheme.typography.labelSmall,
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
