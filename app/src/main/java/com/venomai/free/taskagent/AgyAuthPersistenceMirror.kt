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
 * Dual-Layer Auth Persistence Mirror for Antigravity CLI across APK updates:
 * - Mirrors auth snapshot + compact vault token files into BOTH:
 *   1) EncryptedSharedPreferences ("venom_agy_auth_mirror_enc", AES256_SIV/GCM)
 *   2) Persistent app-private filesDir/venom_agy_auth_mirror/mirror_state.json + file backups
 * - Detects APK versionCode changes and missing/stale PRoot vault files, then silently
 *   restores credentials into VenomLinuxEnvManager.getAuthVaultDir(context) BEFORE
 *   any Google Sign-In UI can appear.
 */
object AgyAuthPersistenceMirror {
    private const val MIRROR_DIR_NAME = "venom_agy_auth_mirror"
    private const val MIRROR_STATE_FILE = "mirror_state.json"
    private const val ENC_PREFS_NAME = "venom_agy_auth_mirror_enc"
    private const val FALLBACK_PREFS_NAME = "venom_agy_auth_mirror_fb"

    private const val KEY_AUTHENTICATED = "authenticated"
    private const val KEY_ACCOUNT_EMAIL = "account_email"
    private const val KEY_LAST_VERIFIED_MS = "last_verified_ms"
    private const val KEY_APP_VERSION_CODE = "app_version_code"
    private const val KEY_MANIFEST_JSON = "vault_manifest_json"

    private const val MAX_SINGLE_FILE_BYTES = 512L * 1024L
    private const val MAX_TOTAL_BACKUP_FILES = 24
    private val SKIP_SEGMENTS = setOf("cache", "logs", "tmp", "crash", "gpu_cache", "node_modules")

    data class MirrorSnapshot(
        val authenticated: Boolean,
        val accountEmail: String,
        val lastVerifiedMs: Long,
        val appVersionCode: Long,
        val fileCount: Int
    )

    private fun getMirrorDir(context: Context): File =
        File(context.applicationContext.filesDir.canonicalFile, MIRROR_DIR_NAME)

    private fun getMirrorStateFile(context: Context): File =
        File(getMirrorDir(context), MIRROR_STATE_FILE)

    private fun getMirrorFilesDir(context: Context): File =
        File(getMirrorDir(context), "vault_backup")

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
     * Fast check used at startup to decide whether silent reconnect shimmer should stay active
     * instead of flashing the Sign-In card.
     */
    fun hasMirroredAuth(context: Context): Boolean {
        return runCatching {
            val prefs = getEncryptedPrefs(context)
            if (prefs.getBoolean(KEY_AUTHENTICATED, false)) return@runCatching true
            val stateFile = getMirrorStateFile(context)
            if (stateFile.exists() && stateFile.length() > 10L) {
                val obj = JSONObject(stateFile.readText(StandardCharsets.UTF_8))
                if (obj.optBoolean("authenticated", false)) return@runCatching true
            }
            val vault = VenomLinuxEnvManager.getAuthVaultDir(context)
            vault.exists() && vault.walkTopDown().maxDepth(4).any { it.isFile && it.length() > 16L }
        }.getOrDefault(false)
    }

