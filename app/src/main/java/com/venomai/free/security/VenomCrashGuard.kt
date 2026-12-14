package com.venomai.free.security

import android.content.Context
import android.content.Intent
import android.os.Process
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Installs a fail-safe uncaught exception logger & on-screen crash viewer so any startup
 * or runtime crash writes `files/last_crash.txt` AND opens [CrashDisplayActivity].
 */
object VenomCrashGuard {
    private val installed = AtomicBoolean(false)
    private val handlingCrash = AtomicBoolean(false)

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (!handlingCrash.compareAndSet(false, true)) {
                previous?.uncaughtException(thread, throwable)
                return@setDefaultUncaughtExceptionHandler
            }
            var report = ""
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                report = "[$ts] Thread=${thread.name}\n$sw".take(24_000)
                File(appCtx.filesDir, "last_crash.txt").writeText(report)
                Log.e("VenomCrashGuard", "Captured crash on thread ${thread.name}", throwable)
            }
            val launchedViewer = runCatching {
                val i = Intent(appCtx, CrashDisplayActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra(CrashDisplayActivity.EXTRA_CRASH_REPORT, report)
                }
                appCtx.startActivity(i)
                true
            }.getOrDefault(false)

            if (launchedViewer) {
                runCatching { Thread.sleep(250L) }
                Process.killProcess(Process.myPid())
                System.exit(10)
            } else {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    fun readLastCrash(context: Context): String? {
        return runCatching {
            val f = File(context.applicationContext.filesDir, "last_crash.txt")
            if (f.exists()) f.readText().trim().takeIf { it.isNotBlank() } else null
        }.getOrNull()
    }
}
