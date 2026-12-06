package com.venomai.free.data.tools

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.venomai.free.data.storage.MemoryStore
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

data class ToolExecutionResult(
    val responseText: String,
    val chatNotice: String,
    val isError: Boolean = false
)

private data class ResolvedContact(
    val contactId: Long,
    val displayName: String,
    val phoneDigits: String,
    val last10: String
)

private data class PhoneCandidate(
    val digits: String,
    val last10: String,
    val isWhatsApp: Boolean,
    val isMobile: Boolean
)

class DeviceToolsExecutor(
    private val context: Context,
    private val memoryStore: MemoryStore,
    private val onMemoriesChanged: () -> Unit
) {

    private val appContext = context.applicationContext

    suspend fun execute(name: String, args: JsonObject): ToolExecutionResult {
        return when (name) {
            "set_torch" -> executeSetTorch(args)
            "get_time" -> executeGetTime()
            "get_battery" -> executeGetBattery()
            "open_app" -> executeOpenApp(args)
            "set_volume" -> executeSetVolume(args)
            "play_youtube" -> executePlayYouTube(args)
            "send_whatsapp_message" -> executeSendWhatsApp(args)
            "remember" -> executeRemember(args)
            "forget" -> executeForget(args)
            "list_memories" -> executeListMemories()
            else -> ToolExecutionResult(
                responseText = "Unknown tool: $name",
                chatNotice = "Unknown tool",
                isError = true
            )
        }
    }

    private suspend fun executePlayYouTube(args: JsonObject): ToolExecutionResult {
        val query = args["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (query.isEmpty()) {
            return ToolExecutionResult(
                responseText = "play_youtube failed: empty search query",
                chatNotice = "Empty query",
                isError = true
            )
        }

        val accessibilityEnabled = VenomAccessibilityService.isServiceEnabled(appContext)
        val deferred = if (accessibilityEnabled) {
            VenomAccessibilityService.armYouTubeAutoPlay(15_000L)
        } else {
            null
        }

        val launched = launchYouTubeSearch(query)
        if (!launched) {
            return ToolExecutionResult(
                responseText = "play_youtube failed: could not open YouTube",
                chatNotice = "YouTube unavailable",
                isError = true
            )
        }

        if (!accessibilityEnabled || deferred == null) {
            return ToolExecutionResult(
                responseText = "search opened, please pick the song manually",
                chatNotice = "search opened: $query"
            )
        }

        val clickedTitle = withTimeoutOrNull(15_500L) { deferred.await() }
        return if (!clickedTitle.isNullOrBlank()) {
            ToolExecutionResult(
                responseText = "playing: $clickedTitle",
                chatNotice = "playing: $clickedTitle"
            )
        } else {
            ToolExecutionResult(
                responseText = "search opened, please pick the song manually",
                chatNotice = "search opened, pick manually"
            )
        }
    }

    private fun launchYouTubeSearch(query: String): Boolean {
        return try {
            val ytIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage("com.google.android.youtube")
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(ytIntent)
            true
        } catch (_: Exception) {
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val webIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/results?search_query=$encoded")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                appContext.startActivity(webIntent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun executeRemember(args: JsonObject): ToolExecutionResult {
        val fact = args["fact"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (fact.isEmpty()) {
            return ToolExecutionResult(
                responseText = "remember failed: empty fact",
                chatNotice = "Nothing to remember",
                isError = true
            )
        }
        memoryStore.add(fact)
        onMemoriesChanged()
        return ToolExecutionResult(
            responseText = "remembered: $fact",
            chatNotice = "saved: $fact"
        )
    }

    private fun executeForget(args: JsonObject): ToolExecutionResult {
        val about = args["about"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (about.isEmpty()) {
            return ToolExecutionResult(
                responseText = "forget failed: empty topic",
                chatNotice = "Empty topic",
                isError = true
            )
        }
        val removed = memoryStore.remove(about)
        onMemoriesChanged()
        return if (removed.isNotEmpty()) {
            ToolExecutionResult(
                responseText = "forgot ${removed.size} memory entry(s) about '$about'",
                chatNotice = "forgot ${removed.size} item(s)"
            )
        } else {
            ToolExecutionResult(
                responseText = "no saved memory matched '$about'",
                chatNotice = "no match for $about"
            )
        }
    }

    private fun executeListMemories(): ToolExecutionResult {
        val all = memoryStore.all()
        return if (all.isEmpty()) {
            ToolExecutionResult(
                responseText = "no memories saved yet",
                chatNotice = "0 memories"
            )
        } else {
            val summary = all.joinToString("; ") { it.text }
            ToolExecutionResult(
                responseText = "saved memories (${all.size}): $summary",
                chatNotice = "${all.size} memories loaded"
            )
        }
    }

    private fun executeSetTorch(args: JsonObject): ToolExecutionResult {
        val turnOn = args["on"]?.jsonPrimitive?.booleanOrNull ?: true
        return try {
            val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val rearFlashCameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }

            if (rearFlashCameraId == null) {
                ToolExecutionResult(
                    responseText = "torch failed: no flashlight hardware found",
                    chatNotice = "no flash hardware",
                    isError = true
                )
            } else {
                cameraManager.setTorchMode(rearFlashCameraId, turnOn)
                val status = if (turnOn) "torch on" else "torch off"
                ToolExecutionResult(responseText = status, chatNotice = status)
            }
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "camera flash busy"
            ToolExecutionResult(
                responseText = "torch failed: $reason",
                chatNotice = reason,
                isError = true
            )
        }
    }

    private fun executeGetTime(): ToolExecutionResult {
        val formatted = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())
        return ToolExecutionResult(responseText = formatted, chatNotice = formatted)
    }

    private fun executeGetBattery(): ToolExecutionResult {
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0

        if (level < 0 || scale <= 0) {
            return ToolExecutionResult(
                responseText = "Unable to read battery status",
                chatNotice = "battery unavailable",
                isError = true
            )
        }

        val pct = (level * 100) / scale
        val isFull = status == BatteryManager.BATTERY_STATUS_FULL || (pct >= 100 && plugged != 0)
        val isCharging = plugged != 0 ||
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val sourceLabel = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
            else -> ""
        }

        val result = when {
            isFull && sourceLabel.isNotEmpty() -> "Battery $pct%, fully charged ($sourceLabel charger connected)"
            isFull -> "Battery $pct%, fully charged"
            isCharging && sourceLabel.isNotEmpty() -> "Battery $pct%, charging via $sourceLabel"
            isCharging -> "Battery $pct%, charging"
            else -> "Battery $pct%, not charging"
        }
        return ToolExecutionResult(responseText = result, chatNotice = result)
    }

    private fun executeOpenApp(args: JsonObject): ToolExecutionResult {
        val query = args["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (query.isEmpty()) {
            return ToolExecutionResult(
                responseText = "app not found: empty app name",
                chatNotice = "empty app name",
                isError = true
            )
        }

        val pm = appContext.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcherIntent, 0)
            .map { info -> Pair(info.loadLabel(pm).toString().trim(), info.activityInfo.packageName) }
            .distinctBy { it.second }

        val normalizedQuery = query.lowercase(Locale.ENGLISH)
        val scored = apps.map { (label, pkg) ->
            val normLabel = label.lowercase(Locale.ENGLISH)
            val score = when {
                normLabel == normalizedQuery -> 1000
                normLabel.startsWith(normalizedQuery) -> 850 - (normLabel.length - normalizedQuery.length)
                normLabel.contains(normalizedQuery) -> 700 - (normLabel.length - normalizedQuery.length)
                normalizedQuery.contains(normLabel) && normLabel.length >= 3 -> 650
                else -> {
                    val dist = levenshtein(normalizedQuery, normLabel)
                    val maxLen = maxOf(normalizedQuery.length, normLabel.length).coerceAtLeast(1)
                    ((1.0 - (dist.toDouble() / maxLen.toDouble())) * 600).toInt()
                }
            }
            Triple(label, pkg, score)
        }.sortedByDescending { it.third }

        val best = scored.firstOrNull()
        if (best != null && best.third >= 360) {
            val launchIntent = pm.getLaunchIntentForPackage(best.second)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(launchIntent)
                return ToolExecutionResult(
                    responseText = "opened ${best.first}",
                    chatNotice = "opened ${best.first}"
                )
            }
        }

        val suggestions = scored.take(3).joinToString(", ") { it.first }
        val notFound = if (suggestions.isNotBlank()) {
            "app not found: $query. Closest installed apps: $suggestions"
        } else {
            "app not found: $query"
        }
        return ToolExecutionResult(responseText = notFound, chatNotice = notFound, isError = true)
    }

    private fun executeSetVolume(args: JsonObject): ToolExecutionResult {
        val rawElem = args["percent"]?.jsonPrimitive
        val parsedPercent = rawElem?.doubleOrNull?.roundToInt()
            ?: rawElem?.intOrNull
            ?: rawElem?.contentOrNull?.trim()?.removeSuffix("%")?.toDoubleOrNull()?.roundToInt()
            ?: return ToolExecutionResult(
                responseText = "volume failed: invalid percent value",
                chatNotice = "invalid percent",
                isError = true
            )
        val clamped = parsedPercent.coerceIn(0, 100)

        return try {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val callPct = setStreamToPercent(audioManager, AudioManager.STREAM_VOICE_CALL, clamped, showUi = true)
            val musicPct = setStreamToPercent(audioManager, AudioManager.STREAM_MUSIC, clamped, showUi = false)
            ToolExecutionResult(
                responseText = "volume set to $musicPct% (voice call: $callPct%, media: $musicPct%)",
                chatNotice = "$musicPct%"
            )
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "volume adjustment failed"
            ToolExecutionResult(responseText = "volume failed: $reason", chatNotice = reason, isError = true)
        }
    }

    private fun setStreamToPercent(
        audioManager: AudioManager,
        streamType: Int,
        percent: Int,
        showUi: Boolean
    ): Int {
        val maxVol = audioManager.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val minVol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            audioManager.getStreamMinVolume(streamType).coerceAtLeast(0)
        } else {
            0
        }
        val targetStep = (minVol + ((percent / 100.0) * (maxVol - minVol)).roundToInt())
            .coerceIn(minVol, maxVol)
        val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0

        try {
            audioManager.setStreamVolume(streamType, targetStep, flags)
        } catch (_: SecurityException) {
            val safeStep = targetStep.coerceAtLeast(1).coerceAtMost(maxVol)
            audioManager.setStreamVolume(streamType, safeStep, flags)
        }

        val currentStep = audioManager.getStreamVolume(streamType)
        return ((currentStep * 100.0) / maxVol).roundToInt().coerceIn(0, 100)
    }

    private fun executeSendWhatsApp(args: JsonObject): ToolExecutionResult {
        val recipient = args["recipient"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val message = args["message"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

        if (recipient.isEmpty() || message.isEmpty()) {
            return ToolExecutionResult(
                responseText = "WhatsApp failed: both recipient and message are required",
                chatNotice = "missing fields",
                isError = true
            )
        }

        val waPackage = detectWhatsAppPackage()
            ?: return ToolExecutionResult(
                responseText = "WhatsApp failed: WhatsApp is not installed on this phone",
                chatNotice = "WhatsApp not installed",
                isError = true
            )

        if (!VenomAccessibilityService.isServiceEnabled(appContext)) {
            try {
                val settingsIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(settingsIntent)
            } catch (_: Exception) {}
            return ToolExecutionResult(
                responseText = "WhatsApp auto-send requires Venom Ai Accessibility Service. Opened Accessibility settings.",
                chatNotice = "enable Accessibility",
                isError = true
            )
        }

        val directDigits = recipient.filter { it.isDigit() }
        if (directDigits.length >= 10) {
            val normalizedPhone = normalizeToWhatsAppNumber(directDigits)
            return launchWhatsAppAndArm(waPackage, recipient, normalizedPhone, normalizedPhone.takeLast(4), message)
        }

        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_CONTACTS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return ToolExecutionResult(
                responseText = "Contacts permission is not granted. Enable Contacts in Permission Manager or provide the 10-digit number.",
                chatNotice = "Contacts permission needed",
                isError = true
            )
        }

        val matches = findDeduplicatedContacts(recipient)
        if (matches.isEmpty()) {
            return ToolExecutionResult(
                responseText = "WhatsApp failed: no contact found matching '$recipient'.",
                chatNotice = "no contact: $recipient",
                isError = true
            )
        }

        val exactMatches = matches.filter { it.displayName.trim().equals(recipient.trim(), ignoreCase = true) }
        val selected = when {
            exactMatches.isNotEmpty() -> exactMatches.first()
            matches.size == 1 -> matches.first()
            else -> null
        }

        if (selected == null) {
            val namesList = matches.take(6).joinToString(", ") { it.displayName }
            return ToolExecutionResult(
                responseText = "multiple contacts found for '$recipient': $namesList. Ask the user which full name to message, then call send_whatsapp_message again with that exact full name.",
                chatNotice = "multiple: $namesList",
                isError = true
            )
        }

        return launchWhatsAppAndArm(waPackage, selected.displayName, selected.phoneDigits, selected.last10.takeLast(4), message)
    }

    private fun launchWhatsAppAndArm(
        waPackage: String,
        displayName: String,
        phoneDigits: String,
        last4: String,
        message: String
    ): ToolExecutionResult {
        return try {
            val encodedMsg = URLEncoder.encode(message, "UTF-8")
            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$phoneDigits&text=$encodedMsg")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(waPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            VenomAccessibilityService.armAutoSend(15_000L)
            appContext.startActivity(intent)
            ToolExecutionResult(
                responseText = "WhatsApp message sent to $displayName (number ending in $last4)",
                chatNotice = "$displayName (••••$last4)"
            )
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "could not open WhatsApp"
            ToolExecutionResult(responseText = "WhatsApp failed: $reason", chatNotice = reason, isError = true)
        }
    }

    private fun findDeduplicatedContacts(query: String): List<ResolvedContact> {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.RawContacts.ACCOUNT_TYPE
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf("%${query.trim()}%")
        val byContactId = LinkedHashMap<Long, Pair<String, MutableList<PhoneCandidate>>>()

        appContext.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
            val acctIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)

            while (cursor.moveToNext()) {
                val contactId = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                val displayName = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)?.trim().orEmpty()
                val rawNum = (if (numIdx >= 0) cursor.getString(numIdx) else null).orEmpty()
                val digits = rawNum.filter { it.isDigit() }
                if (displayName.isEmpty() || digits.length < 10) continue

                val last10 = digits.takeLast(10)
                val fullNumber = normalizeToWhatsAppNumber(digits)
                val isMobile = (if (typeIdx >= 0) cursor.getInt(typeIdx) else -1) ==
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                val accountType = (if (acctIdx >= 0) cursor.getString(acctIdx) else null).orEmpty()
                val isWhatsApp = accountType.equals("com.whatsapp", ignoreCase = true) ||
                    accountType.equals("com.whatsapp.w4b", ignoreCase = true)

                val entry = byContactId.getOrPut(contactId) { Pair(displayName, mutableListOf()) }
                entry.second.add(PhoneCandidate(fullNumber, last10, isWhatsApp, isMobile))
            }
        }

        val dedupedByLast10 = LinkedHashMap<String, ResolvedContact>()
        for ((contactId, pair) in byContactId) {
            val (name, candidates) = pair
            val best = candidates
                .sortedWith(
                    compareByDescending<PhoneCandidate> { it.isWhatsApp }
                        .thenByDescending { it.isMobile }
                )
                .firstOrNull() ?: continue

            if (!dedupedByLast10.containsKey(best.last10)) {
                dedupedByLast10[best.last10] = ResolvedContact(contactId, name, best.digits, best.last10)
            }
        }
        return dedupedByLast10.values.toList()
    }

    private fun normalizeToWhatsAppNumber(digits: String): String {
        val clean = digits.trimStart('0')
        return if (clean.length == 10) "91$clean" else clean
    }

    private fun detectWhatsAppPackage(): String? {
        val pm = appContext.packageManager
        return listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            try { pm.getPackageInfo(pkg, 0); true } catch (_: Exception) { false }
        }
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m
        val prev = IntArray(n + 1) { it }
        val curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, n + 1)
        }
        return prev[n]
    }
}
