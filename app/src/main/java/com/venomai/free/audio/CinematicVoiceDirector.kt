package com.venomai.free.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Collections

/**
 * Single-channel offline audio director for Cinematic First-Time Onboarding.
 *
 * Guarantees:
 * - Zero overlapping voices (mutex-guarded stop-before-play).
 * - One-shot cue guard per session to prevent recomposition/rotation replays.
 * - Safe lookup across both external folder (/storage/emulated/0/VenomProjects/voice_packs/cinematic/)
 *   and optional res/raw/<clip_name>.ogg resources.
 * - Zero-crash graceful fallback: when a clip file is not bundled yet, subtitles still animate cleanly.
 */
class CinematicVoiceDirector(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val playerLock = Any()
    private var activePlayer: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private val playedCues: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    private val _isMuted = MutableStateFlow(loadMutedPreference())
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _activeSubtitle = MutableStateFlow("")
    val activeSubtitle: StateFlow<String> = _activeSubtitle.asStateFlow()

    private val _activeCueKey = MutableStateFlow<String?>(null)
    val activeCueKey: StateFlow<String?> = _activeCueKey.asStateFlow()

    private fun loadMutedPreference(): Boolean = runCatching {
        appContext.getSharedPreferences(CinematicPersona.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(CinematicPersona.KEY_MUTED, false)
    }.getOrDefault(false)

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        runCatching {
            appContext.getSharedPreferences(CinematicPersona.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(CinematicPersona.KEY_MUTED, muted)
                .apply()
        }
        if (muted) stopCurrent()
    }

    fun toggleMute() = setMuted(!_isMuted.value)

    fun resetSessionGuards() {
        playedCues.clear()
    }

    /**
     * Play a persona voice cue or SFX safely.
     * @param oneShotKey If non-blank, cue will only trigger once until resetSessionGuards().
     */
    fun playCue(
        persona: CinematicPersona,
        cue: CinematicCue,
        oneShotKey: String? = null,
        onComplete: (() -> Unit)? = null
    ) {
        if (!oneShotKey.isNullOrBlank() && !playedCues.add(oneShotKey)) {
            return
        }
        val subtitle = subtitleFor(persona, cue)
        if (subtitle.isNotBlank()) {
            _activeSubtitle.value = subtitle
        }
        val clipBaseName = when (cue) {
            CinematicCue.SFX_BOOT_HUM -> "sfx_boot_hum"
            CinematicCue.SFX_UNLOCK_CHIME -> "sfx_unlock_chime"
            CinematicCue.BOOT_INTRO -> "venom_boot_intro"
            else -> "${persona.id}_${cue.suffix}"
        }
        _activeCueKey.value = clipBaseName

        if (_isMuted.value) {
            _isPlaying.value = false
            onComplete?.invoke()
            return
        }

        // Stop any previously playing clip immediately so two voices never overlap
        stopCurrent(clearSubtitle = false)

        val started = startClipSafely(clipBaseName, onComplete)
        if (!started) {
            // Graceful subtitle-only fallback when offline .ogg clip has not been added yet
            _isPlaying.value = false
        }
    }

    private fun subtitleFor(persona: CinematicPersona, cue: CinematicCue): String = when (cue) {
        CinematicCue.BOOT_INTRO -> "System initializing... apna AI companion chuno."
        CinematicCue.PREVIEW -> persona.previewSubtitle
        CinematicCue.GUIDE_PERMS -> persona.guidePermsSubtitle
        CinematicCue.GUIDE_KEY -> persona.guideKeySubtitle
        CinematicCue.BRAIN_ONLINE -> persona.brainOnlineSubtitle
        CinematicCue.SFX_BOOT_HUM, CinematicCue.SFX_UNLOCK_CHIME -> ""
    }

    private fun startClipSafely(clipBaseName: String, onComplete: (() -> Unit)?): Boolean {
        val externalFile = resolveExternalClip(clipBaseName)
        val rawResId = resolveRawResourceId(clipBaseName)
        if (externalFile == null && rawResId == 0) return false

        return runCatching {
            requestTransientAudioFocus()
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                if (externalFile != null) {
                    setDataSource(externalFile.absolutePath)
                } else {
                    val afd = appContext.resources.openRawResourceFd(rawResId)
                        ?: return@runCatching false
                    afd.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                }
                setOnPreparedListener { player ->
                    if (!_isMuted.value) {
                        _isPlaying.value = true
                        runCatching { player.start() }
                    }
                }
                setOnCompletionListener {
                    stopCurrent(clearSubtitle = false)
                    onComplete?.invoke()
                }
                setOnErrorListener { _, _, _ ->
                    stopCurrent(clearSubtitle = false)
                    true
                }
                prepareAsync()
            }
            synchronized(playerLock) {
                activePlayer = mp
            }
            true
        }.getOrDefault(false)
    }

    private fun resolveExternalClip(clipBaseName: String): File? {
        val dirs = listOf(
            File("/storage/emulated/0/VenomProjects/voice_packs/cinematic"),
            File(appContext.filesDir, "voice_packs/cinematic")
        )
        val exts = listOf("ogg", "mp3", "wav")
        for (dir in dirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            for (ext in exts) {
                val f = File(dir, "$clipBaseName.$ext")
                if (f.exists() && f.isFile && f.length() > 0L) return f
            }
        }
        return null
    }

    private fun resolveRawResourceId(clipBaseName: String): Int = runCatching {
        appContext.resources.getIdentifier(clipBaseName, "raw", appContext.packageName)
    }.getOrDefault(0)

    private fun requestTransientAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                focusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
    }

    fun pause() {
        synchronized(playerLock) {
            runCatching {
                if (activePlayer?.isPlaying == true) activePlayer?.pause()
            }
        }
        _isPlaying.value = false
    }

    fun stopCurrent(clearSubtitle: Boolean = true) {
        synchronized(playerLock) {
            activePlayer?.let { mp ->
                runCatching { if (mp.isPlaying) mp.stop() }
                runCatching { mp.reset() }
                runCatching { mp.release() }
            }
            activePlayer = null
        }
        abandonAudioFocus()
        _isPlaying.value = false
        if (clearSubtitle) {
            _activeSubtitle.value = ""
            _activeCueKey.value = null
        }
    }

    fun release() {
        stopCurrent(clearSubtitle = true)
    }

    companion object {
        fun isOnboardingCompleted(context: Context): Boolean = runCatching {
            context.applicationContext
                .getSharedPreferences(CinematicPersona.PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(CinematicPersona.KEY_COMPLETED, false)
        }.getOrDefault(false)

        fun markOnboardingCompleted(context: Context, persona: CinematicPersona) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(CinematicPersona.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(CinematicPersona.KEY_COMPLETED, true)
                    .putString(CinematicPersona.KEY_SELECTED_PERSONA, persona.id)
                    .apply()
            }
        }

        fun getSavedPersona(context: Context): CinematicPersona = runCatching {
            val id = context.applicationContext
                .getSharedPreferences(CinematicPersona.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(CinematicPersona.KEY_SELECTED_PERSONA, CinematicPersona.VENOM.id)
            CinematicPersona.fromId(id)
        }.getOrDefault(CinematicPersona.VENOM)
    }
}
