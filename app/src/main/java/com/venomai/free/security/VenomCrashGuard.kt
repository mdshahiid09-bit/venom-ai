package com.venomai.free.security

import android.content.Context
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Installs a fail-safe uncaught exception logger so any startup or runtime crash
 * writes its exact stacktrace to app-private `files/last_crash.txt`.
 */
object VenomCrashGuard {
    private val installed = AtomicBoolean(false)

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val report = "[$ts] Thread=${thread.name}\n${sw}"
                File(appCtx.filesDir, "last_crash.txt").writeText(report.take(24_000))
                Log.e("VenomCrashGuard", "Captured crash on thread ${thread.name}", throwable)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun readLastCrash(context: Context): String? {
        return runCatching {
            val f = File(context.applicationContext.filesDir, "last_crash.txt")
            if (f.exists()) f.readText().trim().takeIf { it.isNotBlank() } else null
        }.getOrNull()
    }
}
