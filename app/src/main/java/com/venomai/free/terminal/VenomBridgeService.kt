package com.venomai.free.terminal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.venomai.free.MainActivity
import com.venomai.free.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class BridgeServiceState(
    val serviceRunning: Boolean = false,
    val bridgeReachable: Boolean = false,
    val mode: String = "STOPPED", // "BUILTIN_LINUX", "EXTERNAL_BRIDGE", "STARTING", "STOPPED"
    val keepAlive24x7: Boolean = false,
    val restartCount: Int = 0,
    val lastStatusText: String = "Engine idle"
)

/**
 * Phase 2 & 3 — Venom Coding Engine Foreground Service (24/7 + Smart On-Demand).
 * - Automatically extracts bundled `assets/venom_agy_bridge.mjs` to `files/venom_bridge/`.
 * - When `venom_linux_rootfs` + `libproot.so` are installed, launches `node venom_agy_bridge.mjs`
 *   inside the isolated ARM64 Linux RootFS with an auto-restart watchdog (`START_STICKY`).
 * - When using external Termux bridge, monitors `127.0.0.1:8787` health and keeps status synced.
 */
class VenomBridgeService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watchdogJob: Job? = null
    private var childProcess: Process? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopChildProcess()
                _state.update {
                    it.copy(
                        serviceRunning = false,
                        mode = "STOPPED",
                        lastStatusText = "Venom Coding Engine stopped"
                    )
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val keepAlive = intent?.getBooleanExtra(EXTRA_KEEP_ALIVE_24X7, false)
            ?: getSavedKeepAlive(applicationContext)
        saveKeepAlive(applicationContext, keepAlive)

        ensureNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Starting Venom Coding Engine..."))

        _state.update {
            it.copy(
                serviceRunning = true,
                keepAlive24x7 = keepAlive,
                mode = "STARTING",
                lastStatusText = "Initializing Antigravity CLI bridge..."
            )
        }

        if (watchdogJob?.isActive != true) {
            watchdogJob = serviceScope.launch {
                runWatchdogLoop()
            }
        }

        return if (keepAlive) START_STICKY else START_NOT_STICKY
    }

    private suspend fun runWatchdogLoop() {
        val bridgeScript = extractBundledBridgeScript(applicationContext)
        var restarts = 0

        while (serviceScope.isActive) {
            // 1. Check if bridge is already reachable on 127.0.0.1:8787 (either built-in or Termux)
            if (isLocalBridgeAlive()) {
                val modeNow = if (childProcess?.isAlive == true) "BUILTIN_LINUX" else "EXTERNAL_BRIDGE"
                val text = if (modeNow == "BUILTIN_LINUX") {
                    "Built-In Linux Engine active (127.0.0.1:8787)"
                } else {
                    "Local Antigravity Bridge connected (127.0.0.1:8787)"
                }
                _state.update {
                    it.copy(
                        serviceRunning = true,
                        bridgeReachable = true,
                        mode = modeNow,
                        restartCount = restarts,
                        lastStatusText = text
                    )
                }
                updateNotification(text)
                delay(6000L)
                continue
            }

            // 2. If built-in Linux RootFS + libproot.so are ready, auto-spawn node bridge inside RootFS!
            val rootfsDir = VenomLinuxEnvManager.getRootfsDir(applicationContext)
            val prootBin = VenomLinuxEnvManager.findProotBinary(applicationContext)
            val rootfsReady = File(rootfsDir, ".venom_rootfs_ready").exists()

            if (rootfsReady && prootBin != null && bridgeScript != null) {
                restarts++
                val launchMsg = "Launching Built-In Linux Bridge (attempt #$restarts)..."
                _state.update {
                    it.copy(
                        serviceRunning = true,
                        bridgeReachable = false,
                        mode = "BUILTIN_LINUX",
                        restartCount = restarts,
                        lastStatusText = launchMsg
                    )
                }
                updateNotification(launchMsg)
                runCatching {
                    stopChildProcess()
                    val tmpDir = File(applicationContext.cacheDir, "proot_tmp").apply { mkdirs() }
                    val pb = ProcessBuilder(
                        prootBin.absolutePath,
                        "-r", rootfsDir.absolutePath,
                        "-0",
                        "-w", "/root",
                        "-b", "/dev",
                        "-b", "/proc",
                        "-b", "/sys",
                        "-b", "${bridgeScript.parentFile?.absolutePath}:/venom_bridge",
                        "-b", "${applicationContext.filesDir.absolutePath}:/venom_files",
                        "/usr/bin/env",
                        "HOME=/root",
                        "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                        "VENOM_AGY_PORT=8787",
                        "node", "/venom_bridge/venom_agy_bridge.mjs"
                    )
                    pb.environment()["PROOT_TMP_DIR"] = tmpDir.absolutePath
                    pb.redirectErrorStream(true)
                    childProcess = pb.start()
                }.onFailure { err ->
                    _state.update {
                        it.copy(
                            bridgeReachable = false,
                            lastStatusText = "Built-In launch error: ${err.message}"
                        )
                    }
                }
                delay(3500L)
            } else {
                val waitingText = if (rootfsReady) {
                    "RootFS installed • Waiting for libproot.so or local bridge on :8787"
                } else {
                    "Waiting for Antigravity Bridge on 127.0.0.1:8787"
                }
                _state.update {
                    it.copy(
                        serviceRunning = true,
                        bridgeReachable = false,
                        mode = "EXTERNAL_BRIDGE",
                        lastStatusText = waitingText
                    )
                }
                updateNotification(waitingText)
                delay(5000L)
            }
        }
    }

    private fun isLocalBridgeAlive(): Boolean {
        return runCatching {
            val conn = (URL("http://127.0.0.1:8787/v1/status").openConnection() as HttpURLConnection).apply {
                connectTimeout = 1500
                readTimeout = 2000
                requestMethod = "GET"
            }
            try {
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    private fun stopChildProcess() {
        runCatching { childProcess?.destroy() }
        childProcess = null
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Venom Coding Engine",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Antigravity CLI Coding Engine & Bridge ready in background"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_venom_notif)
            .setContentTitle("Venom Antigravity Engine")
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotification(text: String) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIFICATION_ID, buildNotification(text))
        }
    }

    override fun onDestroy() {
        watchdogJob?.cancel()
        stopChildProcess()
        serviceScope.cancel()
        _state.update { it.copy(serviceRunning = false, mode = "STOPPED") }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "venom_coding_engine_channel"
        private const val NOTIFICATION_ID = 43117
        private const val PREFS_NAME = "venom_bridge_service_prefs"
        private const val KEY_KEEP_ALIVE = "keep_alive_24x7"

        const val ACTION_START = "com.venomai.free.terminal.ACTION_START_BRIDGE"
        const val ACTION_STOP = "com.venomai.free.terminal.ACTION_STOP_BRIDGE"
        const val EXTRA_KEEP_ALIVE_24X7 = "keep_alive_24x7"

        private val _state = MutableStateFlow(BridgeServiceState())
        val state: StateFlow<BridgeServiceState> = _state.asStateFlow()

        fun start(context: Context, keepAlive24x7: Boolean) {
            saveKeepAlive(context, keepAlive24x7)
            val intent = Intent(context.applicationContext, VenomBridgeService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_KEEP_ALIVE_24X7, keepAlive24x7)
            }
            runCatching {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }

        fun stop(context: Context) {
            saveKeepAlive(context, false)
            val intent = Intent(context.applicationContext, VenomBridgeService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun getSavedKeepAlive(context: Context): Boolean =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_KEEP_ALIVE, false)

        private fun saveKeepAlive(context: Context, enabled: Boolean) {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_KEEP_ALIVE, enabled).apply()
        }

        fun extractBundledBridgeScript(context: Context): File? {
            return runCatching {
                val outDir = File(context.applicationContext.filesDir, "venom_bridge").apply { mkdirs() }
                val outFile = File(outDir, "venom_agy_bridge.mjs")
                context.applicationContext.assets.open("venom_agy_bridge.mjs").use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                outFile
            }.getOrNull()
        }
    }
}
