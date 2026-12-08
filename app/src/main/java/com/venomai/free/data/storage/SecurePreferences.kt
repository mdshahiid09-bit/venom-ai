package com.venomai.free.data.storage

import android.content.Context
import android.provider.Settings
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.venomai.free.BuildConfig
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.OrbStyle
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.UserPersonalProfile
import com.venomai.free.data.model.VoiceCatalog
import com.venomai.free.data.model.VenomSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID

class SecurePreferences(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val encryptedPrefs: SharedPreferences = createSecurePrefs(appContext)
    private val configPrefs: SharedPreferences =
        appContext.getSharedPreferences(CONFIG_PREFS_NAME, Context.MODE_PRIVATE)
    private val transcriptFile = File(appContext.filesDir, "venom_transcripts.json")

    private fun createSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                SECURE_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            context.getSharedPreferences(SECURE_PREFS_FALLBACK, Context.MODE_PRIVATE)
        }
    }

    fun loadSettings(): VenomSettings {
        val apiKey = encryptedPrefs.getString(KEY_API_KEY, "") ?: ""
        val modelId = configPrefs.getString(KEY_MODEL_ID, BuildConfig.DEFAULT_LIVE_MODEL)
            ?: BuildConfig.DEFAULT_LIVE_MODEL
        val voiceName = configPrefs.getString(KEY_VOICE_NAME, "Fenrir") ?: "Fenrir"
        var languageCode = configPrefs.getString(KEY_LANGUAGE_CODE, "hi-IN") ?: "hi-IN"
        if (!configPrefs.getBoolean(KEY_HINGLISH_MIGRATED, false)) {
            if (languageCode == "en-US") {
                languageCode = "hi-IN"
                configPrefs.edit()
                    .putString(KEY_LANGUAGE_CODE, "hi-IN")
                    .putBoolean(KEY_HINGLISH_MIGRATED, true)
                    .apply()
            } else {
                configPrefs.edit().putBoolean(KEY_HINGLISH_MIGRATED, true).apply()
            }
        }
        val systemInstruction = configPrefs.getString(
            KEY_SYSTEM_INSTRUCTION,
            VenomSettings.DEFAULT_SYSTEM_INSTRUCTION
        ) ?: VenomSettings.DEFAULT_SYSTEM_INSTRUCTION
        val bargeIn = configPrefs.getBoolean(KEY_BARGE_IN, true)
        val loudspeaker = configPrefs.getBoolean(KEY_LOUDSPEAKER, true)
        val vadSilenceMs = configPrefs.getInt(KEY_VAD_SILENCE_MS, 220)
        val highSensitivity = configPrefs.getBoolean(KEY_HIGH_SENSITIVITY, true)
        val micGainBoost = configPrefs.getBoolean(KEY_MIC_GAIN_BOOST, true)
        val memoryPaused = configPrefs.getBoolean(KEY_MEMORY_PAUSED, false)
        val voicePersonality = configPrefs.getString(KEY_VOICE_PERSONALITY, "Professional Jarvis") ?: "Professional Jarvis"
        val orbStyleId = OrbStyle.fromId(configPrefs.getString(KEY_ORB_STYLE, OrbStyle.DEFAULT.id)).id
        val rawGfVoice = configPrefs.getString(KEY_GIRLFRIEND_VOICE, VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID)
        val girlfriendVoice = if (VoiceCatalog.isAllowedForGirlfriendMode(rawGfVoice)) rawGfVoice!! else VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID

        return VenomSettings(
            apiKey = apiKey.trim(),
            modelId = modelId,
            voiceName = voiceName,
            languageCode = languageCode,
            systemInstruction = systemInstruction,
            bargeInEnabled = bargeIn,
            loudspeakerEnabled = loudspeaker,
            vadSilenceMs = vadSilenceMs,
            highSpeechSensitivity = highSensitivity,
            micGainBoostEnabled = micGainBoost,
            memoryPaused = memoryPaused,
            voicePersonality = voicePersonality,
            orbStyleId = orbStyleId,
            girlfriendVoiceName = girlfriendVoice
        )
    }

    fun saveApiKey(apiKey: String) {
        encryptedPrefs.edit().putString(KEY_API_KEY, apiKey.trim()).apply()
    }

    fun saveSettings(settings: VenomSettings) {
        encryptedPrefs.edit().putString(KEY_API_KEY, settings.apiKey.trim()).apply()
        configPrefs.edit()
            .putString(KEY_MODEL_ID, settings.modelId)
            .putString(KEY_VOICE_NAME, settings.voiceName)
            .putString(KEY_LANGUAGE_CODE, settings.languageCode)
            .putString(KEY_SYSTEM_INSTRUCTION, settings.systemInstruction)
            .putBoolean(KEY_BARGE_IN, settings.bargeInEnabled)
            .putBoolean(KEY_LOUDSPEAKER, settings.loudspeakerEnabled)
            .putInt(KEY_VAD_SILENCE_MS, settings.vadSilenceMs)
            .putBoolean(KEY_HIGH_SENSITIVITY, settings.highSpeechSensitivity)
            .putBoolean(KEY_MIC_GAIN_BOOST, settings.micGainBoostEnabled)
            .putBoolean(KEY_MEMORY_PAUSED, settings.memoryPaused)
            .putString(KEY_VOICE_PERSONALITY, settings.voicePersonality)
            .putString(KEY_ORB_STYLE, OrbStyle.fromId(settings.orbStyleId).id)
            .putString(KEY_GIRLFRIEND_VOICE, if (VoiceCatalog.isAllowedForGirlfriendMode(settings.girlfriendVoiceName)) settings.girlfriendVoiceName else VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID)
            .apply()
    }


    fun loadUserProfile(): UserPersonalProfile {
        val raw = encryptedPrefs.getString(KEY_USER_PROFILE, null) ?: return UserPersonalProfile()
        return try {
            json.decodeFromString<UserPersonalProfile>(raw).sanitized()
        } catch (_: Exception) {
            UserPersonalProfile()
        }
    }

    fun saveUserProfile(profile: UserPersonalProfile) {
        val clean = profile.sanitized()
        if (!clean.hasAnyData()) {
            clearUserProfile()
            return
        }
        encryptedPrefs.edit()
            .putString(KEY_USER_PROFILE, json.encodeToString(clean))
            .apply()
    }

    fun clearUserProfile() {
        encryptedPrefs.edit().remove(KEY_USER_PROFILE).apply()
    }


    fun loadCustomInstructions(): GlobalCustomInstructionsConfig {
        val raw = configPrefs.getString(KEY_GLOBAL_CUSTOM_INSTRUCTIONS, null)
            ?: return GlobalCustomInstructionsConfig()
        return try {
            json.decodeFromString<GlobalCustomInstructionsConfig>(raw).normalized()
        } catch (_: Exception) {
            GlobalCustomInstructionsConfig()
        }
    }

    fun saveCustomInstructions(config: GlobalCustomInstructionsConfig) {
        val clean = config.normalized()
        if (clean.text.isEmpty() && clean.enabled) {
            clearCustomInstructions()
            return
        }
        configPrefs.edit()
            .putString(KEY_GLOBAL_CUSTOM_INSTRUCTIONS, json.encodeToString(clean))
            .apply()
    }

    fun clearCustomInstructions() {
        configPrefs.edit().remove(KEY_GLOBAL_CUSTOM_INSTRUCTIONS).apply()
    }

    fun loadGirlfriendMode(): GirlfriendModeConfig {
        val raw = configPrefs.getString(KEY_GIRLFRIEND_MODE, null)
            ?: return GirlfriendModeConfig.defaultConfig()
        return try {
            val decoded = json.decodeFromString<GirlfriendModeConfig>(raw)
            decoded.validated().getOrElse {
                GirlfriendModeConfig.defaultConfig().copy(enabled = false)
            }
        } catch (_: Exception) {
            GirlfriendModeConfig.defaultConfig()
        }
    }

    fun saveGirlfriendMode(config: GirlfriendModeConfig): Result<GirlfriendModeConfig> {
        val checked = config.validated()
        if (checked.isFailure) return checked
        val clean = checked.getOrThrow()
        configPrefs.edit()
            .putString(KEY_GIRLFRIEND_MODE, json.encodeToString(clean))
            .putString(KEY_GIRLFRIEND_VOICE, clean.femaleVoiceId)
            .apply()
        return Result.success(clean)
    }

    fun clearGirlfriendMode() {
        configPrefs.edit()
            .remove(KEY_GIRLFRIEND_MODE)
            .remove(KEY_GIRLFRIEND_VOICE)
            .apply()
    }

    /**
     * Returns a privacy-safe SHA-256 hash of Settings.Secure.ANDROID_ID.
     * On Android 8+, ANDROID_ID survives APK updates, uninstalls, and Clear All Data.
     */
    fun getPermanentDeviceQuotaHash(): String {
        val rawId = try {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        } catch (_: Exception) {
            null
        }?.trim().orEmpty()
        val seed = if (rawId.isNotEmpty() && rawId != "9774d56d682e549c") {
            "venom_quota_$rawId"
        } else {
            "venom_quota_${getOrCreateDeviceInstallId()}"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun getOrCreateDeviceInstallId(): String {
        val existing = encryptedPrefs.getString(KEY_DEVICE_INSTALL_ID, null)?.trim()
        if (!existing.isNullOrEmpty()) return existing
        val created = "vnm_" + UUID.randomUUID().toString().replace("-", "").take(16)
        encryptedPrefs.edit().putString(KEY_DEVICE_INSTALL_ID, created).apply()
        return created
    }

    fun loadCustomerLicenseState(): CustomerLicenseState {
        val raw = encryptedPrefs.getString(KEY_CUSTOMER_LICENSE_JSON, null)
            ?: return CustomerLicenseState(authorizedDeviceId = getOrCreateDeviceInstallId())
        return try {
            json.decodeFromString<CustomerLicenseState>(raw).copy(isVerifying = false)
        } catch (_: Exception) {
            CustomerLicenseState(authorizedDeviceId = getOrCreateDeviceInstallId())
        }
    }

    fun saveCustomerLicenseState(state: CustomerLicenseState) {
        try {
            encryptedPrefs.edit()
                .putString(KEY_CUSTOMER_LICENSE_JSON, json.encodeToString(state.copy(isVerifying = false)))
                .apply()
        } catch (_: Exception) {
            // Non-fatal
        }
    }

    fun clearCustomerLicenseState() {
        encryptedPrefs.edit().remove(KEY_CUSTOMER_LICENSE_JSON).apply()
    }

    fun loadDailyTurnsUsed(): Int {
        val today = LocalDate.now().toString()
        val storedDate = configPrefs.getString(KEY_DAILY_QUOTA_DATE, "") ?: ""
        return if (storedDate == today) {
            configPrefs.getInt(KEY_DAILY_QUOTA_COUNT, 0).coerceAtLeast(0)
        } else {
            0
        }
    }

    fun incrementDailyTurnsUsed(): Int {
        val today = LocalDate.now().toString()
        val next = loadDailyTurnsUsed() + 1
        configPrefs.edit()
            .putString(KEY_DAILY_QUOTA_DATE, today)
            .putInt(KEY_DAILY_QUOTA_COUNT, next)
            .apply()
        return next
    }

    fun loadDailyVoiceSecondsUsed(): Int {
        val today = LocalDate.now().toString()
        val storedDate = configPrefs.getString(KEY_DAILY_VOICE_DATE, "") ?: ""
        return if (storedDate == today) {
            configPrefs.getInt(KEY_DAILY_VOICE_SECONDS, 0).coerceAtLeast(0)
        } else {
            0
        }
    }

    fun setDailyVoiceSecondsUsed(seconds: Int): Int {
        val today = LocalDate.now().toString()
        val safe = maxOf(loadDailyVoiceSecondsUsed(), seconds.coerceAtLeast(0))
        configPrefs.edit()
            .putString(KEY_DAILY_VOICE_DATE, today)
            .putInt(KEY_DAILY_VOICE_SECONDS, safe)
            .apply()
        return safe
    }

    fun addDailyVoiceSecondsUsed(deltaSeconds: Int): Int {
        if (deltaSeconds <= 0) return loadDailyVoiceSecondsUsed()
        val today = LocalDate.now().toString()
        val next = (loadDailyVoiceSecondsUsed() + deltaSeconds).coerceAtLeast(0)
        configPrefs.edit()
            .putString(KEY_DAILY_VOICE_DATE, today)
            .putInt(KEY_DAILY_VOICE_SECONDS, next)
            .apply()
        return next
    }

    fun loadDailyGirlfriendSecondsUsed(): Int {
        val today = LocalDate.now().toString()
        val storedDate = configPrefs.getString(KEY_DAILY_GF_DATE, "") ?: ""
        return if (storedDate == today) {
            configPrefs.getInt(KEY_DAILY_GF_SECONDS, 0).coerceAtLeast(0)
        } else {
            0
        }
    }

    fun setDailyGirlfriendSecondsUsed(seconds: Int): Int {
        val today = LocalDate.now().toString()
        val safe = maxOf(loadDailyGirlfriendSecondsUsed(), seconds.coerceAtLeast(0))
        configPrefs.edit()
            .putString(KEY_DAILY_GF_DATE, today)
            .putInt(KEY_DAILY_GF_SECONDS, safe)
            .apply()
        return safe
    }

    fun addDailyGirlfriendSecondsUsed(deltaSeconds: Int): Int {
        if (deltaSeconds <= 0) return loadDailyGirlfriendSecondsUsed()
        val today = LocalDate.now().toString()
        val next = (loadDailyGirlfriendSecondsUsed() + deltaSeconds).coerceAtLeast(0)
        configPrefs.edit()
            .putString(KEY_DAILY_GF_DATE, today)
            .putInt(KEY_DAILY_GF_SECONDS, next)
            .apply()
        return next
    }

    fun clearAll() {
        val preservedVoiceSeconds = loadDailyVoiceSecondsUsed()
        val preservedGfSeconds = loadDailyGirlfriendSecondsUsed()
        val today = LocalDate.now().toString()
        encryptedPrefs.edit().clear().apply()
        configPrefs.edit().clear().apply()
        if (preservedVoiceSeconds > 0) {
            configPrefs.edit()
                .putString(KEY_DAILY_VOICE_DATE, today)
                .putInt(KEY_DAILY_VOICE_SECONDS, preservedVoiceSeconds)
                .apply()
        }
        if (preservedGfSeconds > 0) {
            configPrefs.edit()
                .putString(KEY_DAILY_GF_DATE, today)
                .putInt(KEY_DAILY_GF_SECONDS, preservedGfSeconds)
                .apply()
        }
        if (transcriptFile.exists()) {
            transcriptFile.delete()
        }
    }

    fun loadTranscripts(): List<TranscriptMessage> {
        return try {
            if (!transcriptFile.exists()) return emptyList()
            val raw = transcriptFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList() else json.decodeFromString(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveTranscripts(messages: List<TranscriptMessage>) {
        try {
            val trimmed = if (messages.size > MAX_STORED_MESSAGES) {
                messages.takeLast(MAX_STORED_MESSAGES)
            } else {
                messages
            }
            transcriptFile.writeText(json.encodeToString(trimmed), Charsets.UTF_8)
        } catch (_: Exception) {
            // Non-fatal
        }
    }

    fun clearTranscripts() {
        try {
            if (transcriptFile.exists()) transcriptFile.delete()
        } catch (_: Exception) {
            // Ignore
        }
    }

    companion object {
        private const val SECURE_PREFS_NAME = "venom_ai_secure_vault"
        private const val SECURE_PREFS_FALLBACK = "venom_ai_secure_vault_fb"
        private const val CONFIG_PREFS_NAME = "venom_ai_config"

        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_MODEL_ID = "gemini_live_model_id"
        private const val KEY_VOICE_NAME = "gemini_live_voice"
        private const val KEY_LANGUAGE_CODE = "gemini_live_locale"
        private const val KEY_HINGLISH_MIGRATED = "venom_hinglish_locale_migrated"
        private const val KEY_SYSTEM_INSTRUCTION = "gemini_system_instruction"
        private const val KEY_BARGE_IN = "gemini_barge_in"
        private const val KEY_LOUDSPEAKER = "venom_loudspeaker_enabled"
        private const val KEY_VAD_SILENCE_MS = "venom_vad_silence_ms"
        private const val KEY_HIGH_SENSITIVITY = "venom_high_speech_sensitivity"
        private const val KEY_MIC_GAIN_BOOST = "venom_mic_gain_boost"
        private const val KEY_MEMORY_PAUSED = "venom_memory_paused"
        private const val KEY_VOICE_PERSONALITY = "venom_voice_personality"
        private const val KEY_ORB_STYLE = "venom_orb_style"
        private const val KEY_GIRLFRIEND_VOICE = "venom_girlfriend_voice"
        private const val KEY_USER_PROFILE = "venom_user_profile_json"
        private const val KEY_GLOBAL_CUSTOM_INSTRUCTIONS = "venom_global_custom_instructions_json"
        private const val KEY_GIRLFRIEND_MODE = "venom_girlfriend_mode_json"
        private const val KEY_CUSTOMER_LICENSE_JSON = "venom_customer_license_json"
        private const val KEY_DEVICE_INSTALL_ID = "venom_device_install_id"
        private const val KEY_DAILY_QUOTA_DATE = "venom_daily_quota_date"
        private const val KEY_DAILY_QUOTA_COUNT = "venom_daily_quota_count"
        private const val KEY_DAILY_VOICE_DATE = "venom_daily_voice_date"
        private const val KEY_DAILY_VOICE_SECONDS = "venom_daily_voice_seconds"
        private const val KEY_DAILY_GF_DATE = "venom_daily_gf_date"
        private const val KEY_DAILY_GF_SECONDS = "venom_daily_gf_seconds"

        private const val MAX_STORED_MESSAGES = 250
    }
}
