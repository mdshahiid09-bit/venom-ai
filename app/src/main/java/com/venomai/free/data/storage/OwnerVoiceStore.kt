package com.venomai.free.data.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.venomai.free.data.model.OwnerVoiceConfig
import com.venomai.free.data.model.OwnerVoiceProfile
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class OwnerVoiceStore(context: Context) {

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

    fun loadConfig(): OwnerVoiceConfig {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return OwnerVoiceConfig()
        val loaded = try {
            json.decodeFromString<OwnerVoiceConfig>(raw)
        } catch (_: Exception) {
            OwnerVoiceConfig()
        }
        // Safety guard: never stay locked if no owners are enrolled
        val owners = loadOwners()
        return if (owners.isEmpty() && loaded.ownerLockEnabled) {
            val safe = loaded.copy(ownerLockEnabled = false)
            saveConfig(safe)
            safe
        } else {
            loaded
        }
    }

    fun saveConfig(config: OwnerVoiceConfig) {
        prefs.edit().putString(KEY_CONFIG, json.encodeToString(config)).apply()
    }

    fun loadOwners(): List<OwnerVoiceProfile> {
        val raw = prefs.getString(KEY_OWNERS, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<OwnerVoiceProfile>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveOwners(owners: List<OwnerVoiceProfile>) {
        prefs.edit().putString(KEY_OWNERS, json.encodeToString(owners)).apply()
        if (owners.isEmpty()) {
            val cfg = loadConfig()
            if (cfg.ownerLockEnabled) {
                saveConfig(cfg.copy(ownerLockEnabled = false, temporaryPauseUntilMs = 0L))
            }
        }
    }

    fun upsertOwner(profile: OwnerVoiceProfile): List<OwnerVoiceProfile> {
        val existing = loadOwners().toMutableList()
        val index = existing.indexOfFirst { it.id == profile.id }
        val anchored = if (profile.originalEmbedding.isEmpty() && profile.embedding.isNotEmpty()) {
            profile.copy(originalEmbedding = profile.embedding)
        } else {
            profile
        }
        val normalized = if (existing.isEmpty() || (index == 0 && anchored.isPrimary)) {
            anchored.copy(isPrimary = true)
        } else {
            anchored
        }
        if (index >= 0) {
            existing[index] = normalized
        } else {
            existing.add(normalized)
        }
        saveOwners(existing)
        return existing
    }

    fun deleteOwner(ownerId: String): List<OwnerVoiceProfile> {
        val remaining = loadOwners().filterNot { it.id == ownerId }
        val normalized = if (remaining.isNotEmpty() && remaining.none { it.isPrimary }) {
            remaining.mapIndexed { idx, owner -> owner.copy(isPrimary = idx == 0) }
        } else {
            remaining
        }
        saveOwners(normalized)
        return normalized
    }

    fun pauseForMinutes(minutes: Int = 15): OwnerVoiceConfig {
        val until = System.currentTimeMillis() + minutes * 60_000L
        val updated = loadConfig().copy(temporaryPauseUntilMs = until)
        saveConfig(updated)
        return updated
    }

    fun resumeLock(): OwnerVoiceConfig {
        val updated = loadConfig().copy(temporaryPauseUntilMs = 0L)
        saveConfig(updated)
        return updated
    }

    fun resetAdaptation(ownerId: String): List<OwnerVoiceProfile> {
        val updated = loadOwners().map { owner ->
            if (owner.id == ownerId && owner.originalEmbedding.isNotEmpty()) {
                owner.copy(embedding = owner.originalEmbedding)
            } else {
                owner
            }
        }
        saveOwners(updated)
        return updated
    }

    companion object {
        private const val PREFS_NAME = "venom_owner_voice_secure_prefs"
        private const val PREFS_FALLBACK = "venom_owner_voice_fallback_prefs"
        private const val KEY_CONFIG = "owner_voice_config_json"
        private const val KEY_OWNERS = "owner_voice_profiles_json"
    }
}
