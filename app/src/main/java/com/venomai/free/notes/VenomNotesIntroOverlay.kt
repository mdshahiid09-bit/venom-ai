package com.venomai.free.notes

import android.content.Context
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
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.keyboard.settings.VENOM_GOLD_DEEP
import com.venomai.free.keyboard.settings.VENOM_GOLD_LIGHT
import com.venomai.free.keyboard.settings.VenomLabPremiumBadge
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay
import java.io.File

private data class NotesIntroScene(
    val title: String,
    val subtitle: String,
    val rawCueName: String,
    val accent: Color,
    val fallbackDurationMs: Long
)

private val NOTES_INTRO_SCENES = listOf(
    NotesIntroScene(
        title = "VENOM NOTES STUDIO",
        subtitle = "Hello Boss, main hoon Venom. Yeh naya Notes Studio sirf aapke kaam ko fast aur clean banane ke liye banaya hai. Aapka har note sirf aapke phone mein safe rahega, bina kisi internet ya cloud ke.",
        rawCueName = "notes_intro_1",
        accent = VenomColors.CyanAccent,
        fallbackDurationMs = 13200L
    ),
    NotesIntroScene(
        title = "VOICE + AUTO-FORMAT",
        subtitle = "Jo bhi dimaag mein ho, bolkar likhwa lo ya khud likh lo. Formatting ki tension chhod do, main sab kuch neat aur readable bana kar Venom Keyboard se seedha type kar dunga.",
        rawCueName = "notes_intro_2",
        accent = VENOM_GOLD_LIGHT,
        fallbackDurationMs = 10800L
    ),
    NotesIntroScene(
        title = "EXPORT .TXT & .MD",
        subtitle = "Kaam khatam hote hi ek tap mein text ya markdown file aapke File Manager mein save ho jayegi. Notes Studio online hai, shuru karte hain.",
        rawCueName = "notes_intro_3",
        accent = VenomColors.EmeraldAccent,
        fallbackDurationMs = 8600L
    )
)

object VenomNotesIntroPrefs {
    private const val PREFS = "venom_notes_studio_prefs"
    private const val KEY_SEEN = "notes_cinematic_intro_seen"

    fun hasSeenIntro(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SEEN, false)

    fun markSeen(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SEEN, true).apply()
    }
}

/**
 * First-visit cinematic movie-style intro for Venom Notes Studio.
 * Plays bundled offline ElevenLabs male voice clips (`notes_intro_1.ogg`, `notes_intro_2.ogg`,
 * `notes_intro_3.ogg` from `res/raw/` or `filesDir/cinematic_voices/`) and advances smoothly
 * on audio completion, with graceful subtitle fallback if muted or missing.
 */
