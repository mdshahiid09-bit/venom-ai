package com.venomai.free.telegram

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class TelegramIncomingNotification(
    val key: String,
    val sender: String,
    val text: String,
    val postedAtMs: Long,
    val replyAction: Notification.Action?
)

/**
 * In-memory bridge capturing live Telegram App notifications + Android RemoteInput direct-reply actions
 * so Venom AI can read & reply to personal Telegram DMs without opening Telegram.
 */
object TelegramHybridNotificationBridge {
    val TELEGRAM_PACKAGES = setOf(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.thunderdog.challegram"
    )

    private val lock = Any()
    private val recent = ArrayDeque<TelegramIncomingNotification>(25)

    fun recordIncoming(
        key: String,
        sender: String,
        text: String,
        postedAtMs: Long,
        actions: Array<Notification.Action>?
    ) {
        val replyAction = actions?.firstOrNull { act ->
            val inputs = act.remoteInputs
            inputs != null && inputs.isNotEmpty() && act.actionIntent != null
        }
        synchronized(lock) {
            recent.removeAll { it.key == key }
            if (recent.size >= 25) recent.removeFirst()
            recent.addLast(
                TelegramIncomingNotification(
                    key = key,
                    sender = sender.trim(),
                    text = text.trim(),
                    postedAtMs = postedAtMs,
                    replyAction = replyAction
                )
            )
        }
    }

    fun getRecentNotifications(limit: Int = 10): List<TelegramIncomingNotification> = synchronized(lock) {
        recent.toList().reversed().take(limit.coerceIn(1, 25))
    }

    fun sendQuickReply(context: Context, senderQuery: String, replyText: String): Pair<Boolean, String> {
        val q = senderQuery.trim().lowercase()
        val msg = replyText.trim()
        if (msg.isEmpty()) return false to "Reply message cannot be empty."
        val target = synchronized(lock) {
            val list = recent.toList().reversed()
            if (q.isEmpty()) {
                list.firstOrNull { it.replyAction != null }
            } else {
                list.firstOrNull { it.replyAction != null && it.sender.lowercase().contains(q) }
                    ?: list.firstOrNull { it.replyAction != null && q.contains(it.sender.lowercase()) }
            }
        } ?: return false to "No replyable Telegram notification found for '$senderQuery'. Make sure Notification Access is ON and a recent Telegram message exists."

        val action = target.replyAction ?: return false to "Direct reply action unavailable for ${target.sender}."
        val remoteInputs = action.remoteInputs ?: return false to "RemoteInput unavailable for ${target.sender}."
        return runCatching {
            val fillIn = Intent()
            val bundle = Bundle()
            for (ri in remoteInputs) {
                bundle.putCharSequence(ri.resultKey, msg)
            }
            RemoteInput.addResultsToIntent(remoteInputs, fillIn, bundle)
            action.actionIntent.send(context, 0, fillIn)
            true to "Replied to ${target.sender} on Telegram via quick-reply."
        }.getOrElse { e ->
            false to "Telegram quick-reply failed: ${e.message ?: "PendingIntent expired"}"
        }
    }
}

class TelegramAutomationStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val configPrefs: SharedPreferences =
        appContext.getSharedPreferences(CONFIG_PREFS, Context.MODE_PRIVATE)

    private val secretPrefs: SharedPreferences = createEncryptedPrefs(appContext)

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                SECRET_PREFS,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            context.getSharedPreferences(SECRET_PREFS_FALLBACK, Context.MODE_PRIVATE)
        }
    }

    fun loadConfig(): TelegramAutomationConfig {
        val raw = configPrefs.getString(KEY_CONFIG_JSON, null) ?: return TelegramAutomationConfig()
        return runCatching {
            json.decodeFromString<TelegramAutomationConfig>(raw)
        }.getOrElse { TelegramAutomationConfig() }
    }

    fun saveConfig(config: TelegramAutomationConfig) {
        runCatching {
            configPrefs.edit().putString(KEY_CONFIG_JSON, json.encodeToString(config)).apply()
        }
    }

    fun loadBotToken(): String = secretPrefs.getString(KEY_BOT_TOKEN, "").orEmpty().trim()

    fun saveBotToken(token: String) {
        val clean = token.trim()
        secretPrefs.edit().putString(KEY_BOT_TOKEN, clean).apply()
    }

    fun clearBotToken() {
        secretPrefs.edit().remove(KEY_BOT_TOKEN).apply()
    }

    companion object {
        private const val CONFIG_PREFS = "venom_telegram_automation_config_v1"
        private const val SECRET_PREFS = "venom_telegram_automation_secret_v1"
        private const val SECRET_PREFS_FALLBACK = "venom_telegram_automation_secret_fb_v1"
        private const val KEY_CONFIG_JSON = "config_json"
        private const val KEY_BOT_TOKEN = "encrypted_bot_token"
    }
}
