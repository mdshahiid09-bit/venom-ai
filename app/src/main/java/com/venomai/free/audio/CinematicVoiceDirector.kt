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
import java.io.FileOutputStream
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single-channel offline audio director for Cinematic First-Time Onboarding.
 *
 * Permanent fixes (v1.0.310):
 * 1. Compile-time R.raw.* lookup + explicit res/raw/keep.xml + noCompress ("ogg", "mp3", "wav")
 *    so R8 isShrinkResources never strips or compresses clips in Release APKs.
 * 2. AudioAttributes.USAGE_MEDIA + CONTENT_TYPE_SPEECH so voices play on the normal Media volume
 *    stream instead of muted Accessibility volume on Xiaomi/Realme/Oppo/Vivo/Samsung devices.
 * 3. Thread-safe raw-to-cache extraction (cacheDir/cinematic_voices/<clip>.ogg) played via
 *    MediaPlayer.setDataSource(file.absolutePath) + prepareAsync(), with synchronous
 *    MediaPlayer.create(appContext, rawResId) fallback if file extraction or setDataSource throws.
 * 4. Guaranteed single-fire onComplete callback (AtomicBoolean + main-thread safety watchdog +
 *    error/missing-clip fallback) + exposed lastError StateFlow so silent failures are never hidden.
 */
