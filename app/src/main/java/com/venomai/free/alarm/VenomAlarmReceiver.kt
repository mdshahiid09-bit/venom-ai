package com.venomai.free.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class VenomAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appCtx = context.applicationContext
        VenomAlarmRepository.init(appCtx)
        VenomTimerRepository.init(appCtx)

        when (action) {
            VenomAlarmScheduler.ACTION_ALARM_TRIGGER -> {
                val alarmId = intent.getStringExtra(VenomAlarmScheduler.EXTRA_ALARM_ID)
                val svcIntent = Intent(appCtx, VenomAlarmRingingService::class.java).apply {
                    putExtra(VenomAlarmScheduler.EXTRA_ALARM_ID, alarmId)
                    putExtra(VenomAlarmScheduler.EXTRA_IS_TEST, intent.getBooleanExtra(VenomAlarmScheduler.EXTRA_IS_TEST, false))
                    putExtra(VenomAlarmScheduler.EXTRA_IS_TIMER, false)
                }
                runCatching { ContextCompat.startForegroundService(appCtx, svcIntent) }
            }
            VenomAlarmScheduler.ACTION_TIMER_TRIGGER -> {
                val label = intent.getStringExtra(VenomAlarmScheduler.EXTRA_TIMER_LABEL)
                    ?: VenomTimerRepository.timerFlow.value.label
                VenomTimerRepository.resetTimer(appCtx)
                val svcIntent = Intent(appCtx, VenomAlarmRingingService::class.java).apply {
                    putExtra(VenomAlarmScheduler.EXTRA_IS_TIMER, true)
                    putExtra(VenomAlarmScheduler.EXTRA_TIMER_LABEL, label)
                }
                runCatching { ContextCompat.startForegroundService(appCtx, svcIntent) }
            }
            VenomAlarmScheduler.ACTION_ALARM_DISMISS -> {
                val alarmId = intent.getStringExtra(VenomAlarmScheduler.EXTRA_ALARM_ID)
                val isTimer = intent.getBooleanExtra(VenomAlarmScheduler.EXTRA_IS_TIMER, false)
                appCtx.stopService(Intent(appCtx, VenomAlarmRingingService::class.java))
                if (isTimer) {
                    VenomTimerRepository.resetTimer(appCtx)
                } else {
                    VenomAlarmRepository.onAlarmDismissed(appCtx, alarmId)
                }
            }
            VenomAlarmScheduler.ACTION_ALARM_SNOOZE -> {
                val alarmId = intent.getStringExtra(VenomAlarmScheduler.EXTRA_ALARM_ID)
                appCtx.stopService(Intent(appCtx, VenomAlarmRingingService::class.java))
                VenomAlarmRepository.onAlarmSnoozed(appCtx, alarmId)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                VenomAlarmRepository.rescheduleAllEnabled(appCtx)
                VenomTimerRepository.rescheduleIfRunning(appCtx)
            }
        }
    }
}
