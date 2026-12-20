package com.venomai.free.notes

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.venomai.free.R
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin

private data class NotesIntroScene(
    val sceneTag: String,
    val title: String,
    val subtitle: String,
    val rawResId: Int,
    val fallbackDurationMs: Long
)

private val NOTES_INTRO_SCENES = listOf(
    NotesIntroScene(
        sceneTag = "SCENE 01 • OFFLINE VAULT",
        title = "Venom Notes Studio",
        subtitle = "Hello Boss, main hoon Venom. Yeh naya Notes Studio sirf aapke kaam ko fast aur clean banane ke liye banaya hai. Aapka har note sirf aapke phone mein safe rahega, bina kisi internet ya cloud ke.",
        rawResId = R.raw.notes_intro_1,
        fallbackDurationMs = 13200L
    ),
    NotesIntroScene(
        sceneTag = "SCENE 02 • AI & KEYBOARD",
        title = "Bolkar Likho, Clean Pao",
        subtitle = "Jo bhi dimaag mein ho, bolkar likhwa lo ya khud likh lo. Formatting ki tension chhod do, main sab kuch neat aur readable bana kar Venom Keyboard se seedha type kar dunga.",
        rawResId = R.raw.notes_intro_2,
        fallbackDurationMs = 10800L
    ),
    NotesIntroScene(
        sceneTag = "SCENE 03 • ONE-TAP EXPORT",
        title = "Ready For Action",
        subtitle = "Kaam khatam hote hi ek tap mein text, markdown ya PDF file aapke File Manager mein save ho jayegi. Notes Studio online hai, shuru karte hain.",
        rawResId = R.raw.notes_intro_3,
        fallbackDurationMs = 8600L
    )
)

object VenomNotesIntroPrefs {
    private const val PREFS = "venom_notes_studio_prefs"
    private const val KEY_SEEN_V2 = "notes_cinematic_intro_seen_v2"

    fun hasSeenIntro(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SEEN_V2, false)

    fun markSeen(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SEEN_V2, true).apply()
    }
}

/**
 * Full-screen Venom-themed cinematic intro using existing VenomColors tokens and full edge-to-edge
 * window insets. Keeps static R.raw.notes_intro_1/2/3 playback and pref key completely unchanged.
 */