class CinematicVoiceDirector(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val playerLock = Any()
    private val cacheLock = Any()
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

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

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
        _lastError.value = null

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
            reportError("Watchdog timeout reached for clip=$clipBaseName")
            finishOnce()
        }
        synchronized(playerLock) {
            activeWatchdog = watchdog
        }
        mainHandler.postDelayed(watchdog, WATCHDOG_TIMEOUT_MS)

        val started = startClipSafely(clipBaseName, finishOnce)
        if (!started) {
            if (_lastError.value.isNullOrBlank()) {
                reportError("Clip unavailable or failed to start: $clipBaseName")
            }
            finishOnce()
        }
    }

    private fun reportError(message: String, cause: Throwable? = null) {
        _lastError.value = message
        if (cause != null) {
            Log.e(TAG, message, cause)
        } else {
            Log.e(TAG, message)
        }
    }

    private fun buildSpeechAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    private fun extendWatchdogForDuration(player: MediaPlayer) {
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
    }

    private fun ensureCachedRawClip(clipBaseName: String, rawResId: Int): File? {
        synchronized(cacheLock) {
            return runCatching {
                val dir = File(appContext.cacheDir, VOICE_CACHE_DIR_NAME)
                if (!dir.exists() && !dir.mkdirs()) {
                    reportError("Failed to create voice cache directory: ${dir.absolutePath}")
                    return null
                }
                val target = File(dir, "$clipBaseName.ogg")
                if (target.exists() && target.isFile && target.length() > 0L) {
                    return target
                }
                val temp = File(dir, "$clipBaseName.ogg.tmp")
                if (temp.exists()) {
                    temp.delete()
                }
                appContext.resources.openRawResource(rawResId).use { input ->
                    FileOutputStream(temp).use { output ->
                        input.copyTo(output, bufferSize = 8192)
                        output.flush()
                    }
                }
                if (!temp.exists() || temp.length() <= 0L) {
                    temp.delete()
                    reportError("Extracted cached clip is empty for $clipBaseName (resId=$rawResId)")
                    return null
                }
                if (target.exists()) {
                    target.delete()
                }
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                target
            }.getOrElse { err ->
                reportError("Failed to cache raw clip=$clipBaseName (resId=$rawResId)", err)
                null
            }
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
            reportError("No external file or raw resource found for $clipBaseName")
            return false
        }

        val audioAttributes = buildSpeechAudioAttributes()
        val dataSourceFile: File? = externalFile ?: ensureCachedRawClip(clipBaseName, rawResId)

        if (dataSourceFile != null) {
            val asyncStarted = startFromFileAsync(clipBaseName, dataSourceFile, audioAttributes, onDone)
            if (asyncStarted) return true
        }

        if (rawResId != 0) {
            return startRawFallbackSync(clipBaseName, rawResId, audioAttributes, onDone)
        }
        return false
    }

    private fun startFromFileAsync(
        clipBaseName: String,
        sourceFile: File,
        audioAttributes: AudioAttributes,
        onDone: () -> Unit
    ): Boolean {
        var createdPlayer: MediaPlayer? = null
        return runCatching {
            requestTransientAudioFocus()
            val mp = MediaPlayer()
            createdPlayer = mp
            mp.setAudioAttributes(audioAttributes)
            mp.setDataSource(sourceFile.absolutePath)
            mp.setVolume(1.0f, 1.0f)
            mp.setOnPreparedListener { player ->
                val isStillActive = synchronized(playerLock) { activePlayer === player }
                if (!isStillActive || _isMuted.value) {
                    onDone()
                    return@setOnPreparedListener
                }
                _isPlaying.value = true
                extendWatchdogForDuration(player)
                val startedOk = runCatching {
                    player.start()
                    true
                }.getOrElse { startErr ->
                    reportError("MediaPlayer.start() failed for $clipBaseName", startErr)
                    false
                }
                if (!startedOk) {
                    onDone()
                }
            }
            mp.setOnCompletionListener {
                onDone()
            }
            mp.setOnErrorListener { _, what, extra ->
                reportError("MediaPlayer error for $clipBaseName (file): what=$what extra=$extra")
                onDone()
                true
            }
            synchronized(playerLock) {
                activePlayer = mp
            }
            mp.prepareAsync()
            true
        }.getOrElse { err ->
            reportError("setDataSource/prepareAsync failed for clip=$clipBaseName path=${sourceFile.absolutePath}", err)
            releaseSilently(createdPlayer)
            false
        }
    }

    private fun startRawFallbackSync(
        clipBaseName: String,
        rawResId: Int,
        audioAttributes: AudioAttributes,
        onDone: () -> Unit
    ): Boolean {
        var createdPlayer: MediaPlayer? = null
        return runCatching {
            requestTransientAudioFocus()
            val mp = runCatching {
                MediaPlayer.create(
                    appContext,
                    rawResId,
                    audioAttributes,
                    AudioManager.AUDIO_SESSION_ID_GENERATE
                )
            }.getOrNull() ?: MediaPlayer.create(appContext, rawResId)
                ?: run {
                    reportError("MediaPlayer.create() returned null for $clipBaseName (resId=$rawResId)")
                    return false
                }
            createdPlayer = mp
            if (_isMuted.value) {
                releaseSilently(mp)
                onDone()
                return true
            }
            mp.setVolume(1.0f, 1.0f)
            mp.setOnCompletionListener {
                onDone()
            }
            mp.setOnErrorListener { _, what, extra ->
                reportError("MediaPlayer error for $clipBaseName (raw fallback): what=$what extra=$extra")
                onDone()
                true
            }
            synchronized(playerLock) {
                activePlayer = mp
            }
            _isPlaying.value = true
            extendWatchdogForDuration(mp)
            mp.start()
            _lastError.value = null
            true
        }.getOrElse { err ->
            reportError("Synchronous raw fallback failed for clip=$clipBaseName (resId=$rawResId)", err)
            releaseSilently(createdPlayer)
            false
        }
    }

    private fun releaseSilently(player: MediaPlayer?) {
        if (player == null) return
        runCatching { player.setOnPreparedListener(null) }
        runCatching { player.setOnCompletionListener(null) }
        runCatching { player.setOnErrorListener(null) }
        runCatching { player.reset() }
        runCatching { player.release() }
        synchronized(playerLock) {
            if (activePlayer === player) activePlayer = null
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
        private const val VOICE_CACHE_DIR_NAME = "cinematic_voices"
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

        fun saveSelectedPersona(context: Context, persona: CinematicPersona) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(CinematicPersona.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(CinematicPersona.KEY_SELECTED_PERSONA, persona.id)
                    .commit()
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
