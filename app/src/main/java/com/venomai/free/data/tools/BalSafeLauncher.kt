package com.venomai.free.data.tools

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.venomai.free.R
import java.util.concurrent.atomic.AtomicInteger

enum class BalLaunchResult {
    LAUNCHED,
    NOTIFICATION_FALLBACK,
    NOT_FOUND,
    FAILED
}

/**
 * Android 14+ Background Activity Launch (BAL)-safe launcher for tool intents.
 * 1. Prefers active [VenomAccessibilityService] (exempt from Android 10-15 BAL).
 * 2. When foreground or overlay-exempt, uses [ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED]
 *    on Android 14+ or standard startActivity on older versions.
 * 3. When background launch is restricted, posts a high-priority notification action instead of
 *    failing silently or falsely reporting the activity opened.
 */
object BalSafeLauncher {
    private const val CHANNEL_ID = "venom_action_launch_channel"
    private val notifSeq = AtomicInteger(7200)

    fun launchActivity(
        context: Context,
        intent: Intent,
        fallbackTitle: String,
        fallbackBody: String
    ): BalLaunchResult {
        val appCtx = context.applicationContext
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        if (VenomAccessibilityService.launchActivityFromBackground(intent)) {
            return BalLaunchResult.LAUNCHED
        }

        val canAttemptDirect = isAppInForeground(appCtx) || Settings.canDrawOverlays(appCtx)
        if (canAttemptDirect) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val opts = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                    val pi = PendingIntent.getActivity(
                        appCtx,
                        notifSeq.incrementAndGet() and 0x7FFF,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    pi.send(appCtx, 0, null, null, null, null, opts.toBundle())
                    return BalLaunchResult.LAUNCHED
                } else {
                    context.startActivity(intent)
                    return BalLaunchResult.LAUNCHED
                }
            } catch (_: ActivityNotFoundException) {
                return BalLaunchResult.NOT_FOUND
            } catch (_: Throwable) {
                // Fall through to actionable notification fallback below.
            }
        }

        return if (postActionNotification(appCtx, intent, fallbackTitle, fallbackBody)) {
            BalLaunchResult.NOTIFICATION_FALLBACK
        } else {
            BalLaunchResult.FAILED
        }
    }

    private fun isAppInForeground(context: Context): Boolean {
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            val myPkg = context.packageName
            am.runningAppProcesses.orEmpty().any { proc ->
                proc.processName == myPkg &&
                    proc.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
            }
        }.getOrDefault(false)
    }

    private fun postActionNotification(
        context: Context,
        intent: Intent,
        title: String,
        body: String
    ): Boolean {
        return runCatching {
            val mgr = context.getSystemService(NotificationManager::class.java) ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Venom Action Prompts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Tap-to-open actions when Android restricts background screen launches"
                }
                mgr.createNotificationChannel(ch)
            }
            val id = notifSeq.incrementAndGet()
            val pi = PendingIntent.getActivity(
                context,
                id and 0x7FFF,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_venom_notif)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            mgr.notify(id, notif)
            true
        }.getOrDefault(false)
    }
}
