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
    val mode: String = "STOPPED", // "BUILTIN_LINUX", "STARTING", "NOT_INSTALLED", "NEEDS_REINSTALL", "STOPPED"
    val keepAlive24x7: Boolean = false,
    val restartCount: Int = 0,
    val hasRootfs: Boolean = false,
    val hasProot: Boolean = false,
    val hasNode: Boolean = false,
    val hasAgy: Boolean = false,
    val activePort: Int = 8787,
    val lastStatusText: String = "Built-In Linux Engine idle",
    val engineLogs: List<String> = emptyList()
)

/**
 * Built-In Venom Linux Engine Foreground Service (100% Zero-Termux).
 * - Uses fast /v1/ping probe (never spawns 7 agy subprocesses on watchdog poll).
 * - Deduplicates repeated log lines so real PRoot / Node / agy diagnostics stay readable.
 * - Sets XDG_CONFIG_HOME, XDG_DATA_HOME, SSL_CERT_FILE, NODE_EXTRA_CA_CERTS, and SSH_CONNECTION.
 */
class VenomBridgeService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watchdogJob: Job? = null
    private var logDrainJob: Job? = null
    private var childProcess: Process? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopChildProcess()
                bridgeAuthToken = ""
                _state.update {
                    it.copy(
                        serviceRunning = false,
                        bridgeReachable = false,
                        mode = "STOPPED",
                        lastStatusText = "Built-In Linux Engine stopped"
                    )
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESTART -> {
                stopChildProcess()
            }
        }

        val keepAlive = intent?.getBooleanExtra(EXTRA_KEEP_ALIVE_24X7, false)
            ?: getSavedKeepAlive(applicationContext)
        saveKeepAlive(applicationContext, keepAlive)

        ensureNotificationChannel()
        runCatching {
            val notif = buildNotification("Starting Built-In Linux Engine...")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notif,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
        }

        _state.update {
            it.copy(
                serviceRunning = true,
                keepAlive24x7 = keepAlive,
                mode = "STARTING",
                lastStatusText = "Checking Built-In Linux Engine..."
            )
        }

        if (watchdogJob?.isActive != true) {
            watchdogJob = serviceScope.launch {
                runWatchdogLoop()
            }
        }

        return if (keepAlive) START_STICKY else START_NOT_STICKY
    }

    private fun appendLog(line: String) {
        val clean = line.trim()
        if (clean.isEmpty()) return
        _state.update { st ->
            if (st.engineLogs.lastOrNull() == clean) st
            else st.copy(engineLogs = (st.engineLogs + clean).takeLast(30))
        }
    }

    private suspend fun runWatchdogLoop() {
        val bridgeScript = extractBundledBridgeScript(applicationContext)
        var restarts = 0
        var currentPort = 8787

        while (serviceScope.isActive) {
            val rootfsDir = VenomLinuxEnvManager.getRootfsDir(applicationContext)
            val prootBin = VenomLinuxEnvManager.findProotBinary(applicationContext)
            val prootLoader = VenomLinuxEnvManager.findProotLoader(applicationContext)
            val markerFile = File(rootfsDir, ".venom_rootfs_ready")
            val nodeBin = File(rootfsDir, "usr/bin/node")
            val libExists = File(rootfsDir, "lib").exists() || File(rootfsDir, "usr/lib").exists()
            val agyBinExists = File(rootfsDir, "usr/local/bin/agy").exists() || File(rootfsDir, "root/.local/bin/agy").exists()
            val rootfsReady = markerFile.exists() && nodeBin.exists()

            _state.update {
                it.copy(
                    hasRootfs = rootfsReady,
                    hasProot = prootBin != null,
                    hasNode = nodeBin.exists(),
                    hasAgy = agyBinExists
                )
            }

            val alivePort = if (bridgeAuthToken.isNotBlank()) {
                when {
                    isLocalBridgeAlive(currentPort) -> currentPort
                    currentPort != 8787 && isLocalBridgeAlive(8787) -> 8787
                    currentPort != 8797 && isLocalBridgeAlive(8797) -> 8797
                    else -> -1
                }
            } else {
                -1
            }
            if (alivePort > 0) {
                currentPort = alivePort
                val text = if (agyBinExists) {
                    "Built-In Linux Engine active (Node 22 + agy ready • :$currentPort)"
                } else {
                    "Built-In Engine active (127.0.0.1:$currentPort)"
                }
                _state.update {
                    it.copy(
                        serviceRunning = true,
                        bridgeReachable = true,
                        activePort = currentPort,
                        mode = "BUILTIN_LINUX",
                        restartCount = restarts,
                        lastStatusText = text
                    )
                }
                updateNotification(text)
                delay(5000L)
                continue
            }

            if (!markerFile.exists() && nodeBin.exists() && libExists) {
                appendLog("Existing 400 MB RootFS detected without marker — running zero-redownload soft-repair...")
                VenomLinuxEnvManager.softRepairIfPresent(applicationContext)
            }

            if (!markerFile.exists()) {
                val msg = "Linux RootFS not installed — tap Download & Install in Built-In Linux Engine."
                appendLog(msg)
                _state.update {
                    it.copy(
                        serviceRunning = true,
                        bridgeReachable = false,
                        mode = "NOT_INSTALLED",
                        lastStatusText = msg
                    )
                }
                updateNotification(msg)
                delay(6000L)
                continue
            }

            if (!nodeBin.exists() || !libExists) {
                val msg = "Incomplete RootFS (node=${nodeBin.exists()}, lib=$libExists, agy=$agyBinExists). Tap Download & Install in Built-In Linux Engine!"
                appendLog(msg)
                _state.update {
                    it.copy(
                        serviceRunning = true,
                        bridgeReachable = false,
                        mode = "NEEDS_REINSTALL",
                        lastStatusText = msg
                    )
                }
                updateNotification(msg)
                delay(10000L)
                continue
            }

            if (prootBin == null) {
                val msg = "libproot.so not found in APK nativeLibraryDir."
                appendLog(msg)
                _state.update {
                    it.copy(
                        serviceRunning = true,
                        bridgeReachable = false,
                        mode = "STOPPED",
                        lastStatusText = msg
                    )
                }
                updateNotification(msg)
                delay(10000L)
                continue
            }

            if (bridgeScript != null && childProcess?.isAlive != true) {
                if (currentPort == 8787 && isPortOccupiedByForeignServer(8787)) {
                    appendLog("Port 8787 is occupied by another service — switching Built-In Engine to dedicated port 8797")
                    currentPort = 8797
                }
                restarts++
                VenomLinuxEnvManager.migrateLegacyAuthToVault(applicationContext)
                // Restore mirrored Agy auth tokens from filesDir/agy_auth_vault + EncryptedSharedPreferences
                // BEFORE launching the :8787 PRoot bridge (survives APK versionCode upgrades seamlessly!).
                runCatching {
                    com.venomai.free.taskagent.AgyAuthPersistenceMirror.restoreIfMissingOrStale(applicationContext)
                }
                val authVaultDir = VenomLinuxEnvManager.ensureAuthVaultDirs(applicationContext)
                VenomLinuxEnvManager.ensureNetworkConfig(rootfsDir)
                val launchMsg = "Launching Built-In Linux Engine (attempt #$restarts)..."
                appendLog(launchMsg)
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
                    val bootToken = generateAuthToken()
                    bridgeAuthToken = bootToken
                    val tmpDir = File(applicationContext.cacheDir.canonicalFile, "proot_tmp").apply { mkdirs() }
                    val cmd = mutableListOf(
                        prootBin.absolutePath,
                        "--link2symlink",
                        "-r", rootfsDir.absolutePath,
                        "-0",
                        "-w", "/root",
                        "-b", "/dev",
                        "-b", "/proc",
                        "-b", "${bridgeScript.parentFile?.canonicalFile?.absolutePath}:/venom_bridge",
                        "-b", "${applicationContext.filesDir.canonicalFile.absolutePath}:/venom_files",
                        "-b", "${File(authVaultDir, "config").absolutePath}:/root/.config",
                        "-b", "${File(authVaultDir, "local_state").absolutePath}:/root/.local/state",
                        "-b", "${File(authVaultDir, "antigravity").absolutePath}:/root/.antigravity",
                        "-b", "${File(authVaultDir, "agy").absolutePath}:/root/.agy"
                    )
                    val extStorage = File("/storage/emulated/0")
                    if (extStorage.exists() && extStorage.canRead()) {
                        cmd.add("-b")
                        cmd.add("/storage/emulated/0:/storage/emulated/0")
                    }
                    cmd.addAll(
                        listOf(
                            "/usr/bin/env",
                            "-i",
                            "HOME=/root",
                            "USER=root",
                            "XDG_CONFIG_HOME=/root/.config",
                            "XDG_DATA_HOME=/root/.local/share",
                            "XDG_STATE_HOME=/root/.local/state",
                            "LANG=C.UTF-8",
                            "TERM=dumb",
                            "BROWSER=echo",
                            "SSH_CONNECTION=127.0.0.1 54321 127.0.0.1 22",
                            "SSL_CERT_FILE=/etc/ssl/certs/ca-certificates.crt",
                            "NODE_EXTRA_CA_CERTS=/etc/ssl/certs/ca-certificates.crt",
                            "PATH=/root/.local/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                            "VENOM_AGY_PORT=$currentPort",
                            "VENOM_BRIDGE_TOKEN=$bootToken",
                            "VENOM_ALLOWED_ROOTS=/venom_files:/storage/emulated/0",
                            "/usr/bin/node",
                            "/venom_bridge/venom_agy_bridge.mjs"
                        )
                    )
                    val pb = ProcessBuilder(cmd)
                    pb.environment().remove("LD_PRELOAD")
                    pb.environment()["PROOT_TMP_DIR"] = tmpDir.absolutePath
                    pb.environment()["PROOT_NO_SECCOMP"] = "1"
                    if (prootLoader != null) {
                        pb.environment()["PROOT_LOADER"] = prootLoader.absolutePath
                    }
                    pb.redirectErrorStream(true)
                    val proc = pb.start()
                    childProcess = proc

                    logDrainJob?.cancel()
                    logDrainJob = serviceScope.launch {
                        runCatching {
                            proc.inputStream.bufferedReader().useLines { lines ->
                                lines.forEach { line -> appendLog(line) }
                            }
                        }
                        val code = runCatching { proc.waitFor() }.getOrDefault(-1)
                        appendLog("Engine exited (code=$code)")
                    }
                }.onFailure { err ->
                    val errMsg = "Launch error: ${err.message}"
                    appendLog(errMsg)
                    _state.update {
                        it.copy(
                            bridgeReachable = false,
                            lastStatusText = errMsg
                        )
                    }
                }
            }
            val backoffMs = when {
                restarts <= 2 -> 3500L
                restarts <= 5 -> 7000L
                else -> 15000L
            }
            delay(backoffMs)
        }
    }

    private fun isLocalBridgeAlive(port: Int = 8787): Boolean {
        return runCatching {
            val conn = (URL("http://127.0.0.1:$port/v1/ping").openConnection() as HttpURLConnection).apply {
                connectTimeout = 1500
                readTimeout = 2000
                requestMethod = "GET"
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching false
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                body.contains("venom-agy-bridge") && body.contains("authLoginSupported")
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    private fun isPortOccupiedByForeignServer(port: Int): Boolean {
        return runCatching {
            java.net.Socket().use { sock ->
                sock.connect(java.net.InetSocketAddress("127.0.0.1", port), 400)
            }
            bridgeAuthToken.isBlank() || !isLocalBridgeAlive(port)
        }.getOrDefault(false)
    }

    private fun stopChildProcess() {
        logDrainJob?.cancel()
        logDrainJob = null
        runCatching { childProcess?.destroy() }
        childProcess = null
    }

    private fun ensureNotificationChannel() {
        // Unified silent minimized channel is created centrally in VenomApplication.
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
            .setContentTitle("Venom Built-In Linux Engine")
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    private fun updateNotification(text: String) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIFICATION_ID, buildNotification(text))
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf(startId)
    }

    override fun onDestroy() {
        watchdogJob?.cancel()
        stopChildProcess()
        bridgeAuthToken = ""
        serviceScope.cancel()
        _state.update { it.copy(serviceRunning = false, bridgeReachable = false, mode = "STOPPED") }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = com.venomai.free.VenomApplication.CHANNEL_UNIFIED_STATUS
        private const val NOTIFICATION_ID = com.venomai.free.VenomApplication.UNIFIED_FOREGROUND_NOTIFICATION_ID
        private const val PREFS_NAME = "venom_bridge_service_prefs"
        private const val KEY_KEEP_ALIVE = "keep_alive_24x7"

        const val ACTION_START = "com.venomai.free.terminal.ACTION_START_BRIDGE"
        const val ACTION_RESTART = "com.venomai.free.terminal.ACTION_RESTART_BRIDGE"
        const val ACTION_STOP = "com.venomai.free.terminal.ACTION_STOP_BRIDGE"
        const val EXTRA_KEEP_ALIVE_24X7 = "keep_alive_24x7"

        @Volatile
        private var bridgeAuthToken: String = ""

        fun authToken(): String = bridgeAuthToken

        fun generateAuthToken(): String {
            val bytes = ByteArray(32)
            java.security.SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        private val _state = MutableStateFlow(BridgeServiceState())
        val state: StateFlow<BridgeServiceState> = _state.asStateFlow()

        fun activeBaseUrl(): String = "http://127.0.0.1:${_state.value.activePort}"

        /**
         * Records bridge boot / reconnect failure reasons straight into Engine Logs tab.
         */
        fun recordExternalLog(line: String) {
            val ts = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
            val entry = "[$ts] $line"
            _state.update { st ->
                st.copy(engineLogs = (st.engineLogs + entry).takeLast(160))
            }
        }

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

        fun restart(context: Context, keepAlive24x7: Boolean) {
            saveKeepAlive(context, keepAlive24x7)
            val intent = Intent(context.applicationContext, VenomBridgeService::class.java).apply {
                action = ACTION_RESTART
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
                val outDir = File(context.applicationContext.filesDir.canonicalFile, "venom_bridge").apply { mkdirs() }
                val outFile = File(outDir, "venom_agy_bridge.mjs")
                context.applicationContext.assets.open("venom_agy_bridge.mjs").use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                outFile
            }.getOrNull()
        }
    }
}
