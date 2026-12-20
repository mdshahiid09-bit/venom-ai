package com.venomai.free.notes

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.venomai.free.R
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
    // Bumped to v2 so update users see the redesigned full-screen intro & static Bunty voices automatically
    private const val KEY_SEEN_V2 = "notes_cinematic_intro_seen_v2"

    fun hasSeenIntro(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SEEN_V2, false)

    fun markSeen(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SEEN_V2, true).apply()
    }
}

private val IntroBgTop = Color(0xFF0E0E10)
private val IntroBgMid = Color(0xFF1C1C1E)
private val IntroBgBottom = Color(0xFF111113)
private val IntroGold = Color(0xFFF5B841)
private val IntroGoldSoft = Color(0x33F5B841)
private val IntroTextMain = Color(0xFFF5F5F7)
private val IntroTextMuted = Color(0xFFA1A1A6)
private val IntroSurface = Color(0xFF242426)
private val IntroBorder = Color(0xFF3A3A3C)

/**
 * Full-screen movie-style cinematic intro with static R.raw.notes_intro_1/2/3 offline ElevenLabs
 * Bunty male voice clips. Static resource IDs prevent R8 shrinkResources from stripping the audio.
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
        // Safe fallback timer so overlay never hangs if audio device is busy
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
                    listOf(IntroBgTop, IntroBgMid, IntroBgBottom)
                )
            )
            .padding(horizontal = 24.dp, vertical = 28.dp)
    ) {
        // Top cinematic controls bar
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
                    .background(IntroGoldSoft)
                    .border(1.dp, IntroGold.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (audioPlaying) IntroGold else IntroTextMuted)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isMuted) "MUTED" else if (audioPlaying) "BUNTY VOICE • OFFLINE" else "VENOM CINEMA",
                    color = IntroGold,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(IntroSurface)
                        .border(1.dp, IntroBorder, RoundedCornerShape(50))
                        .clickable { isMuted = !isMuted }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (isMuted) "Unmute" else "Mute",
                        color = IntroTextMain,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(IntroSurface)
                        .border(1.dp, IntroBorder, RoundedCornerShape(50))
                        .clickable { finishIntro() }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Skip",
                        color = IntroTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Center movie frame with glowing emblem + animated waveform visualizer
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Subtle letterbox gold hairline
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .height(2.dp)
                    .background(IntroGold.copy(alpha = 0.7f))
            )
            Spacer(Modifier.height(28.dp))

            // Animated cinematic soundwave bars
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .padding(horizontal = 16.dp)
            ) {
                val barCount = 26
                val gap = size.width / barCount
                val barW = (gap * 0.48f).coerceAtLeast(3f)
                val centerY = size.height / 2f
                for (i in 0 until barCount) {
                    val norm = abs(i - barCount / 2f) / (barCount / 2f)
                    val envelope = (1f - norm * 0.72f)
                    val activeAmp = if (audioPlaying) 0.92f else 0.34f
                    val h = (size.height * (0.14f + activeAmp * envelope * abs(sin(wavePhase + i * 0.55f))))
                        .coerceIn(6f, size.height * 0.94f)
                    val alpha = (0.35f + 0.65f * envelope * glowScale).coerceIn(0.25f, 1f)
                    drawRoundRect(
                        color = IntroGold.copy(alpha = alpha),
                        topLeft = Offset(i * gap + (gap - barW) / 2f, centerY - h / 2f),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW, barW)
                    )
                }
            }

            Spacer(Modifier.height(26.dp))

            AnimatedContent(
                targetState = scene,
                transitionSpec = {
                    (fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 6 }) togetherWith
                        fadeOut(tween(240))
                },
                label = "notes_intro_scene"
            ) { activeScene ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = activeScene.sceneTag,
                        color = IntroGold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = activeScene.title,
                        color = IntroTextMain,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(IntroSurface.copy(alpha = 0.92f))
                            .border(1.dp, IntroBorder, RoundedCornerShape(18.dp))
                            .padding(horizontal = 20.dp, vertical = 18.dp)
                    ) {
                        Text(
                            text = activeScene.subtitle,
                            color = IntroTextMain.copy(alpha = 0.92f),
                            fontSize = 15.sp,
                            lineHeight = 23.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Spacer(Modifier.height(26.dp))

            // Letterbox bottom accent
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(2.dp)
                    .background(IntroBorder)
            )
        }

        // Bottom timeline & Next/Start button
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
                color = IntroGold,
                trackColor = IntroBorder
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Scene ${sceneIndex + 1} of ${NOTES_INTRO_SCENES.size}",
                    color = IntroTextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(IntroGold)
                        .clickable { advanceOrFinish() }
                        .padding(horizontal = 26.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = if (sceneIndex < NOTES_INTRO_SCENES.lastIndex) "Next →" else "Open Notes",
                        color = Color(0xFF141416),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
