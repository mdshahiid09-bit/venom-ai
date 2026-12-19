package com.venomai.free.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.venomai.free.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single-channel offline audio director for Cinematic First-Time Onboarding.
 *
 * Permanent fixes (v1.0.322):
 * 1. Compile-time R.raw.* lookup + res/raw/keep.xml so R8 isShrinkResources never strips clips.
 * 2. AudioAttributes.USAGE_MEDIA + CONTENT_TYPE_SPEECH so voices play on the normal Media volume
 *    stream instead of muted Accessibility volume on Xiaomi/Realme/Oppo/Vivo/Samsung devices.
 * 3. Guaranteed single-fire onComplete callback (AtomicBoolean + main-thread safety watchdog +
 *    error/missing-clip fallback) so onboarding never gets stuck.
 */
class CinematicVoiceDirector(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val playerLock = Any()
    private var activePlayer: MediaPlayer? = null
    private var activeWatchdog: Runnable? = null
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
            mainHandler.post { onComplete?.invoke() }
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
            mainHandler.post { onComplete?.invoke() }
            return
        }

        // Stop any previously playing clip immediately so two voices never overlap
        stopCurrent(clearSubtitle = false)

        val completedOnce = AtomicBoolean(false)
        val finishOnce: () -> Unit = {
            if (completedOnce.compareAndSet(false, true)) {
                stopCurrent(clearSubtitle = false)
                mainHandler.post { onComplete?.invoke() }
            }
        }

        // Safety watchdog: never let onboarding stall if a device codec hangs
        val watchdog = Runnable {
            Log.w(TAG, "Watchdog timeout reached for clip=$clipBaseName")
            finishOnce()
        }
        synchronized(playerLock) {
            activeWatchdog = watchdog
        }
        mainHandler.postDelayed(watchdog, WATCHDOG_TIMEOUT_MS)

        val started = startClipSafely(clipBaseName, finishOnce)
        if (!started) {
            Log.w(TAG, "Clip unavailable or failed to start: $clipBaseName; falling back cleanly")
            finishOnce()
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

    private fun startClipSafely(clipBaseName: String, onDone: () -> Unit): Boolean {
        val externalFile = resolveExternalClip(clipBaseName)
        val rawResId = resolveRawResourceId(clipBaseName)
        if (externalFile == null && rawResId == 0) {
            Log.w(TAG, "No external file or raw resource found for $clipBaseName")
            return false
        }

        var createdPlayer: MediaPlayer? = null
        return runCatching {
            requestTransientAudioFocus()
            val mp = MediaPlayer()
            createdPlayer = mp
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            if (externalFile != null) {
                mp.setDataSource(externalFile.absolutePath)
            } else {
                val afd = appContext.resources.openRawResourceFd(rawResId)
                    ?: run {
                        runCatching { mp.release() }
                        return false
                    }
                afd.use {
                    if (it.declaredLength < 0L) {
                        mp.setDataSource(it.fileDescriptor)
                    } else {
                        mp.setDataSource(it.fileDescriptor, it.startOffset, it.declaredLength)
                    }
                }
            }
            mp.setVolume(1.0f, 1.0f)
            mp.setOnPreparedListener { player ->
                if (_isMuted.value) {
                    onDone()
                    return@setOnPreparedListener
                }
                _isPlaying.value = true
                // Extend watchdog based on actual clip duration (+1.5s buffer, capped at 25s)
                val durationMs = runCatching { player.duration.toLong() }.getOrDefault(0L)
                if (durationMs > 0L) {
                    val safeDelay = (durationMs + 1500L).coerceIn(3000L, 25000L)
                    synchronized(playerLock) {
                        activeWatchdog?.let { existing ->
                            mainHandler.removeCallbacks(existing)
                            mainHandler.postDelayed(existing, safeDelay)
                        }
                    }
                }
                val startedOk = runCatching { player.start(); true }.getOrDefault(false)
                if (!startedOk) {
                    onDone()
                }
            }
            mp.setOnCompletionListener {
                onDone()
            }
            mp.setOnErrorListener { _, what, extra ->
                Log.e(TAG, "MediaPlayer error for $clipBaseName: what=$what extra=$extra")
                onDone()
                true
            }
            synchronized(playerLock) {
                activePlayer = mp
            }
            mp.prepareAsync()
            true
        }.getOrElse { err ->
            Log.e(TAG, "Exception starting clip=$clipBaseName", err)
            createdPlayer?.let { p ->
                runCatching { p.reset() }
                runCatching { p.release() }
            }
            synchronized(playerLock) {
                if (activePlayer === createdPlayer) activePlayer = null
            }
            false
        }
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

    private fun resolveRawResourceId(clipBaseName: String): Int {
        val staticId = when (clipBaseName) {
            "aria_brain_online" -> R.raw.aria_brain_online
            "aria_guide_key" -> R.raw.aria_guide_key
            "aria_guide_perms" -> R.raw.aria_guide_perms
            "aria_preview" -> R.raw.aria_preview
            "kavya_brain_online" -> R.raw.kavya_brain_online
            "kavya_guide_key" -> R.raw.kavya_guide_key
            "kavya_guide_perms" -> R.raw.kavya_guide_perms
            "kavya_preview" -> R.raw.kavya_preview
            "nova_brain_online" -> R.raw.nova_brain_online
            "nova_guide_key" -> R.raw.nova_guide_key
            "nova_guide_perms" -> R.raw.nova_guide_perms
            "nova_preview" -> R.raw.nova_preview
            "orion_brain_online" -> R.raw.orion_brain_online
            "orion_guide_key" -> R.raw.orion_guide_key
            "orion_guide_perms" -> R.raw.orion_guide_perms
            "orion_preview" -> R.raw.orion_preview
            "sfx_boot_hum" -> R.raw.sfx_boot_hum
            "sfx_unlock_chime" -> R.raw.sfx_unlock_chime
            "venom_boot_intro" -> R.raw.venom_boot_intro
            "venom_brain_online" -> R.raw.venom_brain_online
            "venom_guide_key" -> R.raw.venom_guide_key
            "venom_guide_perms" -> R.raw.venom_guide_perms
            "venom_preview" -> R.raw.venom_preview
            else -> 0
        }
        if (staticId != 0) return staticId
        return runCatching {
            appContext.resources.getIdentifier(clipBaseName, "raw", appContext.packageName)
        }.getOrDefault(0)
    }

    private fun requestTransientAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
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
            activeWatchdog?.let { mainHandler.removeCallbacks(it) }
            activeWatchdog = null
            activePlayer?.let { mp ->
                runCatching { mp.setOnPreparedListener(null) }
                runCatching { mp.setOnCompletionListener(null) }
                runCatching { mp.setOnErrorListener(null) }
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
        private const val TAG = "CinematicVoiceDirector"
        private const val WATCHDOG_TIMEOUT_MS = 6500L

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
