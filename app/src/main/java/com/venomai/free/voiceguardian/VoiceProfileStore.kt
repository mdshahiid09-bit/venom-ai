package com.venomai.free.voiceguardian

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Encrypted local storage for Venom AI Voice Guardian owner voiceprint and settings.
 * Stored on-device only (NEVER exported to backups or uploaded to any cloud).
 */
class VoiceProfileStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val prefs: SharedPreferences = createSecurePrefs(appContext)

    private fun createSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            runCatching { context.deleteSharedPreferences(PREFS_NAME) }
            context.getSharedPreferences(PREFS_FALLBACK, Context.MODE_PRIVATE)
        }
    }

    fun saveOwnerEmbedding(
        embedding: FloatArray,
        usedNeuralOnnx: Boolean = true,
        sampleEmbeddings: List<FloatArray> = emptyList()
    ) {
        val unit = VoiceGuardianMath.l2Normalize(embedding)
        val validSamples = sampleEmbeddings
            .filter { it.size == unit.size }
            .map { VoiceGuardianMath.l2Normalize(it).toList() }
        prefs.edit()
            .putString(KEY_EMBEDDING, json.encodeToString(unit.toList()))
            .putString(KEY_SAMPLE_EMBEDDINGS, json.encodeToString(validSamples))
            .putInt(KEY_SAMPLE_COUNT, validSamples.size.coerceAtLeast(1))
            .putBoolean(KEY_IS_NEURAL_EMBEDDING, usedNeuralOnnx)
            .putLong(KEY_ENROLLED_AT_MS, System.currentTimeMillis())
            .apply()
    }

    fun getOwnerSampleEmbeddings(): List<FloatArray> {
        val raw = prefs.getString(KEY_SAMPLE_EMBEDDINGS, null) ?: return emptyList()
        return try {
            val lists = json.decodeFromString<List<List<Float>>>(raw)
            lists.filter { it.isNotEmpty() }.map { it.toFloatArray() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getEnrolledSampleCount(): Int = prefs.getInt(KEY_SAMPLE_COUNT, if (hasEnrolledVoice()) 1 else 0)

    fun getOwnerEmbedding(): FloatArray? {
        val raw = prefs.getString(KEY_EMBEDDING, null) ?: return null
        return try {
            val list = json.decodeFromString<List<Float>>(raw)
            if (list.isEmpty()) null else list.toFloatArray()
        } catch (_: Exception) {
            null
        }
    }

    fun isNeuralEmbedding(): Boolean = prefs.getBoolean(KEY_IS_NEURAL_EMBEDDING, false)

    fun getEnrolledAtMs(): Long = prefs.getLong(KEY_ENROLLED_AT_MS, 0L)

    fun clearOwnerProfile() {
        prefs.edit()
            .remove(KEY_EMBEDDING)
            .remove(KEY_SAMPLE_EMBEDDINGS)
            .remove(KEY_SAMPLE_COUNT)
            .remove(KEY_IS_NEURAL_EMBEDDING)
            .remove(KEY_ENROLLED_AT_MS)
            .putBoolean(KEY_GUARDIAN_ENABLED, false)
            .apply()
    }

    fun hasEnrolledVoice(): Boolean = getOwnerEmbedding() != null

    fun setGuardianEnabled(enabled: Boolean) {
        val safeEnabled = enabled && hasEnrolledVoice()
        prefs.edit().putBoolean(KEY_GUARDIAN_ENABLED, safeEnabled).apply()
    }

    fun isGuardianEnabled(): Boolean {
        return prefs.getBoolean(KEY_GUARDIAN_ENABLED, false) && hasEnrolledVoice()
    }

    fun setStrictnessLevel(level: GuardianStrictness) {
        prefs.edit().putString(KEY_STRICTNESS, level.id).apply()
    }

    fun getStrictnessLevel(): GuardianStrictness {
        return GuardianStrictness.fromId(prefs.getString(KEY_STRICTNESS, GuardianStrictness.MEDIUM.id))
    }

    companion object {
        private const val PREFS_NAME = "venom_voice_guardian_secure_prefs"
        private const val PREFS_FALLBACK = "venom_voice_guardian_fallback_prefs"
        private const val KEY_EMBEDDING = "owner_voice_guardian_embedding"
        private const val KEY_SAMPLE_EMBEDDINGS = "owner_voice_guardian_sample_embeddings"
        private const val KEY_SAMPLE_COUNT = "owner_voice_guardian_sample_count"
        private const val KEY_IS_NEURAL_EMBEDDING = "owner_voice_guardian_is_neural"
        private const val KEY_ENROLLED_AT_MS = "owner_voice_guardian_enrolled_at"
        private const val KEY_GUARDIAN_ENABLED = "owner_voice_guardian_enabled"
        private const val KEY_STRICTNESS = "owner_voice_guardian_strictness"
    }
}
