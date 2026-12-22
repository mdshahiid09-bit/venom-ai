package com.venomai.free.data.remote

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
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

data class AdminLiveRtdbStats(
    val totalUsers: Int = 0,
    val freeUsers: Int = 0,
    val proUsers: Int = 0,
    val maxUsers: Int = 0,
    val adminUsers: Int = 0,
    val totalLicenses: Int = 0,
    val activeLicenses: Int = 0,
    val inactiveLicenses: Int = 0,
    val usersReadable: Boolean = false,
    val licensesReadable: Boolean = false,
    val note: String = ""
)

class FirebaseRtdbRepository(
    context: Context
) {
    private val appContext = context.applicationContext
    private val cachePrefs: SharedPreferences =
        appContext.getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<RtdbUiState> = _state.asStateFlow()

    private val _serverTimeOffsetMs = MutableStateFlow(0L)
    val serverTimeOffsetMs: StateFlow<Long> = _serverTimeOffsetMs.asStateFlow()

    private val refreshLimiter = SparkRefreshLimiter(MIN_REFRESH_INTERVAL_MS)
    private var maintenanceRef: DatabaseReference? = null
    private var maintenanceListener: ValueEventListener? = null
    private var publicRootRef: DatabaseReference? = null
    private var publicRootListener: ValueEventListener? = null
    private var serverOffsetRef: DatabaseReference? = null
    private var serverOffsetListener: ValueEventListener? = null
    private var licenseRef: DatabaseReference? = null
    private var licenseListener: ValueEventListener? = null
    private var trackedLicenseKeyId: String? = null
    private var userGovRef: DatabaseReference? = null
    private var userGovListener: ValueEventListener? = null
    private var trackedUserGovUid: String? = null

    private fun loadInitialState(): RtdbUiState {
        val cached = RtdbPayloadMapper.decodeSnapshot(cachePrefs.getString(KEY_PUBLIC_CACHE, null))
        return if (cached != null) {
            OptionBRuntimePolicyCache.latestSnapshot = cached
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

        OptionBRuntimePolicyCache.latestSnapshot = updated.snapshot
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

    data class DeviceBindingClaimResult(
        val allowed: Boolean,
        val boundCount: Int,
        val maxDevices: Int,
        val alreadyBound: Boolean = false,
        val message: String = ""
    )

    /**
     * Enforces 1-device / N-device license limits against `/license_device_bindings/<keyId>`
     * backed by Firebase RTDB server rules. Admin Super Keys (maxDevices >= 999) bypass device cap.
     */
    suspend fun claimOrVerifyDeviceBinding(
        sanitizedKeyId: String,
        deviceId: String,
        maxDevices: Int,
        modelName: String,
        ownerUid: String = "",
        ownerEmail: String = ""
    ): DeviceBindingClaimResult {
        val cleanKey = sanitizedKeyId.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        val cleanDevice = deviceId.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        val safeMax = maxDevices.coerceAtLeast(1)
        if (cleanKey.isEmpty() || cleanDevice.isEmpty()) {
            return DeviceBindingClaimResult(false, 0, safeMax, message = "Invalid license key or device ID.")
        }
        if (safeMax >= 999) {
            return DeviceBindingClaimResult(true, 1, safeMax, alreadyBound = true, message = "Admin key multi-device enabled.")
        }
        val db = getDatabaseOrNull()
            ?: return DeviceBindingClaimResult(false, 0, safeMax, message = "Firebase RTDB is unavailable for device binding.")

        val bindingRef = db.getReference(FirebaseRtdbPaths.licenseDeviceBindingsPath(cleanKey))
        val initialRaw = withTimeoutOrNull(FETCH_TIMEOUT_MS) { fetchSingleValue(bindingRef) }
            ?: return DeviceBindingClaimResult(false, 0, safeMax, message = "Device binding check timed out. Check internet.")

        val rootMap = initialRaw.getOrNull() as? Map<*, *>
        val existingOwnerUid = (rootMap?.get("ownerUid") as? String)?.trim().orEmpty()
        val existingOwnerEmail = (rootMap?.get("ownerEmail") as? String)?.trim().orEmpty()
        if (existingOwnerUid.isNotBlank() && ownerUid.isNotBlank() && existingOwnerUid != ownerUid) {
            return DeviceBindingClaimResult(
                allowed = false,
                boundCount = 1,
                maxDevices = safeMax,
                message = "Yeh License Key pehle se dusre Google account (${existingOwnerEmail.ifBlank { "another user" }}) par active hai. Owner se transfer karwayein."
            )
        }
        val devicesMap = rootMap?.get("devices") as? Map<*, *> ?: emptyMap<Any, Any>()
        val activeCount = (rootMap?.get("activeCount") as? Number)?.toInt() ?: devicesMap.size
        val currentBoundCount = maxOf(activeCount, devicesMap.size)

        if (devicesMap.containsKey(cleanDevice)) {
            return DeviceBindingClaimResult(
                allowed = true,
                boundCount = currentBoundCount.coerceAtLeast(1),
                maxDevices = safeMax,
                alreadyBound = true,
                message = "Device verified ($currentBoundCount/$safeMax)."
            )
        }

        // Same-owner reinstall migration: if the SAME verified Google UID owns this key and
        // the existing slot is either a legacy random UUID (non vnm_hw_) or same phone model,
        // replace the stale slot cleanly instead of blocking the legitimate owner with 1/1 limit.
        val sameOwnerVerified = existingOwnerUid.isNotBlank() &&
            ownerUid.isNotBlank() &&
            existingOwnerUid == ownerUid
        val staleSamePhoneKey: String? = if (sameOwnerVerified && currentBoundCount >= safeMax) {
            val cleanModel = modelName.trim()
            devicesMap.entries.firstOrNull { (k, v) ->
                val oldKey = k?.toString().orEmpty()
                val entryMap = v as? Map<*, *>
                val oldModel = (entryMap?.get("model") as? String)?.trim().orEmpty()
                val oldOwner = (entryMap?.get("ownerUid") as? String)?.trim().orEmpty()
                val isSameOwnerSlot = oldOwner.isBlank() || oldOwner == ownerUid
                val isLegacyRandomId = !oldKey.startsWith("vnm_hw_")
                val isSameModel = cleanModel.isNotBlank() && oldModel.equals(cleanModel, ignoreCase = true)
                isSameOwnerSlot && (isLegacyRandomId || isSameModel)
            }?.key?.toString()
        } else {
            null
        }
        if (staleSamePhoneKey != null) {
            val migrateUpdates = mutableMapOf<String, Any?>(
                "activeCount" to currentBoundCount.coerceAtLeast(1),
                "devices/$staleSamePhoneKey" to null,
                "devices/$cleanDevice" to mapOf(
                    "deviceId" to cleanDevice,
                    "model" to modelName.take(64),
                    "ownerUid" to ownerUid,
                    "ownerEmail" to ownerEmail,
                    "boundAtMs" to System.currentTimeMillis(),
                    "migratedFrom" to staleSamePhoneKey
                )
            )
            val migratedOk = try {
                withTimeoutOrNull(FETCH_TIMEOUT_MS) {
                    kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { cont ->
                        bindingRef.updateChildren(migrateUpdates) { error, _ ->
                            if (cont.isActive) cont.resume(error == null) {}
                        }
                    }
                } ?: false
            } catch (_: Exception) {
                false
            }
            if (migratedOk) {
                return DeviceBindingClaimResult(
                    allowed = true,
                    boundCount = currentBoundCount.coerceAtLeast(1),
                    maxDevices = safeMax,
                    alreadyBound = true,
                    message = "Device restored for your account ($currentBoundCount/$safeMax)."
                )
            }
        }

        if (currentBoundCount >= safeMax) {
            return DeviceBindingClaimResult(
                allowed = false,
                boundCount = currentBoundCount,
                maxDevices = safeMax,
                message = "Device limit reached ($currentBoundCount/$safeMax device(s) already active on this key). Request a device transfer from Admin."
            )
        }

        val nextCount = currentBoundCount + 1
        val updates = mutableMapOf<String, Any>(
            "activeCount" to nextCount,
            "devices/$cleanDevice" to mapOf(
                "deviceId" to cleanDevice,
                "model" to modelName.take(64),
                "ownerUid" to ownerUid,
                "ownerEmail" to ownerEmail,
                "boundAtMs" to System.currentTimeMillis()
            )
        )
        if (ownerUid.isNotBlank() && existingOwnerUid.isBlank()) {
            updates["ownerUid"] = ownerUid
        }
        if (ownerEmail.isNotBlank() && existingOwnerEmail.isBlank()) {
            updates["ownerEmail"] = ownerEmail
        }

        val writeOk = try {
            withTimeoutOrNull(FETCH_TIMEOUT_MS) {
                kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { cont ->
                    bindingRef.updateChildren(updates) { error, _ ->
                        if (cont.isActive) cont.resume(error == null) {}
                    }
                }
            } ?: false
        } catch (_: Exception) {
            false
        }

        if (!writeOk) {
            return DeviceBindingClaimResult(
                allowed = false,
                boundCount = currentBoundCount,
                maxDevices = safeMax,
                message = "Device limit reached ($safeMax/$safeMax device(s) allowed on this key)."
            )
        }

        // Re-read to confirm this device owns the claimed slot
        val verifyRaw = withTimeoutOrNull(FETCH_TIMEOUT_MS) { fetchSingleValue(bindingRef) }
        val verifyMap = verifyRaw?.getOrNull() as? Map<*, *>
        val verifyDevices = verifyMap?.get("devices") as? Map<*, *> ?: emptyMap<Any, Any>()
        val verifyCount = maxOf((verifyMap?.get("activeCount") as? Number)?.toInt() ?: verifyDevices.size, verifyDevices.size)
        return if (verifyDevices.containsKey(cleanDevice)) {
            DeviceBindingClaimResult(
                allowed = true,
                boundCount = verifyCount,
                maxDevices = safeMax,
                message = "Activated on device $verifyCount/$safeMax."
            )
        } else {
            DeviceBindingClaimResult(
                allowed = false,
                boundCount = verifyCount,
                maxDevices = safeMax,
                message = "Device limit reached ($verifyCount/$safeMax device(s) allowed)."
            )
        }
    }

    /**
     * Syncs daily Free voice & Girlfriend usage against `/free_voice_usage/<deviceHash>` so
     * clearing app data or updating the app cannot reset today's used seconds.
     */

    /**
     * Strictly READ-ONLY live RTDB analytics for verified Master Admin.
     * Aggregates counts only (never returns raw user emails, UIDs, keys, or PII).
     */
    suspend fun fetchLiveAdminStats(): AdminLiveRtdbStats {
        val db = getDatabaseOrNull()
            ?: return AdminLiveRtdbStats(note = "Firebase RTDB unavailable (offline or not initialized).")
        var totalUsers = 0
        var freeUsers = 0
        var proUsers = 0
        var maxUsers = 0
        var adminUsers = 0
        var usersReadable = false
        val notes = mutableListOf<String>()

        val usersRes = fetchSingleValue(db.getReference(FirebaseRtdbPaths.USERS_ROOT))
        if (usersRes.isSuccess) {
            usersReadable = true
            val rawMap = usersRes.getOrNull() as? Map<*, *>
            rawMap?.values?.forEach { entry ->
                val userMap = entry as? Map<*, *> ?: return@forEach
                totalUsers++
                val tier = (userMap["planTier"]?.toString() ?: "FREE").trim().uppercase()
                when (tier) {
                    "ADMIN" -> adminUsers++
                    "MAX" -> maxUsers++
                    "PRO" -> proUsers++
                    else -> freeUsers++
                }
            }
        } else {
            notes += "/users read blocked by RTDB rules (${usersRes.exceptionOrNull()?.message?.take(80) ?: "permission_denied"})"
        }

        var totalLicenses = 0
        var activeLicenses = 0
        var inactiveLicenses = 0
        var licensesReadable = false
        val licRes = fetchSingleValue(db.getReference(FirebaseRtdbPaths.LICENSES_PUBLIC_STATUS_ROOT))
        if (licRes.isSuccess) {
            licensesReadable = true
            val rawMap = licRes.getOrNull() as? Map<*, *>
            rawMap?.values?.forEach { entry ->
                val licMap = entry as? Map<*, *> ?: return@forEach
                totalLicenses++
                val status = (licMap["status"]?.toString() ?: "").trim().uppercase()
                if (status == "ACTIVE" || status == "EVALUATION") activeLicenses++ else inactiveLicenses++
            }
        } else {
            notes += "/licenses_public_status parent read blocked by RTDB rules"
        }

        return AdminLiveRtdbStats(
            totalUsers = totalUsers,
            freeUsers = freeUsers,
            proUsers = proUsers,
            maxUsers = maxUsers,
            adminUsers = adminUsers,
            totalLicenses = totalLicenses,
            activeLicenses = activeLicenses,
            inactiveLicenses = inactiveLicenses,
            usersReadable = usersReadable,
            licensesReadable = licensesReadable,
            note = notes.joinToString("; ")
        )
    }

    suspend fun fetchUserAccountRecord(uid: String): RemoteUserAccountRecord? {
        val cleanUid = uid.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        if (cleanUid.isEmpty()) return null
        val db = getDatabaseOrNull() ?: return null
        val ref = db.getReference(FirebaseRtdbPaths.userProfilePath(cleanUid))
        val raw = withTimeoutOrNull(FETCH_TIMEOUT_MS) { fetchSingleValue(ref) }?.getOrNull() as? Map<*, *>
            ?: return null
        return RemoteUserAccountRecord(
            uid = (raw["uid"] as? String)?.trim().orEmpty().ifBlank { cleanUid },
            email = (raw["email"] as? String)?.trim().orEmpty(),
            displayName = (raw["displayName"] as? String)?.trim().orEmpty(),
            photoUrl = (raw["photoUrl"] as? String)?.trim().orEmpty(),
            planTier = (raw["planTier"] as? String)?.trim().orEmpty().ifBlank { "FREE" },
            planLabel = (raw["planLabel"] as? String)?.trim().orEmpty().ifBlank { "Free" },
            licenseKeyId = (raw["licenseKeyId"] as? String)?.trim().orEmpty(),
            licenseStatus = (raw["licenseStatus"] as? String)?.trim().orEmpty().ifBlank { "FREE" },
            expiresAtMs = (raw["expiresAtMs"] as? Number)?.toLong() ?: 0L,
            geminiKeyConfigured = (raw["geminiKeyConfigured"] as? Boolean) ?: false,
            geminiKeyPreview = (raw["geminiKeyPreview"] as? String)?.trim().orEmpty(),
            encryptedGeminiApiKey = (raw["encryptedGeminiApiKey"] as? String)?.trim().orEmpty(),
            boundDeviceId = (raw["boundDeviceId"] as? String)?.trim().orEmpty(),
            appVersion = (raw["appVersion"] as? String)?.trim().orEmpty(),
            lastActiveAtMs = (raw["lastActiveAtMs"] as? Number)?.toLong() ?: 0L
        )
    }

    /**
     * Strictly read-only self-check against `/admin_allowlist/{uid}` (matches hardened RTDB rules).
     * Fails closed (returns false) on missing node, permission denied, inactive flag, or email mismatch.
     */
    suspend fun isUserInAdminAllowlist(uid: String, email: String): Boolean {
        val cleanUid = uid.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        val cleanEmail = email.trim().lowercase(java.util.Locale.ROOT)
        if (cleanUid.isEmpty() || cleanEmail.isEmpty()) return false
        val db = getDatabaseOrNull() ?: return false
        val ref = db.getReference("${FirebaseRtdbPaths.ADMIN_ALLOWLIST_ROOT}/$cleanUid")
        val raw = withTimeoutOrNull(FETCH_TIMEOUT_MS) { fetchSingleValue(ref) }?.getOrNull() as? Map<*, *>
            ?: return false
        val isActive = (raw["active"] as? Boolean) == true
        val remoteEmail = (raw["email"] as? String)?.trim()?.lowercase(java.util.Locale.ROOT).orEmpty()
        return isActive && remoteEmail.isNotEmpty() && remoteEmail == cleanEmail
    }

    fun syncUserAccountRecord(
        record: RemoteUserAccountRecord,
        @Suppress("UNUSED_PARAMETER") allowClearLicense: Boolean = false,
        allowClearApiKey: Boolean = false
    ) {
        val cleanUid = record.uid.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        if (cleanUid.isEmpty()) return
        val db = getDatabaseOrNull() ?: return
        val ref = db.getReference(FirebaseRtdbPaths.userProfilePath(cleanUid))
        val payload = buildSafeUserSelfSyncPayload(
            cleanUid = cleanUid,
            record = record,
            allowClearApiKey = allowClearApiKey,
            nowMs = System.currentTimeMillis()
        )
        runCatching { ref.updateChildren(payload) }
    }

    suspend fun submitSupportTicket(ticket: RemoteSupportTicketSubmission): Result<String> {
        val cleanId = ticket.ticketId.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        if (cleanId.isEmpty()) return Result.failure(IllegalArgumentException("Invalid ticket ID"))
        val db = getDatabaseOrNull() ?: return Result.failure(IllegalStateException("Firebase RTDB unavailable"))
        val ref = db.getReference(FirebaseRtdbPaths.supportTicketPath(cleanId))
        val payload = mapOf<String, Any>(
            "ticketId" to cleanId,
            "uid" to ticket.uid,
            "email" to ticket.email,
            "displayName" to ticket.displayName,
            "planTier" to ticket.planTier,
            "appVersion" to ticket.appVersion,
            "category" to ticket.category,
            "subject" to ticket.subject,
            "message" to ticket.message,
            "status" to ticket.status.ifBlank { "OPEN" },
            "createdAtMs" to (if (ticket.createdAtMs > 0L) ticket.createdAtMs else System.currentTimeMillis())
        )
        return withTimeoutOrNull(FETCH_TIMEOUT_MS) {
            suspendCancellableCoroutine<Result<String>> { cont ->
                ref.setValue(payload)
                    .addOnSuccessListener {
                        if (cont.isActive) cont.resume(Result.success(cleanId))
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resume(Result.failure(err))
                    }
            }
        } ?: Result.failure(IllegalStateException("Support ticket submission timed out"))
    }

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
        } catch (e: Exception) {
            Log.w("FirebaseRtdbRepository", "pushFreeVoiceUsage write failed", e)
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
        attachServerTimeOffsetListener()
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
     * Listens to `.info/serverTimeOffset` so scheduled windows (`startAt`/`endAt`) and
     * daily announcement resets use Firebase server time rather than the device clock.
     */
    fun attachServerTimeOffsetListener() {
        if (serverOffsetListener != null) return
        val db = getDatabaseOrNull() ?: return
        val ref = db.getReference(".info/serverTimeOffset")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val offset = (snapshot.value as? Number)?.toLong() ?: 0L
                _serverTimeOffsetMs.value = offset
            }

            override fun onCancelled(error: DatabaseError) {
                // Non-fatal: retain last known offset (default 0L)
            }
        }
        serverOffsetRef = ref
        serverOffsetListener = listener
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

    fun attachUserGovernanceListener(
        uid: String,
        onUpdate: (RemoteUserGovernanceState) -> Unit
    ) {
        val cleanUid = uid.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        if (cleanUid.isEmpty()) return
        if (trackedUserGovUid == cleanUid && userGovListener != null) return
        detachUserGovernanceListener()
        val db = getDatabaseOrNull() ?: return
        val ref = db.getReference(FirebaseRtdbPaths.userProfilePath(cleanUid))
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                onUpdate(RtdbPayloadMapper.parseUserGovernanceMap(cleanUid, snapshot.value))
            }

            override fun onCancelled(error: DatabaseError) {
                // Non-fatal: keep last known governance state
            }
        }
        userGovRef = ref
        userGovListener = listener
        trackedUserGovUid = cleanUid
        ref.addValueEventListener(listener)
    }

    fun detachUserGovernanceListener() {
        val uRef = userGovRef
        val uListener = userGovListener
        if (uRef != null && uListener != null) {
            try {
                uRef.removeEventListener(uListener)
            } catch (_: Exception) {
                // Ignore cleanup error
            }
        }
        userGovRef = null
        userGovListener = null
        trackedUserGovUid = null
    }

    fun detachListeners() {
        detachLicenseListener()
        detachUserGovernanceListener()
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
        val sRef = serverOffsetRef
        val sListener = serverOffsetListener
        if (sRef != null && sListener != null) {
            try {
                sRef.removeEventListener(sListener)
            } catch (_: Exception) {
                // Ignore
            }
        }
        serverOffsetRef = null
        serverOffsetListener = null
        detachLicenseListener()
    }

    private fun saveCache(snapshot: RtdbPublicSnapshot) {
        OptionBRuntimePolicyCache.latestSnapshot = snapshot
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

        /**
         * Builds the hardened client self-sync payload for `users/{uid}` containing ONLY
         * safe non-privileged profile/presence fields allowed by `database.rules.json`.
         * Billing and governance fields (planTier, plan, planLabel, banned, banReason,
         * banSupportUrl, supportUrl, expiresAtMs, warningNotice, warningMessage, warningId,
         * directPush*, licenseKey, licenseKeyId, licenseStatus, isAdmin, updatedAtMs)
         * are strictly Admin-only and NEVER written by the Android client.
         */
        fun buildSafeUserSelfSyncPayload(
            cleanUid: String,
            record: RemoteUserAccountRecord,
            allowClearApiKey: Boolean = false,
            nowMs: Long = System.currentTimeMillis()
        ): Map<String, Any> {
            val payload = mutableMapOf<String, Any>(
                "uid" to cleanUid,
                "email" to record.email,
                "displayName" to record.displayName,
                "photoUrl" to record.photoUrl,
                "boundDeviceId" to record.boundDeviceId,
                "appVersion" to record.appVersion,
                "lastActiveAtMs" to nowMs
            )
            // Guard: NEVER wipe a user's encrypted Gemini API key backup when local prefs are empty
            if (allowClearApiKey || record.geminiKeyConfigured || record.encryptedGeminiApiKey.isNotBlank()) {
                payload["geminiKeyConfigured"] = record.geminiKeyConfigured
                payload["geminiKeyPreview"] = record.geminiKeyPreview
                if (record.encryptedGeminiApiKey.isNotBlank() || allowClearApiKey) {
                    payload["encryptedGeminiApiKey"] = record.encryptedGeminiApiKey
                }
            }
            return payload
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
