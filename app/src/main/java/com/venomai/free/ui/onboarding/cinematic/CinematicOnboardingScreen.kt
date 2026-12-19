package com.venomai.free.ui.onboarding.cinematic

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.venomai.free.audio.CinematicCue
import com.venomai.free.audio.CinematicPersona
import com.venomai.free.audio.CinematicVoiceDirector
import kotlinx.coroutines.delay

private enum class OnboardingScene {
    BOOT,
    PICK_PERSONA,
    PERMISSIONS,
    KEY_SETUP,
    BRAIN_ONLINE
}

/**
 * Standalone, zero-dependency, crash-safe Cinematic First-Time Onboarding screen.
 * Safe to wire directly into MainActivity / AppNav whenever ready.
 */
@Composable
fun CinematicOnboardingScreen(
    onRequestPermissions: () -> Unit = {},
    onVerifyGeminiKey: (String, (Boolean, String?) -> Unit) -> Unit = { key, cb ->
        cb(key.trim().length >= 20, if (key.trim().length < 20) "Valid Gemini API key enter karo." else null)
    },
    onFinished: (CinematicPersona) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val director = remember { CinematicVoiceDirector(context) }

    var scene by remember { mutableStateOf(OnboardingScene.BOOT) }
    var selectedPersona by remember { mutableStateOf(CinematicPersona.VENOM) }
    var apiKeyText by remember { mutableStateOf("") }
    var keyError by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }

    val isMuted by director.isMuted.collectAsState()
    val subtitle by director.activeSubtitle.collectAsState()

    // Lifecycle safety: pause on background, release completely on dispose
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                director.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            director.release()
        }
    }

    // Scene-specific one-shot offline voice cues
    LaunchedEffect(scene) {
        when (scene) {
            OnboardingScene.BOOT -> {
                director.playCue(selectedPersona, CinematicCue.BOOT_INTRO, oneShotKey = "boot_intro")
                delay(2800L)
                scene = OnboardingScene.PICK_PERSONA
            }
            OnboardingScene.PICK_PERSONA -> {
                director.playCue(selectedPersona, CinematicCue.PREVIEW, oneShotKey = "preview_${selectedPersona.id}")
            }
            OnboardingScene.PERMISSIONS -> {
                director.playCue(selectedPersona, CinematicCue.GUIDE_PERMS, oneShotKey = "perms_${selectedPersona.id}")
            }
            OnboardingScene.KEY_SETUP -> {
                director.playCue(selectedPersona, CinematicCue.GUIDE_KEY, oneShotKey = "key_${selectedPersona.id}")
            }
            OnboardingScene.BRAIN_ONLINE -> {
                director.playCue(selectedPersona, CinematicCue.SFX_UNLOCK_CHIME, oneShotKey = "unlock_chime")
                director.playCue(selectedPersona, CinematicCue.BRAIN_ONLINE, oneShotKey = "brain_online_${selectedPersona.id}")
            }
        }
    }

    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF05070D),
            Color(0xFF090D1A),
            Color(0xFF040509)
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Subtle Ambient Aura Orb Glow
        CinematicEnergyOrb(
            primary = selectedPersona.primaryColor,
            secondary = selectedPersona.secondaryColor,
            celebrate = scene == OnboardingScene.BRAIN_ONLINE,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 64.dp)
                .size(220.dp)
        )

        // Always-available Mute & Skip top controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "VENOM AI",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.5.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { director.toggleMute() }) {
                    Text(
                        text = if (isMuted) "Muted" else "Sound ON",
                        color = if (isMuted) Color(0xFF94A3B8) else selectedPersona.primaryColor,
                        fontSize = 13.sp
                    )
                }
                if (scene != OnboardingScene.BRAIN_ONLINE) {
                    TextButton(
                        onClick = {
                            director.stopCurrent()
                            CinematicVoiceDirector.markOnboardingCompleted(context, selectedPersona)
                            onFinished(selectedPersona)
                        }
                    ) {
                        Text("Skip", color = Color(0xFF94A3B8), fontSize = 13.sp)
                    }
                }
            }
        }

        // Main Animated Scene Body
        AnimatedContent(
            targetState = scene,
            transitionSpec = { fadeIn(tween(380)) togetherWith fadeOut(tween(260)) },
            label = "cinematic_scene",
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 270.dp, start = 20.dp, end = 20.dp, bottom = 20.dp)
        ) { current ->
            when (current) {
                OnboardingScene.BOOT -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "INITIALIZING CORE",
                            color = selectedPersona.primaryColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 3.sp
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = subtitle.ifBlank { "System online... apna companion chuno." },
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 17.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 25.sp
                        )
                    }
                }

                OnboardingScene.PICK_PERSONA -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = "Apna AI Companion Chuno",
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = subtitle.ifBlank { selectedPersona.previewSubtitle },
                            color = selectedPersona.primaryColor.copy(alpha = 0.92f),
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                        Spacer(Modifier.height(14.dp))
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 12.dp)
                        ) {
                            items(CinematicPersona.entries) { persona ->
                                val active = persona == selectedPersona
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (active) persona.primaryColor.copy(alpha = 0.14f)
                                            else Color.White.copy(alpha = 0.05f)
                                        )
                                        .border(
                                            width = if (active) 1.4.dp else 1.dp,
                                            color = if (active) persona.primaryColor else Color.White.copy(alpha = 0.10f),
                                            shape = RoundedCornerShape(16.dp)
                                        )
                                        .clickable {
                                            selectedPersona = persona
                                            director.playCue(persona, CinematicCue.PREVIEW)
                                        }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(persona.primaryColor)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = persona.displayName,
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp
                                        )
                                        Text(
                                            text = "${persona.tagline} • ${persona.voiceStyle}",
                                            color = Color(0xFF94A3B8),
                                            fontSize = 12.sp
                                        )
                                    }
                                    if (active) {
                                        Text(
                                            text = "Active",
                                            color = persona.primaryColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { scene = OnboardingScene.PERMISSIONS },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = selectedPersona.primaryColor,
                                contentColor = Color(0xFF04070D)
                            )
                        ) {
                            Text("Continue with ${selectedPersona.displayName}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }

                OnboardingScene.PERMISSIONS -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Voice & Alerts Ready",
                            color = Color.White,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = subtitle.ifBlank { selectedPersona.guidePermsSubtitle },
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 22.sp
                        )
                        Spacer(Modifier.height(28.dp))
                        Button(
                            onClick = {
                                onRequestPermissions()
                                director.playCue(selectedPersona, CinematicCue.SFX_UNLOCK_CHIME)
                                scene = OnboardingScene.KEY_SETUP
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = selectedPersona.primaryColor,
                                contentColor = Color(0xFF04070D)
                            )
                        ) {
                            Text("Allow Permissions", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { scene = OnboardingScene.KEY_SETUP }) {
                            Text("Abhi skip karo", color = Color(0xFF94A3B8), fontSize = 13.sp)
                        }
                    }
                }

                OnboardingScene.KEY_SETUP -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Activate AI Brain",
                            color = Color.White,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = subtitle.ifBlank { selectedPersona.guideKeySubtitle },
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 21.sp
                        )
                        Spacer(Modifier.height(20.dp))
                        OutlinedTextField(
                            value = apiKeyText,
                            onValueChange = {
                                apiKeyText = it
                                keyError = null
                            },
                            label = { Text("Gemini API Key") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            isError = keyError != null,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = selectedPersona.primaryColor,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )
                        if (keyError != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(keyError.orEmpty(), color = Color(0xFFF87171), fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(18.dp))
                        Button(
                            enabled = !isVerifying,
                            onClick = {
                                isVerifying = true
                                keyError = null
                                onVerifyGeminiKey(apiKeyText.trim()) { ok, err ->
                                    isVerifying = false
                                    if (ok) {
                                        scene = OnboardingScene.BRAIN_ONLINE
                                    } else {
                                        keyError = err ?: "Key verify nahi hui."
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = selectedPersona.primaryColor,
                                contentColor = Color(0xFF04070D)
                            )
                        ) {
                            Text(
                                text = if (isVerifying) "Verifying..." else "Verify & Wake Up",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                    }
                }

                OnboardingScene.BRAIN_ONLINE -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "${selectedPersona.displayName} IS ALIVE",
                            color = selectedPersona.primaryColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.8.sp
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = selectedPersona.brainOnlineSubtitle,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            lineHeight = 29.sp
                        )
                        Spacer(Modifier.height(30.dp))
                        Button(
                            onClick = {
                                director.stopCurrent()
                                CinematicVoiceDirector.markOnboardingCompleted(context, selectedPersona)
                                onFinished(selectedPersona)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = selectedPersona.primaryColor,
                                contentColor = Color(0xFF04070D)
                            )
                        ) {
                            Text("Enter Venom AI", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CinematicEnergyOrb(
    primary: Color,
    secondary: Color,
    celebrate: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "orb_pulse")
    val pulse by transition.animateFloat(
        initialValue = if (celebrate) 0.88f else 0.92f,
        targetValue = if (celebrate) 1.18f else 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (celebrate) 900 else 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = size.minDimension * 0.34f * pulse
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.42f), secondary.copy(alpha = 0.14f), Color.Transparent),
                center = center,
                radius = baseRadius * 1.95f
            ),
            radius = baseRadius * 1.95f,
            center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.88f), primary, secondary.copy(alpha = 0.85f)),
                center = Offset(center.x - baseRadius * 0.22f, center.y - baseRadius * 0.22f),
                radius = baseRadius
            ),
            radius = baseRadius,
            center = center
        )
    }
}
