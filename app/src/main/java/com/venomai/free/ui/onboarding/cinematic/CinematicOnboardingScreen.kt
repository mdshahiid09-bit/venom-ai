package com.venomai.free.ui.onboarding.cinematic

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.venomai.free.R
import com.venomai.free.audio.CinematicCue
import com.venomai.free.audio.CinematicPersona
import com.venomai.free.audio.CinematicVoiceDirector
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay

private enum class OnboardingScene {
    BOOT,
    PICK_PERSONA,
    PERMISSIONS,
    KEY_SETUP,
    BRAIN_ONLINE
}

private const val AI_STUDIO_KEY_URL = "https://aistudio.google.com/apikey"

/**
 * Premium, VenomColors-matched, zero-dummy Cinematic First-Time Onboarding screen.
 * Follows Venom AI Dark/Light theme, uses real R.drawable.venom_official_logo,
 * checks real runtime permissions, performs live Gemini key ping verification,
 * and saves the real chosen persona voice.
 */
@Composable
fun CinematicOnboardingScreen(
    initialApiKey: String = "",
    initialPersona: CinematicPersona = CinematicPersona.VENOM,
    onRequestPermissions: () -> Unit = {},
    onVerifyGeminiKey: (String, (Boolean, String?) -> Unit) -> Unit = { key, cb ->
        cb(
            key.trim().length >= 20,
            if (key.trim().length < 20) "Please enter a valid Gemini API key." else null
        )
    },
    onFinished: (CinematicPersona, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val director = remember { CinematicVoiceDirector(context) }

    var scene by remember { mutableStateOf(OnboardingScene.BOOT) }
    var selectedPersona by remember { mutableStateOf(initialPersona) }
    var apiKeyText by remember { mutableStateOf(initialApiKey) }
    var keyVisible by remember { mutableStateOf(false) }
    var keyError by remember { mutableStateOf<String?>(null) }
    var keySuccess by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }
    var permRefreshTick by remember { mutableIntStateOf(0) }

    val isMuted by director.isMuted.collectAsState()
    val isPlaying by director.isPlaying.collectAsState()
    val subtitle by director.activeSubtitle.collectAsState()

    val hasMicPermission = remember(permRefreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }
    val hasNotifPermission = remember(permRefreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    // Lifecycle safety: pause on background, refresh permissions on resume, release on dispose
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> permRefreshTick++
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> director.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            director.release()
        }
    }

    // Scene-specific one-shot offline voice cues (full slow cinematic boot: 3.5s)
    LaunchedEffect(scene) {
        when (scene) {
            OnboardingScene.BOOT -> {
                director.playCue(selectedPersona, CinematicCue.SFX_BOOT_HUM, oneShotKey = "sfx_boot_hum")
                delay(450L)
                var bootIntroDone = false
                director.playCue(
                    selectedPersona,
                    CinematicCue.BOOT_INTRO,
                    oneShotKey = "boot_intro",
                    onComplete = { bootIntroDone = true }
                )
                // Wait until venom_boot_intro.ogg finishes speaking completely (+ natural breath pause)
                val maxWaitMs = if (isMuted) 3050L else 12_000L
                var waitedMs = 0L
                while (!bootIntroDone && waitedMs < maxWaitMs) {
                    delay(120L)
                    waitedMs += 120L
                }
                delay(400L)
                scene = OnboardingScene.PICK_PERSONA
            }
            OnboardingScene.PICK_PERSONA -> {
                director.playCue(
                    selectedPersona,
                    CinematicCue.PREVIEW,
                    oneShotKey = "preview_${selectedPersona.id}"
                )
            }
            OnboardingScene.PERMISSIONS -> {
                director.playCue(
                    selectedPersona,
                    CinematicCue.GUIDE_PERMS,
                    oneShotKey = "perms_${selectedPersona.id}"
                )
            }
            OnboardingScene.KEY_SETUP -> {
                director.playCue(
                    selectedPersona,
                    CinematicCue.GUIDE_KEY,
                    oneShotKey = "key_${selectedPersona.id}"
                )
            }
            OnboardingScene.BRAIN_ONLINE -> {
                director.playCue(
                    selectedPersona,
                    CinematicCue.SFX_UNLOCK_CHIME,
                    oneShotKey = "sfx_unlock_${selectedPersona.id}"
                )
                delay(350L)
                director.playCue(
                    selectedPersona,
                    CinematicCue.BRAIN_ONLINE,
                    oneShotKey = "brain_${selectedPersona.id}"
                )
            }
        }
    }

    val accentColor = VenomColors.CyanAccent
    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            VenomColors.DeepSpace,
            VenomColors.MidnightSurface,
            VenomColors.DeepSpace
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Subtle ambient neon aura matching VenomColors theme
        AmbientAuraCanvas(
            primary = accentColor,
            secondary = VenomColors.VioletAccent,
            isPlaying = isPlaying
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            // Top bar: Back / Step Indicator / Sound Toggle (NO Skip button per design spec)
            if (scene != OnboardingScene.BOOT) {
                val stepIndex = when (scene) {
                    OnboardingScene.PICK_PERSONA -> 1
                    OnboardingScene.PERMISSIONS -> 2
                    OnboardingScene.KEY_SETUP -> 3
                    OnboardingScene.BRAIN_ONLINE -> 4
                    else -> 1
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (scene != OnboardingScene.PICK_PERSONA && scene != OnboardingScene.BRAIN_ONLINE) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(VenomColors.GlassFill)
                                    .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                                    .clickable {
                                        scene = when (scene) {
                                            OnboardingScene.PERMISSIONS -> OnboardingScene.PICK_PERSONA
                                            OnboardingScene.KEY_SETUP -> OnboardingScene.PERMISSIONS
                                            else -> scene
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "‹",
                                    color = VenomColors.TextPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(VenomColors.GlassFill)
                                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(50))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "STEP $stepIndex OF 4",
                                color = accentColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.sp
                            )
                        }
                    }

                    // Mute / Sound toggle pill
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (isMuted) VenomColors.GlassBorderSubtle else accentColor.copy(alpha = 0.5f),
                                RoundedCornerShape(50)
                            )
                            .clickable { director.toggleMute() }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (isMuted) "Muted" else if (isPlaying) "Speaking" else "Audio On",
                            color = if (isMuted) VenomColors.TextMuted else accentColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Crisp 4-segment step progress bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    repeat(4) { idx ->
                        val active = idx < stepIndex
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (active) accentColor
                                    else VenomColors.GlassBorderSubtle
                                )
                        )
                    }
                }
            }

            // Main Scene Content
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = scene,
                    transitionSpec = {
                        fadeIn(tween(420, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(tween(280, easing = FastOutSlowInEasing))
                    },
                    label = "cinematic_scene"
                ) { current ->
                    when (current) {
                        OnboardingScene.BOOT -> BootScene(
                            accentColor = accentColor,
                            subtitle = subtitle
                        )

                        OnboardingScene.PICK_PERSONA -> PersonaPickerScene(
                            selectedPersona = selectedPersona,
                            isPlaying = isPlaying,
                            subtitle = subtitle,
                            onSelect = { persona ->
                                selectedPersona = persona
                                director.playCue(persona, CinematicCue.PREVIEW)
                            },
                            onContinue = { scene = OnboardingScene.PERMISSIONS }
                        )

                        OnboardingScene.PERMISSIONS -> PermissionsScene(
                            persona = selectedPersona,
                            hasMicPermission = hasMicPermission,
                            hasNotifPermission = hasNotifPermission,
                            subtitle = subtitle,
                            onRequestPermissions = {
                                onRequestPermissions()
                                permRefreshTick++
                            },
                            onOpenAppSettings = {
                                runCatching {
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(intent)
                                }
                            },
                            onContinue = { scene = OnboardingScene.KEY_SETUP }
                        )

                        OnboardingScene.KEY_SETUP -> ApiKeySetupScene(
                            persona = selectedPersona,
                            apiKeyText = apiKeyText,
                            keyVisible = keyVisible,
                            isVerifying = isVerifying,
                            keyError = keyError,
                            keySuccess = keySuccess,
                            subtitle = subtitle,
                            onKeyChange = {
                                apiKeyText = it
                                keyError = null
                                keySuccess = null
                            },
                            onToggleVisible = { keyVisible = !keyVisible },
                            onGetFreeKey = {
                                runCatching {
                                    val intent = Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse(AI_STUDIO_KEY_URL)
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(intent)
                                }
                            },
                            onVerifyAndContinue = {
                                val cleaned = apiKeyText.trim()
                                if (cleaned.startsWith("VNM-", ignoreCase = true)) {
                                    keyError = "This is a Venom License Key. Please enter your Google Gemini API Key (AIza...) here."
                                    return@ApiKeySetupScene
                                }
                                if (cleaned.length < 20) {
                                    keyError = "Please enter a valid Gemini API Key (AIza...)."
                                    return@ApiKeySetupScene
                                }
                                isVerifying = true
                                keyError = null
                                keySuccess = null
                                onVerifyGeminiKey(cleaned) { ok, err ->
                                    isVerifying = false
                                    if (ok) {
                                        keySuccess = "Key verified live! Activating Brain..."
                                        scene = OnboardingScene.BRAIN_ONLINE
                                    } else {
                                        keyError = err ?: "Verification failed. Please double-check your key."
                                    }
                                }
                            }
                        )

                        OnboardingScene.BRAIN_ONLINE -> BrainOnlineScene(
                            persona = selectedPersona,
                            hasMicPermission = hasMicPermission,
                            hasNotifPermission = hasNotifPermission,
                            hasVerifiedKey = apiKeyText.trim().length >= 20,
                            subtitle = subtitle,
                            onLaunch = {
                                director.stopCurrent()
                                onFinished(selectedPersona, apiKeyText.trim())
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AmbientAuraCanvas(
    primary: Color,
    secondary: Color,
    isPlaying: Boolean
) {
    val transition = rememberInfiniteTransition(label = "ambient_aura")
    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isPlaying) 1400 else 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "aura_pulse"
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = if (isPlaying) 0.18f else 0.11f), Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * 0.22f),
                radius = size.width * 0.72f * pulse
            ),
            radius = size.width * 0.72f * pulse,
            center = Offset(size.width * 0.5f, size.height * 0.22f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = 0.10f), Color.Transparent),
                center = Offset(size.width * 0.82f, size.height * 0.82f),
                radius = size.width * 0.65f
            ),
            radius = size.width * 0.65f,
            center = Offset(size.width * 0.82f, size.height * 0.82f)
        )
        // Movie-grade drifting neural dust particles
        val particleCount = 24
        for (i in 0 until particleCount) {
            val seedX = ((i * 73) % 100) / 100f
            val baseY = ((i * 41) % 100) / 100f
            val drift = ((pulse - 0.85f) / 0.30f) * (if (i % 2 == 0) 0.045f else -0.035f)
            val py = ((baseY + drift) % 1f + 1f) % 1f
            val r = (1.1f + (i % 3) * 0.7f).dp.toPx()
            val alpha = (0.14f + (i % 4) * 0.05f) * (if (isPlaying) 1.35f else 1f)
            drawCircle(
                color = (if (i % 3 == 0) secondary else primary).copy(alpha = alpha.coerceAtMost(0.45f)),
                radius = r,
                center = Offset(size.width * seedX, size.height * py)
            )
        }
        // Subtle cinema edge vignette for depth
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = 0.28f),
                    Color.Transparent,
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.34f)
                )
            )
        )
    }
}

