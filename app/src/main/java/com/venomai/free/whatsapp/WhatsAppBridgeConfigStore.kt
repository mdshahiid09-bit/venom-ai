package com.venomai.free.whatsapp

import android.content.Context
import android.provider.Settings
import com.venomai.free.security.EncryptedPrefsHelper

class WhatsAppBridgeConfigStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = EncryptedPrefsHelper.create(appContext, ENCRYPTED_PREFS_NAME).also { encrypted ->
        EncryptedPrefsHelper.migratePlaintextAndDelete(appContext, LEGACY_PLAIN_PREFS_NAME, encrypted)
    }

    fun load(): WhatsAppBridgeConfig {
        val defaultUserId = runCatching {
            val androidId = Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
            if (!androidId.isNullOrBlank()) "user_${androidId.take(10)}" else "venom_user"
        }.getOrDefault("venom_user")

        return WhatsAppBridgeConfig(
            bridgeBaseUrl = prefs.getString(KEY_BASE_URL, "").orEmpty().trim().trimEnd('/'),
            bridgeAuthToken = prefs.getString(KEY_AUTH_TOKEN, "").orEmpty().trim(),
            masterEnabled = prefs.getBoolean(KEY_MASTER_ENABLED, true),
            userId = prefs.getString(KEY_USER_ID, defaultUserId).orEmpty().ifBlank { defaultUserId },
            selectedAccountId = prefs.getString(KEY_SELECTED_ACCOUNT, "").orEmpty()
        )
    }

    fun save(config: WhatsAppBridgeConfig) {
        prefs.edit()
            .putString(KEY_BASE_URL, config.bridgeBaseUrl.trim().trimEnd('/'))
            .putString(KEY_AUTH_TOKEN, config.bridgeAuthToken.trim())
            .putBoolean(KEY_MASTER_ENABLED, config.masterEnabled)
            .putString(KEY_USER_ID, config.userId.trim().ifBlank { "venom_user" })
            .putString(KEY_SELECTED_ACCOUNT, config.selectedAccountId.trim())
            .apply()
    }

    companion object {
        private const val ENCRYPTED_PREFS_NAME = "venom_whatsapp_automation_prefs_enc"
        private const val LEGACY_PLAIN_PREFS_NAME = "venom_whatsapp_automation_prefs"
        private const val KEY_BASE_URL = "bridge_base_url"
        private const val KEY_AUTH_TOKEN = "bridge_auth_token"
        private const val KEY_MASTER_ENABLED = "master_enabled"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_SELECTED_ACCOUNT = "selected_account_id"
    }
}
