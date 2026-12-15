package com.venomai.free.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Military-grade License Key Crypto Vault:
 * - Stores license key & state inside AES-256-GCM EncryptedSharedPreferences (with Throwable-safe
 *   auto-recovery & isolated `_fallback` prefs per Android 14/15 crash prevention rules).
 * - Computes hardware-bound HMAC-SHA256 integrity tags so local tampering (`FREE -> MAX` or expiry edits)
 *   is detected immediately.
 * - Provides SHA-256 normalized key hashing for `/licenses_hash/<sha256>` RTDB lookups and
 *   safe key masking (`VNM-PRO-••••-2222`) for UI & logs.
 */
class LicenseKeyCryptoVault(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = createSafeEncryptedPrefs(appContext)

    private fun createSafeEncryptedPrefs(ctx: Context): SharedPreferences {
        fun buildEnc(): SharedPreferences {
            val masterKey = MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                ctx,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
        return try {
            buildEnc()
        } catch (_: Throwable) {
            runCatching { ctx.deleteSharedPreferences(PREFS_NAME) }
            try {
                buildEnc()
            } catch (_: Throwable) {
                ctx.getSharedPreferences(PREFS_FALLBACK, Context.MODE_PRIVATE)
            }
        }
    }

    fun saveSealedLicense(
        rawKey: String,
        planTier: String,
        expiresAtMs: Long,
        deviceFingerprintHash: String
    ) {
        val normalized = normalizeLicenseKey(rawKey)
        val hmac = computeIntegrityHmac(normalized, planTier, expiresAtMs, deviceFingerprintHash)
        prefs.edit()
            .putString(KEY_LICENSE_KEY, normalized)
            .putString(KEY_PLAN_TIER, planTier.uppercase())
            .putLong(KEY_EXPIRES_AT_MS, expiresAtMs)
            .putString(KEY_DEVICE_HASH, deviceFingerprintHash)
            .putString(KEY_INTEGRITY_HMAC, hmac)
            .apply()
    }

    fun verifyStoredIntegrity(currentDeviceHash: String): Boolean {
        val storedKey = prefs.getString(KEY_LICENSE_KEY, null).orEmpty()
        if (storedKey.isBlank()) return true
        val tier = prefs.getString(KEY_PLAN_TIER, "FREE").orEmpty()
        val exp = prefs.getLong(KEY_EXPIRES_AT_MS, 0L)
        val storedHmac = prefs.getString(KEY_INTEGRITY_HMAC, null).orEmpty()
        return verifyIntegrityHmac(storedKey, tier, exp, currentDeviceHash, storedHmac)
    }

    fun readStoredKeyOrNull(): String? = prefs.getString(KEY_LICENSE_KEY, null)?.takeIf { it.isNotBlank() }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "venom_license_crypto_vault"
        private const val PREFS_FALLBACK = "venom_license_crypto_vault_fallback"
        private const val KEY_LICENSE_KEY = "sealed_license_key"
        private const val KEY_PLAN_TIER = "sealed_plan_tier"
        private const val KEY_EXPIRES_AT_MS = "sealed_expires_at_ms"
        private const val KEY_DEVICE_HASH = "sealed_device_hash"
        private const val KEY_INTEGRITY_HMAC = "sealed_integrity_hmac"
        private const val HMAC_PEPPER = "VenomAi::LicenseIntegrity::v1::AES256"

        fun normalizeLicenseKey(raw: String): String =
            raw.trim().uppercase().replace(Regex("\\s+"), "")

        fun hashLicenseKeySha256(raw: String): String {
            val clean = normalizeLicenseKey(raw)
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(clean.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun maskLicenseKey(raw: String): String {
            val clean = normalizeLicenseKey(raw)
            if (clean.length <= 4) return "••••"
            val parts = clean.split("-")
            if (parts.size >= 4) {
                return "${parts[0]}-${parts[1]}-••••-${parts.last()}"
            }
            val tail = clean.takeLast(4)
            return "${clean.take(4)}-••••-$tail"
        }

        fun computeIntegrityHmac(
            normalizedKey: String,
            planTier: String,
            expiresAtMs: Long,
            deviceFingerprintHash: String
        ): String {
            val payload = "$normalizedKey|${planTier.uppercase()}|$expiresAtMs|$deviceFingerprintHash"
            val secret = "$HMAC_PEPPER|$deviceFingerprintHash".toByteArray(Charsets.UTF_8)
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(secret, "HmacSHA256"))
            return mac.doFinal(payload.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }

        fun verifyIntegrityHmac(
            normalizedKey: String,
            planTier: String,
            expiresAtMs: Long,
            deviceFingerprintHash: String,
            expectedHmac: String
        ): Boolean {
            if (expectedHmac.isBlank()) return false
            val computed = computeIntegrityHmac(normalizedKey, planTier, expiresAtMs, deviceFingerprintHash)
            return MessageDigest.isEqual(
                computed.toByteArray(Charsets.UTF_8),
                expectedHmac.toByteArray(Charsets.UTF_8)
            )
        }
    }
}