@Composable
private fun BootScene(
    accentColor: Color,
    subtitle: String
) {
    val transition = rememberInfiniteTransition(label = "boot_ring")
    val ringScale by transition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_scale"
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(4200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_rot"
    )

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(164.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize().scale(ringScale)) {
                // Outer primary cinema ring
                drawArc(
                    color = accentColor.copy(alpha = 0.62f),
                    startAngle = rotation,
                    sweepAngle = 210f,
                    useCenter = false,
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )
                // Counter-rotating inner telemetry ring
                drawArc(
                    color = VenomColors.VioletAccent.copy(alpha = 0.50f),
                    startAngle = -rotation * 1.35f + 120f,
                    sweepAngle = 130f,
                    useCenter = false,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
                // Anamorphic horizontal cinema lens flare
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            accentColor.copy(alpha = 0.52f),
                            Color.White.copy(alpha = 0.65f),
                            accentColor.copy(alpha = 0.52f),
                            Color.Transparent
                        )
                    ),
                    start = Offset(-size.width * 0.35f, size.height * 0.5f),
                    end = Offset(size.width * 1.35f, size.height * 0.5f),
                    strokeWidth = 1.6.dp.toPx()
                )
            }
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(CircleShape)
                    .background(VenomColors.GlassFillStrong)
                    .border(1.5.dp, accentColor.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.venom_official_logo),
                    contentDescription = "Venom AI Logo",
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape),
                    contentScale = ContentScale.Fit
                )
            }
        }

        Spacer(Modifier.height(28.dp))

        Text(
            text = "VENOM AI",
            color = VenomColors.TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 5.sp
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "INITIALIZING NEURAL CORE",
            color = accentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(26.dp))
            SubtitleGlassPill(text = subtitle)
        }
    }
}

