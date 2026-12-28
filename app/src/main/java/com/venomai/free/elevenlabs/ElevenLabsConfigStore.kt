package com.venomai.free.elevenlabs

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Abstraction over per-account encrypted secret storage so the deprecated
 * androidx.security.crypto EncryptedSharedPreferences implementation can be
 * replaced cleanly without touching callers.
 */
interface ElevenLabsSecretVault {
    fun readApiKey(accountId: String): String?
    fun writeApiKey(accountId: String, apiKey: String): Boolean
    fun readConfigJson(accountId: String): String?
    fun writeConfigJson(accountId: String, configJson: String): Boolean
    fun deleteAccountVault(accountId: String): Boolean
    fun consumeKeystoreFailureMessage(accountId: String): String?

    companion object {
        const val VAULT_FILE_PREFIX = "elevenlabs_vault_"

        fun vaultFileNameFor(accountId: String): String {
            val normalized = accountId.trim().lowercase()
            require(normalized.isNotEmpty()) { "Account ID must not be blank." }
            val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
            val hex = digest.joinToString("") { "%02x".format(it) }.take(32)
            return "$VAULT_FILE_PREFIX$hex"
        }
    }
}

/**
 * Strict EncryptedSharedPreferences vault:
 * - One encrypted file per account (SHA-256 hashed uid).
 * - On any keystore/decrypt failure, deletes that account's file immediately
 *   and asks the user to re-enter the API key. NEVER falls back to plaintext.
 */
class AndroidEncryptedElevenLabsVault(context: Context) : ElevenLabsSecretVault {
    private val appContext = context.applicationContext
    private val failureMessages = ConcurrentHashMap<String, String>()

    override fun readApiKey(accountId: String): String? = withPrefs(accountId) { prefs ->
        prefs.getString(KEY_API_KEY, null)?.takeIf { it.isNotBlank() }
    }

    override fun writeApiKey(accountId: String, apiKey: String): Boolean =
        withPrefs(accountId) { prefs ->
            prefs.edit().putString(KEY_API_KEY, apiKey.trim()).commit()
        } ?: false

    override fun readConfigJson(accountId: String): String? = withPrefs(accountId) { prefs ->
        prefs.getString(KEY_CONFIG_JSON, null)?.takeIf { it.isNotBlank() }
    }

    override fun writeConfigJson(accountId: String, configJson: String): Boolean =
        withPrefs(accountId) { prefs ->
            prefs.edit().putString(KEY_CONFIG_JSON, configJson).commit()
        } ?: false

    override fun deleteAccountVault(accountId: String): Boolean {
        val fileName = runCatching { ElevenLabsSecretVault.vaultFileNameFor(accountId) }.getOrNull() ?: return false
        failureMessages.remove(fileName)
        return deletePrefsFileStrict(fileName)
    }

    override fun consumeKeystoreFailureMessage(accountId: String): String? {
        val fileName = runCatching { ElevenLabsSecretVault.vaultFileNameFor(accountId) }.getOrNull() ?: return null
        return failureMessages.remove(fileName)
    }

    private fun <T> withPrefs(accountId: String, block: (SharedPreferences) -> T): T? {
        val fileName = runCatching { ElevenLabsSecretVault.vaultFileNameFor(accountId) }.getOrNull() ?: return null
        val prefs = openEncryptedPrefsOrDelete(fileName) ?: return null
        return try {
            block(prefs)
        } catch (_: Throwable) {
            deletePrefsFileStrict(fileName)
            failureMessages[fileName] = KEYSTORE_RESET_MESSAGE
            null
        }
    }

    private fun openEncryptedPrefsOrDelete(fileName: String): SharedPreferences? {
        return try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                fileName,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            // Never fall back to plaintext — wipe the corrupt encrypted file and notify user.
            deletePrefsFileStrict(fileName)
            failureMessages[fileName] = KEYSTORE_RESET_MESSAGE
            null
        }
    }

    private fun deletePrefsFileStrict(fileName: String): Boolean {
        val apiDeleted = runCatching { appContext.deleteSharedPreferences(fileName) }.getOrDefault(false)
        val xmlFile = File(File(appContext.applicationInfo.dataDir, "shared_prefs"), "$fileName.xml")
        val fileDeleted = if (xmlFile.exists()) runCatching { xmlFile.delete() }.getOrDefault(false) else true
        return apiDeleted || fileDeleted
    }

    companion object {
        private const val KEY_API_KEY = "elevenlabs_api_key"
        private const val KEY_CONFIG_JSON = "elevenlabs_config_json"
        const val KEYSTORE_RESET_MESSAGE =
            "Secure storage reset because Android Keystore could not decrypt your ElevenLabs vault. Please re-enter your API key."
    }
}

/**
 * Pure-JVM repository coordinating per-account isolation, in-memory key clearing,
 * profile CRUD, and strict enablement gating.
 */
