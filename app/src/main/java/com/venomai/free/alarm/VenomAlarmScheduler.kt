package com.venomai.free.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import com.venomai.free.MainActivity

/**
 * Schedules and cancels real exact Android alarms & countdown timers via AlarmManager.setAlarmClock
 * and provides flagship hardware vibration / haptic feedback helpers.
 * All showIntents route 100% back inside Venom AI (VenomAlarmSection) — never external Clock apps.
 */
object VenomAlarmScheduler {

    const val ACTION_ALARM_TRIGGER = "com.venomai.free.alarm.ACTION_ALARM_TRIGGER"
    const val ACTION_ALARM_DISMISS = "com.venomai.free.alarm.ACTION_ALARM_DISMISS"
    const val ACTION_ALARM_SNOOZE = "com.venomai.free.alarm.ACTION_ALARM_SNOOZE"
    const val ACTION_TIMER_TRIGGER = "com.venomai.free.alarm.ACTION_TIMER_TRIGGER"
    const val EXTRA_ALARM_ID = "venom_alarm_id"
    const val EXTRA_IS_TEST = "venom_alarm_is_test"
    const val EXTRA_IS_TIMER = "venom_alarm_is_timer"
    const val EXTRA_TIMER_LABEL = "venom_timer_label"
    private const val TIMER_REQUEST_CODE = 909_419

    fun canScheduleExactAlarms(context: Context): Boolean {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
    }

    fun schedule(
        context: Context,
        alarm: VenomAlarmItem,
        overrideTriggerMs: Long? = null
    ): Long {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return 0L
        val triggerMs = overrideTriggerMs
            ?: VenomAlarmEngineLogic.computeNextTriggerMillis(alarm, System.currentTimeMillis())

        val triggerIntent = Intent(context, VenomAlarmReceiver::class.java).apply {
            action = ACTION_ALARM_TRIGGER
            putExtra(EXTRA_ALARM_ID, alarm.id)
        }
        val operation = PendingIntent.getBroadcast(
            context,
            alarm.requestCode,
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_SCREEN, "VenomAlarmSection")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val showPendingIntent = PendingIntent.getActivity(
            context,
            alarm.requestCode + 50_000,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        runCatching {
            val info = AlarmManager.AlarmClockInfo(triggerMs, showPendingIntent)
            am.setAlarmClock(info, operation)
        }.onFailure {
            runCatching {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, operation)
            }
        }
        return triggerMs
    }

    fun cancel(context: Context, alarm: VenomAlarmItem) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerIntent = Intent(context, VenomAlarmReceiver::class.java).apply {
            action = ACTION_ALARM_TRIGGER
            putExtra(EXTRA_ALARM_ID, alarm.id)
        }
        val operation = PendingIntent.getBroadcast(
            context,
            alarm.requestCode,
            triggerIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (operation != null) {
            am.cancel(operation)
            operation.cancel()
        }
    }

    fun scheduleTimer(context: Context, triggerAtMs: Long, label: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, VenomAlarmReceiver::class.java).apply {
            action = ACTION_TIMER_TRIGGER
            putExtra(EXTRA_TIMER_LABEL, label)
        }
        val operation = PendingIntent.getBroadcast(
            context,
            TIMER_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val showIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_SCREEN, "VenomAlarmSection")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val showPi = PendingIntent.getActivity(
            context,
            TIMER_REQUEST_CODE + 1,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMs, showPi), operation)
        }.onFailure {
            runCatching {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, operation)
            }
        }
    }

    fun cancelTimer(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, VenomAlarmReceiver::class.java).apply {
            action = ACTION_TIMER_TRIGGER
        }
        val operation = PendingIntent.getBroadcast(
            context,
            TIMER_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (operation != null) {
            am.cancel(operation)
            operation.cancel()
        }
    }

    @Suppress("DEPRECATION")
    private fun getVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun triggerHapticTick(context: Context) {
        runCatching {
            val v = getVibrator(context) ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else {
                v.vibrate(VibrationEffect.createOneShot(14L, 110))
            }
        }
    }

    fun previewVibration(context: Context, pattern: VenomVibrationPattern) {
        runCatching {
            val v = getVibrator(context) ?: return
            if (!v.hasVibrator()) return
            v.cancel()
            val effect = if (v.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(pattern.timings, pattern.amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(pattern.timings, -1)
            }
            v.vibrate(effect)
        }
    }

    fun startLoopingVibration(context: Context, pattern: VenomVibrationPattern) {
        runCatching {
            val v = getVibrator(context) ?: return
            if (!v.hasVibrator()) return
            v.cancel()
            val effect = if (v.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(pattern.timings, pattern.amplitudes, 0)
            } else {
                VibrationEffect.createWaveform(pattern.timings, 0)
            }
            v.vibrate(effect)
        }
    }

    fun stopVibration(context: Context) {
        runCatching {
            getVibrator(context)?.cancel()
        }
    }
}
