package com.venomai.free.ui.screens

import com.venomai.free.ui.components.VenomSectionHeroBanner
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.venomai.free.R
import com.venomai.free.facelock.FaceGuardVoiceAnnouncer
import com.venomai.free.facelock.FacePoseStep
import com.venomai.free.facelock.FacePoseTemplate
import com.venomai.free.facelock.IntruderEventRecord
import com.venomai.free.facelock.IntruderGallerySaver
import com.venomai.free.facelock.OwnerFaceDescriptorExtractor
import com.venomai.free.facelock.OwnerFaceLockConfig
import com.venomai.free.facelock.OwnerFaceLockStore
import com.venomai.free.facelock.OwnerFaceProfile
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

private enum class FaceCameraMode {
    IDLE,
    ENROLLING,
    VERIFYING
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OwnerFaceLockScreen(
    ownerDisplayName: String,
    onBack: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var config by remember { mutableStateOf(OwnerFaceLockStore.loadConfig(context)) }
    var profile by remember { mutableStateOf(OwnerFaceLockStore.loadProfile(context)) }
    var intruders by remember { mutableStateOf(OwnerFaceLockStore.loadIntruderEvents(context)) }
    var cameraMode by remember { mutableStateOf(FaceCameraMode.IDLE) }

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
        if (!granted) onFeedback("Camera permission is required for Owner Face Lock.")
    }

    // Live enrollment state
    var enrollStepIndex by remember { mutableIntStateOf(0) }
    var capturedTemplates by remember { mutableStateOf<List<FacePoseTemplate>>(emptyList()) }
    var leftYawSign by remember { mutableIntStateOf(0) }
    var liveCameraStatus by remember { mutableStateOf("Ready") }
    var liveMatchPercent by remember { mutableIntStateOf(0) }
    var lastAutoCaptureMs by remember { mutableStateOf(0L) }
    var intruderVerifyStreak by remember { mutableIntStateOf(0) }

    fun saveConfig(transform: (OwnerFaceLockConfig) -> OwnerFaceLockConfig) {
        val next = transform(config)
        config = next
        OwnerFaceLockStore.saveConfig(context, next)
    }

    fun refreshAll() {
        profile = OwnerFaceLockStore.loadProfile(context)
        config = OwnerFaceLockStore.loadConfig(context)
        intruders = OwnerFaceLockStore.loadIntruderEvents(context)
    }

