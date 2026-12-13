package com.venomai.free.security

import android.content.Context
import android.media.MediaDrm
import android.os.Build
import android.provider.Settings
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class PrimaryAccountCheckResult(
    val allowed: Boolean,
    val deviceFingerprintHash: String,
    val boundPrimaryEmailMasked: String? = null,
    val reason: String = ""
)

/**
 * Hard Anti-Cheat Device Lock & Clear-Data-Proof Usage Sync:
 * 1. Computes a persistent hardware fingerprint (ANDROID_ID + Widevine MediaDrm ID + Build hardware hash)
 *    that survives Clear Data, Clear Cache, and Uninstall/Reinstall.
 * 2. Enforces strict 1-Device = 1-Primary-Google-Account binding (with Admin Panel 1-click Unbind support).
 * 3. Computes Midnight 12:00 AM IST (Asia/Kolkata) daily key using Firebase server time offset so changing
 *    the phone clock cannot cheat or reset Free Plan daily talk minutes.
 */
object AntiCheatDeviceLock {

    private val WIDEVINE_UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)

    fun computeHardwareFingerprintHash(context: Context): String {
        val appCtx = context.applicationContext
        val androidId = runCatching {
            Settings.Secure.getString(appCtx.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()

        val widevineId = runCatching {
            val drm = MediaDrm(WIDEVINE_UUID)
            try {
                val bytes = drm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID)
                bytes.joinToString("") { "%02x".format(it) }
            } finally {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    drm.close()
                } else {
                    @Suppress("DEPRECATION")
                    drm.release()
                }
            }
        }.getOrNull().orEmpty()

        val hwSignature = listOf(
            androidId,
            widevineId,
            Build.BOARD,
            Build.BRAND,
            Build.HARDWARE,
            Build.MODEL,
            Build.MANUFACTURER
        ).joinToString("|")

        val digest = MessageDigest.getInstance("SHA-256").digest(hwSignature.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Verifies whether [attemptUid] is allowed on this physical device given the authoritative
     * Firebase RTDB binding ([serverBoundUid], [serverBoundEmail]).
     * Admin Panel's 1-click Device Unbind clears [serverBoundUid] in RTDB, immediately allowing re-bind.
     */
    fun verifyPrimaryAccountBinding(
        deviceFingerprintHash: String,
        attemptUid: String,
        attemptEmail: String,
        serverBoundUid: String?,
        serverBoundEmail: String?,
        isMasterAdmin: Boolean = false
    ): PrimaryAccountCheckResult {
        if (isMasterAdmin) {
            return PrimaryAccountCheckResult(
                allowed = true,
                deviceFingerprintHash = deviceFingerprintHash,
                reason = "Master Admin verified."
            )
        }
        val boundUid = serverBoundUid?.trim().orEmpty()
        if (boundUid.isEmpty() || boundUid.equals(attemptUid.trim(), ignoreCase = false)) {
            return PrimaryAccountCheckResult(
                allowed = true,
                deviceFingerprintHash = deviceFingerprintHash,
                boundPrimaryEmailMasked = maskEmail(serverBoundEmail ?: attemptEmail),
                reason = "Primary Google account verified."
            )
        }
        val masked = maskEmail(serverBoundEmail.orEmpty())
        return PrimaryAccountCheckResult(
            allowed = false,
            deviceFingerprintHash = deviceFingerprintHash,
            boundPrimaryEmailMasked = masked,
            reason = "Security Lock: Is phone par pehle se primary Google account ($masked) bind hai. Doosre Google account se login blocked hai. Agar account badalna ho toh Admin se Device Unbind karwayein."
        )
    }

    /**
     * Computes today's IST date key (yyyy-MM-dd) using Firebase server time offset,
     * ensuring Midnight 12:00 AM IST auto-reset that cannot be bypassed by changing phone clock.
     */
    fun currentIstDateKey(serverTimeOffsetMs: Long = 0L): String {
        val serverNowMs = System.currentTimeMillis() + serverTimeOffsetMs
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }
        return sdf.format(Date(serverNowMs))
    }

    /**
     * Clear-Data-Proof merge: always takes the higher usage counter between local cache and server record
     * for the same IST date key so Clear Data / Clear Cache / Reinstall never resets daily quota.
     */
    fun mergeClearDataProofUsageSeconds(
        localDateKey: String,
        localUsedSeconds: Int,
        serverDateKey: String,
        serverUsedSeconds: Int,
        currentIstDateKey: String
    ): Int {
        val validLocal = if (localDateKey == currentIstDateKey) localUsedSeconds.coerceAtLeast(0) else 0
        val validServer = if (serverDateKey == currentIstDateKey) serverUsedSeconds.coerceAtLeast(0) else 0
        return maxOf(validLocal, validServer)
    }

    fun maskEmail(email: String): String {
        val clean = email.trim()
        val at = clean.indexOf('@')
        if (at <= 1) return clean.ifBlank { "Primary Account" }
        val prefix = clean.substring(0, 2)
        val domain = clean.substring(at)
        return "$prefix***$domain"
    }
}