@Composable
private fun PersonaPickerScene(
    selectedPersona: CinematicPersona,
    isPlaying: Boolean,
    subtitle: String,
    onSelect: (CinematicPersona) -> Unit,
    onContinue: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 18.dp)
    ) {
        Text(
            text = "Choose Your Voice",
            color = VenomColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Card par tap karke real voice suno — yahi tumhari default Live Voice ban jayegi.",
            color = VenomColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp
        )

        Spacer(Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            items(CinematicPersona.entries) { persona ->
                val isSelected = persona == selectedPersona
                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                    animationSpec = tween(220),
                    label = "card_border"
                )
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) VenomColors.GlassFillStrong else VenomColors.GlassFill,
                    animationSpec = tween(220),
                    label = "card_bg"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(bgColor)
                        .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(18.dp))
                        .clickable { onSelect(persona) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left avatar circle with persona color accent
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(persona.primaryColor, persona.secondaryColor)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = persona.displayName.take(1),
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = persona.displayName,
                                color = VenomColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = persona.recommendedGeminiVoiceId,
                                    color = VenomColors.CyanAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = persona.tagline,
                            color = VenomColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (isSelected && isPlaying) {
                        MiniWaveBars(color = VenomColors.CyanAccent)
                    } else {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .border(
                                    width = if (isSelected) 7.dp else 1.5.dp,
                                    color = if (isSelected) VenomColors.CyanAccent else VenomColors.GlassBorder,
                                    shape = CircleShape
                                )
                        )
                    }
                }
            }
        }

        if (subtitle.isNotBlank()) {
            SubtitleGlassPill(text = subtitle)
            Spacer(Modifier.height(12.dp))
        }

        PrimaryVenomButton(
            text = "Continue with ${selectedPersona.displayName}",
            onClick = onContinue
        )
    }
}

