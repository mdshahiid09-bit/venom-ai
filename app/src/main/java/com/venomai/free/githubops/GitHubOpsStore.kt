package com.venomai.free.githubops

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Strictly local storage for Admin GitHub Ops (Read-Only).
 * - PAT is stored ONLY in EncryptedSharedPreferences (never logged, never synced to RTDB).
 * - Non-secret settings and last seen run status are kept in local SharedPreferences.
 */
class GitHubOpsStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val configPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences(CONFIG_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val securePrefs: SharedPreferences? by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                SECURE_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrNull()
    }

    fun loadConfig(): GitHubOpsConfig {
        val raw = configPrefs.getString(KEY_CONFIG_JSON, null) ?: return GitHubOpsConfig()
        return runCatching { json.decodeFromString<GitHubOpsConfig>(raw) }
            .getOrDefault(GitHubOpsConfig())
    }

    fun saveConfig(config: GitHubOpsConfig) {
        val sanitized = config.copy(
            owner = config.owner.trim().ifBlank { "mdshahiid09-bit" },
            repo = config.repo.trim().ifBlank { "venom-ai" },
            watchBranch = config.watchBranch.trim(),
            pollIntervalSeconds = config.normalizedIntervalSeconds()
        )
        configPrefs.edit().putString(KEY_CONFIG_JSON, json.encodeToString(sanitized)).apply()
    }

    fun savePat(pat: String): Boolean {
        val cleaned = pat.trim()
        if (cleaned.isBlank()) return false
        val prefs = securePrefs ?: return false
        prefs.edit().putString(KEY_GITHUB_PAT, cleaned).apply()
        return true
    }

    fun getPat(): String {
        val prefs = securePrefs ?: return ""
        return prefs.getString(KEY_GITHUB_PAT, "")?.trim().orEmpty()
    }

    fun hasPat(): Boolean = getPat().isNotBlank()

    fun maskedPat(): String {
        val token = getPat()
        if (token.isBlank()) return ""
        val prefix = when {
            token.startsWith("github_pat_") -> "github_pat_"
            token.startsWith("ghp_") -> "ghp_"
            token.startsWith("gho_") -> "gho_"
            else -> ""
        }
        val suffix = if (token.length > 4) token.takeLast(4) else "****"
        return "${prefix}••••$suffix"
    }

    fun clearPat() {
        val prefs = securePrefs ?: return
        prefs.edit().remove(KEY_GITHUB_PAT).apply()
    }

    fun getLastStatus(runId: Long): String? =
        configPrefs.getString("run_status_$runId", null)

    fun setLastStatus(runId: Long, statusKey: String) {
        configPrefs.edit().putString("run_status_$runId", statusKey).apply()
    }

    fun hasAnnouncedStep(runId: Long, stepKey: String): Boolean =
        configPrefs.getBoolean("step_alert_${runId}_$stepKey", false)

    fun markStepAnnounced(runId: Long, stepKey: String) {
        configPrefs.edit().putBoolean("step_alert_${runId}_$stepKey", true).apply()
    }

    companion object {
        private const val CONFIG_PREFS_NAME = "venom_github_ops_config_prefs"
        private const val SECURE_PREFS_NAME = "venom_github_ops_secure_prefs"
        private const val KEY_CONFIG_JSON = "config_json"
        private const val KEY_GITHUB_PAT = "github_pat"
    }
}
