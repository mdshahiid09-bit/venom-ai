package com.venomai.free.data.remote

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.FirebaseApp
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Spark Free (₹0) quota-conscious Firebase Realtime Database repository for Venom AI.
 *
 * Design guarantees:
 * - Read-only access to `/public nodes` and specific `/licenses_public_status/<keyId>` nodes.
 * - ZERO privileged writes from Venom AI end-user app (admin writes live in separate Admin Panel).
 * - ZERO Firebase Authentication and ZERO Firebase Storage.
 * - Enforces a minimum refresh cooldown ([MIN_REFRESH_INTERVAL_MS]) to avoid excessive polling.
 * - Maintains a local offline cache so startup never blocks or crashes when offline.
 * - Detaches any active maintenance listener via [detachListeners].
 */
class FirebaseRtdbRepository(
    context: Context
) {
    private val appContext = context.applicationContext
    private val cachePrefs: SharedPreferences =
        appContext.getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<RtdbUiState> = _state.asStateFlow()

    private val refreshLimiter = SparkRefreshLimiter(MIN_REFRESH_INTERVAL_MS)
    private var maintenanceRef: DatabaseReference? = null
    private var maintenanceListener: ValueEventListener? = null
    private var publicRootRef: DatabaseReference? = null
    private var publicRootListener: ValueEventListener? = null
    private var licenseRef: DatabaseReference? = null
    private var licenseListener: ValueEventListener? = null
    private var trackedLicenseKeyId: String? = null

    private fun loadInitialState(): RtdbUiState {
        val cached = RtdbPayloadMapper.decodeSnapshot(cachePrefs.getString(KEY_PUBLIC_CACHE, null))
        return if (cached != null) {
            RtdbUiState(
                connectionState = RtdbConnectionState.OFFLINE_CACHED,
                snapshot = cached,
                isFromCache = true,
                lastError = null
            )
        } else {
            RtdbUiState(connectionState = RtdbConnectionState.IDLE)
        }
    }

    private fun getDatabaseOrNull(): FirebaseDatabase? {
        return try {
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                null
            } else {
                FirebaseDatabase.getInstance(FirebaseRtdbPaths.RTDB_URL)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Fetches the published `/public` node once with Spark quota cooldown protection.
     * Falls back cleanly to local cached snapshot if offline or if RTDB rules deny access.
     */
    suspend fun syncPublicSnapshot(force: Boolean = false): RtdbUiState {
        val now = System.currentTimeMillis()
        if (!force && !refreshLimiter.allowRequest(now)) {
            return _state.value
        }

        val db = getDatabaseOrNull()
        if (db == null) {
            val fallback = _state.value.copy(
                connectionState = if (_state.value.snapshot.syncedAtMs > 0L) {
                    RtdbConnectionState.OFFLINE_CACHED
                } else {
                    RtdbConnectionState.ERROR
                },
                lastError = "Firebase RTDB is not initialized in this build."
            )
            _state.value = fallback
            return fallback
        }

        _state.update { it.copy(connectionState = RtdbConnectionState.SYNCING, lastError = null) }

        val result = withTimeoutOrNull(FETCH_TIMEOUT_MS) {
            fetchSingleValue(db.getReference(FirebaseRtdbPaths.PUBLIC_ROOT))
        }

        val updated = when {
            result == null -> {
                _state.value.copy(
                    connectionState = if (_state.value.snapshot.syncedAtMs > 0L) {
                        RtdbConnectionState.OFFLINE_CACHED
                    } else {
                        RtdbConnectionState.ERROR
                    },
                    isFromCache = _state.value.snapshot.syncedAtMs > 0L,
                    lastError = "RTDB sync timed out; using local fallback."
                )
            }
            result.isSuccess -> {
                val parsed = RtdbPayloadMapper.parsePublicRootMap(result.getOrNull(), System.currentTimeMillis())
                saveCache(parsed)
                RtdbUiState(
                    connectionState = RtdbConnectionState.ONLINE_SYNCED,
                    snapshot = parsed,
                    isFromCache = false,
                    lastError = null
                )
            }
            else -> {
                val err = result.exceptionOrNull()
                val denied = err?.message?.contains("permission_denied", ignoreCase = true) == true ||
                    err?.message?.contains("permission denied", ignoreCase = true) == true
                _state.value.copy(
                    connectionState = when {
                        denied -> RtdbConnectionState.ACCESS_DENIED
                        _state.value.snapshot.syncedAtMs > 0L -> RtdbConnectionState.OFFLINE_CACHED
                        else -> RtdbConnectionState.ERROR
                    },
                    isFromCache = _state.value.snapshot.syncedAtMs > 0L,
                    lastError = if (denied) {
                        "RTDB read denied by security rules."
                    } else {
                        err?.localizedMessage ?: "Unable to reach Firebase RTDB."
                    }
                )
            }
        }

        _state.value = updated
        return updated
    }

    /**
     * Read-only per-key license status lookup prepared for Part 4.
     * Never enumerates `/licenses_public_status` parent.
     */
    suspend fun fetchLicenseStatus(sanitizedKeyId: String): Result<RemoteLicenseStatusSnapshot?> {
        val clean = sanitizedKeyId.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("License key ID is empty."))
        }
        val db = getDatabaseOrNull()
            ?: return Result.failure(IllegalStateException("Firebase RTDB is unavailable."))

        val ref = db.getReference(FirebaseRtdbPaths.licenseStatusPath(clean))
        val raw = withTimeoutOrNull(FETCH_TIMEOUT_MS) { fetchSingleValue(ref) }
            ?: return Result.failure(IllegalStateException("License status request timed out."))

        return raw.map { value -> RtdbPayloadMapper.parseLicenseStatusMap(clean, value) }
    }

    /**
     * Syncs daily Free voice & Girlfriend usage against `/free_voice_usage/<deviceHash>` so
     * clearing app data or updating the app cannot reset today's used seconds.
     */
    suspend fun syncFreeVoiceUsage(
        deviceHash: String,
        todayDate: String,
        localSeconds: Int,
        localGfSeconds: Int = 0,
        activeEpoch: Long = 0L
    ): Pair<Int, Int> {
        val cleanHash = deviceHash.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        if (cleanHash.isEmpty()) return localSeconds.coerceAtLeast(0) to localGfSeconds.coerceAtLeast(0)
        val db = getDatabaseOrNull() ?: return localSeconds.coerceAtLeast(0) to localGfSeconds.coerceAtLeast(0)
        val ref = db.getReference(FirebaseRtdbPaths.freeVoiceUsagePath(cleanHash))
        val raw = withTimeoutOrNull(FETCH_TIMEOUT_MS) { fetchSingleValue(ref) }
        val map = raw?.getOrNull() as? Map<*, *>
        val remoteDate = (map?.get("date") as? String)?.trim().orEmpty()
        val remoteSeconds = (map?.get("secondsUsed") as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
        val remoteGfSeconds = (map?.get("gfSecondsUsed") as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
        val remoteEpoch = (map?.get("epoch") as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
        return mergeDailyVoiceUsage(todayDate, localSeconds, remoteDate, remoteSeconds, activeEpoch, remoteEpoch) to
            mergeDailyVoiceUsage(todayDate, localGfSeconds, remoteDate, remoteGfSeconds, activeEpoch, remoteEpoch)
    }

    fun pushFreeVoiceUsage(
        deviceHash: String,
        todayDate: String,
        secondsUsed: Int,
        gfSecondsUsed: Int = 0,
        epoch: Long = 0L
    ) {
        val cleanHash = deviceHash.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        if (cleanHash.isEmpty()) return
        val db = getDatabaseOrNull() ?: return
        try {
            val payload = mapOf(
                "date" to todayDate,
                "secondsUsed" to secondsUsed.coerceIn(0, 86400),
                "gfSecondsUsed" to gfSecondsUsed.coerceIn(0, 86400),
                "epoch" to epoch.coerceAtLeast(0L),
                "updatedAtMs" to System.currentTimeMillis()
            )
            db.getReference(FirebaseRtdbPaths.freeVoiceUsagePath(cleanHash)).setValue(payload)
        } catch (_: Exception) {
            // Non-fatal Spark RTDB write failure
        }
    }

    /**
     * Attaches a single lightweight listener on `/public/maintenance` so urgent maintenance
     * notices reflect cleanly without downloading the entire `/public` tree repeatedly.
     */
    fun attachMaintenanceListener() {
        attachPublicRealtimeListener()
        if (maintenanceListener != null) return
        val db = getDatabaseOrNull() ?: return
        val ref = db.getReference(FirebaseRtdbPaths.PUBLIC_MAINTENANCE)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val map = snapshot.value as? Map<*, *> ?: emptyMap<String, Any>()
                val maint = RtdbPayloadMapper.parsePublicRootMap(
                    mapOf("maintenance" to map),
                    System.currentTimeMillis()
                ).maintenance
                _state.update { current ->
                    val nextSnap = current.snapshot.copy(maintenance = maint)
                    saveCache(nextSnap)
                    current.copy(snapshot = nextSnap)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                if (error.code == DatabaseError.PERMISSION_DENIED) {
                    _state.update {
                        it.copy(
                            connectionState = RtdbConnectionState.ACCESS_DENIED,
                            lastError = "RTDB maintenance listener denied by security rules."
                        )
                    }
                }
            }
        }
        maintenanceRef = ref
        maintenanceListener = listener
        ref.addValueEventListener(listener)
    }

    /**
     * Safely detaches any active RTDB listeners to prevent Spark quota/memory leaks.
     */
    /**
     * Real-time listener on `/public` so Admin Panel updates to plan USD prices,
     * discount percentages, and support contacts (WhatsApp/Instagram/Telegram) reflect live.
     */
    fun attachPublicRealtimeListener() {
        if (publicRootListener != null) return
        val db = getDatabaseOrNull() ?: return
        val ref = db.getReference(FirebaseRtdbPaths.PUBLIC_ROOT)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val parsed = RtdbPayloadMapper.parsePublicRootMap(snapshot.value, System.currentTimeMillis())
                saveCache(parsed)
                _state.update {
                    it.copy(
                        connectionState = RtdbConnectionState.ONLINE_SYNCED,
                        snapshot = parsed,
                        isFromCache = false,
                        lastError = null
                    )
                }
            }

            override fun onCancelled(error: DatabaseError) {
                if (error.code == DatabaseError.PERMISSION_DENIED) {
                    _state.update {
                        it.copy(
                            connectionState = RtdbConnectionState.ACCESS_DENIED,
                            lastError = "RTDB read denied by security rules."
                        )
                    }
                }
            }
        }
        publicRootRef = ref
        publicRootListener = listener
        ref.addValueEventListener(listener)
    }

    /**
     * Real-time listener on `/licenses_public_status/<keyId>` so Admin Panel changes
     * (Suspend, Revoke, Renew, Plan Change, Device Transfer) sync live immediately.
     */
    fun attachLicenseListener(
        sanitizedKeyId: String,
        onUpdate: (RemoteLicenseStatusSnapshot?) -> Unit
    ) {
        val clean = sanitizedKeyId.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        if (clean.isEmpty()) return
        if (trackedLicenseKeyId == clean && licenseListener != null) return
        detachLicenseListener()
        val db = getDatabaseOrNull() ?: return
        val ref = db.getReference(FirebaseRtdbPaths.licenseStatusPath(clean))
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                onUpdate(RtdbPayloadMapper.parseLicenseStatusMap(clean, snapshot.value))
            }

            override fun onCancelled(error: DatabaseError) {
                // Non-fatal: retain cached local license state on transient error
            }
        }
        licenseRef = ref
        licenseListener = listener
        trackedLicenseKeyId = clean
        ref.addValueEventListener(listener)
    }

    fun detachLicenseListener() {
        val lRef = licenseRef
        val lListener = licenseListener
        if (lRef != null && lListener != null) {
            try {
                lRef.removeEventListener(lListener)
            } catch (_: Exception) {
                // Ignore cleanup error
            }
        }
        licenseRef = null
        licenseListener = null
        trackedLicenseKeyId = null
    }

    fun detachListeners() {
        val pRef = publicRootRef
        val pListener = publicRootListener
        if (pRef != null && pListener != null) {
            try {
                pRef.removeEventListener(pListener)
            } catch (_: Exception) {
                // Ignore
            }
        }
        publicRootRef = null
        publicRootListener = null
        val ref = maintenanceRef
        val listener = maintenanceListener
        if (ref != null && listener != null) {
            try {
                ref.removeEventListener(listener)
            } catch (_: Exception) {
                // Ignore cleanup error
            }
        }
        maintenanceRef = null
        maintenanceListener = null
        detachLicenseListener()
    }

    private fun saveCache(snapshot: RtdbPublicSnapshot) {
        try {
            cachePrefs.edit()
                .putString(KEY_PUBLIC_CACHE, RtdbPayloadMapper.encodeSnapshot(snapshot))
                .apply()
        } catch (_: Exception) {
            // Non-fatal cache write failure
        }
    }

    private suspend fun fetchSingleValue(ref: DatabaseReference): Result<Any?> =
        suspendCancellableCoroutine { cont ->
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (cont.isActive) {
                        cont.resume(Result.success(snapshot.value))
                    }
                }

                override fun onCancelled(error: DatabaseError) {
                    if (cont.isActive) {
                        cont.resume(Result.failure(error.toException()))
                    }
                }
            }
            ref.addListenerForSingleValueEvent(listener)
            cont.invokeOnCancellation {
                try {
                    ref.removeEventListener(listener)
                } catch (_: Exception) {
                    // Ignore
                }
            }
        }

    companion object {
        fun mergeDailyVoiceUsage(
            todayDate: String,
            localSeconds: Int,
            remoteDate: String,
            remoteSeconds: Int,
            activeEpoch: Long = 0L,
            remoteEpoch: Long = 0L
        ): Int {
            val safeLocal = localSeconds.coerceAtLeast(0)
            return if (remoteDate == todayDate && remoteEpoch == activeEpoch) {
                maxOf(safeLocal, remoteSeconds.coerceAtLeast(0))
            } else {
                safeLocal
            }
        }

        private const val CACHE_PREFS_NAME = "venom_rtdb_cache"
        private const val KEY_PUBLIC_CACHE = "public_snapshot_json"
        const val MIN_REFRESH_INTERVAL_MS = 60_000L
        const val FETCH_TIMEOUT_MS = 8_000L
    }
}

/**
 * Pure, testable cooldown guard to keep RTDB reads well within Firebase Spark Free quotas.
 */
class SparkRefreshLimiter(
    private val minIntervalMs: Long = FirebaseRtdbRepository.MIN_REFRESH_INTERVAL_MS
) {
    private val lock = Any()
    private var lastFetchMs: Long = 0L

    fun allowRequest(nowMs: Long = System.currentTimeMillis()): Boolean {
        synchronized(lock) {
            if (lastFetchMs != 0L && (nowMs - lastFetchMs) in 0L until minIntervalMs) {
                return false
            }
            lastFetchMs = nowMs
            return true
        }
    }

    fun reset() {
        synchronized(lock) {
            lastFetchMs = 0L
        }
    }
}
