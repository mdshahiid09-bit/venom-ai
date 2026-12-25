package com.venomai.free.taskagent

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.venomai.free.terminal.VenomLinuxEnvManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Distinct 4-state auth/engine model preventing false "Sign in with Google" screens
 * while the Built-In Linux engine / :8787 bridge is still booting or restarting.
 */
enum class AgySessionAuthState {
    BOOTING_WITH_SAVED_SESSION,
    AUTHENTICATED,
    UNAUTHENTICATED,
    EXPIRED
}

/**
 * Dual-Layer Auth Persistence Mirror for Antigravity CLI across APK updates:
 * - Mirrors auth snapshot (`has_saved_session = true`) + compact credential files from
 *   PRoot auth vault, /root/.gemini, and /root/.local into BOTH:
 *   1) EncryptedSharedPreferences ("venom_agy_auth_mirror_enc", AES256_SIV/GCM)
 *   2) Persistent app-private filesDir/agy_auth_vault/mirror_state.json + file backups
 * - Detects APK versionCode changes and missing/empty PRoot vault files, then silently
 *   restores them BEFORE starting the :8787 bridge or launching `agy`.
 */
object AgyAuthPersistenceMirror {
    private const val MIRROR_DIR_NAME = "agy_auth_vault"
    private const val LEGACY_MIRROR_DIR_NAME = "venom_agy_auth_mirror"
    private const val MIRROR_STATE_FILE = "mirror_state.json"
    private const val ENC_PREFS_NAME = "venom_agy_auth_mirror_enc"
    private const val FALLBACK_PREFS_NAME = "venom_agy_auth_mirror_fb"

    private const val KEY_HAS_SAVED_SESSION = "has_saved_session"
    private const val KEY_AUTHENTICATED = "authenticated"
    private const val KEY_ACCOUNT_EMAIL = "account_email"
    private const val KEY_LAST_VERIFIED_MS = "last_verified_ms"
    private const val KEY_APP_VERSION_CODE = "app_version_code"
    private const val KEY_MANIFEST_JSON = "vault_manifest_json"

    private const val MAX_SINGLE_FILE_BYTES = 512L * 1024L
    private const val MAX_TOTAL_BACKUP_FILES = 24
    private val SKIP_SEGMENTS = setOf("cache", "logs", "tmp", "crash", "gpu_cache", "node_modules")

    data class MirrorSnapshot(
        val hasSavedSession: Boolean,
        val accountEmail: String,
        val lastVerifiedMs: Long,
        val appVersionCode: Long,
        val fileCount: Int
    )

    /**
     * Pure-Kotlin 4-state resolver (unit-testable on JVM without Android Context).
     * NEVER treats "bridge offline / timeout / connection refused" as unauthenticated
     * when the user has a saved session.
     */
    fun resolveSessionAuthState(
        hasSavedSession: Boolean,
        bridgeOnline: Boolean,
        authenticated: Boolean,
        errorMessage: String? = null
    ): AgySessionAuthState {
        if (bridgeOnline && authenticated) return AgySessionAuthState.AUTHENTICATED
        val err = errorMessage.orEmpty().lowercase()
        val isTransientError = err.contains("timeout") ||
            err.contains("timed out") ||
            err.contains("connection refused") ||
            err.contains("failed to connect") ||
            err.contains("offline") ||
            err.contains("starting") ||
            err.contains("booting") ||
            err.contains("reset by peer") ||
            err.contains("eof")

        if (!bridgeOnline) {
            return if (hasSavedSession) AgySessionAuthState.BOOTING_WITH_SAVED_SESSION
            else AgySessionAuthState.UNAUTHENTICATED
        }

        // Bridge IS online, authenticated == false:
        if (hasSavedSession && isTransientError) {
            return AgySessionAuthState.BOOTING_WITH_SAVED_SESSION
        }
        val isExplicitAuthError = err.isBlank() ||
            err.contains("expired") ||
            err.contains("unauthorized") ||
            err.contains("401") ||
            err.contains("invalid_grant") ||
            err.contains("not authenticated") ||
            err.contains("sign-in") ||
            err.contains("sign in") ||
            err.contains("login required")
        return when {
            hasSavedSession && isExplicitAuthError -> AgySessionAuthState.EXPIRED
            hasSavedSession -> AgySessionAuthState.BOOTING_WITH_SAVED_SESSION
            else -> AgySessionAuthState.UNAUTHENTICATED
        }
    }

