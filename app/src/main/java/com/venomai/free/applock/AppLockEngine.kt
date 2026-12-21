package com.venomai.free.applock

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest

enum class AutoLockTimeout(val id: String, val label: String, val timeoutMs: Long) {
    IMMEDIATE("immediate", "Immediately", 0L),
    ONE_MIN("one_min", "1 Minute", 60_000L),
    FIVE_MIN("five_min", "5 Minutes", 300_000L),
    SCREEN_OFF("screen_off", "On Screen Off", Long.MAX_VALUE);

    companion object {
        fun fromId(id: String?): AutoLockTimeout =
            entries.firstOrNull { it.id == id } ?: IMMEDIATE
    }
}

enum class AppLockSection(val id: String, val label: String) {
    FULL_APP("full_app", "Full App"),
    CHATS("chats", "Chats"),
    MEMORIES("memories", "Memories"),
    SECRET_SETTINGS("secret_settings", "Secret Settings"),
    BACKUP("backup", "Backup & Restore"),
    EMAIL("email", "Email & Comms"),
    SETTINGS("settings", "Settings")
}

data class AppLockConfig(
    val enabled: Boolean = false,
    val hasRealPin: Boolean = false,
    val hasDecoyPin: Boolean = false,
    val biometricEnabled: Boolean = true,
    val voiceUnlockEnabled: Boolean = false,
    val flagSecureEnabled: Boolean = true,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.IMMEDIATE,
    val lockedSections: Set<String> = setOf(AppLockSection.FULL_APP.id),
    val failedAttempts: Int = 0,
    val lockoutUntilMs: Long = 0L
)

sealed class PinVerifyResult {
    data object UnlockedReal : PinVerifyResult()
    data object UnlockedDecoy : PinVerifyResult()
    data class WrongPin(val attemptsRemaining: Int) : PinVerifyResult()
    data class LockedOut(val remainingSeconds: Long) : PinVerifyResult()
}

object AppLockCrypto {
    private const val SALT = "venom_ai_applock_v1_salt_"

    fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest((SALT + pin.trim()).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

class AppLockStore(context: Context) {
    private val prefs = try {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Throwable) {
        runCatching { context.applicationContext.deleteSharedPreferences(PREFS_NAME) }
        context.applicationContext.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
    }

    fun load(): AppLockConfig = AppLockConfig(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        hasRealPin = !prefs.getString(KEY_REAL_PIN_HASH, null).isNullOrEmpty(),
        hasDecoyPin = !prefs.getString(KEY_DECOY_PIN_HASH, null).isNullOrEmpty(),
        biometricEnabled = prefs.getBoolean(KEY_BIOMETRIC, true),
        voiceUnlockEnabled = prefs.getBoolean(KEY_VOICE_UNLOCK, false),
        flagSecureEnabled = prefs.getBoolean(KEY_FLAG_SECURE, true),
        autoLockTimeout = AutoLockTimeout.fromId(prefs.getString(KEY_TIMEOUT, null)),
        lockedSections = prefs.getStringSet(KEY_SECTIONS, setOf(AppLockSection.FULL_APP.id))?.toSet()
            ?: setOf(AppLockSection.FULL_APP.id),
        failedAttempts = prefs.getInt(KEY_FAILED, 0),
        lockoutUntilMs = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
    )

    fun saveSettings(config: AppLockConfig) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, config.enabled && !prefs.getString(KEY_REAL_PIN_HASH, null).isNullOrEmpty())
            .putBoolean(KEY_BIOMETRIC, config.biometricEnabled)
            .putBoolean(KEY_VOICE_UNLOCK, config.voiceUnlockEnabled)
            .putBoolean(KEY_FLAG_SECURE, config.flagSecureEnabled)
            .putString(KEY_TIMEOUT, config.autoLockTimeout.id)
            .putStringSet(KEY_SECTIONS, config.lockedSections)
            .apply()
    }

