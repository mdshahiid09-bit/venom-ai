package com.venomai.free.data.storage

import android.content.Context
import android.provider.Settings
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.venomai.free.BuildConfig
import com.venomai.free.data.chat.ChatVisionConfig
import com.venomai.free.data.chat.ChatVisionProviderType
import com.venomai.free.buildstudio.backup.BackupScheduleFrequency
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildStudioProviderVault
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.ProviderSecretPreview
import com.venomai.free.data.model.BargeInSensitivity
import com.venomai.free.data.model.BuildStudioThemeMode
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.OrbStyle
import com.venomai.free.data.model.UiDesignTheme
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.UltraBatterySaverConfig
import com.venomai.free.data.model.UserPersonalProfile
import com.venomai.free.data.model.VoiceCatalog
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.remote.DismissedAnnouncementRecord
import com.venomai.free.data.remote.RemoteFreePlanPolicy
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID

class SecurePreferences(context: Context) : BuildStudioProviderVault {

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
        val antiSelfInterrupt = configPrefs.getBoolean(KEY_ANTI_SELF_INTERRUPT, true)
        val bargeSensitivity = BargeInSensitivity.fromId(configPrefs.getString(KEY_BARGE_SENSITIVITY, "balanced"))
        val bargeCooldownMs = configPrefs.getInt(KEY_BARGE_COOLDOWN_MS, 850).coerceIn(400, 1500)
        val loudspeaker = configPrefs.getBoolean(KEY_LOUDSPEAKER, true)
        val vadSilenceMs = configPrefs.getInt(KEY_VAD_SILENCE_MS, 220)
        val highSensitivity = configPrefs.getBoolean(KEY_HIGH_SENSITIVITY, true)
        val micGainBoost = configPrefs.getBoolean(KEY_MIC_GAIN_BOOST, true)
        val memoryPaused = configPrefs.getBoolean(KEY_MEMORY_PAUSED, false)
        val voicePersonality = configPrefs.getString(KEY_VOICE_PERSONALITY, "Professional Jarvis") ?: "Professional Jarvis"
        val orbStyleId = OrbStyle.fromId(configPrefs.getString(KEY_ORB_STYLE, OrbStyle.DEFAULT.id)).id
        val uiDesignThemeId = UiDesignTheme.fromId(configPrefs.getString(KEY_UI_DESIGN_THEME, UiDesignTheme.DEFAULT.id)).id
        val rawGfVoice = configPrefs.getString(KEY_GIRLFRIEND_VOICE, VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID)
        val girlfriendVoice = if (VoiceCatalog.isAllowedForGirlfriendMode(rawGfVoice)) rawGfVoice!! else VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID
        val buildStudioThemeMode = BuildStudioThemeMode.fromId(
            configPrefs.getString(KEY_BUILD_STUDIO_THEME, BuildStudioThemeMode.SYSTEM.id)
        )
        val autoRunWebsite = configPrefs.getBoolean(KEY_AUTO_RUN_WEBSITE, false)
        val wakeWordEnabled = configPrefs.getBoolean(KEY_WAKE_WORD_ENABLED, false)
        val wakeWordBackgroundEnabled = configPrefs.getBoolean(KEY_WAKE_WORD_BG_ENABLED, true)
        val wakeActivationSoundEnabled = configPrefs.getBoolean(KEY_WAKE_ACTIVATION_SOUND, true)
        val wakeSensitivity = configPrefs.getString(KEY_WAKE_SENSITIVITY, "MEDIUM") ?: "MEDIUM"
        val wakePopupAnimationEnabled = configPrefs.getBoolean(KEY_WAKE_POPUP_ANIM, true)
        val wakePopupSilenceTimeoutSec = configPrefs.getInt(KEY_WAKE_SILENCE_TIMEOUT, 8).let {
            if (it in setOf(5, 8, 15)) it else 8
        }

