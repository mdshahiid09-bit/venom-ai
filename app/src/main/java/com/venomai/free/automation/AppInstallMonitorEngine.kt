package com.venomai.free.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap

/**
 * Monitors real-time Android package installations & removals (ACTION_PACKAGE_ADDED / REMOVED).
 * Always routes install & uninstall announcements to Gemini Live voice (never robotic local Android TTS).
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

    private val appLabelCache = ConcurrentHashMap<String, String>()

    fun register(context: Context, liveAnnouncer: ((String) -> Boolean)? = null) {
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
                    val label = runCatching {
                        val ai = context.packageManager.getApplicationInfo(pkg, 0)
                        context.packageManager.getApplicationLabel(ai).toString().trim()
                    }.getOrNull().orEmpty().ifBlank { prettifyPackageName(pkg) }
                    appLabelCache[pkg] = label

                    val now = System.currentTimeMillis()
                    val wasWatching = watchedInstallQuery.isNotBlank() &&
                        (now - watchedInstallStartedAtMs) <= 15 * 60_000L

                    val directive = if (wasWatching) {
                        watchedInstallQuery = ""
                        "[APP INSTALL COMPLETED RIGHT NOW]: '$label' ($pkg) has finished downloading and installing from Play Store! Speak 1 short, natural Hinglish sentence happily telling the user that '$label' install ho chuka hai, and ask if they want you to open it."
                    } else {
                        "[NEW APP INSTALLED]: '$label' ($pkg) was just installed on the phone. Speak 1 short, natural Hinglish sentence telling the user that '$label' install ho gaya hai, and ask if they want to open it."
                    }

                    runCatching { onLiveAnnounceCallback?.invoke(directive) }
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
                    val directive = "[APP UNINSTALLED RIGHT NOW]: '$label' ($pkg) has been completely uninstalled from the phone. Speak 1 short, natural Hinglish sentence confirming to the user that '$label' uninstall ho chuka hai."
                    runCatching { onLiveAnnounceCallback?.invoke(directive) }
                }
            }
        }
    }
}