@Composable
fun VenomNotesIntroOverlay(
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    var sceneIndex by remember { mutableIntStateOf(0) }
    var isMuted by remember { mutableStateOf(false) }
    var audioPlaying by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val scene = NOTES_INTRO_SCENES[sceneIndex]
    val primaryAccent = VenomColors.VioletAccent
    val secondaryAccent = VenomColors.CyanAccent

    fun releasePlayer() {
        runCatching {
            mediaPlayer?.setOnCompletionListener(null)
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        audioPlaying = false
    }

    fun finishIntro() {
        releasePlayer()
        VenomNotesIntroPrefs.markSeen(context)
        onFinished()
    }

    fun advanceOrFinish() {
        if (sceneIndex < NOTES_INTRO_SCENES.lastIndex) {
            sceneIndex += 1
        } else {
            finishIntro()
        }
    }

    fun playStaticCue(resId: Int, muted: Boolean, onCompleted: () -> Unit): Boolean {
        releasePlayer()
        return runCatching {
            val afd = context.resources.openRawResourceFd(resId) ?: return@runCatching false
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            val vol = if (muted) 0f else 1f
            mp.setVolume(vol, vol)
            mp.setOnCompletionListener {
                audioPlaying = false
                onCompleted()
            }
            mp.prepare()
            mp.start()
            mediaPlayer = mp
            audioPlaying = !muted
            true
        }.getOrDefault(false)
    }

    // System back on Intro returns straight to Notes List cleanly
    BackHandler(enabled = true) {
        finishIntro()
    }

    LaunchedEffect(isMuted) {
        val vol = if (isMuted) 0f else 1f
        runCatching { mediaPlayer?.setVolume(vol, vol) }
        if (mediaPlayer != null) audioPlaying = !isMuted
    }

    LaunchedEffect(sceneIndex) {
        var autoAdvanced = false
        val started = playStaticCue(scene.rawResId, isMuted) {
            if (!autoAdvanced) {
                autoAdvanced = true
                advanceOrFinish()
            }
        }
        delay(if (started) scene.fallbackDurationMs + 2500L else scene.fallbackDurationMs)
        if (!autoAdvanced) {
            autoAdvanced = true
            advanceOrFinish()
        }
    }

    DisposableEffect(Unit) {
        onDispose { releasePlayer() }
    }

    val waveTransition = rememberInfiniteTransition(label = "notes_intro_wave")
    val wavePhase by waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val glowScale by waveTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(50f)
            .background(
                Brush.verticalGradient(
                    listOf(
                        VenomColors.DeepSpace,
                        VenomColors.MidnightSurface,
                        VenomColors.DeepSpace
                    )
                )
            )
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        // Top controls bar — crisp icon + skip, zero cramped pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(primaryAccent.copy(alpha = 0.14f))
                    .border(1.dp, primaryAccent.copy(alpha = 0.42f), RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (audioPlaying) secondaryAccent else VenomColors.TextMuted)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isMuted) "MUTED" else if (audioPlaying) "VOICE • OFFLINE" else "VENOM NOTES",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { isMuted = !isMuted },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(VenomColors.GlassFill)
                        .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                ) {
                    Icon(
                        painter = painterResource(
                            if (isMuted) R.drawable.ic_mic_off else R.drawable.ic_speaker
                        ),
                        contentDescription = if (isMuted) "Unmute intro voice" else "Mute intro voice",
                        tint = if (isMuted) VenomColors.TextMuted else secondaryAccent,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { finishIntro() },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = "Skip",
                        style = MaterialTheme.typography.labelLarge,
                        color = VenomColors.TextSecondary
                    )
                }
            }
        }

        // Center movie frame with Venom glass orb + animated soundwave
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                secondaryAccent.copy(alpha = 0.35f * glowScale),
                                primaryAccent.copy(alpha = 0.16f),
                                VenomColors.GlassFill
                            )
                        )
                    )
                    .border(1.dp, VenomColors.GlassBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_waveform),
                    contentDescription = "Venom voice waveform",
                    tint = secondaryAccent,
                    modifier = Modifier.size(32.dp)
                )
            }

            Spacer(Modifier.height(20.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 16.dp)
            ) {
                val barCount = 26
                val gap = size.width / barCount
                val barW = (gap * 0.48f).coerceAtLeast(3f)
                val centerY = size.height / 2f
                for (i in 0 until barCount) {
                    val norm = abs(i - barCount / 2f) / (barCount / 2f)
                    val envelope = 1f - norm * 0.72f
                    val activeAmp = if (audioPlaying) 0.92f else 0.30f
                    val h = (size.height * (0.14f + activeAmp * envelope * abs(sin(wavePhase + i * 0.55f))))
                        .coerceIn(6f, size.height * 0.94f)
                    val barColor = if (i % 2 == 0) primaryAccent else secondaryAccent
                    drawRoundRect(
                        color = barColor.copy(alpha = (0.35f + 0.65f * envelope * glowScale).coerceIn(0.25f, 1f)),
                        topLeft = Offset(i * gap + (gap - barW) / 2f, centerY - h / 2f),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW, barW)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            AnimatedContent(
                targetState = scene,
                transitionSpec = {
                    (fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 8 }) togetherWith
                        fadeOut(tween(180))
                },
                label = "notes_intro_scene"
            ) { activeScene ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = activeScene.sceneTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryAccent,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = activeScene.title,
                        style = MaterialTheme.typography.displaySmall,
                        color = VenomColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(VenomColors.GlassFill)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(20.dp))
                            .padding(horizontal = 20.dp, vertical = 18.dp)
                    ) {
                        Text(
                            text = activeScene.subtitle,
                            style = MaterialTheme.typography.bodyLarge,
                            color = VenomColors.TextPrimary,
                            lineHeight = 23.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // Bottom timeline & Next/Open action
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LinearProgressIndicator(
                progress = { (sceneIndex + 1f) / NOTES_INTRO_SCENES.size.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50)),
                color = primaryAccent,
                trackColor = VenomColors.GlassFillStrong
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Scene ${sceneIndex + 1} of ${NOTES_INTRO_SCENES.size}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
                Button(
                    onClick = { advanceOrFinish() },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryAccent,
                        contentColor = VenomColors.onAccent(primaryAccent)
                    ),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = if (sceneIndex < NOTES_INTRO_SCENES.lastIndex) "Next" else "Open Notes",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                }
            }
        }
    }
}