        return VenomSettings(
            apiKey = apiKey.trim(),
            modelId = modelId,
            voiceName = voiceName,
            languageCode = languageCode,
            systemInstruction = systemInstruction,
            bargeInEnabled = bargeIn,
            antiSelfInterruptGuardEnabled = antiSelfInterrupt,
            bargeInSensitivity = bargeSensitivity,
            bargeInCooldownMs = bargeCooldownMs,
            loudspeakerEnabled = loudspeaker,
            vadSilenceMs = vadSilenceMs,
            highSpeechSensitivity = highSensitivity,
            micGainBoostEnabled = micGainBoost,
            memoryPaused = memoryPaused,
            voicePersonality = voicePersonality,
            orbStyleId = orbStyleId,
            uiDesignThemeId = uiDesignThemeId,
            girlfriendVoiceName = girlfriendVoice,
            buildStudioThemeMode = buildStudioThemeMode,
            autoRunWebsite = autoRunWebsite,
            wakeWordEnabled = wakeWordEnabled,
            wakeWordBackgroundEnabled = wakeWordBackgroundEnabled,
            wakeActivationSoundEnabled = wakeActivationSoundEnabled,
            wakeSensitivity = wakeSensitivity,
            wakePopupAnimationEnabled = wakePopupAnimationEnabled,
            wakePopupSilenceTimeoutSec = wakePopupSilenceTimeoutSec
        )
    }

    fun saveApiKey(apiKey: String) {
        encryptedPrefs.edit().putString(KEY_API_KEY, apiKey.trim()).apply()
    }

    fun saveSettings(settings: VenomSettings) {
        val prevModel = configPrefs.getString(KEY_MODEL_ID, BuildConfig.DEFAULT_LIVE_MODEL)
            ?: BuildConfig.DEFAULT_LIVE_MODEL
        val prevOrb = configPrefs.getString(KEY_ORB_STYLE, OrbStyle.DEFAULT.id) ?: OrbStyle.DEFAULT.id
        val prevSystemInstruction = configPrefs.getString(
            KEY_SYSTEM_INSTRUCTION,
            VenomSettings.DEFAULT_SYSTEM_INSTRUCTION
        ) ?: VenomSettings.DEFAULT_SYSTEM_INSTRUCTION
        val prevPersonality = configPrefs.getString(KEY_VOICE_PERSONALITY, "Professional Jarvis")
            ?: "Professional Jarvis"

        encryptedPrefs.edit().putString(KEY_API_KEY, settings.apiKey.trim()).apply()
        val edit = configPrefs.edit()
        if (prevModel != settings.modelId) {
            edit.putString(KEY_PREVIOUS_MODEL_ID, prevModel)
        }
        val nextOrb = OrbStyle.fromId(settings.orbStyleId).id
        if (prevOrb != nextOrb) {
            edit.putString(KEY_PREVIOUS_ORB_STYLE, prevOrb)
        }
        if (prevSystemInstruction != settings.systemInstruction) {
            edit.putString(KEY_PREVIOUS_SYSTEM_INSTRUCTION, prevSystemInstruction)
        }
        if (prevPersonality != settings.voicePersonality) {
            edit.putString(KEY_PREVIOUS_VOICE_PERSONALITY, prevPersonality)
        }
        edit
            .putString(KEY_MODEL_ID, settings.modelId)
            .putString(KEY_VOICE_NAME, settings.voiceName)
            .putString(KEY_LANGUAGE_CODE, settings.languageCode)
            .putString(KEY_SYSTEM_INSTRUCTION, settings.systemInstruction)
            .putBoolean(KEY_BARGE_IN, settings.bargeInEnabled)
            .putBoolean(KEY_ANTI_SELF_INTERRUPT, settings.antiSelfInterruptGuardEnabled)
            .putString(KEY_BARGE_SENSITIVITY, settings.bargeInSensitivity.id)
            .putInt(KEY_BARGE_COOLDOWN_MS, settings.bargeInCooldownMs)
            .putBoolean(KEY_LOUDSPEAKER, settings.loudspeakerEnabled)
            .putInt(KEY_VAD_SILENCE_MS, settings.vadSilenceMs)
            .putBoolean(KEY_HIGH_SENSITIVITY, settings.highSpeechSensitivity)
            .putBoolean(KEY_MIC_GAIN_BOOST, settings.micGainBoostEnabled)
            .putBoolean(KEY_MEMORY_PAUSED, settings.memoryPaused)
            .putString(KEY_VOICE_PERSONALITY, settings.voicePersonality)
            .putString(KEY_ORB_STYLE, nextOrb)
            .putString(KEY_UI_DESIGN_THEME, UiDesignTheme.fromId(settings.uiDesignThemeId).id)
            .putString(KEY_GIRLFRIEND_VOICE, if (VoiceCatalog.isAllowedForGirlfriendMode(settings.girlfriendVoiceName)) settings.girlfriendVoiceName else VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID)
            .putString(KEY_BUILD_STUDIO_THEME, settings.buildStudioThemeMode.id)
            .putBoolean(KEY_AUTO_RUN_WEBSITE, settings.autoRunWebsite)
            .putBoolean(KEY_WAKE_WORD_ENABLED, settings.wakeWordEnabled)
            .putBoolean(KEY_WAKE_WORD_BG_ENABLED, settings.wakeWordBackgroundEnabled)
            .putBoolean(KEY_WAKE_ACTIVATION_SOUND, settings.wakeActivationSoundEnabled)
            .putString(KEY_WAKE_SENSITIVITY, settings.wakeSensitivity)
            .putBoolean(KEY_WAKE_POPUP_ANIM, settings.wakePopupAnimationEnabled)
            .putInt(KEY_WAKE_SILENCE_TIMEOUT, settings.wakePopupSilenceTimeoutSec)
            .apply()
    }

    fun loadPreviousOrbStyleId(): String? =
        configPrefs.getString(KEY_PREVIOUS_ORB_STYLE, null)?.takeIf { it.isNotBlank() }

    fun loadPreviousModelId(): String? =
        configPrefs.getString(KEY_PREVIOUS_MODEL_ID, null)?.takeIf { it.isNotBlank() }

    fun loadPreviousPersonaPrompt(): String? =
        configPrefs.getString(KEY_PREVIOUS_SYSTEM_INSTRUCTION, null)?.takeIf { it.isNotBlank() }

    fun loadPreviousVoicePersonality(): String? =
        configPrefs.getString(KEY_PREVIOUS_VOICE_PERSONALITY, null)?.takeIf { it.isNotBlank() }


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

    fun loadDailyVisionSessionsUsed(): Int {
        val today = LocalDate.now().toString()
        val storedDate = configPrefs.getString(KEY_DAILY_VISION_DATE, "") ?: ""
        return if (storedDate == today) {
            configPrefs.getInt(KEY_DAILY_VISION_COUNT, 0).coerceAtLeast(0)
        } else 0
    }

    fun incrementDailyVisionSessionsUsed(): Int {
        val today = LocalDate.now().toString()
        val next = loadDailyVisionSessionsUsed() + 1
        configPrefs.edit()
            .putString(KEY_DAILY_VISION_DATE, today)
            .putInt(KEY_DAILY_VISION_COUNT, next)
            .apply()
        return next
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

    data class QuotaSyncOutcome(
        val actionTaken: String, // "NONE", "RESET", "REWIND"
        val voiceSeconds: Int,
        val gfSeconds: Int,
        val activeEpoch: Long
    )

    fun loadAppliedQuotaEpoch(): Long =
        configPrefs.getLong(KEY_QUOTA_APPLIED_EPOCH, 0L).coerceAtLeast(0L)

    /**
     * Applies Admin-initiated global Free quota RESET or UNDO/REWIND safely and idempotently.
     * Always backs up current day's usage before resetting so Undo/Rewind restores pre-reset state.
     */
    fun applyRemoteQuotaControl(todayDate: String, policy: RemoteFreePlanPolicy): QuotaSyncOutcome {
        val curEpoch = loadAppliedQuotaEpoch()
        val curRev = configPrefs.getLong(KEY_QUOTA_APPLIED_REVISION, 0L).coerceAtLeast(0L)
        val curVoice = loadDailyVoiceSecondsUsed()
        val curGf = loadDailyGirlfriendSecondsUsed()

        if (policy.quotaResetRevision <= curRev) {
            return QuotaSyncOutcome("NONE", curVoice, curGf, curEpoch)
        }

        return when (policy.quotaActionType) {
            "RESET" -> {
                if (policy.activeQuotaEpoch != curEpoch) {
                    configPrefs.edit()
                        .putString(KEY_QUOTA_BACKUP_DATE, todayDate)
                        .putLong(KEY_QUOTA_BACKUP_EPOCH, curEpoch)
                        .putInt(KEY_QUOTA_BACKUP_VOICE_SEC, curVoice)
                        .putInt(KEY_QUOTA_BACKUP_GF_SEC, curGf)
                        .putString(KEY_DAILY_VOICE_DATE, todayDate)
                        .putInt(KEY_DAILY_VOICE_SECONDS, 0)
                        .putString(KEY_DAILY_GF_DATE, todayDate)
                        .putInt(KEY_DAILY_GF_SECONDS, 0)
                        .putLong(KEY_QUOTA_APPLIED_EPOCH, policy.activeQuotaEpoch)
                        .putLong(KEY_QUOTA_APPLIED_REVISION, policy.quotaResetRevision)
                        .apply()
                    QuotaSyncOutcome("RESET", 0, 0, policy.activeQuotaEpoch)
                } else {
                    configPrefs.edit()
                        .putLong(KEY_QUOTA_APPLIED_REVISION, policy.quotaResetRevision)
                        .apply()
                    QuotaSyncOutcome("NONE", curVoice, curGf, curEpoch)
                }
            }
            "REWIND" -> {
                val backupDate = configPrefs.getString(KEY_QUOTA_BACKUP_DATE, "") ?: ""
                val backupEpoch = configPrefs.getLong(KEY_QUOTA_BACKUP_EPOCH, -1L)
                if (backupDate == todayDate && backupEpoch == policy.activeQuotaEpoch) {
                    val backupVoice = configPrefs.getInt(KEY_QUOTA_BACKUP_VOICE_SEC, 0).coerceAtLeast(0)
                    val backupGf = configPrefs.getInt(KEY_QUOTA_BACKUP_GF_SEC, 0).coerceAtLeast(0)
                    val restoredVoice = (backupVoice + curVoice).coerceIn(0, 86400)
                    val restoredGf = (backupGf + curGf).coerceIn(0, 86400)
                    configPrefs.edit()
                        .putString(KEY_DAILY_VOICE_DATE, todayDate)
                        .putInt(KEY_DAILY_VOICE_SECONDS, restoredVoice)
                        .putString(KEY_DAILY_GF_DATE, todayDate)
                        .putInt(KEY_DAILY_GF_SECONDS, restoredGf)
                        .putLong(KEY_QUOTA_APPLIED_EPOCH, policy.activeQuotaEpoch)
                        .putLong(KEY_QUOTA_APPLIED_REVISION, policy.quotaResetRevision)
                        .remove(KEY_QUOTA_BACKUP_DATE)
                        .remove(KEY_QUOTA_BACKUP_EPOCH)
                        .remove(KEY_QUOTA_BACKUP_VOICE_SEC)
                        .remove(KEY_QUOTA_BACKUP_GF_SEC)
                        .apply()
                    QuotaSyncOutcome("REWIND", restoredVoice, restoredGf, policy.activeQuotaEpoch)
                } else {
                    configPrefs.edit()
                        .putLong(KEY_QUOTA_APPLIED_EPOCH, policy.activeQuotaEpoch)
                        .putLong(KEY_QUOTA_APPLIED_REVISION, policy.quotaResetRevision)
                        .apply()
                    QuotaSyncOutcome("NONE", curVoice, curGf, policy.activeQuotaEpoch)
                }
            }
            else -> {
                configPrefs.edit()
                    .putLong(KEY_QUOTA_APPLIED_REVISION, policy.quotaResetRevision)
                    .apply()
                QuotaSyncOutcome("NONE", curVoice, curGf, curEpoch)
            }
        }
    }

    fun clearAll() {
        val preservedVoiceSeconds = loadDailyVoiceSecondsUsed()
        val preservedGfSeconds = loadDailyGirlfriendSecondsUsed()
        val preservedEpoch = loadAppliedQuotaEpoch()
        val preservedRevision = configPrefs.getLong(KEY_QUOTA_APPLIED_REVISION, 0L)
        val preservedBackupDate = configPrefs.getString(KEY_QUOTA_BACKUP_DATE, null)
        val preservedBackupEpoch = configPrefs.getLong(KEY_QUOTA_BACKUP_EPOCH, -1L)
        val preservedBackupVoice = configPrefs.getInt(KEY_QUOTA_BACKUP_VOICE_SEC, 0)
        val preservedBackupGf = configPrefs.getInt(KEY_QUOTA_BACKUP_GF_SEC, 0)
        val today = LocalDate.now().toString()
        encryptedPrefs.edit().clear().apply()
        configPrefs.edit().clear().apply()
        val restoreEdit = configPrefs.edit()
        if (preservedVoiceSeconds > 0) {
            restoreEdit.putString(KEY_DAILY_VOICE_DATE, today)
                .putInt(KEY_DAILY_VOICE_SECONDS, preservedVoiceSeconds)
        }
        if (preservedGfSeconds > 0) {
            restoreEdit.putString(KEY_DAILY_GF_DATE, today)
                .putInt(KEY_DAILY_GF_SECONDS, preservedGfSeconds)
        }
        if (preservedEpoch > 0L || preservedRevision > 0L) {
            restoreEdit.putLong(KEY_QUOTA_APPLIED_EPOCH, preservedEpoch)
                .putLong(KEY_QUOTA_APPLIED_REVISION, preservedRevision)
        }
        if (preservedBackupDate != null && preservedBackupEpoch >= 0L) {
            restoreEdit.putString(KEY_QUOTA_BACKUP_DATE, preservedBackupDate)
                .putLong(KEY_QUOTA_BACKUP_EPOCH, preservedBackupEpoch)
                .putInt(KEY_QUOTA_BACKUP_VOICE_SEC, preservedBackupVoice)
                .putInt(KEY_QUOTA_BACKUP_GF_SEC, preservedBackupGf)
        }
        restoreEdit.apply()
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

    // --- Dedicated Chat Image Vision AI Provider (Strictly isolated from Live Voice & main Gemini Chat) ---

    fun loadChatVisionConfig(): ChatVisionConfig {
        val provider = ChatVisionProviderType.fromId(
            configPrefs.getString(KEY_CHAT_VISION_PROVIDER, ChatVisionProviderType.GROQ.id)
        )
        val modelId = configPrefs.getString(KEY_CHAT_VISION_MODEL, provider.defaultModel)
            ?.takeIf { it.isNotBlank() } ?: provider.defaultModel
        val customUrl = configPrefs.getString(KEY_CHAT_VISION_BASE_URL, "") ?: ""
        val apiKey = com.venomai.free.data.chat.ChatVisionClient.sanitizeApiKey(encryptedPrefs.getString("${KEY_CHAT_VISION_KEY_PREFIX}${provider.id}", "") ?: "")
        return ChatVisionConfig(
            provider = provider,
            modelId = modelId,
            customBaseUrl = customUrl,
            apiKey = apiKey.trim()
        )
    }

    fun saveChatVisionConfig(config: ChatVisionConfig) {
        val cleanModel = config.modelId.trim().ifBlank { config.provider.defaultModel }
        configPrefs.edit()
            .putString(KEY_CHAT_VISION_PROVIDER, config.provider.id)
            .putString(KEY_CHAT_VISION_MODEL, cleanModel)
            .putString(KEY_CHAT_VISION_BASE_URL, config.customBaseUrl.trim())
            .apply()
        encryptedPrefs.edit()
            .putString("${KEY_CHAT_VISION_KEY_PREFIX}${config.provider.id}", com.venomai.free.data.chat.ChatVisionClient.sanitizeApiKey(config.apiKey))
            .apply()
    }

    // --- Build Studio AI Providers (Part 2/10) — Strictly isolated from KEY_API_KEY (Live Voice) ---

    fun loadBuildStudioAiConfig(): BuildStudioAiConfigStorage {
        val raw = configPrefs.getString(KEY_BUILD_STUDIO_AI_CONFIG_JSON, null)
            ?: return BuildStudioAiConfigStorage().normalized()
        return try {
            json.decodeFromString<BuildStudioAiConfigStorage>(raw).normalized()
        } catch (_: Exception) {
            BuildStudioAiConfigStorage().normalized()
        }
    }

    fun saveBuildStudioAiConfig(config: BuildStudioAiConfigStorage) {
        configPrefs.edit()
            .putString(KEY_BUILD_STUDIO_AI_CONFIG_JSON, json.encodeToString(config.normalized()))
            .apply()
    }

    fun clearBuildStudioAiConfig() {
        configPrefs.edit().remove(KEY_BUILD_STUDIO_AI_CONFIG_JSON).apply()
        val edit = encryptedPrefs.edit()
        BuildTargetType.entries.forEach { target ->
            BuildProviderType.entries.forEach { provider ->
                edit.remove(bsKeyPref(target, provider))
                edit.remove(bsHeadersPref(target, provider))
            }
        }
        edit.apply()
    }

    override fun loadProviderApiKey(target: BuildTargetType, provider: BuildProviderType): String {
        // NEVER falls back to KEY_API_KEY (Gemini Live voice key).
        return encryptedPrefs.getString(bsKeyPref(target, provider), "")?.trim().orEmpty()
    }

    override fun saveProviderApiKey(
        target: BuildTargetType,
        provider: BuildProviderType,
        apiKey: String
    ) {
        encryptedPrefs.edit()
            .putString(bsKeyPref(target, provider), apiKey.trim())
            .apply()
    }

    override fun loadCustomHeaders(target: BuildTargetType, provider: BuildProviderType): String {
        return encryptedPrefs.getString(bsHeadersPref(target, provider), "")?.trim().orEmpty()
    }

    override fun saveCustomHeaders(
        target: BuildTargetType,
        provider: BuildProviderType,
        headersRaw: String
    ) {
        encryptedPrefs.edit()
            .putString(bsHeadersPref(target, provider), headersRaw.trim())
            .apply()
    }

    override fun allStoredSecrets(): List<String> {
        val out = mutableListOf<String>()
        BuildTargetType.entries.forEach { target ->
            BuildProviderType.entries.forEach { provider ->
                val k = loadProviderApiKey(target, provider)
                if (k.length >= 6) out.add(k)
            }
        }
        return out.distinct()
    }

    fun loadAllBuildStudioSecretPreviews(): Map<Pair<BuildTargetType, BuildProviderType>, ProviderSecretPreview> {
        val map = mutableMapOf<Pair<BuildTargetType, BuildProviderType>, ProviderSecretPreview>()
        BuildTargetType.entries.forEach { target ->
            BuildProviderType.entries.forEach { provider ->
                map[target to provider] = secretPreview(target, provider)
            }
        }
        return map
    }

    fun loadBackupScheduleFrequency(): BackupScheduleFrequency {
        return BackupScheduleFrequency.fromId(
            configPrefs.getString(KEY_BACKUP_SCHEDULE_FREQ, BackupScheduleFrequency.OFF.id)
        )
    }

    fun saveBackupScheduleFrequency(freq: BackupScheduleFrequency) {
        configPrefs.edit().putString(KEY_BACKUP_SCHEDULE_FREQ, freq.id).apply()
    }

    fun loadLastScheduledBackupAtMs(): Long =
        configPrefs.getLong(KEY_LAST_SCHEDULED_BACKUP_MS, 0L)

    fun saveLastScheduledBackupAtMs(ts: Long) {
        configPrefs.edit().putLong(KEY_LAST_SCHEDULED_BACKUP_MS, ts).apply()
    }

    fun loadDismissedAnnouncements(): Map<String, DismissedAnnouncementRecord> {
        val raw = configPrefs.getString(KEY_DISMISSED_ANNOUNCEMENTS_JSON, null) ?: return emptyMap()
        return try {
            json.decodeFromString<Map<String, DismissedAnnouncementRecord>>(raw)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveDismissedAnnouncements(records: Map<String, DismissedAnnouncementRecord>) {
        val trimmed = if (records.size > 100) {
            records.entries.sortedByDescending { it.value.dismissedAtMs }.take(100).associate { it.key to it.value }
        } else {
            records
        }
        configPrefs.edit()
            .putString(KEY_DISMISSED_ANNOUNCEMENTS_JSON, json.encodeToString(trimmed))
            .apply()
    }

    fun loadAppDarkMode(): Boolean = configPrefs.getBoolean(KEY_APP_DARK_MODE, false)
    fun saveAppDarkMode(enabled: Boolean) {
        configPrefs.edit().putBoolean(KEY_APP_DARK_MODE, enabled).apply()
    }

    fun loadReadingModeEnabled(): Boolean = configPrefs.getBoolean(KEY_READING_MODE, false)
    fun saveReadingModeEnabled(enabled: Boolean) {
        configPrefs.edit().putBoolean(KEY_READING_MODE, enabled).apply()
    }

    fun loadUltraBatterySaverConfig(): UltraBatterySaverConfig {
        val raw = configPrefs.getString(KEY_ULTRA_BATTERY_SAVER_JSON, null) ?: return UltraBatterySaverConfig()
        return try {
            val decoded = json.decodeFromString<UltraBatterySaverConfig>(raw)
            decoded.copy(autoThresholdPercent = decoded.clampedThreshold())
        } catch (_: Exception) {
            UltraBatterySaverConfig()
        }
    }

    fun saveUltraBatterySaverConfig(config: UltraBatterySaverConfig) {
        val safe = config.copy(autoThresholdPercent = config.clampedThreshold())
        configPrefs.edit().putString(KEY_ULTRA_BATTERY_SAVER_JSON, json.encodeToString(safe)).apply()
    }

    fun loadSavedMediaVolumeForMute(): Int = configPrefs.getInt(KEY_SAVED_MEDIA_VOL, -1)
    fun saveMediaVolumeForMute(vol: Int) {
        configPrefs.edit().putInt(KEY_SAVED_MEDIA_VOL, vol).apply()
    }

    private fun bsKeyPref(target: BuildTargetType, provider: BuildProviderType): String =
        "bs_provider_key_${target.id}_${provider.id}"

    private fun bsHeadersPref(target: BuildTargetType, provider: BuildProviderType): String =
        "bs_provider_headers_${target.id}_${provider.id}"

    companion object {
        private const val SECURE_PREFS_NAME = "venom_ai_secure_vault"
        private const val SECURE_PREFS_FALLBACK = "venom_ai_secure_vault_fb"
        private const val CONFIG_PREFS_NAME = "venom_ai_config"

        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_CHAT_VISION_PROVIDER = "venom_chat_vision_provider"
        private const val KEY_CHAT_VISION_MODEL = "venom_chat_vision_model"
        private const val KEY_CHAT_VISION_BASE_URL = "venom_chat_vision_base_url"
        private const val KEY_CHAT_VISION_KEY_PREFIX = "venom_chat_vision_api_key_"
        private const val KEY_MODEL_ID = "gemini_live_model_id"
        private const val KEY_VOICE_NAME = "gemini_live_voice"
        private const val KEY_LANGUAGE_CODE = "gemini_live_locale"
        private const val KEY_HINGLISH_MIGRATED = "venom_hinglish_locale_migrated"
        private const val KEY_SYSTEM_INSTRUCTION = "gemini_system_instruction"
        private const val KEY_BARGE_IN = "gemini_barge_in"
        private const val KEY_ANTI_SELF_INTERRUPT = "venom_anti_self_interrupt"
        private const val KEY_BARGE_SENSITIVITY = "venom_barge_sensitivity"
        private const val KEY_BARGE_COOLDOWN_MS = "venom_barge_cooldown_ms"
        private const val KEY_LOUDSPEAKER = "venom_loudspeaker_enabled"
        private const val KEY_VAD_SILENCE_MS = "venom_vad_silence_ms"
        private const val KEY_HIGH_SENSITIVITY = "venom_high_speech_sensitivity"
        private const val KEY_MIC_GAIN_BOOST = "venom_mic_gain_boost"
        private const val KEY_MEMORY_PAUSED = "venom_memory_paused"
        private const val KEY_VOICE_PERSONALITY = "venom_voice_personality"
        private const val KEY_ORB_STYLE = "venom_orb_style"
        private const val KEY_UI_DESIGN_THEME = "venom_ui_design_theme"
        private const val KEY_DAILY_VISION_DATE = "venom_daily_vision_date"
        private const val KEY_DAILY_VISION_COUNT = "venom_daily_vision_count"
        private const val KEY_PREVIOUS_ORB_STYLE = "venom_previous_orb_style"
        private const val KEY_PREVIOUS_MODEL_ID = "venom_previous_model_id"
        private const val KEY_PREVIOUS_SYSTEM_INSTRUCTION = "venom_previous_system_instruction"
        private const val KEY_PREVIOUS_VOICE_PERSONALITY = "venom_previous_voice_personality"
        private const val KEY_GIRLFRIEND_VOICE = "venom_girlfriend_voice"
        private const val KEY_BUILD_STUDIO_THEME = "venom_build_studio_theme"
        private const val KEY_AUTO_RUN_WEBSITE = "venom_auto_run_website"
        private const val KEY_WAKE_WORD_ENABLED = "venom_wake_word_enabled"
        private const val KEY_WAKE_WORD_BG_ENABLED = "venom_wake_word_bg_enabled"
        private const val KEY_WAKE_ACTIVATION_SOUND = "venom_wake_activation_sound"
        private const val KEY_WAKE_SENSITIVITY = "venom_wake_sensitivity"
        private const val KEY_WAKE_POPUP_ANIM = "venom_wake_popup_anim"
        private const val KEY_WAKE_SILENCE_TIMEOUT = "venom_wake_silence_timeout_sec"
        private const val KEY_BUILD_STUDIO_AI_CONFIG_JSON = "venom_build_studio_ai_config_json"
        private const val KEY_BACKUP_SCHEDULE_FREQ = "venom_backup_schedule_freq"
        private const val KEY_LAST_SCHEDULED_BACKUP_MS = "venom_last_scheduled_backup_ms"
        private const val KEY_DISMISSED_ANNOUNCEMENTS_JSON = "venom_dismissed_announcements_json"
        private const val KEY_APP_DARK_MODE = "venom_app_dark_mode"
        private const val KEY_READING_MODE = "venom_reading_mode_enabled"
        private const val KEY_ULTRA_BATTERY_SAVER_JSON = "venom_ultra_battery_saver_json"
        private const val KEY_SAVED_MEDIA_VOL = "venom_saved_media_vol_for_mute"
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
        private const val KEY_QUOTA_APPLIED_EPOCH = "venom_quota_applied_epoch"
        private const val KEY_QUOTA_APPLIED_REVISION = "venom_quota_applied_revision"
        private const val KEY_QUOTA_BACKUP_DATE = "venom_quota_backup_date"
        private const val KEY_QUOTA_BACKUP_EPOCH = "venom_quota_backup_epoch"
        private const val KEY_QUOTA_BACKUP_VOICE_SEC = "venom_quota_backup_voice_sec"
        private const val KEY_QUOTA_BACKUP_GF_SEC = "venom_quota_backup_gf_sec"

        private const val MAX_STORED_MESSAGES = 250
    }
}
