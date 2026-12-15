package com.venomai.free.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Monitors real-time Android package installations & removals (ACTION_PACKAGE_ADDED / REMOVED).
 * When a user-requested app finishes downloading/installing from Google Play Store,
 * immediately notifies Venom AI (Live session guaranteed speech + offline TTS fallback).
 */
object AppInstallMonitorEngine {

    @Volatile
    private var receiverRegistered: Boolean = false
    @Volatile
    private var watchedInstallQuery: String = ""
    @Volatile
    private var watchedInstallStartedAtMs: Long = 0L
    @Volatile
    private var watchedUninstallPackage: String = ""
    @Volatile
    private var watchedUninstallLabel: String = ""
    @Volatile
    private var onLiveAnnounceCallback: ((String) -> Boolean)? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var fallbackTts: TextToSpeech? = null
    @Volatile private var fallbackTtsReady: Boolean = false

    fun register(context: Context, liveAnnouncer: ((String) -> Boolean)? = null) {
        if (liveAnnouncer != null) {
            onLiveAnnounceCallback = liveAnnouncer
        }
        if (receiverRegistered) return
        val appCtx = context.applicationContext
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        runCatching {
            ContextCompat.registerReceiver(
                appCtx,
                packageReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        }
    }

    fun watchForInstall(appName: String) {
        watchedInstallQuery = appName.trim()
        watchedInstallStartedAtMs = System.currentTimeMillis()
    }

    fun watchForUninstall(packageName: String, appLabel: String) {
        watchedUninstallPackage = packageName.trim()
        watchedUninstallLabel = appLabel.trim()
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            val action = intent?.action ?: return
            val pkg = intent.data?.schemeSpecificPart?.trim().orEmpty()
            if (pkg.isBlank() || pkg == context.packageName) return
            val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            if (replacing) return

            when (action) {
                Intent.ACTION_PACKAGE_ADDED -> {
                    val label = runCatching {
                        val ai = context.packageManager.getApplicationInfo(pkg, 0)
                        context.packageManager.getApplicationLabel(ai).toString().trim()
                    }.getOrNull().orEmpty().ifBlank { pkg }

                    val now = System.currentTimeMillis()
                    val wasWatching = watchedInstallQuery.isNotBlank() &&
                        (now - watchedInstallStartedAtMs) <= 15 * 60_000L

                    val directive = if (wasWatching) {
                        watchedInstallQuery = ""
                        "[APP INSTALL COMPLETED RIGHT NOW]: '$label' ($pkg) has finished downloading and installing on the phone! Immediately announce happily in 1 short sentence that '$label' is now installed and ready, and ask if the user wants you to open it."
                    } else {
                        "[NEW APP INSTALLED]: '$label' ($pkg) was just installed on the phone. Briefly mention in 1 short sentence that '$label' has been installed."
                    }

                    val spokenByLive = runCatching { onLiveAnnounceCallback?.invoke(directive) == true }.getOrDefault(false)
                    if (!spokenByLive) {
                        speakFallback(context, "$label install ho chuka hai. Kya main ise open kar doon?")
                    }
                }

                Intent.ACTION_PACKAGE_REMOVED -> {
                    val isWatched = watchedUninstallPackage.equals(pkg, ignoreCase = true)
                    val label = if (isWatched && watchedUninstallLabel.isNotBlank()) watchedUninstallLabel else pkg
                    if (isWatched) {
                        watchedUninstallPackage = ""
                        watchedUninstallLabel = ""
                    }
                    val directive = "[APP UNINSTALLED RIGHT NOW]: '$label' ($pkg) has been completely uninstalled from the phone. Briefly confirm this to the user in 1 short sentence."
                    val spokenByLive = runCatching { onLiveAnnounceCallback?.invoke(directive) == true }.getOrDefault(false)
                    if (!spokenByLive && isWatched) {
                        speakFallback(context, "$label uninstall ho chuka hai.")
                    }
                }
            }
        }
    }

    private fun speakFallback(context: Context, text: String) {
        val appCtx = context.applicationContext
        mainHandler.post {
            val engine = fallbackTts
            if (engine != null && fallbackTtsReady) {
                runCatching {
                    engine.language = Locale("hi", "IN")
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "venom_pkg_monitor")
                }
            } else if (engine == null) {
                fallbackTts = TextToSpeech(appCtx) { status ->
                    fallbackTtsReady = status == TextToSpeech.SUCCESS
                    if (fallbackTtsReady) {
                        speakFallback(appCtx, text)
                    }
                }
            }
        }
    }
}
