package com.venomai.free.ui.screens

import com.venomai.free.ui.components.VenomSectionHeroBanner
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.venomai.free.data.live.EnrollmentStateMachine
import com.venomai.free.data.live.EnrollmentStepState
import com.venomai.free.data.live.OwnerVoiceEnrollmentLogic
import com.venomai.free.data.live.OwnerVoiceEnrollmentRecorder
import com.venomai.free.data.live.RecordedSampleMetrics
import com.venomai.free.data.live.RoomNoiseAssessment
import com.venomai.free.data.live.RoomNoiseLevel
import com.venomai.free.data.live.SpeakerEmbeddingEngine
import kotlinx.coroutines.delay
import com.venomai.free.data.model.EnrollmentLanguage
import com.venomai.free.data.model.EnrollmentStepCheckResult
import com.venomai.free.data.model.LiveVoiceGateTelemetry
import com.venomai.free.data.model.OwnerVoiceConfig
import com.venomai.free.data.model.OwnerVoiceEnrollmentSentences
import com.venomai.free.data.model.OwnerVoiceProfile
import com.venomai.free.data.model.PlanEntitlements
import com.venomai.free.data.model.VoiceStrictnessLevel
import com.venomai.free.data.model.VoiceVerificationDecision
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OwnerVoiceIdScreen(
    entitlements: PlanEntitlements,
    config: OwnerVoiceConfig,
    enrolledOwners: List<OwnerVoiceProfile>,
    telemetry: LiveVoiceGateTelemetry,
    recorder: OwnerVoiceEnrollmentRecorder,
    onBack: () -> Unit,
    onPauseLiveMic: () -> Unit,
    onUpdateConfig: (OwnerVoiceConfig) -> Unit,
    onSaveOwner: (OwnerVoiceProfile) -> Unit,
    onDeleteOwner: (String) -> Unit,
    onResetAdapt: (String) -> Unit = {},
    onPause15Min: () -> Unit,
    onResumeLock: () -> Unit,
    onOpenBuyPlan: () -> Unit,
    onOpenPlansLicense: () -> Unit,
    voiceGuardianState: com.venomai.free.voiceguardian.VoiceGuardianUiState = com.venomai.free.voiceguardian.VoiceGuardianUiState(),
    onDownloadVoiceGuardianModels: () -> Unit = {},
    onVerifyVoiceGuardianModels: () -> Unit = {},
    onToggleVoiceGuardian: (Boolean) -> Unit = {},
    onChangeVoiceGuardianStrictness: (com.venomai.free.voiceguardian.GuardianStrictness) -> Unit = {},
    onProcessVoiceGuardianSample: suspend (ByteArray, Boolean?) -> Pair<com.venomai.free.voiceguardian.EnrollmentQualityCheck, Pair<FloatArray?, Boolean>> = { _, _ ->
        com.venomai.free.voiceguardian.EnrollmentQualityCheck(false, 0L, 0f, "Unavailable") to (null to false)
    },
    onTestVoiceGuardianSample: suspend (ByteArray) -> com.venomai.free.voiceguardian.VerificationResult = {
        com.venomai.free.voiceguardian.VerificationResult(false, 0f, 0L, false, "Unavailable")
    },
    onSaveVoiceGuardianEnrollment: (List<FloatArray>, Boolean) -> Unit = { _, _ -> },
    onDeleteVoiceGuardianProfile: () -> Unit = {},
    geminiApiKey: String = ""
) {
    val scope = rememberCoroutineScope()
    val stepStateMachine = remember { EnrollmentStateMachine() }

    var showWizard by remember { mutableStateOf(false) }
    var reEnrollOwnerId by remember { mutableStateOf<String?>(null) }
    var wizardOwnerName by remember { mutableStateOf("") }
    var wizardLanguage by remember { mutableStateOf(EnrollmentLanguage.HINGLISH) }
    var wizardStepIndex by remember { mutableIntStateOf(-1) } // -1 = Setup + Room Calibration, 0..4 = 5 sentences
    var roomNoiseFloor by remember { mutableFloatStateOf(0.005f) }
    var roomNoiseAssessment by remember { mutableStateOf<RoomNoiseAssessment?>(null) }
    var isCalibratingNoise by remember { mutableStateOf(false) }
    var stepState by remember { mutableStateOf(EnrollmentStepState.IDLE) }
    var pendingPcm by remember { mutableStateOf<ByteArray?>(null) }
    var pendingMetrics by remember { mutableStateOf<RecordedSampleMetrics?>(null) }
    var isPlayingReview by remember { mutableStateOf(false) }
    var liveAmplitude by remember { mutableFloatStateOf(0f) }
    var stepFeedback by remember { mutableStateOf<EnrollmentStepCheckResult?>(null) }
    var wizardError by remember { mutableStateOf<String?>(null) }

    val isRecordingStep = stepState == EnrollmentStepState.RECORDING
    val isVerifyingStep = stepState == EnrollmentStepState.VERIFYING

    fun clearPendingStepPcm() {
        recorder.stopPlayback()
        isPlayingReview = false
        recorder.wipeRawPcm(pendingPcm)
        pendingPcm = null
        pendingMetrics = null
    }

    val collectedEmbeddings = remember { mutableStateListOf<List<Float>>() }
    val collectedClarities = remember { mutableStateListOf<Int>() }
    val collectedPitches = remember { mutableStateListOf<Float>() }
    val collectedSnrs = remember { mutableStateListOf<Float>() }

    // Live Test Voice state
    var isTestingVoice by remember { mutableStateOf(false) }
    var isCheckingTest by remember { mutableStateOf(false) }
    var testAmplitude by remember { mutableFloatStateOf(0f) }
    var lastTestDecision by remember { mutableStateOf<VoiceVerificationDecision?>(null) }
    var lastTestTranscript by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            clearPendingStepPcm()
            recorder.cancelCapture()
        }
    }

    fun launchWizard(existingOwner: OwnerVoiceProfile? = null) {
        onPauseLiveMic()
        clearPendingStepPcm()
        reEnrollOwnerId = existingOwner?.id
        wizardOwnerName = existingOwner?.name ?: if (enrolledOwners.isEmpty()) "Primary Owner" else "Owner #${enrolledOwners.size + 1}"
        wizardLanguage = EnrollmentLanguage.fromCode(existingOwner?.languageCode)
        wizardStepIndex = -1
        stepStateMachine.reset()
        stepState = stepStateMachine.state
        stepFeedback = null
        wizardError = null
        collectedEmbeddings.clear()
        collectedClarities.clear()
        collectedPitches.clear()
        collectedSnrs.clear()
        showWizard = true
    }

    SectionScaffold(
        title = "Owner Voice ID",
        subtitle = "Biometric speaker lock & anti-interruption gate",
        onBack = {
            recorder.cancelCapture()
            onBack()
        }
    ) {
        VenomSectionHeroBanner(
            imageRes = R.drawable.bg_security_hero_banner,
            badgeText = "🎙️ VOICE BIOMETRICS",
            title = "Owner Voice ID",
            subtitle = "Speaker-verified wake gate & anti-interruption voice shield.",
            accentColor = Color(0xFF10B981)
        )
        com.venomai.free.voiceguardian.VoiceGuardianCard(
            state = voiceGuardianState,
            recorder = recorder,
            onPauseLiveMic = onPauseLiveMic,
            onDownloadModels = onDownloadVoiceGuardianModels,
            onVerifyModels = onVerifyVoiceGuardianModels,
            onToggleEnabled = onToggleVoiceGuardian,
            onChangeStrictness = onChangeVoiceGuardianStrictness,
            onProcessEnrollmentSample = onProcessVoiceGuardianSample,
            onTestVoiceSample = onTestVoiceGuardianSample,
            onSaveEnrollment = onSaveVoiceGuardianEnrollment,
            onDeleteVoiceprint = onDeleteVoiceGuardianProfile,
            geminiApiKey = geminiApiKey
        )

        if (!entitlements.ownerVoiceIdAllowed) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.VioletAccent
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(VenomColors.VioletAccent.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_shield),
                                contentDescription = null,
                                tint = VenomColors.VioletAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "PRO & MAX Exclusive Feature",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.TextPrimary
                            )
                            Text(
                                text = "Current Plan: ${entitlements.effectivePlan.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                    }

                    Text(
                        text = "Unlock Owner-Only Voice Lock, 5-sentence multilingual voiceprint enrollment, Anti-TV / Anti-Cough rejection, and zero-delay speaker verification with Venom AI PRO or MAX.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onOpenBuyPlan,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = VenomColors.VioletAccent)
                        ) {
                            Text("Upgrade Plan", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onOpenPlansLicense,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Activate Key", color = VenomColors.TextPrimary)
                        }
                    }
                }
            }
            return@SectionScaffold
        }

        if (showWizard) {
            val sentences = remember(wizardLanguage) {
                OwnerVoiceEnrollmentSentences.sentencesFor(wizardLanguage).take(5)
            }

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = ClayColors.AccentBlue
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = if (reEnrollOwnerId != null) "Re-enroll Owner Voice" else "5-Step Voice Enrollment",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.TextPrimary
                            )
                            Text(
                                text = if (wizardStepIndex < 0) "Step 0: Setup & Room Calibration" else "Sentence ${wizardStepIndex + 1} of 5",
                                style = MaterialTheme.typography.bodySmall,
                                color = ClayColors.AccentBlue
                            )
                        }
                        IconButton(onClick = {
                            clearPendingStepPcm()
                            recorder.cancelCapture()
                            stepStateMachine.reset()
                            stepState = stepStateMachine.state
                            showWizard = false
                        }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close wizard",
                                tint = VenomColors.TextSecondary
                            )
                        }
                    }

                    if (wizardStepIndex >= 0) {
                        LinearProgressIndicator(
                            progress = { (wizardStepIndex + 1) / 5f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = ClayColors.AccentBlue,
                            trackColor = VenomColors.GlassBorderSubtle
                        )
                    }

                    if (wizardStepIndex < 0) {
                        OutlinedTextField(
                            value = wizardOwnerName,
                            onValueChange = { wizardOwnerName = it },
                            label = { Text("Owner Name / Label") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ClayColors.AccentBlue,
                                unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                                focusedTextColor = VenomColors.TextPrimary,
                                unfocusedTextColor = VenomColors.TextPrimary
                            )
                        )

                        Text(
                            text = "Enrollment Language",
                            style = MaterialTheme.typography.labelLarge,
                            color = VenomColors.TextPrimary
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EnrollmentLanguage.entries.forEach { lang ->
                                val selected = wizardLanguage == lang
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (selected) ClayColors.AccentBlue.copy(alpha = 0.22f)
                                            else ClayColors.SurfaceSoft
                                        )
                                        .border(
                                            1.dp,
                                            if (selected) ClayColors.AccentBlue else VenomColors.GlassBorderSubtle,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clickable { wizardLanguage = lang }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = lang.displayName,
                                        color = if (selected) ClayColors.AccentBlue else VenomColors.TextSecondary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }

                        Text(
                            text = OwnerVoiceEnrollmentLogic.PLACEMENT_COACHING_TEXT,
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextPrimary
                        )

                        Text(
                            text = "Stay quiet for 1.5 seconds when calibrating so Venom AI can measure your room's background noise floor.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )

                        roomNoiseAssessment?.let { rn ->
                            val noiseColor = when (rn.level) {
                                RoomNoiseLevel.QUIET -> Color(0xFF10B981)
                                RoomNoiseLevel.MODERATE -> Color(0xFFF59E0B)
                                RoomNoiseLevel.TOO_LOUD -> Color(0xFFE11D48)
                            }
                            LinearProgressIndicator(
                                progress = { rn.qualityProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = noiseColor,
                                trackColor = VenomColors.GlassBorderSubtle
                            )
                            Text(
                                text = "${rn.level.label} (${rn.dbFs.toInt()} dBFS) — ${rn.coachingText}",
                                style = MaterialTheme.typography.labelSmall,
                                color = noiseColor
                            )
                        }

                        Button(
                            onClick = {
                                if (wizardOwnerName.isBlank()) {
                                    wizardError = "Please enter an owner name."
                                    return@Button
                                }
                                wizardError = null
                                isCalibratingNoise = true
                                scope.launch {
                                    val assessment = recorder.measureRoomNoiseAssessment(1400L)
                                    roomNoiseAssessment = assessment
                                    roomNoiseFloor = assessment.rms
                                    isCalibratingNoise = false
                                    stepStateMachine.reset()
                                    stepState = stepStateMachine.state
                                    wizardStepIndex = 0
                                }
                            },
                            enabled = !isCalibratingNoise,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = ClayColors.AccentBlue)
                        ) {
                            Text(
                                text = if (isCalibratingNoise) "Calibrating Room Noise..." else "Calibrate & Start (5 Sentences)",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        val prompt = sentences[wizardStepIndex]

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(ClayColors.SurfaceSoft)
                                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                                .padding(16.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = prompt.toneHint,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ClayColors.AccentBlue,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = prompt.sentence,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VenomColors.TextPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        LiveWaveformBar(
                            amplitude = if (isRecordingStep) liveAmplitude else 0f,
                            isActive = isRecordingStep,
                            accentColor = ClayColors.AccentBlue
                        )

                        val rnDisplay = roomNoiseAssessment ?: OwnerVoiceEnrollmentLogic.assessRoomNoise(roomNoiseFloor)
                        Text(
                            text = "Room Noise: ${rnDisplay.level.label} (${rnDisplay.dbFs.toInt()} dBFS) • Hold phone 15–25 cm from mouth",
                            style = MaterialTheme.typography.bodySmall,
                            color = when (rnDisplay.level) {
                                RoomNoiseLevel.QUIET -> VenomColors.TextSecondary
                                RoomNoiseLevel.MODERATE -> Color(0xFFF59E0B)
                                RoomNoiseLevel.TOO_LOUD -> Color(0xFFFB7185)
                            }
                        )

                        stepFeedback?.let { fb ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (fb.passed) Color(0xFF10B981).copy(alpha = 0.15f)
                                        else Color(0xFFE11D48).copy(alpha = 0.15f)
                                    )
                                    .padding(12.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = if (fb.passed) {
                                            if (fb.wordMatchPercent >= 0) {
                                                "Verified (${fb.clarityScore}% clarity • ${fb.snrDb.toInt()} dB SNR • ${fb.wordMatchPercent}% match)"
                                            } else {
                                                fb.feedbackMessage
                                            }
                                        } else {
                                            fb.rejectionReason ?: "Rejected — please try again."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (fb.passed) Color(0xFF34D399) else Color(0xFFFB7185)
                                    )
                                    if (fb.recognizedText.isNotBlank()) {
                                        Text(
                                            text = "Heard: ${fb.recognizedText}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = VenomColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        if (stepState == EnrollmentStepState.REVIEW_SAMPLE && pendingPcm != null && pendingMetrics != null) {
                            val m = pendingMetrics!!
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ClayColors.AccentBlue.copy(alpha = 0.10f))
                                    .border(1.dp, ClayColors.AccentBlue.copy(alpha = 0.40f), RoundedCornerShape(14.dp))
                                    .padding(12.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Review Sentence ${wizardStepIndex + 1} Before Adding",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = VenomColors.TextPrimary
                                    )
                                    Text(
                                        text = "Duration: ${m.durationMs}ms • SNR: ${m.snrDb.toInt()} dB • Clipping: ${String.format(Locale.US, "%.1f", m.clippingPercent)}% • DSP: ${if (m.dspPassed) "Ready" else m.dspReason}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (m.dspPassed) Color(0xFF34D399) else Color(0xFFF59E0B)
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            if (isPlayingReview) {
                                                recorder.stopPlayback()
                                                isPlayingReview = false
                                            } else {
                                                pendingPcm?.let { buf ->
                                                    isPlayingReview = true
                                                    scope.launch {
                                                        recorder.playPcmPreview(buf) { isPlayingReview = false }
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            painter = painterResource(if (isPlayingReview) R.drawable.ic_close else R.drawable.ic_speaker),
                                            contentDescription = null,
                                            tint = ClayColors.AccentBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isPlayingReview) "Stop Playback" else "Play Recording",
                                            color = ClayColors.AccentBlue
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                clearPendingStepPcm()
                                                stepStateMachine.discardAndReRecord()
                                                stepState = stepStateMachine.state
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Re-record", color = VenomColors.TextPrimary)
                                        }
                                        Button(
                                            onClick = {
                                                val pcm = pendingPcm ?: return@Button
                                                recorder.stopPlayback()
                                                isPlayingReview = false
                                                if (!stepStateMachine.beginVerification()) return@Button
                                                stepState = stepStateMachine.state
                                                scope.launch {
                                                    val result = recorder.verifyEnrollmentRecording(
                                                        pcm16Le = pcm,
                                                        expectedSentence = prompt.sentence,
                                                        language = wizardLanguage,
                                                        roomNoiseFloor = roomNoiseFloor,
                                                        apiKey = geminiApiKey
                                                    )
                                                    // Wipe raw PCM bytes immediately after verification!
                                                    recorder.wipeRawPcm(pcm)
                                                    pendingPcm = null
                                                    pendingMetrics = null
                                                    stepFeedback = result
                                                    if (result.passed && result.embedding != null) {
                                                        stepStateMachine.markConfirmed()
                                                        stepState = stepStateMachine.state
                                                        collectedEmbeddings.add(result.embedding)
                                                        collectedClarities.add(result.clarityScore)
                                                        if (result.pitchHz > 0f) collectedPitches.add(result.pitchHz)
                                                        collectedSnrs.add(result.snrDb)

                                                        if (wizardStepIndex >= sentences.lastIndex) {
                                                            val merged = SpeakerEmbeddingEngine.mergeEmbeddings(collectedEmbeddings.toList())
                                                            val avgQuality = if (collectedClarities.isNotEmpty()) collectedClarities.average().toInt() else 85
                                                            val avgPitch = if (collectedPitches.isNotEmpty()) collectedPitches.average().toFloat() else 0f
                                                            val avgSnr = if (collectedSnrs.isNotEmpty()) collectedSnrs.average().toFloat() else 15f
                                                            val profile = OwnerVoiceProfile(
                                                                id = reEnrollOwnerId ?: UUID.randomUUID().toString(),
                                                                name = wizardOwnerName.trim(),
                                                                isPrimary = enrolledOwners.isEmpty() || enrolledOwners.firstOrNull()?.id == reEnrollOwnerId,
                                                                languageCode = wizardLanguage.code,
                                                                enrolledAtMs = System.currentTimeMillis(),
                                                                qualityScorePercent = avgQuality.coerceIn(70, 99),
                                                                embedding = merged,
                                                                originalEmbedding = merged,
                                                                sentenceEmbeddings = collectedEmbeddings.toList(),
                                                                embeddingVersion = OwnerVoiceProfile.CURRENT_EMBEDDING_VERSION,
                                                                featureConfig = OwnerVoiceProfile.CURRENT_FEATURE_CONFIG,
                                                                sampleCount = collectedEmbeddings.size,
                                                                avgPitchHz = avgPitch,
                                                                avgSnrDb = avgSnr
                                                            )
                                                            onSaveOwner(profile)
                                                            stepStateMachine.reset()
                                                            stepState = stepStateMachine.state
                                                            showWizard = false
                                                        } else {
                                                            wizardStepIndex++
                                                            stepStateMachine.reset()
                                                            stepState = stepStateMachine.state
                                                        }
                                                    } else {
                                                        stepStateMachine.markRejected()
                                                        stepState = stepStateMachine.state
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                                        ) {
                                            Text("Confirm & Add", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (isVerifyingStep) return@Button
                                    if (!isRecordingStep && stepStateMachine.startRecording()) {
                                        clearPendingStepPcm()
                                        stepFeedback = null
                                        wizardError = null
                                        stepState = stepStateMachine.state
                                        scope.launch {
                                            recorder.startCapture(
                                                onAmplitude = { amp -> liveAmplitude = amp },
                                                onError = { err ->
                                                    stepStateMachine.markRejected()
                                                    stepState = stepStateMachine.state
                                                    wizardError = err
                                                }
                                            )
                                        }
                                    } else if (isRecordingStep) {
                                        scope.launch {
                                            val pcm = recorder.awaitStopCaptureAndGetPcm()
                                            val metrics = recorder.inspectSampleMetrics(pcm, roomNoiseFloor)
                                            pendingPcm = pcm
                                            pendingMetrics = metrics
                                            stepStateMachine.stopRecordingForReview()
                                            stepState = stepStateMachine.state
                                        }
                                    }
                                },
                                enabled = !isVerifyingStep,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isRecordingStep) Color(0xFFE11D48) else ClayColors.AccentBlue
                                )
                            ) {
                                Text(
                                    text = when {
                                        isVerifyingStep -> "Verifying Clarity & Words..."
                                        isRecordingStep -> "Stop & Review Sentence ${wizardStepIndex + 1}"
                                        else -> "Tap to Speak Sentence ${wizardStepIndex + 1}"
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    wizardError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFB7185)
                        )
                    }
                }
            }
        }

        // A. MASTER TOGGLE & SECURITY CONTROLS
        val isPaused = config.isTemporarilyPaused()
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (config.isEffectivelyLocked(enrolledOwners.size)) Color(0xFF10B981) else ClayColors.AccentBlue
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Owner-Only Voice Lock",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = when {
                                enrolledOwners.isEmpty() -> "Enroll an Owner voice first to activate lock"
                                isPaused -> "Temporarily paused for 15 minutes"
                                config.ownerLockEnabled -> "Active — Non-owners, TV & noises are silently dropped"
                                else -> "Standard open-mic mode (anyone can speak)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = config.ownerLockEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && enrolledOwners.isEmpty()) {
                                launchWizard(null)
                            } else {
                                onUpdateConfig(config.copy(ownerLockEnabled = enabled, temporaryPauseUntilMs = 0L))
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF10B981)
                        )
                    )
                }

                if (config.ownerLockEnabled && enrolledOwners.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { if (isPaused) onResumeLock() else onPause15Min() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isPaused) "Resume Owner Lock Now" else "Pause Lock for 15 Mins (Sore Throat / Quick Share)",
                            color = VenomColors.TextPrimary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Text(
                    text = "Security Strictness",
                    style = MaterialTheme.typography.labelLarge,
                    color = VenomColors.TextPrimary
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoiceStrictnessLevel.entries.forEach { level ->
                        val selected = config.strictness == level
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) ClayColors.AccentBlue.copy(alpha = 0.16f)
                                    else ClayColors.SurfaceSoft
                                )
                                .border(
                                    1.dp,
                                    if (selected) ClayColors.AccentBlue else VenomColors.GlassBorderSubtle,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { onUpdateConfig(config.copy(strictness = level)) }
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${level.label} (${String.format(Locale.US, "%.2f", level.threshold)})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) ClayColors.AccentBlue else VenomColors.TextPrimary
                                    )
                                    Text(
                                        text = level.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VenomColors.TextSecondary
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = null,
                                        tint = ClayColors.AccentBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                VoiceToggleRow(
                    title = "Reject Cough / Sneeze / Sudden Noise",
                    subtitle = "Acoustic impulse & crest-factor filter",
                    checked = config.rejectCoughSneezeNoise,
                    onCheckedChange = { onUpdateConfig(config.copy(rejectCoughSneezeNoise = it)) }
                )

                VoiceToggleRow(
                    title = "Reject Far-Field / TV / Background Chatter",
                    subtitle = "SNR + energy + speaker echo gate",
                    checked = config.rejectFarFieldTvChatter,
                    onCheckedChange = { onUpdateConfig(config.copy(rejectFarFieldTvChatter = it)) }
                )

                VoiceToggleRow(
                    title = "Smart Auto-Adapt (>= 90% Match)",
                    subtitle = "Safely adapts to natural voice changes over time",
                    checked = config.autoAdaptHighConfidence,
                    onCheckedChange = { onUpdateConfig(config.copy(autoAdaptHighConfidence = it)) }
                )
            }
        }

        // B. MULTI-OWNER MANAGEMENT
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Enrolled Owners (${enrolledOwners.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "Add Primary Owner + trusted family voices",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    Button(
                        onClick = { launchWizard(null) },
                        colors = ButtonDefaults.buttonColors(containerColor = ClayColors.AccentBlue)
                    ) {
                        Text("+ Add Owner", fontWeight = FontWeight.SemiBold)
                    }
                }

                if (enrolledOwners.isEmpty()) {
                    Text(
                        text = "No voices enrolled yet. Tap '+ Add Owner' to complete the 5-sentence voiceprint setup.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                } else {
                    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
                    enrolledOwners.forEachIndexed { idx, owner ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(ClayColors.SurfaceSoft)
                                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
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
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(ClayColors.AccentBlue.copy(alpha = 0.2f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = owner.name.take(1).uppercase(),
                                                color = ClayColors.AccentBlue,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = owner.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = VenomColors.TextPrimary
                                            )
                                            Text(
                                                text = "${if (owner.isPrimary || idx == 0) "Primary Owner" else "Owner #${idx + 1}"} • ${EnrollmentLanguage.fromCode(owner.languageCode).displayName} • ${dateFmt.format(Date(owner.enrolledAtMs))}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = VenomColors.TextSecondary
                                            )
                                        }
                                    }
                                    val needsReEnroll = owner.needsReEnroll()
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (needsReEnroll) Color(0xFFF59E0B).copy(alpha = 0.18f)
                                                else Color(0xFF10B981).copy(alpha = 0.16f)
                                            )
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = if (needsReEnroll) {
                                                "Re-enroll required"
                                            } else {
                                                "Enrollment Quality: ${owner.qualityScorePercent}%"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (needsReEnroll) Color(0xFFD97706) else Color(0xFF059669)
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { launchWizard(owner) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Re-enroll", color = VenomColors.TextPrimary, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (owner.originalEmbedding.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = { onResetAdapt(owner.id) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Reset Adapt", color = VenomColors.TextPrimary, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { onDeleteOwner(owner.id) },
                                        border = BorderStroke(1.dp, Color(0xFFE11D48).copy(alpha = 0.5f)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Delete", color = Color(0xFFFB7185), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // D. LIVE VOICE TEST & DIAGNOSTIC TELEMETRY
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Live Voice Test & Diagnostics",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "Test your voice or play TV/someone else's voice to verify the similarity gate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )

                if (enrolledOwners.isNotEmpty()) {
                    LiveWaveformBar(
                        amplitude = if (isTestingVoice) testAmplitude else 0f,
                        isActive = isTestingVoice,
                        accentColor = Color(0xFF10B981)
                    )
                    Button(
                        onClick = {
                            if (!isTestingVoice && !isCheckingTest) {
                                onPauseLiveMic()
                                lastTestDecision = null
                                lastTestTranscript = null
                                isTestingVoice = true
                                val capJob = scope.launch {
                                    recorder.startCapture(
                                        onAmplitude = { amp -> testAmplitude = amp },
                                        onError = { isTestingVoice = false }
                                    )
                                }
                                scope.launch {
                                    delay(3000L)
                                    if (isTestingVoice && !isCheckingTest) {
                                        isTestingVoice = false
                                        isCheckingTest = true
                                        val pcm = recorder.awaitStopCaptureAndGetPcm()
                                        capJob.cancel()
                                        val decision = SpeakerEmbeddingEngine.verifyRecordedSampleThroughGate(
                                            pcm16Le = pcm,
                                            enrolledOwners = enrolledOwners,
                                            config = config,
                                            isBluetoothMic = false,
                                            ambientNoiseFloor = roomNoiseFloor
                                        )
                                        val transcript = recorder.transcribeProbeWithGemini(pcm, geminiApiKey)
                                        recorder.wipeRawPcm(pcm)
                                        isCheckingTest = false
                                        lastTestDecision = decision
                                        lastTestTranscript = transcript ?: "Gemini transcript unavailable offline"
                                    }
                                }
                            } else if (isTestingVoice && !isCheckingTest) {
                                isTestingVoice = false
                                isCheckingTest = true
                                scope.launch {
                                    val pcm = recorder.awaitStopCaptureAndGetPcm()
                                    val decision = SpeakerEmbeddingEngine.verifyRecordedSampleThroughGate(
                                        pcm16Le = pcm,
                                        enrolledOwners = enrolledOwners,
                                        config = config,
                                        isBluetoothMic = false,
                                        ambientNoiseFloor = roomNoiseFloor
                                    )
                                    val transcript = recorder.transcribeProbeWithGemini(pcm, geminiApiKey)
                                    recorder.wipeRawPcm(pcm)
                                    isCheckingTest = false
                                    lastTestDecision = decision
                                    lastTestTranscript = transcript ?: "Gemini transcript unavailable offline"
                                }
                            }
                        },
                        enabled = !isCheckingTest,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isTestingVoice) Color(0xFFE11D48) else Color(0xFF10B981)
                        )
                    ) {
                        Text(
                            text = when {
                                isCheckingTest -> "Checking Match Score & Transcript..."
                                isTestingVoice -> "Recording (3s) — Tap to Stop Early"
                                else -> "Test My Voice (3s Live Check)"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    lastTestDecision?.let { d ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (d.allowed) Color(0xFF10B981).copy(alpha = 0.16f)
                                    else Color(0xFFE11D48).copy(alpha = 0.16f)
                                )
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${if (d.allowed) "Owner Matched" else "Not Matched"} • Score: ${(d.similarity * 100).toInt()}% • Threshold: ${(d.usedThreshold * 100).toInt()}% (${d.reason})",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (d.allowed) Color(0xFF059669) else Color(0xFFE11D48)
                                )
                                lastTestTranscript?.let { tr ->
                                    Text(
                                        text = "Heard: $tr",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VenomColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Session Gate: Accepted ${telemetry.acceptedCount} • Blocked ${telemetry.blockedCount} • Last: ${telemetry.lastReason}",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun VoiceToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = VenomColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = ClayColors.AccentBlue
            )
        )
    }
}

@Composable
private fun LiveWaveformBar(
    amplitude: Float,
    isActive: Boolean,
    accentColor: Color
) {
    val barCount = 18
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ClayColors.SurfaceSoft)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until barCount) {
            val weight = 1f - kotlin.math.abs(i - barCount / 2f) / (barCount / 2f)
            val target = if (isActive) (0.18f + amplitude * (0.55f + 0.45f * weight)).coerceIn(0.14f, 1f) else 0.14f
            val animated by animateFloatAsState(targetValue = target, label = "wave_$i")
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height((28.dp * animated))
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (isActive) accentColor else VenomColors.GlassBorderSubtle)
            )
        }
    }
}