    fun setRealPin(pin: String): Boolean {
        val clean = pin.trim()
        if (clean.length !in 4..6 || !clean.all { it.isDigit() }) return false
        val decoyHash = prefs.getString(KEY_DECOY_PIN_HASH, null)
        val realHash = AppLockCrypto.hashPin(clean)
        if (!decoyHash.isNullOrBlank() && realHash == decoyHash) return false
        prefs.edit()
            .putString(KEY_REAL_PIN_HASH, realHash)
            .putBoolean(KEY_ENABLED, true)
            .putInt(KEY_FAILED, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
        return true
    }

    fun setDecoyPin(pin: String): Boolean {
        val clean = pin.trim()
        if (clean.length !in 4..6 || !clean.all { it.isDigit() }) return false
        val realHash = prefs.getString(KEY_REAL_PIN_HASH, null)
        val decoyHash = AppLockCrypto.hashPin(clean)
        if (decoyHash == realHash) return false
        prefs.edit().putString(KEY_DECOY_PIN_HASH, decoyHash).apply()
        return true
    }

    fun clearDecoyPin() {
        prefs.edit().remove(KEY_DECOY_PIN_HASH).apply()
    }

    fun verifyPin(pin: String, nowMs: Long = System.currentTimeMillis()): PinVerifyResult {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        if (nowMs < lockoutUntil) {
            val remSec = ((lockoutUntil - nowMs) / 1000L).coerceAtLeast(1L)
            return PinVerifyResult.LockedOut(remSec)
        }
        val candidateHash = AppLockCrypto.hashPin(pin)
        val realHash = prefs.getString(KEY_REAL_PIN_HASH, null)
        val decoyHash = prefs.getString(KEY_DECOY_PIN_HASH, null)

        if (realHash != null && candidateHash == realHash) {
            prefs.edit().putInt(KEY_FAILED, 0).putLong(KEY_LOCKOUT_UNTIL, 0L).apply()
            return PinVerifyResult.UnlockedReal
        }
        if (decoyHash != null && candidateHash == decoyHash) {
            prefs.edit().putInt(KEY_FAILED, 0).putLong(KEY_LOCKOUT_UNTIL, 0L).apply()
            return PinVerifyResult.UnlockedDecoy
        }

        val fails = prefs.getInt(KEY_FAILED, 0) + 1
        if (fails >= MAX_ATTEMPTS) {
            prefs.edit()
                .putInt(KEY_FAILED, 0)
                .putLong(KEY_LOCKOUT_UNTIL, nowMs + LOCKOUT_DURATION_MS)
                .apply()
            return PinVerifyResult.LockedOut(LOCKOUT_DURATION_MS / 1000L)
        }
        prefs.edit().putInt(KEY_FAILED, fails).apply()
        return PinVerifyResult.WrongPin(MAX_ATTEMPTS - fails)
    }

    fun shouldRelock(
        lastBackgroundedAtMs: Long,
        config: AppLockConfig,
        nowMs: Long = System.currentTimeMillis(),
        screenOffOccurred: Boolean = false
    ): Boolean {
        return AppLockTimeoutPolicy.shouldRelock(
            lastBackgroundedAtMs = lastBackgroundedAtMs,
            config = config,
            nowMs = nowMs,
            screenOffOccurred = screenOffOccurred
        )
    }

    companion object {
        private const val PREFS_NAME = "venom_applock_secure_prefs"
        private const val KEY_ENABLED = "applock_enabled"
        private const val KEY_REAL_PIN_HASH = "real_pin_hash"
        private const val KEY_DECOY_PIN_HASH = "decoy_pin_hash"
        private const val KEY_BIOMETRIC = "biometric_enabled"
        private const val KEY_VOICE_UNLOCK = "voice_unlock_enabled"
        private const val KEY_FLAG_SECURE = "flag_secure_enabled"
        private const val KEY_TIMEOUT = "auto_lock_timeout"
        private const val KEY_SECTIONS = "locked_sections"
        private const val KEY_FAILED = "failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until_ms"
        const val MAX_ATTEMPTS = 5
        const val LOCKOUT_DURATION_MS = 30_000L
    }
}

/**
 * Pure-Kotlin auto-lock policy evaluator so JVM unit tests can verify every timeout mode
 * (including [AutoLockTimeout.SCREEN_OFF]) without Android keystore dependencies.
 */
object AppLockTimeoutPolicy {
    fun shouldLockOnScreenOff(config: AppLockConfig): Boolean {
        return config.enabled &&
            config.hasRealPin &&
            AppLockSection.FULL_APP.id in config.lockedSections &&
            config.autoLockTimeout == AutoLockTimeout.SCREEN_OFF
    }

    fun shouldRelock(
        lastBackgroundedAtMs: Long,
        config: AppLockConfig,
        nowMs: Long = System.currentTimeMillis(),
        screenOffOccurred: Boolean = false
    ): Boolean {
        if (!config.enabled || !config.hasRealPin) return false
        if (AppLockSection.FULL_APP.id !in config.lockedSections) return false
        if (lastBackgroundedAtMs <= 0L) return true
        return when (config.autoLockTimeout) {
            AutoLockTimeout.IMMEDIATE -> true
            AutoLockTimeout.SCREEN_OFF -> screenOffOccurred
            else -> (nowMs - lastBackgroundedAtMs) >= config.autoLockTimeout.timeoutMs
        }
    }
}

/**
 * Lifecycle-safe BroadcastReceiver monitor for [Intent.ACTION_SCREEN_OFF] so
 * [AutoLockTimeout.SCREEN_OFF] genuinely locks Venom AI when the screen turns off.
 */
object AppLockScreenOffMonitor {
    fun register(context: Context, onScreenOff: () -> Unit): BroadcastReceiver? {
        val appCtx = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                    onScreenOff()
                }
            }
        }
        return runCatching {
            ContextCompat.registerReceiver(
                appCtx,
                receiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiver
        }.getOrNull()
    }

    fun unregister(context: Context, receiver: BroadcastReceiver?) {
        if (receiver == null) return
        runCatching {
            context.applicationContext.unregisterReceiver(receiver)
        }
    }
}

/**
 * Native Android BiometricPrompt helper (Fingerprint + Face Unlock on API 28+)
 * requiring ZERO FragmentActivity superclass changes on MainActivity.
 */
@SuppressLint("MissingPermission", "NewApi")
object BiometricUnlockHelper {
    fun canAuthenticate(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bm = context.getSystemService(BiometricManager::class.java) ?: return false
            return bm.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
        }
        return true
    }

    fun promptBiometric(
        context: Context,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onError("Biometric unlock requires Android 9+")
            return
        }
        try {
            val prompt = BiometricPrompt.Builder(context)
                .setTitle("Unlock Venom AI")
                .setSubtitle("Use Fingerprint or Face to unlock")
                .setNegativeButton("Use PIN", context.mainExecutor) { _, _ -> }
                .build()

            prompt.authenticate(
                CancellationSignal(),
                context.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onSuccess()
                    }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        onError(errString?.toString() ?: "Biometric cancelled")
                    }
                }
            )
        } catch (e: Exception) {
            onError(e.localizedMessage ?: "Biometric unavailable")
        }
    }
}