    /**
     * UI Gate rule: NEVER render the "Sign in with Google" card while booting or authenticated.
     */
    fun shouldShowGoogleSignInCard(state: AgySessionAuthState): Boolean =
        state == AgySessionAuthState.UNAUTHENTICATED || state == AgySessionAuthState.EXPIRED

    data class ReconnectOutcome(
        val finalState: AgySessionAuthState,
        val reconnectFailed: Boolean,
        val failureReason: String,
        val restartAttempted: Boolean,
        val lastStatus: AgyBridgeStatus
    )

    val RECONNECT_BACKOFF_MS: List<Long> = listOf(500L, 1000L, 2000L, 3000L, 3000L, 3000L, 3000L, 3000L) // ~18.5s total per attempt

    /**
     * Pure-Kotlin bounded reconnect state machine (unit-testable on JVM):
     * - Starts the bridge if offline, polls with bounded backoff (~20s max per attempt).
     * - Immediately returns AUTHENTICATED when live + authed.
     * - Immediately returns EXPIRED / UNAUTHENTICATED on explicit live 401/auth-missing response.
     * - On timeout/hang: triggers EXACTLY 1 clean bridge auto-restart and re-polls once.
     * - If still unreachable: returns reconnectFailed=true with exact failureReason (NO infinite spinner, NO false Sign-In card!).
     */
    suspend fun runBoundedReconnect(
        hasSavedSession: Boolean,
        backoffDelaysMs: List<Long> = RECONNECT_BACKOFF_MS,
        ensureBridgeStarted: suspend () -> Unit,
        restartBridge: suspend () -> Unit,
        probeStatus: suspend () -> AgyBridgeStatus,
        delayFn: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) }
    ): ReconnectOutcome {
        if (hasSavedSession) ensureBridgeStarted()
        var restartAttempted = false
        var lastStatus = AgyBridgeStatus()

        suspend fun pollWindow(): ReconnectOutcome? {
            for ((idx, waitMs) in backoffDelaysMs.withIndex()) {
                lastStatus = probeStatus()
                if (lastStatus.bridgeOnline && lastStatus.authenticated) {
                    return ReconnectOutcome(
                        finalState = AgySessionAuthState.AUTHENTICATED,
                        reconnectFailed = false,
                        failureReason = "",
                        restartAttempted = restartAttempted,
                        lastStatus = lastStatus
                    )
                }
                if (lastStatus.bridgeOnline && !lastStatus.authenticated) {
                    val resolved = resolveSessionAuthState(
                        hasSavedSession = hasSavedSession,
                        bridgeOnline = true,
                        authenticated = false,
                        errorMessage = lastStatus.errorMessage
                    )
                    if (resolved == AgySessionAuthState.EXPIRED || resolved == AgySessionAuthState.UNAUTHENTICATED) {
                        return ReconnectOutcome(
                            finalState = resolved,
                            reconnectFailed = false,
                            failureReason = lastStatus.errorMessage.orEmpty(),
                            restartAttempted = restartAttempted,
                            lastStatus = lastStatus
                        )
                    }
                }
                if (!hasSavedSession && !lastStatus.bridgeOnline) {
                    return ReconnectOutcome(
                        finalState = AgySessionAuthState.UNAUTHENTICATED,
                        reconnectFailed = false,
                        failureReason = lastStatus.errorMessage.orEmpty(),
                        restartAttempted = restartAttempted,
                        lastStatus = lastStatus
                    )
                }
                if (idx < backoffDelaysMs.lastIndex) {
                    delayFn(waitMs)
                }
            }
            return null
        }

        pollWindow()?.let { return it }

        // Attempt 1 timed out — trigger exactly 1 clean auto-restart of the bridge!
        restartAttempted = true
        restartBridge()
        pollWindow()?.let { return it }

        val reason = lastStatus.errorMessage?.takeIf { it.isNotBlank() }
            ?: "Bridge did not respond on :8787 after auto-restart (~${(backoffDelaysMs.sum() * 2) / 1000}s)."
        return ReconnectOutcome(
            finalState = AgySessionAuthState.BOOTING_WITH_SAVED_SESSION,
            reconnectFailed = true,
            failureReason = reason,
            restartAttempted = true,
            lastStatus = lastStatus
        )
    }

    /**
     * Pure-Kotlin helper used on upgrade/restore and JVM unit tests:
     * copies missing/empty (or older after APK versionCode bump) files from backupDir -> targetDir.
     */
    fun restoreMissingFilesFromBackup(
        backupDir: File,
        targetDir: File,
        appWasUpdated: Boolean
    ): Int {
        if (!backupDir.exists() || !backupDir.isDirectory) return 0
        if (!targetDir.exists()) targetDir.mkdirs()
        var restoredCount = 0
        backupDir.walkTopDown().maxDepth(5).filter { it.isFile && it.length() > 0L }.forEach { src ->
            val rel = src.relativeTo(backupDir).invariantSeparatorsPath
            val dst = File(targetDir, rel)
            val shouldCopy = !dst.exists() ||
                dst.length() == 0L ||
                (appWasUpdated && dst.lastModified() < src.lastModified())
            if (shouldCopy) {
                dst.parentFile?.mkdirs()
                src.copyTo(dst, overwrite = true)
                restoredCount++
            }
        }
        return restoredCount
    }

    private fun getMirrorDir(context: Context): File =
        File(context.applicationContext.filesDir.canonicalFile, MIRROR_DIR_NAME)

    private fun getLegacyMirrorDir(context: Context): File =
        File(context.applicationContext.filesDir.canonicalFile, LEGACY_MIRROR_DIR_NAME)

    private fun getMirrorStateFile(context: Context): File =
        File(getMirrorDir(context), MIRROR_STATE_FILE)

    private fun getMirrorFilesDir(context: Context): File =
        File(getMirrorDir(context), "vault_backup")

    private fun getMirrorRootfsDir(context: Context): File =
        File(getMirrorDir(context), "rootfs_backup")

    private fun getEncryptedPrefs(context: Context): SharedPreferences {
        val app = context.applicationContext
        return runCatching {
            val masterKey = MasterKey.Builder(app)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                app,
                ENC_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            app.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    @Suppress("DEPRECATION")
    private fun currentVersionCode(context: Context): Long {
        return runCatching {
            val pInfo = context.applicationContext.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pInfo.longVersionCode else pInfo.versionCode.toLong()
        }.getOrDefault(0L)
    }

    /**
     * Fast check used on frame 0 so the app enters BOOTING_WITH_SAVED_SESSION
     * instead of flashing the Google Sign-In card while the Linux engine warms up.
     */
    fun hasMirroredAuth(context: Context): Boolean {
        return runCatching {
            val prefs = getEncryptedPrefs(context)
            if (prefs.getBoolean(KEY_HAS_SAVED_SESSION, false) || prefs.getBoolean(KEY_AUTHENTICATED, false)) {
                return@runCatching true
            }
            listOf(getMirrorStateFile(context), File(getLegacyMirrorDir(context), MIRROR_STATE_FILE)).forEach { sf ->
                if (sf.exists() && sf.length() > 10L) {
                    val obj = JSONObject(sf.readText(StandardCharsets.UTF_8))
                    if (obj.optBoolean(KEY_HAS_SAVED_SESSION, false) || obj.optBoolean(KEY_AUTHENTICATED, false)) {
                        return@runCatching true
                    }
                }
            }
            val vault = VenomLinuxEnvManager.getAuthVaultDir(context)
            vault.exists() && vault.walkTopDown().maxDepth(4).any { it.isFile && it.length() > 16L }
        }.getOrDefault(false)
    }

    /**
     * Mirrors active authenticated Agy state (`has_saved_session = true`) + compact credential
     * files from PRoot auth vault, /root/.gemini, and /root/.local into BOTH EncryptedSharedPreferences
     * and filesDir/agy_auth_vault/.
     */
    fun persistFromVault(context: Context, status: AgyBridgeStatus): Boolean {
        if (!status.authenticated) return false
        return runCatching {
            val now = System.currentTimeMillis()
            val verCode = currentVersionCode(context)
            val vaultDir = VenomLinuxEnvManager.getAuthVaultDir(context)
            val backupDir = getMirrorFilesDir(context).apply { mkdirs() }
            val manifest = JSONArray()

            fun backupDirTree(srcRoot: File, dstRoot: File, relPrefix: String) {
                if (!srcRoot.exists() || !srcRoot.isDirectory) return
                val candidates = srcRoot.walkTopDown()
                    .maxDepth(5)
                    .filter { f ->
                        if (!f.isFile || f.length() <= 0L || f.length() > MAX_SINGLE_FILE_BYTES) return@filter false
                        val rel = f.relativeTo(srcRoot).invariantSeparatorsPath.lowercase()
                        SKIP_SEGMENTS.none { seg -> rel.contains("/$seg/") || rel.startsWith("$seg/") }
                    }
                    .sortedByDescending { it.lastModified() }
                    .take(MAX_TOTAL_BACKUP_FILES)
                    .toList()
                for (src in candidates) {
                    val rel = src.relativeTo(srcRoot).invariantSeparatorsPath
                    val dst = File(dstRoot, rel)
                    dst.parentFile?.mkdirs()
                    src.copyTo(dst, overwrite = true)

                    val entry = JSONObject()
                        .put("rel", if (relPrefix.isBlank()) rel else "$relPrefix/$rel")
                        .put("size", src.length())
                        .put("mtime", src.lastModified())
                    if (src.length() <= 32L * 1024L && manifest.length() < MAX_TOTAL_BACKUP_FILES) {
                        val b64 = Base64.encodeToString(src.readBytes(), Base64.NO_WRAP)
                        entry.put("b64", b64)
                    }
                    manifest.put(entry)
                }
            }

            // Backup external PRoot auth vault
            backupDirTree(vaultDir, backupDir, "")

            // Also backup /root/.gemini and /root/.local credential dirs inside rootfs
            val rootfs = VenomLinuxEnvManager.getRootfsDir(context)
            val rootfsBackup = getMirrorRootfsDir(context)
            backupDirTree(File(rootfs, "root/.gemini"), File(rootfsBackup, "root/.gemini"), "rootfs:root/.gemini")
            backupDirTree(File(rootfs, "root/.local"), File(rootfsBackup, "root/.local"), "rootfs:root/.local")

            // 1. Write EncryptedSharedPreferences mirror
            val prefs = getEncryptedPrefs(context)
            prefs.edit()
                .putBoolean(KEY_HAS_SAVED_SESSION, true)
                .putBoolean(KEY_AUTHENTICATED, true)
                .putString(KEY_ACCOUNT_EMAIL, status.accountEmail.trim())
                .putLong(KEY_LAST_VERIFIED_MS, now)
                .putLong(KEY_APP_VERSION_CODE, verCode)
                .putString(KEY_MANIFEST_JSON, manifest.toString())
                .commit()

            // 2. Write persistent filesDir/agy_auth_vault/mirror_state.json
            val stateObj = JSONObject()
                .put(KEY_HAS_SAVED_SESSION, true)
                .put(KEY_AUTHENTICATED, true)
                .put("accountEmail", status.accountEmail.trim())
                .put("lastVerifiedMs", now)
                .put("appVersionCode", verCode)
                .put("fileCount", manifest.length())
            val stateFile = getMirrorStateFile(context)
            stateFile.parentFile?.mkdirs()
            val tmp = File(stateFile.parentFile, "${stateFile.name}.tmp")
            tmp.writeText(stateObj.toString(), StandardCharsets.UTF_8)
            tmp.renameTo(stateFile)
            true
        }.getOrDefault(false)
    }

    /**
     * Silently restores missing/empty PRoot auth vault and /root/.gemini / /root/.local files
     * BEFORE starting the :8787 bridge or launching `agy`.
     */
    fun restoreIfMissingOrStale(context: Context): Boolean {
        return runCatching {
            val prefs = getEncryptedPrefs(context)
            val stateFile = getMirrorStateFile(context)
            val legacyStateFile = File(getLegacyMirrorDir(context), MIRROR_STATE_FILE)
            val fileObj = listOf(stateFile, legacyStateFile).firstOrNull { it.exists() && it.length() > 10L }
                ?.let { runCatching { JSONObject(it.readText(StandardCharsets.UTF_8)) }.getOrNull() }

            val encHasSession = prefs.getBoolean(KEY_HAS_SAVED_SESSION, false) || prefs.getBoolean(KEY_AUTHENTICATED, false)
            val fileHasSession = (fileObj?.optBoolean(KEY_HAS_SAVED_SESSION, false) ?: false) ||
                (fileObj?.optBoolean(KEY_AUTHENTICATED, false) ?: false)
            if (!encHasSession && !fileHasSession) return@runCatching false

            val storedVersion = maxOf(
                prefs.getLong(KEY_APP_VERSION_CODE, 0L),
                fileObj?.optLong("appVersionCode", 0L) ?: 0L
            )
            val curVersion = currentVersionCode(context)
            val appWasUpdated = curVersion > 0L && storedVersion > 0L && curVersion != storedVersion

            val vaultDir = VenomLinuxEnvManager.ensureAuthVaultDirs(context)
            var restoredCount = 0

            // 1. Restore from filesDir/agy_auth_vault/vault_backup (and legacy venom_agy_auth_mirror if present)
            restoredCount += restoreMissingFilesFromBackup(getMirrorFilesDir(context), vaultDir, appWasUpdated)
            restoredCount += restoreMissingFilesFromBackup(File(getLegacyMirrorDir(context), "vault_backup"), vaultDir, appWasUpdated)

            // 2. Restore /root/.gemini and /root/.local inside rootfs if missing/empty
            val rootfs = VenomLinuxEnvManager.getRootfsDir(context)
            if (rootfs.exists()) {
                val rootfsBackup = getMirrorRootfsDir(context)
                restoredCount += restoreMissingFilesFromBackup(File(rootfsBackup, "root/.gemini"), File(rootfs, "root/.gemini"), appWasUpdated)
                restoredCount += restoreMissingFilesFromBackup(File(rootfsBackup, "root/.local"), File(rootfs, "root/.local"), appWasUpdated)
            }

            // 3. Restore inline EncryptedSharedPreferences token payloads if still missing
            val manifestRaw = prefs.getString(KEY_MANIFEST_JSON, "").orEmpty()
            if (manifestRaw.isNotBlank()) {
                val arr = JSONArray(manifestRaw)
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val relRaw = item.optString("rel").trim()
                    val b64 = item.optString("b64").trim()
                    if (relRaw.isEmpty() || b64.isEmpty()) continue
                    val dst = if (relRaw.startsWith("rootfs:")) {
                        if (!rootfs.exists()) continue
                        File(rootfs, relRaw.removePrefix("rootfs:"))
                    } else {
                        File(vaultDir, relRaw)
                    }
                    if (!dst.exists() || dst.length() == 0L) {
                        dst.parentFile?.mkdirs()
                        dst.writeBytes(Base64.decode(b64, Base64.DEFAULT))
                        restoredCount++
                    }
                }
            }

            if (appWasUpdated) {
                prefs.edit().putLong(KEY_APP_VERSION_CODE, curVersion).commit()
                if (fileObj != null) {
                    fileObj.put("appVersionCode", curVersion)
                    stateFile.parentFile?.mkdirs()
                    stateFile.writeText(fileObj.toString(), StandardCharsets.UTF_8)
                }
            }
            restoredCount > 0 || encHasSession || fileHasSession
        }.getOrDefault(false)
    }

    fun readSnapshot(context: Context): MirrorSnapshot? {
        return runCatching {
            val prefs = getEncryptedPrefs(context)
            val stateFile = getMirrorStateFile(context)
            val obj = if (stateFile.exists()) {
                runCatching { JSONObject(stateFile.readText(StandardCharsets.UTF_8)) }.getOrNull()
            } else null
            val hasSession = prefs.getBoolean(KEY_HAS_SAVED_SESSION, false) ||
                prefs.getBoolean(KEY_AUTHENTICATED, false) ||
                (obj?.optBoolean(KEY_HAS_SAVED_SESSION, false) ?: false) ||
                (obj?.optBoolean(KEY_AUTHENTICATED, false) ?: false)
            if (!hasSession) return@runCatching null
            MirrorSnapshot(
                hasSavedSession = true,
                accountEmail = prefs.getString(KEY_ACCOUNT_EMAIL, "").orEmpty()
                    .ifBlank { obj?.optString("accountEmail").orEmpty() },
                lastVerifiedMs = maxOf(
                    prefs.getLong(KEY_LAST_VERIFIED_MS, 0L),
                    obj?.optLong("lastVerifiedMs", 0L) ?: 0L
                ),
                appVersionCode = maxOf(
                    prefs.getLong(KEY_APP_VERSION_CODE, 0L),
                    obj?.optLong("appVersionCode", 0L) ?: 0L
                ),
                fileCount = obj?.optInt("fileCount", 0) ?: 0
            )
        }.getOrNull()
    }

    /**
     * Clears both mirrors — call ONLY on explicit user Sign Out.
     */
    fun clearMirror(context: Context) {
        runCatching { getEncryptedPrefs(context).edit().clear().commit() }
        runCatching { getMirrorDir(context).deleteRecursively() }
        runCatching { getLegacyMirrorDir(context).deleteRecursively() }
    }
}
