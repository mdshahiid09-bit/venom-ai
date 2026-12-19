package com.venomai.free.security

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Per-account AES-256-GCM vault for backing up and restoring a signed-in user's
 * Gemini API key in `/users/<uid>` across app uninstall/reinstall.
 *
 * Security notes:
 * - Plaintext API keys are NEVER written to Firebase RTDB.
 * - Each ciphertext uses a fresh 12-byte random IV and 128-bit GCM auth tag.
 * - Ciphertext is bound to the user's Firebase UID via AAD so it cannot be
 *   transplanted onto a different user's record.
 */
object AccountCloudRestoreHelper {
    private const val PREFIX = "v1:"
    private const val SALT = "venom_ai_cloud_api_vault_2026_v1"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private fun deriveKey(uid: String): SecretKeySpec {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$uid:$SALT".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(digest, "AES")
    }

    fun encryptApiKeyForUid(uid: String, plainApiKey: String): String {
        val cleanUid = uid.trim()
        val cleanKey = plainApiKey.trim()
        if (cleanUid.isEmpty() || cleanKey.isEmpty()) return ""
        return runCatching {
            val iv = ByteArray(IV_BYTES)
            SecureRandom().nextBytes(iv)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, deriveKey(cleanUid), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(cleanUid.toByteArray(Charsets.UTF_8))
            val encrypted = cipher.doFinal(cleanKey.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrDefault("")
    }

    fun decryptApiKeyForUid(uid: String, payload: String): String {
        val cleanUid = uid.trim()
        val cleanPayload = payload.trim()
        if (cleanUid.isEmpty() || !cleanPayload.startsWith(PREFIX)) return ""
        return runCatching {
            val combined = Base64.decode(cleanPayload.removePrefix(PREFIX), Base64.NO_WRAP)
            if (combined.size <= IV_BYTES + 16) return ""
            val iv = combined.copyOfRange(0, IV_BYTES)
            val ciphertext = combined.copyOfRange(IV_BYTES, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(cleanUid), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(cleanUid.toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8).trim()
        }.getOrDefault("")
    }
}