@Composable
fun VenomNotesIntroOverlay(
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    var sceneIndex by remember { mutableIntStateOf(0) }
    var muted by remember { mutableStateOf(false) }
    var audioAvailable by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun releasePlayer() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    fun advanceOrFinish() {
        releasePlayer()
        if (sceneIndex < NOTES_INTRO_SCENES.lastIndex) {
            sceneIndex++
        } else {
            VenomNotesIntroPrefs.markSeen(context)
            onFinished()
        }
    }

    fun tryPlayCue(rawCueName: String, onCompleted: () -> Unit): Boolean {
        releasePlayer()
        audioAvailable = false
        if (muted) return false
        val resId = context.resources.getIdentifier(rawCueName, "raw", context.packageName)
        if (resId != 0) {
            val started = runCatching {
                val mp = MediaPlayer.create(context, resId) ?: return@runCatching false
                mp.setOnCompletionListener {
                    releasePlayer()
                    onCompleted()
                }
                mp.start()
                mediaPlayer = mp
                audioAvailable = true
                true
            }.getOrDefault(false)
            if (started) return true
        }
        val externalOgg = File(File(context.filesDir, "cinematic_voices"), "$rawCueName.ogg")
        val externalMp3 = File(File(context.filesDir, "cinematic_voices"), "$rawCueName.mp3")
        val target = when {
            externalOgg.exists() -> externalOgg
            externalMp3.exists() -> externalMp3
            else -> null
        }
        if (target != null) {
            return runCatching {
                val mp = MediaPlayer().apply {
                    setDataSource(target.absolutePath)
                    prepare()
                    setOnCompletionListener {
                        releasePlayer()
                        onCompleted()
                    }
                    start()
                }
                mediaPlayer = mp
                audioAvailable = true
                true
            }.getOrDefault(false)
        }
        return false
    }

    DisposableEffect(Unit) {
        onDispose { releasePlayer() }
    }

    val scene = NOTES_INTRO_SCENES[sceneIndex]

    LaunchedEffect(sceneIndex, muted) {
        var finishedByAudio = false
        val playing = tryPlayCue(scene.rawCueName) {
            finishedByAudio = true
        }
        if (!playing) {
            delay(scene.fallbackDurationMs)
            advanceOrFinish()
        } else {
            val maxWait = scene.fallbackDurationMs + 1500L
            var waited = 0L
            while (!finishedByAudio && waited < maxWait) {
                delay(150L)
                waited += 150L
            }
            delay(400L)
            advanceOrFinish()
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "notes_intro_pulse")
    val wave1 by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(460, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "w1"
    )
    val wave2 by pulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.20f,
        animationSpec = infiniteRepeatable(tween(610, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "w2"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF04070D), Color(0xFF09111E), Color(0xFF05080F))
                )
            )
            .padding(24.dp)
    ) {
        // Top Controls: Badge + Mute + Skip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(top = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            VenomLabPremiumBadge(if (audioAvailable) "OFFLINE VOICE" else "SUBTITLE MODE")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable {
                            muted = !muted
                            if (muted) releasePlayer()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (muted) "Unmute" else "Mute",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.TextPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(VENOM_GOLD_DEEP.copy(alpha = 0.22f))
                        .border(1.dp, VENOM_GOLD_LIGHT.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .clickable {
                            releasePlayer()
                            VenomNotesIntroPrefs.markSeen(context)
                            onFinished()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Skip",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = VENOM_GOLD_LIGHT
                    )
                }
            }
        }

        // Center Cinematic Scene Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Pulsing Neon Voice Waveform Bars
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(48.dp)
            ) {
                listOf(wave1, wave2, wave1, wave2, wave1).forEachIndexed { idx, h ->
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .height((14f + h * (if (idx == 2) 34f else 24f)).dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(scene.accent)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            AnimatedContent(
                targetState = scene,
                transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(260)) },
                label = "notes_scene"
            ) { active ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = active.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = active.accent,
                        letterSpacing = 1.6.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = active.subtitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = VenomColors.TextPrimary.copy(alpha = 0.92f),
                        textAlign = TextAlign.Center,
                        lineHeight = 24.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(26.dp))
            Text(
                text = "Scene ${sceneIndex + 1} / ${NOTES_INTRO_SCENES.size} • ${if (audioAvailable) "Playing ElevenLabs offline voice" else "Tap Next or wait"}",
                fontSize = 11.sp,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { (sceneIndex + 1).toFloat() / NOTES_INTRO_SCENES.size.toFloat() },
                modifier = Modifier
                    .fillMaxWidth(0.68f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = scene.accent,
                trackColor = Color.White.copy(alpha = 0.1f)
            )
        }

        // Bottom CTA
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 22.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(scene.accent.copy(alpha = 0.2f))
                .border(1.dp, scene.accent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                .clickable { advanceOrFinish() }
                .padding(vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_spark),
                    contentDescription = null,
                    tint = scene.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (sceneIndex < NOTES_INTRO_SCENES.lastIndex) "Next Scene" else "Enter Venom Notes Studio",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
            }
        }
    }
}