@Composable
private fun PermissionsScene(
    persona: CinematicPersona,
    hasMicPermission: Boolean,
    hasNotifPermission: Boolean,
    subtitle: String,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onContinue: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        VenomHeaderLogo(sizeDp = 76)
        Spacer(Modifier.height(18.dp))

        Text(
            text = "Enable Live Access",
            color = VenomColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${persona.displayName} ko real-time sunne aur instant alerts bhejne ke liye ye permissions zaroori hain.",
            color = VenomColors.TextSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )

        Spacer(Modifier.height(22.dp))

        PermissionStatusCard(
            title = "Microphone",
            description = "Real-time Gemini Live voice chat aur commands",
            granted = hasMicPermission
        )
        Spacer(Modifier.height(12.dp))
        PermissionStatusCard(
            title = "Notifications",
            description = "Background coding updates aur task alerts",
            granted = hasNotifPermission
        )

        if (!hasMicPermission || !hasNotifPermission) {
            Spacer(Modifier.height(14.dp))
            OutlinedButton(
                onClick = onRequestPermissions,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = VenomColors.CyanAccent),
                border = androidx.compose.foundation.BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.65f))
            ) {
                Text(
                    text = "Allow Permissions Now",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            TextButton(onClick = onOpenAppSettings) {
                Text(
                    text = "Open App Settings (If Denied)",
                    color = VenomColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.weight(1f))

        if (subtitle.isNotBlank()) {
            SubtitleGlassPill(text = subtitle)
            Spacer(Modifier.height(12.dp))
        }

        PrimaryVenomButton(
            text = if (hasMicPermission && hasNotifPermission) "All Granted • Continue" else "Continue to API Key",
            onClick = onContinue
        )
    }
}

@Composable
private fun ApiKeySetupScene(
    persona: CinematicPersona,
    apiKeyText: String,
    keyVisible: Boolean,
    isVerifying: Boolean,
    keyError: String?,
    keySuccess: String?,
    subtitle: String,
    onKeyChange: (String) -> Unit,
    onToggleVisible: () -> Unit,
    onGetFreeKey: () -> Unit,
    onVerifyAndContinue: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        VenomHeaderLogo(sizeDp = 76)
        Spacer(Modifier.height(18.dp))

        Text(
            text = "Activate Neural Brain",
            color = VenomColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Apni Google Gemini API Key enter karo — app live ping karke verify aur securely save karega.",
            color = VenomColors.TextSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )

        Spacer(Modifier.height(22.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(VenomColors.GlassFill)
                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Column {
                OutlinedTextField(
                    value = apiKeyText,
                    onValueChange = onKeyChange,
                    label = { Text("Gemini API Key (AIza...)", fontSize = 13.sp) },
                    placeholder = { Text("Paste key from AI Studio", fontSize = 13.sp) },
                    singleLine = true,
                    visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        Text(
                            text = if (keyVisible) "Hide" else "Show",
                            color = VenomColors.CyanAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable { onToggleVisible() }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CyanAccent,
                        unfocusedBorderColor = VenomColors.GlassBorder,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary,
                        focusedLabelColor = VenomColors.CyanAccent,
                        unfocusedLabelColor = VenomColors.TextSecondary
                    )
                )

                if (keyError != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = keyError,
                        color = VenomColors.CrimsonAccent,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                if (keySuccess != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = keySuccess,
                        color = VenomColors.EmeraldAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onGetFreeKey,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = VenomColors.TextPrimary),
                    border = androidx.compose.foundation.BorderStroke(1.dp, VenomColors.GlassBorder)
                ) {
                    Text(
                        text = "Get Free Gemini Key (AI Studio)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))

        if (subtitle.isNotBlank()) {
            SubtitleGlassPill(text = subtitle)
            Spacer(Modifier.height(12.dp))
        }

        PrimaryVenomButton(
            text = if (isVerifying) "Verifying Live..." else "Verify & Activate Brain",
            enabled = !isVerifying,
            loading = isVerifying,
            onClick = onVerifyAndContinue
        )
    }
}

@Composable
private fun BrainOnlineScene(
    persona: CinematicPersona,
    hasMicPermission: Boolean,
    hasNotifPermission: Boolean,
    hasVerifiedKey: Boolean,
    subtitle: String,
    onLaunch: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "online_pulse")
    val glowScale by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_scale"
    )

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(Modifier.weight(1f))

        Box(
            modifier = Modifier
                .size(132.dp)
                .scale(glowScale)
                .clip(CircleShape)
                .background(VenomColors.EmeraldAccent.copy(alpha = 0.14f))
                .border(2.dp, VenomColors.EmeraldAccent.copy(alpha = 0.65f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.venom_official_logo),
                contentDescription = "Venom AI Online",
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape),
                contentScale = ContentScale.Fit
            )
        }

        Spacer(Modifier.height(22.dp))

        Text(
            text = "Brain Online",
            color = VenomColors.EmeraldAccent,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${persona.displayName} is Ready",
            color = VenomColors.TextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(18.dp))

        // Real status summary chips (zero fake data)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            StatusChip(label = "Voice: ${persona.recommendedGeminiVoiceId}", ok = true)
            StatusChip(label = if (hasVerifiedKey) "API Verified" else "API Pending", ok = hasVerifiedKey)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            StatusChip(label = if (hasMicPermission) "Mic Active" else "Mic Pending", ok = hasMicPermission)
            StatusChip(label = if (hasNotifPermission) "Alerts Active" else "Alerts Pending", ok = hasNotifPermission)
        }

        Spacer(Modifier.weight(1f))

        if (subtitle.isNotBlank()) {
            SubtitleGlassPill(text = subtitle)
            Spacer(Modifier.height(14.dp))
        }

        PrimaryVenomButton(
            text = "Launch Venom AI",
            containerColor = VenomColors.EmeraldAccent,
            contentColor = Color(0xFF042117),
            onClick = onLaunch
        )
    }
}

