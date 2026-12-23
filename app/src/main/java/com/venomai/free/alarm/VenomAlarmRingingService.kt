package com.venomai.free.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.venomai.free.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class VenomAlarmRingingService : Service() {

    companion object {
        private const val CHANNEL_ID = "venom_alarm_ringing_v1"
        private const val NOTIFICATION_ID = 41801
        private const val AUTO_STOP_REAL_MS = 10 * 60 * 1000L
        private const val AUTO_STOP_TEST_MS = 5_500L

        fun startTestRing(context: Context, alarm: VenomAlarmItem) {
            val intent = Intent(context.applicationContext, VenomAlarmRingingService::class.java).apply {
                putExtra(VenomAlarmScheduler.EXTRA_ALARM_ID, alarm.id)
                putExtra(VenomAlarmScheduler.EXTRA_IS_TEST, true)
                putExtra(VenomAlarmScheduler.EXTRA_IS_TIMER, false)
            }
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var mediaPlayer: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var volumeRampJob: Job? = null
    private var autoStopJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        VenomAlarmRepository.init(applicationContext)
        val alarmId = intent?.getStringExtra(VenomAlarmScheduler.EXTRA_ALARM_ID)
        val isTest = intent?.getBooleanExtra(VenomAlarmScheduler.EXTRA_IS_TEST, false) == true
        val isTimer = intent?.getBooleanExtra(VenomAlarmScheduler.EXTRA_IS_TIMER, false) == true
        val timerLabel = intent?.getStringExtra(VenomAlarmScheduler.EXTRA_TIMER_LABEL).orEmpty().ifBlank { "Venom Timer" }

        val alarm = if (isTimer) {
            VenomAlarmItem(
                id = "vt_ring",
                hour = 0,
                minute = 0,
                label = timerLabel,
                vibrate = true,
                vibrationPattern = VenomVibrationPattern.STANDARD,
                soundEnabled = true
            )
        } else {
            VenomAlarmRepository.findById(applicationContext, alarmId)
                ?: VenomAlarmItem(
                    id = alarmId ?: "va_test",
                    hour = 7,
                    minute = 0,
                    label = if (isTest) "Venom Alarm Test" else "Venom Alarm"
                )
        }

        VenomAlarmRepository.setRingingAlarm(alarm)
        ensureChannel()
        acquireWakeLock()

        val notification = buildRingingNotification(alarm, isTest, isTimer)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (alarm.soundEnabled) {
            startAlarmAudio(
                customUriStr = alarm.ringtoneUri,
                gradual = VenomAlarmRepository.settingsFlow.value.gradualVolume && !isTest && !isTimer
            )
        }
        if (alarm.vibrate) {
            VenomAlarmScheduler.startLoopingVibration(applicationContext, alarm.vibrationPattern)
        }

        runCatching {
            val fullIntent = Intent(applicationContext, VenomAlarmRingActivity::class.java).apply {
                putExtra(VenomAlarmScheduler.EXTRA_ALARM_ID, alarm.id)
                putExtra(VenomAlarmScheduler.EXTRA_IS_TEST, isTest)
                putExtra(VenomAlarmScheduler.EXTRA_IS_TIMER, isTimer)
                putExtra(VenomAlarmScheduler.EXTRA_TIMER_LABEL, timerLabel)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            startActivity(fullIntent)
        }

        autoStopJob?.cancel()
        autoStopJob = serviceScope.launch {
            delay(if (isTest) AUTO_STOP_TEST_MS else AUTO_STOP_REAL_MS)
            VenomAlarmRepository.setRingingAlarm(null)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun startAlarmAudio(customUriStr: String, gradual: Boolean) {
        stopAlarmAudio()
        val candidates = buildList<Uri> {
            if (customUriStr.isNotBlank()) {
                runCatching { Uri.parse(customUriStr) }.getOrNull()?.let { add(it) }
            }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { add(it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let { add(it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let { add(it) }
        }

        for (uri in candidates) {
            val started = runCatching {
                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(applicationContext, uri)
                    isLooping = true
                    prepare()
                    val startVol = if (gradual) 0.22f else 1.0f
                    setVolume(startVol, startVol)
                    start()
                }
                mediaPlayer = player
                true
            }.getOrDefault(false)
            if (started) {
                if (gradual) {
                    volumeRampJob?.cancel()
                    volumeRampJob = serviceScope.launch {
                        val steps = 16
                        for (i in 1..steps) {
                            delay(500L)
                            val vol = (0.22f + (0.78f * i / steps)).coerceIn(0.22f, 1.0f)
                            runCatching { mediaPlayer?.setVolume(vol, vol) }
                        }
                    }
                }
                return
            }
        }
    }

    private fun stopAlarmAudio() {
        volumeRampJob?.cancel()
        runCatching {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        mediaPlayer = null
    }

    private fun acquireWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (wakeLock?.isHeld != true) {
                wakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "VenomAi:AlarmRingingWakeLock"
                ).apply {
                    setReferenceCounted(false)
                    acquire(AUTO_STOP_REAL_MS)
                }
            }
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Venom Alarm Ringing",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Full-screen high-priority alerts for in-app Venom Alarms and Timers"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildRingingNotification(alarm: VenomAlarmItem, isTest: Boolean, isTimer: Boolean): Notification {
        val fullScreenIntent = Intent(applicationContext, VenomAlarmRingActivity::class.java).apply {
            putExtra(VenomAlarmScheduler.EXTRA_ALARM_ID, alarm.id)
            putExtra(VenomAlarmScheduler.EXTRA_IS_TEST, isTest)
            putExtra(VenomAlarmScheduler.EXTRA_IS_TIMER, isTimer)
            putExtra(VenomAlarmScheduler.EXTRA_TIMER_LABEL, alarm.label)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val fullScreenPi = PendingIntent.getActivity(
            applicationContext,
            alarm.requestCode + 10_000,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(applicationContext, VenomAlarmReceiver::class.java).apply {
            action = VenomAlarmScheduler.ACTION_ALARM_DISMISS
            putExtra(VenomAlarmScheduler.EXTRA_ALARM_ID, alarm.id)
            putExtra(VenomAlarmScheduler.EXTRA_IS_TIMER, isTimer)
        }
        val dismissPi = PendingIntent.getBroadcast(
            applicationContext,
            alarm.requestCode + 20_000,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(applicationContext, VenomAlarmReceiver::class.java).apply {
            action = VenomAlarmScheduler.ACTION_ALARM_SNOOZE
            putExtra(VenomAlarmScheduler.EXTRA_ALARM_ID, alarm.id)
        }
        val snoozePi = PendingIntent.getBroadcast(
            applicationContext,
            alarm.requestCode + 30_000,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when {
            isTimer -> "Timer Complete • ${alarm.label}"
            isTest -> "Test Alarm • ${alarm.formattedTime12h()}"
            else -> "Venom Alarm • ${alarm.formattedTime12h()}"
        }
        val contentSubtitle = when {
            isTimer -> "Tap to stop timer"
            alarm.alarmType == VenomAlarmType.TASK -> alarm.taskNote.ifBlank { alarm.label }
            alarm.alarmType == VenomAlarmType.CALL -> "Call ${alarm.callName.ifBlank { alarm.callNumber }}"
            else -> alarm.label
        }

        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm_clock)
            .setContentTitle(title)
            .setContentText(contentSubtitle)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPi)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(R.drawable.ic_close, "Dismiss", dismissPi)

        if (!isTest && !isTimer) {
            builder.addAction(R.drawable.ic_pomodoro_timer, "Snooze ${alarm.snoozeMinutes}m", snoozePi)
        }
        return builder.build()
    }

    override fun onDestroy() {
        autoStopJob?.cancel()
        stopAlarmAudio()
        VenomAlarmScheduler.stopVibration(applicationContext)
        VenomAlarmRepository.setRingingAlarm(null)
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        serviceScope.cancel()
        super.onDestroy()
    }
}