    /**
     * Mirrors active authenticated Agy state + compact token files from PRoot auth vault into
     * BOTH EncryptedSharedPreferences and persistent filesDir backup.
     */
    fun persistFromVault(context: Context, status: AgyBridgeStatus): Boolean {
        if (!status.authenticated) return false
        return runCatching {
            val now = System.currentTimeMillis()
            val verCode = currentVersionCode(context)
            val vaultDir = VenomLinuxEnvManager.getAuthVaultDir(context)
            val backupDir = getMirrorFilesDir(context).apply { mkdirs() }
            val manifest = JSONArray()

            if (vaultDir.exists()) {
                val candidates = vaultDir.walkTopDown()
                    .maxDepth(5)
                    .filter { f ->
                        if (!f.isFile || f.length() <= 0L || f.length() > MAX_SINGLE_FILE_BYTES) return@filter false
                        val rel = f.relativeTo(vaultDir).invariantSeparatorsPath.lowercase()
                        SKIP_SEGMENTS.none { seg -> rel.contains("/$seg/") || rel.startsWith("$seg/") }
                    }
                    .sortedByDescending { it.lastModified() }
                    .take(MAX_TOTAL_BACKUP_FILES)
                    .toList()

                for (src in candidates) {
                    val rel = src.relativeTo(vaultDir).invariantSeparatorsPath
                    val dst = File(backupDir, rel)
                    dst.parentFile?.mkdirs()
                    src.copyTo(dst, overwrite = true)

                    val entry = JSONObject()
                        .put("rel", rel)
                        .put("size", src.length())
                        .put("mtime", src.lastModified())
                    // Store small token/session files (<= 32 KB) directly inside EncryptedSharedPreferences too
                    if (src.length() <= 32L * 1024L) {
                        val b64 = Base64.encodeToString(src.readBytes(), Base64.NO_WRAP)
                        entry.put("b64", b64)
                    }
                    manifest.put(entry)
                }
            }

            // 1. Write EncryptedSharedPreferences mirror
            val prefs = getEncryptedPrefs(context)
            prefs.edit()
                .putBoolean(KEY_AUTHENTICATED, true)
                .putString(KEY_ACCOUNT_EMAIL, status.accountEmail.trim())
                .putLong(KEY_LAST_VERIFIED_MS, now)
                .putLong(KEY_APP_VERSION_CODE, verCode)
                .putString(KEY_MANIFEST_JSON, manifest.toString())
                .commit()

            // 2. Write persistent filesDir JSON mirror
            val stateObj = JSONObject()
                .put("authenticated", true)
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
     * Silently restores mirrored auth files into PRoot auth vault if vault is missing or stale
     * (including right after an APK versionCode upgrade).
     * Returns true if at least one file was restored or mirror confirms prior auth.
     */
    fun restoreIfMissingOrStale(context: Context): Boolean {
        return runCatching {
            val prefs = getEncryptedPrefs(context)
            val stateFile = getMirrorStateFile(context)
            val fileObj = if (stateFile.exists() && stateFile.length() > 10L) {
                runCatching { JSONObject(stateFile.readText(StandardCharsets.UTF_8)) }.getOrNull()
            } else null

            val encAuth = prefs.getBoolean(KEY_AUTHENTICATED, false)
            val fileAuth = fileObj?.optBoolean("authenticated", false) ?: false
            if (!encAuth && !fileAuth) return@runCatching false

            val storedVersion = maxOf(
                prefs.getLong(KEY_APP_VERSION_CODE, 0L),
                fileObj?.optLong("appVersionCode", 0L) ?: 0L
            )
            val curVersion = currentVersionCode(context)
            val appWasUpdated = curVersion > 0L && storedVersion > 0L && curVersion != storedVersion

            val vaultDir = VenomLinuxEnvManager.ensureAuthVaultDirs(context)
            val backupDir = getMirrorFilesDir(context)
            var restoredAny = false

            // 1. Restore from filesDir vault_backup if missing or older than backup (or after APK upgrade)
            if (backupDir.exists()) {
                backupDir.walkTopDown().maxDepth(5).filter { it.isFile && it.length() > 0L }.forEach { src ->
                    val rel = src.relativeTo(backupDir).invariantSeparatorsPath
                    val dst = File(vaultDir, rel)
                    if (!dst.exists() || dst.length() == 0L || (appWasUpdated && dst.lastModified() < src.lastModified())) {
                        dst.parentFile?.mkdirs()
                        src.copyTo(dst, overwrite = true)
                        restoredAny = true
                    }
                }
            }

            // 2. Restore inline EncryptedSharedPreferences token payloads if still missing in vault
            val manifestRaw = prefs.getString(KEY_MANIFEST_JSON, "").orEmpty()
            if (manifestRaw.isNotBlank()) {
                val arr = JSONArray(manifestRaw)
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val rel = item.optString("rel").trim()
                    val b64 = item.optString("b64").trim()
                    if (rel.isEmpty() || b64.isEmpty()) continue
                    val dst = File(vaultDir, rel)
                    if (!dst.exists() || dst.length() == 0L) {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        dst.parentFile?.mkdirs()
                        dst.writeBytes(bytes)
                        restoredAny = true
                    }
                }
            }

            // Bump stored versionCode after seamless upgrade restore
            if (appWasUpdated) {
                prefs.edit().putLong(KEY_APP_VERSION_CODE, curVersion).commit()
                if (fileObj != null) {
                    fileObj.put("appVersionCode", curVersion)
                    stateFile.writeText(fileObj.toString(), StandardCharsets.UTF_8)
                }
            }
            restoredAny || encAuth || fileAuth
        }.getOrDefault(false)
    }

    /**
     * Reads lightweight mirror snapshot for UI display while bridge warms up.
     */
    fun readSnapshot(context: Context): MirrorSnapshot? {
        return runCatching {
            val prefs = getEncryptedPrefs(context)
            val stateFile = getMirrorStateFile(context)
            val obj = if (stateFile.exists()) {
                runCatching { JSONObject(stateFile.readText(StandardCharsets.UTF_8)) }.getOrNull()
            } else null
            val auth = prefs.getBoolean(KEY_AUTHENTICATED, false) || (obj?.optBoolean("authenticated", false) ?: false)
            if (!auth) return@runCatching null
            MirrorSnapshot(
                authenticated = true,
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
        runCatching {
            getEncryptedPrefs(context).edit().clear().commit()
        }
        runCatching {
            getMirrorDir(context).deleteRecursively()
        }
    }
}