    SectionScaffold(
        title = "Owner Face Lock",
        subtitle = "V3 Eye-Aligned AI Face Lock • Owner Safe • Silent Intruder Photo Capture",
        onBack = {
            cameraMode = FaceCameraMode.IDLE
            onBack()
        }
    ) {
        VenomSectionHeroBanner(
            imageRes = R.drawable.bg_security_hero_banner,
            badgeText = "🛡️ BIOMETRIC SHIELD",
            title = "Owner Face Lock",
            subtitle = "Eye-aligned AI face verification & silent intruder protection.",
            accentColor = Color(0xFF38BDF8)
        )
        // 1. Master Status & Controls Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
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
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = null,
                        tint = if (config.enabled && profile.isComplete()) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(
                            text = "Face Lock Owner Only",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (profile.isComplete()) {
                                if (OwnerFaceDescriptorExtractor.isLegacyProfile(profile)) "V3 Upgrade Ready — Tap Re-Enroll once (5 sec)" else "Owner Enrolled (5/5 V3 Eye-Aligned) • Active"
                            } else {
                                "Not Enrolled — Tap 'Start 5-Angle Face Enrollment' below"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (profile.isComplete()) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                        )
                    }
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = { enabled ->
                        if (enabled && !profile.isComplete()) {
                            onFeedback("First complete 5-angle Owner Face Enrollment below.")
                        } else {
                            saveConfig { it.copy(enabled = enabled) }
                            onFeedback(if (enabled) "Owner Face Lock ACTIVE" else "Owner Face Lock paused")
                        }
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = VenomColors.EmeraldAccent)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (!hasCameraPerm) {
                            permLauncher.launch(Manifest.permission.CAMERA)
                            return@Button
                        }
                        enrollStepIndex = 0
                        capturedTemplates = emptyList()
                        leftYawSign = 0
                        lastAutoCaptureMs = 0L
                        liveCameraStatus = FacePoseStep.CENTER.instruction
                        cameraMode = FaceCameraMode.ENROLLING
                    },
                    modifier = Modifier.weight(1f).height(46.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.VioletAccent,
                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_camera),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (profile.isComplete()) "Re-Enroll 5 Angles" else "Enroll Owner Face",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (profile.isComplete()) {
                    OutlinedButton(
                        onClick = {
                            if (!hasCameraPerm) {
                                permLauncher.launch(Manifest.permission.CAMERA)
                                return@OutlinedButton
                            }
                            intruderVerifyStreak = 0
                            liveMatchPercent = 0
                            liveCameraStatus = "Scanning face against Owner profile..."
                            cameraMode = if (cameraMode == FaceCameraMode.VERIFYING) FaceCameraMode.IDLE else FaceCameraMode.VERIFYING
                        },
                        modifier = Modifier.weight(1f).height(46.dp),
                        border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            if (cameraMode == FaceCameraMode.VERIFYING) "Stop Verify" else "Live Verify Test",
                            color = VenomColors.CyanAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (profile.isComplete()) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        cameraMode = FaceCameraMode.IDLE
                        OwnerFaceLockStore.clearProfile(context)
                        refreshAll()
                        onFeedback("Owner Face profile deleted.")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Delete Enrolled Owner Face", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 2. Live Front Camera Video Preview (Auto-Enrollment or Live Strict Verification)
        if (cameraMode != FaceCameraMode.IDLE && hasCameraPerm) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (cameraMode == FaceCameraMode.ENROLLING) {
                            val step = FacePoseStep.entries.getOrNull(enrollStepIndex) ?: FacePoseStep.CENTER
                            "Step ${enrollStepIndex + 1}/5: ${step.title}"
                        } else {
                            "Live Strict Verification ($liveMatchPercent%)"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.CyanAccent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Close",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { cameraMode = FaceCameraMode.IDLE }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (cameraMode == FaceCameraMode.ENROLLING) {
                    LinearProgressIndicator(
                        progress = { enrollStepIndex / FacePoseStep.entries.size.toFloat() },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                        color = VenomColors.EmeraldAccent
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Text(
                    text = liveCameraStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))

                val executor = remember { Executors.newSingleThreadExecutor() }
                val detector = remember {
                    val opts = FaceDetectorOptions.Builder()
                        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                        .setMinFaceSize(0.18f)
                        .build()
                    FaceDetection.getClient(opts)
                }

                DisposableEffect(cameraMode) {
                    onDispose {
                        runCatching {
                            ProcessCameraProvider.getInstance(context).get().unbindAll()
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(2.dp, VenomColors.VioletAccent, RoundedCornerShape(18.dp))
                ) {
                    AndroidView(
                        factory = { ctx ->
                            val previewView = PreviewView(ctx).apply {
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                            }
                            val future = ProcessCameraProvider.getInstance(ctx)
                            future.addListener({
                                val provider = runCatching { future.get() }.getOrNull() ?: return@addListener
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val analysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                analysis.setAnalyzer(executor) { proxy ->
                                    val bmp = runCatching { proxy.toBitmap() }.getOrNull()
                                    val rot = proxy.imageInfo.rotationDegrees
                                    proxy.close()
                                    if (bmp == null) return@setAnalyzer
                                    val upright = IntruderGallerySaver.rotateBitmapIfNeeded(bmp, rot, mirrorFrontCamera = true)
                                    val inputImg = InputImage.fromBitmap(upright, 0)

                                    detector.process(inputImg).addOnSuccessListener { faces ->
                                        if (faces.isEmpty()) {
                                            liveCameraStatus = "No face detected — bring your face clearly into frame"
                                            return@addOnSuccessListener
                                        }
                                        val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                                            ?: return@addOnSuccessListener

                                        if (cameraMode == FaceCameraMode.ENROLLING) {
                                            val steps = FacePoseStep.entries
                                            val curStep = steps.getOrNull(enrollStepIndex) ?: return@addOnSuccessListener
                                            val matched = OwnerFaceDescriptorExtractor.matchesEnrollmentPose(face, curStep, leftYawSign)
                                            val now = System.currentTimeMillis()
                                            if (matched && (now - lastAutoCaptureMs) >= 950L) {
                                                lastAutoCaptureMs = now
                                                if (curStep == FacePoseStep.LEFT) {
                                                    leftYawSign = if (face.headEulerAngleY >= 0f) 1 else -1
                                                }
                                                val tpl = OwnerFaceDescriptorExtractor.extractTemplate(upright, face, curStep)
                                                val updatedList = capturedTemplates + tpl
                                                capturedTemplates = updatedList
                                                val nextIdx = enrollStepIndex + 1
                                                if (nextIdx >= steps.size) {
                                                    val newProfile = OwnerFaceProfile(
                                                        ownerName = ownerDisplayName.ifBlank { "Owner" },
                                                        poses = updatedList
                                                    )
                                                    OwnerFaceLockStore.saveProfile(context, newProfile)
                                                    saveConfig { it.copy(enabled = true) }
                                                    refreshAll()
                                                    cameraMode = FaceCameraMode.IDLE
                                                    onFeedback("Owner Face Enrolled (5/5 Angles) & Face Lock ENABLED!")
                                                } else {
                                                    enrollStepIndex = nextIdx
                                                    liveCameraStatus = "Captured ${curStep.title}! Now: ${steps[nextIdx].instruction}"
                                                }
                                            } else if (!matched) {
                                                liveCameraStatus = "${curStep.instruction} (Yaw:${face.headEulerAngleY.toInt()}° Pitch:${face.headEulerAngleX.toInt()}°)"
                                            }
                                        } else if (cameraMode == FaceCameraMode.VERIFYING) {
                                            val freshProfile = OwnerFaceLockStore.loadProfile(context)
                                            val freshConfig = OwnerFaceLockStore.loadConfig(context)
                                            val res = OwnerFaceDescriptorExtractor.verifyAgainstProfile(upright, face, freshProfile, freshConfig)
                                            liveMatchPercent = res.similarityPercent
                                            if (res.isOwner) {
                                                intruderVerifyStreak = 0
                                                liveCameraStatus = "OWNER VERIFIED (${res.similarityPercent}% match) — Welcome back!"
                                                val unreported = OwnerFaceLockStore.getUnreportedIntruders(context)
                                                if (unreported.isNotEmpty() && config.ownerReturnVoiceReport) {
                                                    FaceGuardVoiceAnnouncer.speakOwnerReturnReport(context, unreported, config.language)
                                                    OwnerFaceLockStore.markAllIntrudersReported(context)
                                                    refreshAll()
                                                }
                                            } else {
                                                intruderVerifyStreak++
                                                liveCameraStatus = "UNAUTHORIZED PERSON! (${res.reason})"
                                                if (intruderVerifyStreak == 5) {
                                                    val path = if (config.silentGalleryCapture) {
                                                        IntruderGallerySaver.saveIntruderPhotoToGallery(context, upright)
                                                    } else ""
                                                    OwnerFaceLockStore.appendIntruderEvent(
                                                        context,
                                                        IntruderEventRecord(
                                                            similarityPercent = res.similarityPercent,
                                                            triggerSource = "Live Verify Test",
                                                            galleryPhotoPath = path,
                                                            reportedToOwner = false
                                                        )
                                                    )
                                                    refreshAll()
                                                    if (config.spokenIntruderWarning) {
                                                        FaceGuardVoiceAnnouncer.speakIntruderWarning(context, config.language)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                runCatching {
                                    provider.unbindAll()
                                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        },
                        modifier = Modifier.fillMaxWidth().height(310.dp)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FacePoseStep.entries.forEachIndexed { idx, step ->
                        val done = idx < capturedTemplates.size
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (done) VenomColors.EmeraldAccent.copy(alpha = 0.22f) else Color(0x16475569))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = (if (done) "✓ " else "") + step.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (done) VenomColors.EmeraldAccent else VenomColors.TextMuted,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 3. Guard Triggers & Security Options Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Face Guard Options & Protection",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            FaceToggleRow(
                title = "Check on App Open & Live Session",
                subtitle = "Silently verifies Owner face when Venom AI opens or Live starts",
                checked = config.checkOnAppOpenAndLive,
                onCheckedChange = { v -> saveConfig { it.copy(checkOnAppOpenAndLive = v) } }
            )
            Spacer(modifier = Modifier.height(6.dp))
            FaceToggleRow(
                title = "Screen Unlock Intruder Guard",
                subtitle = "Runs silent front-camera check whenever phone screen is unlocked",
                checked = config.checkOnScreenUnlock,
                onCheckedChange = { v -> saveConfig { it.copy(checkOnScreenUnlock = v) } }
            )
            Spacer(modifier = Modifier.height(6.dp))
            FaceToggleRow(
                title = "Silent Intruder Photo to Gallery",
                subtitle = "Captures full face silently & saves to Pictures/VenomFaceGuard",
                checked = config.silentGalleryCapture,
                onCheckedChange = { v -> saveConfig { it.copy(silentGalleryCapture = v) } }
            )
            Spacer(modifier = Modifier.height(6.dp))
            FaceToggleRow(
                title = "Spoken Intruder Warning",
                subtitle = "Venom AI warns unauthorized user out loud immediately",
                checked = config.spokenIntruderWarning,
                onCheckedChange = { v -> saveConfig { it.copy(spokenIntruderWarning = v) } }
            )
            Spacer(modifier = Modifier.height(6.dp))
            FaceToggleRow(
                title = "Instant Owner Return Voice Report",
                subtitle = "Reports all unauthorized attempts & saved photos the moment Owner returns",
                checked = config.ownerReturnVoiceReport,
                onCheckedChange = { v -> saveConfig { it.copy(ownerReturnVoiceReport = v) } }
            )
            Spacer(modifier = Modifier.height(6.dp))
            FaceToggleRow(
                title = "Strict Eyes-Open Liveness Check",
                subtitle = "Blocks closed-eye or static fake photos (Threshold >= 78%)",
                checked = config.requireEyesOpenLiveness,
                onCheckedChange = { v -> saveConfig { it.copy(requireEyesOpenLiveness = v) } }
            )

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Warning & Owner Report Language",
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextSecondary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Hinglish", "Hindi", "English").forEach { lang ->
                    val selected = config.language == lang
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) VenomColors.VioletAccent.copy(alpha = 0.25f) else Color(0x14475569))
                            .border(1.dp, if (selected) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle, RoundedCornerShape(999.dp))
                            .clickable { saveConfig { it.copy(language = lang) } }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = lang,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) VenomColors.TextPrimary else VenomColors.TextSecondary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        // 4. Intruder Capture Log & Owner Report
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Intruder Capture Log (${intruders.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                if (intruders.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Speak Report",
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.CyanAccent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                FaceGuardVoiceAnnouncer.speakOwnerReturnReport(context, intruders, config.language)
                                OwnerFaceLockStore.markAllIntrudersReported(context)
                                refreshAll()
                            }
                        )
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.CrimsonAccent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                OwnerFaceLockStore.clearIntruderEvents(context)
                                refreshAll()
                                onFeedback("Intruder log cleared.")
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (intruders.isEmpty()) {
                Text(
                    text = "No unauthorized attempts detected. Your phone is safe!",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.EmeraldAccent
                )
            } else {
                val fmt = remember { SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.getDefault()) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    intruders.take(15).forEach { ev ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x16EF4444))
                                .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Unauthorized Face (${ev.similarityPercent}% match)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = VenomColors.CrimsonAccent,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (ev.reportedToOwner) "Reported" else "NEW",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (ev.reportedToOwner) VenomColors.TextMuted else VenomColors.AmberAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "${ev.triggerSource} • ${fmt.format(Date(ev.timestampMs))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextSecondary
                            )
                            if (ev.galleryPhotoPath.isNotBlank()) {
                                Text(
                                    text = "Saved in Gallery: ${ev.galleryPhotoPath}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.EmeraldAccent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FaceToggleRow(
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
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextMuted
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = VenomColors.VioletAccent)
        )
    }
}