class ElevenLabsConfigRepository(
    private val vault: ElevenLabsSecretVault
) {
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var activeAccountId: String? = null
    private var cachedApiKey: String? = null
    private var cachedConfig: ElevenLabsAccountConfig = ElevenLabsAccountConfig()
    private var lastKeystoreWarning: String? = null

    fun setActiveAccount(accountId: String?): ElevenLabsAccountConfig = synchronized(lock) {
        val normalized = accountId?.trim()?.takeIf { it.isNotEmpty() }
        if (normalized == activeAccountId) {
            return@synchronized cachedConfig
        }
        activeAccountId = normalized
        cachedApiKey = null
        lastKeystoreWarning = null
        if (normalized == null) {
            cachedConfig = ElevenLabsAccountConfig()
            return@synchronized cachedConfig
        }
        cachedApiKey = vault.readApiKey(normalized)
        val rawCfg = vault.readConfigJson(normalized)
        cachedConfig = rawCfg?.let {
            runCatching { json.decodeFromString<ElevenLabsAccountConfig>(it).sanitized() }
                .getOrDefault(ElevenLabsAccountConfig())
        } ?: ElevenLabsAccountConfig()
        if (cachedApiKey.isNullOrBlank() && cachedConfig.enabled) {
            cachedConfig = cachedConfig.copy(enabled = false)
            persistConfigLocked(normalized, cachedConfig)
        }
        lastKeystoreWarning = vault.consumeKeystoreFailureMessage(normalized)
        cachedConfig
    }

    /**
     * Clears in-memory secrets immediately and deletes the given account's encrypted vault file.
     * Call AudioRouter.flush() BEFORE invoking this on logout/account switch.
     */
    fun clearAndDeleteAccount(accountId: String?): Boolean = synchronized(lock) {
        val target = accountId?.trim()?.takeIf { it.isNotEmpty() } ?: activeAccountId
        cachedApiKey = null
        cachedConfig = ElevenLabsAccountConfig()
        if (target == activeAccountId) {
            activeAccountId = null
        }
        lastKeystoreWarning = null
        if (target != null) {
            vault.deleteAccountVault(target)
        } else {
            false
        }
    }

    fun activeAccountId(): String? = synchronized(lock) { activeAccountId }

    fun currentConfig(): ElevenLabsAccountConfig = synchronized(lock) { cachedConfig }

    fun getApiKeyInMemory(): String? = synchronized(lock) { cachedApiKey?.takeIf { it.isNotBlank() } }

    fun hasApiKey(): Boolean = synchronized(lock) { !cachedApiKey.isNullOrBlank() }

    fun keyLast4(): String = synchronized(lock) { ElevenLabsKeyMasker.last4(cachedApiKey) }

    fun keyMaskDisplay(): String = synchronized(lock) { ElevenLabsKeyMasker.mask(cachedApiKey) }

    fun keystoreWarning(): String? = synchronized(lock) { lastKeystoreWarning }

    fun saveApiKey(rawKey: String): Result<String> = synchronized(lock) {
        val account = activeAccountId
            ?: return@synchronized Result.failure(IllegalStateException("Sign in first before saving an ElevenLabs API key."))
        val clean = rawKey.trim()
        if (clean.isEmpty()) {
            return@synchronized Result.failure(IllegalArgumentException("API key cannot be empty."))
        }
        if (clean.any { it.isWhitespace() }) {
            return@synchronized Result.failure(IllegalArgumentException("API key must not contain spaces or newlines."))
        }
        val ok = vault.writeApiKey(account, clean)
        lastKeystoreWarning = vault.consumeKeystoreFailureMessage(account)
        if (!ok) {
            cachedApiKey = null
            cachedConfig = cachedConfig.copy(enabled = false)
            return@synchronized Result.failure(
                IllegalStateException(lastKeystoreWarning ?: "Failed to save API key securely.")
            )
        }
        cachedApiKey = clean
        Result.success(ElevenLabsKeyMasker.last4(clean))
    }

    fun clearApiKey(): Boolean = synchronized(lock) {
        val account = activeAccountId
        cachedApiKey = null
        cachedConfig = cachedConfig.copy(enabled = false)
        if (account != null) {
            val saved = vault.writeApiKey(account, "")
            persistConfigLocked(account, cachedConfig)
            saved
        } else {
            false
        }
    }

    fun setEnabled(enabled: Boolean): Result<ElevenLabsAccountConfig> = synchronized(lock) {
        val account = activeAccountId
            ?: return@synchronized Result.failure(IllegalStateException("Sign in first to enable ElevenLabs Studio."))
        if (enabled) {
            if (cachedApiKey.isNullOrBlank()) {
                return@synchronized Result.failure(IllegalStateException("Save your ElevenLabs API key first."))
            }
            val active = cachedConfig.activeProfile()
                ?: return@synchronized Result.failure(IllegalStateException("Add and select a voice profile first."))
            if (!active.isValidatedForSelectedModel) {
                return@synchronized Result.failure(
                    IllegalStateException("Run a test synthesis with '${active.modelId}' to validate this voice first.")
                )
            }
        }
        val next = cachedConfig.copy(enabled = enabled)
        cachedConfig = next
        persistConfigLocked(account, next)
        Result.success(next)
    }

    fun setAllowGeminiFallback(allow: Boolean): ElevenLabsAccountConfig = synchronized(lock) {
        val account = activeAccountId ?: return@synchronized cachedConfig
        val next = cachedConfig.copy(allowGeminiFallback = allow)
        cachedConfig = next
        persistConfigLocked(account, next)
        next
    }

    fun addProfile(
        name: String,
        voiceId: String,
        voiceName: String = "",
        modelId: String = ElevenLabsModelWhitelist.DEFAULT_MODEL_ID,
        settings: ElevenLabsVoiceSettings = ElevenLabsVoiceSettings(),
        activateImmediately: Boolean = true,
        profileId: String? = null
    ): Result<ElevenLabsAccountConfig> = synchronized(lock) {
        val account = activeAccountId
            ?: return@synchronized Result.failure(IllegalStateException("Sign in first."))
        val res = if (profileId != null) {
            ElevenLabsProfileStoreOps.addProfile(
                config = cachedConfig,
                name = name,
                voiceId = voiceId,
                voiceName = voiceName,
                modelId = modelId,
                settings = settings,
                activateImmediately = activateImmediately,
                profileId = profileId
            )
        } else {
            ElevenLabsProfileStoreOps.addProfile(
                config = cachedConfig,
                name = name,
                voiceId = voiceId,
                voiceName = voiceName,
                modelId = modelId,
                settings = settings,
                activateImmediately = activateImmediately
            )
        }
        res.onSuccess { next ->
            cachedConfig = next
            persistConfigLocked(account, next)
        }
    }

    fun renameProfile(profileId: String, newName: String): Result<ElevenLabsAccountConfig> = synchronized(lock) {
        val account = activeAccountId
            ?: return@synchronized Result.failure(IllegalStateException("Sign in first."))
        ElevenLabsProfileStoreOps.renameProfile(cachedConfig, profileId, newName).onSuccess { next ->
            cachedConfig = next
            persistConfigLocked(account, next)
        }
    }

    fun selectProfile(profileId: String): Result<ElevenLabsAccountConfig> = synchronized(lock) {
        val account = activeAccountId
            ?: return@synchronized Result.failure(IllegalStateException("Sign in first."))
        ElevenLabsProfileStoreOps.selectProfile(cachedConfig, profileId).onSuccess { next ->
            cachedConfig = next
            persistConfigLocked(account, next)
        }
    }

    fun deleteProfile(profileId: String): Result<ProfileDeleteOutcome> = synchronized(lock) {
        val account = activeAccountId
            ?: return@synchronized Result.failure(IllegalStateException("Sign in first."))
        ElevenLabsProfileStoreOps.deleteProfile(cachedConfig, profileId).onSuccess { outcome ->
            cachedConfig = outcome.config
            persistConfigLocked(account, outcome.config)
        }
    }

    fun updateProfile(
        profileId: String,
        modelId: String? = null,
        voiceId: String? = null,
        voiceName: String? = null,
        settings: ElevenLabsVoiceSettings? = null
    ): Result<ElevenLabsAccountConfig> = synchronized(lock) {
        val account = activeAccountId
            ?: return@synchronized Result.failure(IllegalStateException("Sign in first."))
        ElevenLabsProfileStoreOps.updateProfileModelAndSettings(
            config = cachedConfig,
            profileId = profileId,
            modelId = modelId,
            voiceId = voiceId,
            voiceName = voiceName,
            settings = settings
        ).onSuccess { next ->
            cachedConfig = next
            persistConfigLocked(account, next)
        }
    }

    fun markProfileValidated(
        profileId: String,
        modelId: String,
        validatedAtMs: Long = System.currentTimeMillis()
    ): Result<ElevenLabsAccountConfig> = synchronized(lock) {
        val account = activeAccountId
            ?: return@synchronized Result.failure(IllegalStateException("Sign in first."))
        ElevenLabsProfileStoreOps.markProfileValidated(cachedConfig, profileId, modelId, validatedAtMs).onSuccess { next ->
            cachedConfig = next
            persistConfigLocked(account, next)
        }
    }

    private fun persistConfigLocked(accountId: String, config: ElevenLabsAccountConfig) {
        val serialized = json.encodeToString(config)
        val ok = vault.writeConfigJson(accountId, serialized)
        if (!ok) {
            lastKeystoreWarning = vault.consumeKeystoreFailureMessage(accountId)
            cachedApiKey = null
            cachedConfig = ElevenLabsAccountConfig()
        }
    }
}
