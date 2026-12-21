package com.venomai.free.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

data class AppMonitorEvent(
    val appName: String,
    val packageName: String,
    val isInstall: Boolean,
    val timestampMs: Long
)

/**
 * Monitors real-time Android package installations & removals (ACTION_PACKAGE_ADDED / REMOVED).
 * Always routes install & uninstall announcements to Gemini Live voice (never robotic local Android TTS).
 * Controlled live by user toggles in the dedicated App Install & Uninstall Settings Hub section.
 */
object AppInstallMonitorEngine {

    @Volatile private var receiverRegistered: Boolean = false
    @Volatile private var watchedInstallQuery: String = ""
    @Volatile private var watchedInstallStartedAtMs: Long = 0L
    @Volatile private var watchedUninstallPackage: String = ""
    @Volatile private var watchedUninstallLabel: String = ""
    @Volatile private var onLiveAnnounceCallback: ((String, Boolean) -> Boolean)? = null

    @Volatile var masterEnabled: Boolean = true
    @Volatile var announceInstallEnabled: Boolean = true
    @Volatile var announceUninstallEnabled: Boolean = true
    @Volatile var playStoreAutoTapEnabled: Boolean = true
    @Volatile var ignoreSystemAppsEnabled: Boolean = true
    @Volatile var alwaysGeminiVoiceEnabled: Boolean = true

    private val appLabelCache = ConcurrentHashMap<String, String>()
    private val _recentEvents = MutableStateFlow<List<AppMonitorEvent>>(emptyList())
    val recentEvents: StateFlow<List<AppMonitorEvent>> = _recentEvents.asStateFlow()

    fun updateConfig(
        master: Boolean,
        announceInstall: Boolean,
        announceUninstall: Boolean,
        playStoreAutoTap: Boolean,
        ignoreSystemApps: Boolean,
        alwaysGeminiVoice: Boolean
    ) {
        masterEnabled = master
        announceInstallEnabled = announceInstall
        announceUninstallEnabled = announceUninstall
        playStoreAutoTapEnabled = playStoreAutoTap
        ignoreSystemAppsEnabled = ignoreSystemApps
        alwaysGeminiVoiceEnabled = alwaysGeminiVoice
    }

    fun clearHistory() {
        _recentEvents.value = emptyList()
    }

    private fun recordEvent(appName: String, pkg: String, isInstall: Boolean) {
        val next = listOf(
            AppMonitorEvent(
                appName = appName,
                packageName = pkg,
                isInstall = isInstall,
                timestampMs = System.currentTimeMillis()
            )
        ) + _recentEvents.value
        _recentEvents.value = next.take(10)
    }

    fun clearLiveAnnouncer() {
        onLiveAnnounceCallback = null
    }

    fun register(context: Context, liveAnnouncer: ((String, Boolean) -> Boolean)? = null) {
        if (liveAnnouncer != null) {
            onLiveAnnounceCallback = liveAnnouncer
        }
        val appCtx = context.applicationContext
        if (appLabelCache.isEmpty()) {
            Thread {
                runCatching {
                    val pm = appCtx.packageManager
                    @Suppress("DEPRECATION")
                    val apps = pm.getInstalledApplications(0)
                    for (ai in apps) {
                        val lbl = runCatching { pm.getApplicationLabel(ai).toString().trim() }.getOrNull().orEmpty()
                        if (lbl.isNotBlank()) appLabelCache[ai.packageName] = lbl
                    }
                }
            }.start()
        }
        if (receiverRegistered) return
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
        if (watchedUninstallPackage.isNotBlank() && watchedUninstallLabel.isNotBlank()) {
            appLabelCache[watchedUninstallPackage] = watchedUninstallLabel
        }
    }

    private fun prettifyPackageName(pkg: String): String {
        val tail = pkg.substringAfterLast('.').ifBlank { pkg }
        return tail.replace('_', ' ').replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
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
                    val appInfo = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.getOrNull()
                    val isSystemApp = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val label = runCatching {
                        if (appInfo != null) context.packageManager.getApplicationLabel(appInfo).toString().trim() else ""
                    }.getOrNull().orEmpty().ifBlank { prettifyPackageName(pkg) }
                    appLabelCache[pkg] = label

                    if (ignoreSystemAppsEnabled && isSystemApp) return
                    recordEvent(label, pkg, isInstall = true)
                    if (!masterEnabled || !announceInstallEnabled) return

                    val now = System.currentTimeMillis()
                    val wasWatching = watchedInstallQuery.isNotBlank() &&
                        (now - watchedInstallStartedAtMs) <= 15 * 60_000L

                    val directive = if (wasWatching) {
                        watchedInstallQuery = ""
                        "[APP INSTALL COMPLETED RIGHT NOW]: '$label' ($pkg) has finished downloading and installing from Play Store! Speak 1 short, natural Hinglish sentence happily telling the user that '$label' install ho chuka hai, and ask if they want you to open it."
                    } else {
                        "[NEW APP INSTALLED]: '$label' ($pkg) was just installed on the phone. Speak 1 short, natural Hinglish sentence telling the user that '$label' install ho gaya hai, and ask if they want to open it."
                    }

                    runCatching { onLiveAnnounceCallback?.invoke(directive, alwaysGeminiVoiceEnabled) }
                }

                Intent.ACTION_PACKAGE_REMOVED -> {
                    val isWatched = watchedUninstallPackage.equals(pkg, ignoreCase = true)
                    val cachedLabel = appLabelCache.remove(pkg).orEmpty()
                    val label = when {
                        isWatched && watchedUninstallLabel.isNotBlank() -> watchedUninstallLabel
                        cachedLabel.isNotBlank() -> cachedLabel
                        else -> prettifyPackageName(pkg)
                    }
                    if (isWatched) {
                        watchedUninstallPackage = ""
                        watchedUninstallLabel = ""
                    }
                    recordEvent(label, pkg, isInstall = false)
                    if (!masterEnabled || !announceUninstallEnabled) return

                    val directive = "[APP UNINSTALLED RIGHT NOW]: '$label' ($pkg) has been completely uninstalled from the phone. Speak 1 short, natural Hinglish sentence confirming to the user that '$label' uninstall ho chuka hai."
                    runCatching { onLiveAnnounceCallback?.invoke(directive, alwaysGeminiVoiceEnabled) }
                }
            }
        }
    }
}