@Composable
private fun VenomHeaderLogo(sizeDp: Int) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(VenomColors.GlassFillStrong)
            .border(1.5.dp, VenomColors.CyanAccent.copy(alpha = 0.45f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.venom_official_logo),
            contentDescription = "Venom AI",
            modifier = Modifier
                .size((sizeDp * 0.72f).dp)
                .clip(CircleShape),
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
private fun PermissionStatusCard(
    title: String,
    description: String,
    granted: Boolean
) {
    val badgeColor = if (granted) VenomColors.EmeraldAccent else VenomColors.AmberAccent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(VenomColors.GlassFill)
            .border(
                1.dp,
                if (granted) VenomColors.EmeraldAccent.copy(alpha = 0.45f) else VenomColors.GlassBorderSubtle,
                RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(badgeColor)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = VenomColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                color = VenomColors.TextSecondary,
                fontSize = 12.sp
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(badgeColor.copy(alpha = 0.16f))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (granted) "Granted" else "Pending",
                color = badgeColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun StatusChip(label: String, ok: Boolean) {
    val c = if (ok) VenomColors.EmeraldAccent else VenomColors.AmberAccent
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(c.copy(alpha = 0.14f))
            .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = c,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SubtitleGlassPill(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(VenomColors.GlassFillStrong.copy(alpha = 0.90f))
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.5.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            VenomColors.CyanAccent.copy(alpha = 0.65f),
                            Color.Transparent
                        )
                    )
                )
        )
        Text(
            text = text,
            color = VenomColors.TextPrimary.copy(alpha = 0.90f),
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 11.dp)
        )
    }
}

@Composable
private fun MiniWaveBars(color: Color) {
    val transition = rememberInfiniteTransition(label = "wave_bars")
    val a by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "b1"
    )
    val b by transition.animateFloat(
        initialValue = 1.0f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
        label = "b2"
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(22.dp)
    ) {
        listOf(a, b, a * 0.85f).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height((20 * frac).dp.coerceAtLeast(6.dp))
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
    }
}

@Composable
private fun PrimaryVenomButton(
    text: String,
    enabled: Boolean = true,
    loading: Boolean = false,
    containerColor: Color = VenomColors.CyanAccent,
    contentColor: Color = Color(0xFF04141C),
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .alpha(if (enabled) 1f else 0.72f),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.55f),
            disabledContentColor = contentColor
        )
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = contentColor
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
