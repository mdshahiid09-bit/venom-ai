package com.venomai.free.security

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Shared fail-closed EncryptedSharedPreferences factory with corrupted-keystore recovery.
 *
 * Security contract:
 * - Never downgrades secrets onto plaintext XML files on disk.
 * - If MasterKey/AEAD decryption fails (e.g., corrupted Keystore alias after backup/restore),
 *   deletes the unreadable encrypted prefs file once and recreates a fresh encrypted store.
 * - Only if Android Keystore itself fails permanently, returns an ephemeral in-memory
 *   SharedPreferences so secrets never hit persistent plaintext storage on disk.
 */
object EncryptedPrefsHelper {

    private const val TAG = "EncryptedPrefsHelper"

    fun create(context: Context, prefsName: String): SharedPreferences {
        val appCtx = context.applicationContext
        createInternal(appCtx, prefsName)?.let { return it }

        // Recover once by clearing corrupted encrypted backing file and retrying.
        deletePrefsBackingFile(appCtx, prefsName)

        createInternal(appCtx, prefsName)?.let {
            Log.w(TAG, "Recovered encrypted preferences store '$prefsName' after AEAD/file error")
            return it
        }

        // If Keystore master key itself is corrupted (e.g. after APK reinstall/OS restore), reset alias and retry once.
        clearCorruptedMasterKeyAlias()
        deletePrefsBackingFile(appCtx, prefsName)

        createInternal(appCtx, prefsName)?.let {
            Log.w(TAG, "Recovered encrypted preferences store '$prefsName' after Keystore master key reset")
            return it
        }

        Log.e(TAG, "EncryptedSharedPreferences unavailable for '$prefsName'; using ephemeral in-memory vault")
        return EphemeralInMemorySharedPreferences()
    }

    private fun deletePrefsBackingFile(appCtx: Context, prefsName: String) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                appCtx.deleteSharedPreferences(prefsName)
            } else {
                val file = File(appCtx.applicationInfo.dataDir, "shared_prefs/$prefsName.xml")
                if (file.exists()) file.delete()
            }
        }
    }

    private fun clearCorruptedMasterKeyAlias() {
        runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore")
            ks.load(null)
            if (ks.containsAlias(MasterKey.DEFAULT_MASTER_KEY_ALIAS)) {
                ks.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            }
        }
    }

    /**
     * One-time migration from legacy plaintext SharedPreferences to an encrypted vault,
     * followed by deleting the legacy plaintext XML file.
     */
    fun migratePlaintextAndDelete(
        context: Context,
        legacyPrefsName: String,
        targetEncryptedPrefs: SharedPreferences
    ) {
        val appCtx = context.applicationContext
        val legacyFile = File(appCtx.applicationInfo.dataDir, "shared_prefs/$legacyPrefsName.xml")
        if (!legacyFile.exists()) return

        runCatching {
            val legacy = appCtx.getSharedPreferences(legacyPrefsName, Context.MODE_PRIVATE)
            val entries = legacy.all
            if (entries.isNotEmpty()) {
                val editor = targetEncryptedPrefs.edit()
                entries.forEach { (k, v) ->
                    when (v) {
                        is String -> if (!targetEncryptedPrefs.contains(k)) editor.putString(k, v)
                        is Boolean -> if (!targetEncryptedPrefs.contains(k)) editor.putBoolean(k, v)
                        is Int -> if (!targetEncryptedPrefs.contains(k)) editor.putInt(k, v)
                        is Long -> if (!targetEncryptedPrefs.contains(k)) editor.putLong(k, v)
                        is Float -> if (!targetEncryptedPrefs.contains(k)) editor.putFloat(k, v)
                        is Set<*> -> {
                            @Suppress("UNCHECKED_CAST")
                            if (!targetEncryptedPrefs.contains(k)) {
                                editor.putStringSet(k, v as Set<String>)
                            }
                        }
                    }
                }
                editor.commit()
            }
            legacy.edit().clear().commit()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                appCtx.deleteSharedPreferences(legacyPrefsName)
            } else {
                legacyFile.delete()
            }
        }
    }

    private fun createInternal(appCtx: Context, prefsName: String): SharedPreferences? {
        return try {
            val masterKey = MasterKey.Builder(appCtx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appCtx,
                prefsName,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            null
        }
    }
}

private class EphemeralInMemorySharedPreferences : SharedPreferences {
    private val map = ConcurrentHashMap<String, Any?>()
    private val listeners = CopyOnWriteArraySet<SharedPreferences.OnSharedPreferenceChangeListener>()

    override fun getAll(): MutableMap<String, *> = HashMap(map)

    override fun getString(key: String?, defValue: String?): String? =
        (key?.let { map[it] } as? String) ?: defValue

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        (key?.let { map[it] } as? Set<String>)?.toMutableSet() ?: defValues

    override fun getInt(key: String?, defValue: Int): Int =
        (key?.let { map[it] } as? Int) ?: defValue

    override fun getLong(key: String?, defValue: Long): Long =
        (key?.let { map[it] } as? Long) ?: defValue

    override fun getFloat(key: String?, defValue: Float): Float =
        (key?.let { map[it] } as? Float) ?: defValue

    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        (key?.let { map[it] } as? Boolean) ?: defValue

    override fun contains(key: String?): Boolean = key != null && map.containsKey(key)

    override fun edit(): SharedPreferences.Editor = InMemoryEditor()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) {
        if (listener != null) listeners.add(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) {
        if (listener != null) listeners.remove(listener)
    }

    private inner class InMemoryEditor : SharedPreferences.Editor {
        private val pending = LinkedHashMap<String, Any?>()
        private var clearRequested = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }

        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = values?.toSet()
        }

        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }

        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }

        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }

        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }

        override fun remove(key: String?): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = REMOVE_SENTINEL
        }

        override fun clear(): SharedPreferences.Editor = apply {
            clearRequested = true
        }

        override fun commit(): Boolean {
            val changed = mutableListOf<String>()
            synchronized(map) {
                if (clearRequested) {
                    changed.addAll(map.keys)
                    map.clear()
                }
                pending.forEach { (k, v) ->
                    if (v === REMOVE_SENTINEL || v == null) {
                        map.remove(k)
                    } else {
                        map[k] = v
                    }
                    changed.add(k)
                }
            }
            changed.distinct().forEach { key ->
                listeners.forEach { it.onSharedPreferenceChanged(this@EphemeralInMemorySharedPreferences, key) }
            }
            return true
        }

        override fun apply() {
            commit()
        }
    }

    private companion object {
        val REMOVE_SENTINEL = Any()
    }
}
