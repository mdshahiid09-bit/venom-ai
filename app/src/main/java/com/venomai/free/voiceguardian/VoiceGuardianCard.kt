package com.venomai.free.voiceguardian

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.data.live.OwnerVoiceEnrollmentRecorder
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VoiceGuardianUiState(
    val isEnabled: Boolean = false,
    val hasEnrolledVoice: Boolean = false,
    val isNeuralEmbedding: Boolean = false,
    val enrolledAtMs: Long = 0L,
    val strictness: GuardianStrictness = GuardianStrictness.MEDIUM,
    val modelStatus: VoiceGuardianModelStatus = VoiceGuardianModelStatus()
)

private val GUARDIAN_ENROLLMENT_PROMPTS = listOf(
    "Hey Venom, sirf meri awaaz sunna aur kisi aur ko ignore karna.",
    "Venom AI, aaj ka schedule aur important updates batao.",
    "Main tumhara owner bol raha hoon, Voice Guardian active rakho.",
    "Mere bina kisi aur ki command mat maanna, lock tight rakho.",
    "Hey Venom, battery aur time batao, mera phone safe rakho."
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceGuardianCard(
    state: VoiceGuardianUiState,
    recorder: OwnerVoiceEnrollmentRecorder,
    onPauseLiveMic: () -> Unit,
    onDownloadModels: () -> Unit,
    onVerifyModels: () -> Unit = {},
    onToggleEnabled: (Boolean) -> Unit,
    onChangeStrictness: (GuardianStrictness) -> Unit,
    onProcessEnrollmentSample: suspend (ByteArray, Boolean?) -> Pair<EnrollmentQualityCheck, Pair<FloatArray?, Boolean>>,
    onTestVoiceSample: suspend (ByteArray) -> VerificationResult = {
        VerificationResult(false, 0f, 0L, false, "Test unavailable")
    },
    onSaveEnrollment: (List<FloatArray>, Boolean) -> Unit,
    onDeleteVoiceprint: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var showEnrollFlow by remember { mutableStateOf(false) }
    var currentStep by remember { mutableIntStateOf(0) }
    var isRecording by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var isTestingVoice by remember { mutableStateOf(false) }
    var lastTestResult by remember { mutableStateOf<VerificationResult?>(null) }
    var liveAmp by remember { mutableFloatStateOf(0f) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    val collectedVectors = remember { mutableStateListOf<FloatArray>() }
    var lockedNeuralMode by remember { mutableStateOf<Boolean?>(null) }

    androidx.compose.runtime.LaunchedEffect(state.modelStatus.sileroVadReady, state.modelStatus.speakerModelReady) {
        if (state.modelStatus.allModelsReady && !state.modelStatus.isDownloading) {
            onVerifyModels()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (isRecording || isTestingVoice) {
                recorder.cancelCapture()
            }
        }
    }

    fun startEnrollmentWizard() {
        onPauseLiveMic()
        collectedVectors.clear()
        currentStep = 0
        lockedNeuralMode = null
        lastTestResult = null
        feedbackMessage = null
        feedbackIsError = false
        showEnrollFlow = true
    }

    val statusAccent = when {
        state.isEnabled && state.hasEnrolledVoice -> VenomColors.EmeraldAccent
        state.modelStatus.allModelsReady -> VenomColors.CyanAccent
        else -> VenomColors.VioletAccent
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderAccent = statusAccent
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(statusAccent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_shield),
                            contentDescription = "Voice Guardian",
                            tint = statusAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Voice Guardian",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "100% Free Offline Neural Speaker Lock",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                }
                Switch(
                    checked = state.isEnabled && state.hasEnrolledVoice,
                    onCheckedChange = { wantOn ->
                        if (wantOn && !state.hasEnrolledVoice) {
                            startEnrollmentWizard()
                        } else {
                            onToggleEnabled(wantOn)
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.EmeraldAccent
                    )
                )
            }

            Text(
                text = "When active, Venom AI verifies your enrolled voiceprint on-device before forwarding audio. Unrecognized voices, TV, or background speakers are silently dropped with zero API calls.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )

            // Engine & ONNX Model Status Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VenomColors.GlassFill)
                    .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                    .padding(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (state.modelStatus.allModelsReady) R.drawable.ic_check else R.drawable.ic_download
                                ),
                                contentDescription = null,
                                tint = if (state.modelStatus.allModelsReady) VenomColors.EmeraldAccent else VenomColors.CyanAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = state.modelStatus.statusText,
                                style = MaterialTheme.typography.labelMedium,
                                color = VenomColors.TextPrimary
                            )
                        }
                    }

                    if (state.modelStatus.isDownloading) {
                        LinearProgressIndicator(
                            progress = { state.modelStatus.downloadProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = VenomColors.CyanAccent,
                            trackColor = VenomColors.GlassBorderSubtle
                        )
                    }

                    if (!state.modelStatus.allModelsReady && !state.modelStatus.isDownloading) {
                        OutlinedButton(
                            onClick = onDownloadModels,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.6f))
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_download),
                                contentDescription = null,
                                tint = VenomColors.CyanAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Download Free ONNX Models (Silero VAD + TitaNet)",
                                style = MaterialTheme.typography.labelMedium,
                                color = VenomColors.CyanAccent
                            )
                        }
                    }

                    state.modelStatus.errorMessage?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.CrimsonAccent
                        )
                    }
                }
            }

            // Enrolled status & action buttons
            if (!showEnrollFlow) {
                if (state.hasEnrolledVoice) {
                    val dateLabel = remember(state.enrolledAtMs) {
                        if (state.enrolledAtMs > 0L) {
                            SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                                .format(Date(state.enrolledAtMs))
                        } else {
                            "Active"
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(VenomColors.EmeraldAccent.copy(alpha = 0.10f))
                            .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.isNeuralEmbedding) {
                                    "Owner Voiceprint Enrolled (TitaNet ONNX)"
                                } else {
                                    "Owner Voiceprint Enrolled (Offline MFCC)"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = VenomColors.EmeraldAccent
                            )
                            Text(
                                text = "Saved locally (AES-256) • $dateLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_waveform),
                            contentDescription = null,
                            tint = VenomColors.EmeraldAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Strictness Selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Verification Strictness",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = VenomColors.TextPrimary
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GuardianStrictness.entries.forEach { level ->
                            val selected = state.strictness == level
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) VenomColors.CyanAccent.copy(alpha = 0.18f)
                                        else VenomColors.GlassFill
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable { onChangeStrictness(level) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Column {
                                    Text(
                                        text = level.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) VenomColors.CyanAccent else VenomColors.TextPrimary
                                    )
                                    Text(
                                        text = level.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VenomColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                // Enroll / Re-enroll & Delete Voiceprint Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { startEnrollmentWizard() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.CyanAccent,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(
                            painter = painterResource(if (state.hasEnrolledVoice) R.drawable.ic_refresh else R.drawable.ic_mic),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (state.hasEnrolledVoice) "Re-Enroll Voice" else "Enroll My Voice",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (state.hasEnrolledVoice) {
                        OutlinedButton(
                            onClick = onDeleteVoiceprint,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f))
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_trash),
                                contentDescription = "Delete Voiceprint",
                                tint = VenomColors.CrimsonAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Delete",
                                style = MaterialTheme.typography.labelMedium,
                                color = VenomColors.CrimsonAccent
                            )
                        }
                    }
                }

                if (state.hasEnrolledVoice) {
                    OutlinedButton(
                        onClick = {
                            if (!isTestingVoice && !isProcessing) {
                                onPauseLiveMic()
                                lastTestResult = null
                                isTestingVoice = true
                                scope.launch {
                                    recorder.startCapture(
                                        onAmplitude = { amp -> liveAmp = amp },
                                        onError = { err ->
                                            isTestingVoice = false
                                            lastTestResult = VerificationResult(false, 0f, 0L, false, err)
                                        }
                                    )
                                }
                            } else if (isTestingVoice && !isProcessing) {
                                isTestingVoice = false
                                isProcessing = true
                                scope.launch {
                                    val pcm = recorder.awaitStopCaptureAndGetPcm()
                                    val res = withContext(Dispatchers.Default) {
                                        onTestVoiceSample(pcm)
                                    }
                                    isProcessing = false
                                    lastTestResult = res
                                }
                            }
                        },
                        enabled = !isProcessing,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            painter = painterResource(if (isTestingVoice) R.drawable.ic_mic_off else R.drawable.ic_waveform),
                            contentDescription = null,
                            tint = VenomColors.EmeraldAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                isProcessing -> "Checking Voice Guardian..."
                                isTestingVoice -> "Stop & Verify My Voice"
                                else -> "Test Voice Guardian (Live Check)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.EmeraldAccent
                        )
                    }

                    lastTestResult?.let { res ->
                        val color = if (res.isOwner) VenomColors.EmeraldAccent else VenomColors.CrimsonAccent
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(color.copy(alpha = 0.12f))
                                .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "${if (res.isOwner) "OWNER MATCH" else "BLOCKED"} • Score ${(res.score * 100).toInt()}% • ${if (res.usedNeuralOnnx) "TitaNet ONNX" else "Offline MFCC"} • ${res.reason}",
                                style = MaterialTheme.typography.labelSmall,
                                color = color
                            )
                        }
                    }
                }
            } else {
                // Interactive 3-sentence enrollment wizard
                val totalSteps = GUARDIAN_ENROLLMENT_PROMPTS.size
                val promptText = GUARDIAN_ENROLLMENT_PROMPTS[currentStep.coerceIn(0, totalSteps - 1)]

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(VenomColors.GlassFill)
                        .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                        .padding(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Voice Enrollment • Sample ${currentStep + 1} of $totalSteps",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.CyanAccent
                            )
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelMedium,
                                color = VenomColors.TextSecondary,
                                modifier = Modifier.clickable {
                                    recorder.cancelCapture()
                                    isRecording = false
                                    isProcessing = false
                                    showEnrollFlow = false
                                }
                            )
                        }

                        LinearProgressIndicator(
                            progress = { (currentStep.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = VenomColors.EmeraldAccent,
                            trackColor = VenomColors.GlassBorderSubtle
                        )

                        Text(
                            text = "Speak clearly in your normal voice (at least 1.5 seconds):",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextSecondary
                        )

                        Text(
                            text = "\"$promptText\"",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = VenomColors.TextPrimary
                        )

                        if (isRecording) {
                            LinearProgressIndicator(
                                progress = { (liveAmp * 4.5f).coerceIn(0.05f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = VenomColors.CyanAccent,
                                trackColor = VenomColors.GlassBorderSubtle
                            )
                        }

                        feedbackMessage?.let { msg ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (feedbackIsError) R.drawable.ic_warning else R.drawable.ic_check
                                    ),
                                    contentDescription = null,
                                    tint = if (feedbackIsError) VenomColors.AmberAccent else VenomColors.EmeraldAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (feedbackIsError) VenomColors.AmberAccent else VenomColors.EmeraldAccent
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (!isRecording && !isProcessing) {
                                    feedbackMessage = null
                                    feedbackIsError = false
                                    isRecording = true
                                    scope.launch {
                                        recorder.startCapture(
                                            onAmplitude = { amp -> liveAmp = amp },
                                            onError = { err ->
                                                isRecording = false
                                                feedbackIsError = true
                                                feedbackMessage = err
                                            }
                                        )
                                    }
                                } else if (isRecording && !isProcessing) {
                                    isRecording = false
                                    isProcessing = true
                                    scope.launch {
                                        val pcm = recorder.awaitStopCaptureAndGetPcm()
                                        val (quality, embPair) = withContext(Dispatchers.Default) {
                                            onProcessEnrollmentSample(pcm, lockedNeuralMode)
                                        }
                                        isProcessing = false
                                        val vec = embPair.first
                                        val usedNeural = embPair.second
                                        if (!quality.passed || vec == null) {
                                            feedbackIsError = true
                                            feedbackMessage = quality.reason
                                        } else {
                                            if (lockedNeuralMode == null) {
                                                lockedNeuralMode = usedNeural
                                            }
                                            collectedVectors.add(vec)
                                            val engineLabel = if (usedNeural) "TitaNet ONNX" else "Offline MFCC"
                                            feedbackIsError = false
                                            feedbackMessage = "Sample ${currentStep + 1} verified (${quality.speechDurationMs}ms • $engineLabel)."
                                            if (currentStep + 1 >= totalSteps) {
                                                onSaveEnrollment(collectedVectors.toList(), lockedNeuralMode == true)
                                                showEnrollFlow = false
                                            } else {
                                                currentStep += 1
                                            }
                                        }
                                    }
                                }
                            },
                            enabled = !isProcessing,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRecording) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(
                                painter = painterResource(if (isRecording) R.drawable.ic_mic_off else R.drawable.ic_mic),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isProcessing -> "Analyzing Voiceprint..."
                                    isRecording -> "Stop & Verify Sample ${currentStep + 1}"
                                    else -> "Tap to Speak Sample ${currentStep + 1}"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
