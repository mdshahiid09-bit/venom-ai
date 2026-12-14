package com.venomai.free.security

import android.content.Context
import android.os.Build
import android.util.Log
import com.venomai.free.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight uncaught exception recorder that persists the latest crash stacktrace
 * and device metadata to [CRASH_FILE_NAME] inside app-private filesDir without exposing secrets.
 */
object VenomCrashGuard {

    private const val TAG = "VenomCrashGuard"
    const val CRASH_FILE_NAME = "last_crash.txt"
    private const val MAX_STACKTRACE_CHARS = 12_000

    private val installed = AtomicBoolean(false)

    @Volatile
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    fun install(context: Context) {
        val appCtx = context.applicationContext
        if (!installed.compareAndSet(false, true)) return

        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrashReport(
                    filesDir = appCtx.filesDir,
                    threadName = thread.name,
                    throwable = throwable
                )
            } catch (err: Throwable) {
                Log.e(TAG, "Failed to persist crash report", err)
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    internal fun writeCrashReport(
        filesDir: File,
        threadName: String,
        throwable: Throwable,
        timestampMs: Long = System.currentTimeMillis()
    ): File {
        if (!filesDir.exists()) {
            filesDir.mkdirs()
        }
        val report = formatCrashReport(threadName, throwable, timestampMs)
        val outFile = File(filesDir, CRASH_FILE_NAME)
        val tmpFile = File(filesDir, "$CRASH_FILE_NAME.tmp")
        tmpFile.writeText(report, Charsets.UTF_8)
        if (!tmpFile.renameTo(outFile)) {
            outFile.writeText(report, Charsets.UTF_8)
            tmpFile.delete()
        }
        return outFile
    }

    internal fun formatCrashReport(
        threadName: String,
        throwable: Throwable,
        timestampMs: Long = System.currentTimeMillis()
    ): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val stackWriter = StringWriter()
        throwable.printStackTrace(PrintWriter(stackWriter))
        val redactedStack = redactSecrets(stackWriter.toString()).take(MAX_STACKTRACE_CHARS)

        return buildString {
            appendLine("TimestampUtc: ${fmt.format(Date(timestampMs))}")
            appendLine("AppVersion: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Thread: $threadName")
            appendLine("Exception: ${throwable.javaClass.name}: ${redactSecrets(throwable.message.orEmpty())}")
            appendLine("--- Stacktrace ---")
            append(redactedStack)
        }
    }

    fun readLastCrashReport(context: Context): String? = runCatching {
        val file = File(context.applicationContext.filesDir, CRASH_FILE_NAME)
        if (file.exists()) file.readText(Charsets.UTF_8) else null
    }.getOrNull()

    fun clearLastCrashReport(context: Context) {
        runCatching {
            val file = File(context.applicationContext.filesDir, CRASH_FILE_NAME)
            if (file.exists()) file.delete()
        }
    }

    private fun redactSecrets(raw: String): String {
        if (raw.isEmpty()) return raw
        return raw
            .replace(Regex("""AIza[0-9A-Za-z\-_]{20,}"""), "[REDACTED_GOOGLE_KEY]")
            .replace(Regex("""sk-[0-9A-Za-z\-_]{16,}"""), "[REDACTED_API_KEY]")
            .replace(Regex("""ghp_[0-9A-Za-z]{20,}"""), "[REDACTED_TOKEN]")
            .replace(Regex("""Bearer\s+[0-9A-Za-z\-._~+/]+=*""", RegexOption.IGNORE_CASE), "Bearer [REDACTED]")
    }
}
