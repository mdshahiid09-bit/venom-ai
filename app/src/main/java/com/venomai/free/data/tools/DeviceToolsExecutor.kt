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
    val chatNotice: String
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

class DeviceToolsExecutor(private val context: Context) {

    private val appContext = context.applicationContext

    fun execute(name: String, args: JsonObject): ToolExecutionResult {
        return when (name) {
            "set_torch" -> executeSetTorch(args)
            "get_time" -> executeGetTime()
            "get_battery" -> executeGetBattery()
            "open_app" -> executeOpenApp(args)
            "set_volume" -> executeSetVolume(args)
            "send_whatsapp_message" -> executeSendWhatsApp(args)
            else -> ToolExecutionResult(
                responseText = "Unknown tool: $name",
                chatNotice = "Tool unavailable: $name"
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
                    responseText = "torch failed: no flashlight hardware found on this device",
                    chatNotice = "Torch unavailable on this device."
                )
            } else {
                cameraManager.setTorchMode(rearFlashCameraId, turnOn)
                val status = if (turnOn) "torch on" else "torch off"
                ToolExecutionResult(
                    responseText = status,
                    chatNotice = if (turnOn) "Flashlight turned ON." else "Flashlight turned OFF."
                )
            }
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "camera flash busy"
            ToolExecutionResult(
                responseText = "torch failed: $reason",
                chatNotice = "Torch error: $reason"
            )
        }
    }

    private fun executeGetTime(): ToolExecutionResult {
        val formatted = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())
        return ToolExecutionResult(
            responseText = formatted,
            chatNotice = "Time checked: $formatted"
        )
    }

    private fun executeGetBattery(): ToolExecutionResult {
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1

        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt() else -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val result = if (pct >= 0) {
            val chargeText = if (isCharging) "charging" else "not charging"
            "Battery $pct%, $chargeText"
        } else {
            "Unable to read battery level"
        }
        return ToolExecutionResult(
            responseText = result,
            chatNotice = result
        )
    }

    private fun executeOpenApp(args: JsonObject): ToolExecutionResult {
        val query = args["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (query.isEmpty()) {
            return ToolExecutionResult(
                responseText = "app not found: empty app name",
                chatNotice = "App name was empty."
            )
        }

        val pm = appContext.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcherIntent, 0)
            .map { info ->
                val label = info.loadLabel(pm).toString().trim()
                val pkg = info.activityInfo.packageName
                Pair(label, pkg)
            }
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
                    val similarity = 1.0 - (dist.toDouble() / maxLen.toDouble())
                    (similarity * 600).toInt()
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
                    chatNotice = "Opened ${best.first}."
                )
            }
        }

        val suggestions = scored.take(3).joinToString(", ") { it.first }
        val notFound = if (suggestions.isNotBlank()) {
            "app not found: $query. Closest installed apps: $suggestions"
        } else {
            "app not found: $query"
        }
        return ToolExecutionResult(
            responseText = notFound,
            chatNotice = notFound
        )
    }

    private fun executeSetVolume(args: JsonObject): ToolExecutionResult {
        val rawElem = args["percent"]?.jsonPrimitive
        val parsedPercent = rawElem?.doubleOrNull?.roundToInt()
            ?: rawElem?.intOrNull
            ?: rawElem?.contentOrNull?.trim()?.removeSuffix("%")?.toDoubleOrNull()?.roundToInt()
            ?: return ToolExecutionResult(
                responseText = "volume failed: invalid percent value",
                chatNotice = "Volume error: invalid percentage."
            )
        val clamped = parsedPercent.coerceIn(0, 100)

        return try {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

            // Set BOTH STREAM_VOICE_CALL (active in MODE_IN_COMMUNICATION) and STREAM_MUSIC
            val callPct = setStreamToPercent(audioManager, AudioManager.STREAM_VOICE_CALL, clamped, showUi = true)
            val musicPct = setStreamToPercent(audioManager, AudioManager.STREAM_MUSIC, clamped, showUi = false)

            ToolExecutionResult(
                responseText = "volume set to $musicPct% (voice call: $callPct%, media: $musicPct%)",
                chatNotice = "Volume set to $musicPct%."
            )
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "volume adjustment failed"
            ToolExecutionResult(
                responseText = "volume failed: $reason",
                chatNotice = "Volume error: $reason"
            )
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
                chatNotice = "WhatsApp requires recipient and message."
            )
        }

        val waPackage = detectWhatsAppPackage()
            ?: return ToolExecutionResult(
                responseText = "WhatsApp failed: WhatsApp is not installed on this phone",
                chatNotice = "WhatsApp is not installed."
            )

        val accessibilityEnabled = VenomAccessibilityService.isServiceEnabled(appContext)
        if (!accessibilityEnabled) {
            try {
                val settingsIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(settingsIntent)
            } catch (_: Exception) {}
            return ToolExecutionResult(
                responseText = "WhatsApp auto-send requires Venom Ai Accessibility Service. Opened Accessibility settings so the user can enable Venom Ai WhatsApp Automation.",
                chatNotice = "Enable Venom Ai Accessibility Service for WhatsApp auto-send."
            )
        }

        // Case 1: User directly spoke/provided a phone number (>= 10 digits)
        val directDigits = recipient.filter { it.isDigit() }
        if (directDigits.length >= 10) {
            val normalizedPhone = normalizeToWhatsAppNumber(directDigits)
            val last4 = normalizedPhone.takeLast(4)
            return launchWhatsAppAndArm(waPackage, recipient, normalizedPhone, last4, message)
        }

        // Case 2: Resolve contact name with deduplication & WhatsApp-account priority
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_CONTACTS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return ToolExecutionResult(
                responseText = "Contacts permission is not granted. Ask the user to grant Contacts in Permission Manager or provide the 10-digit phone number.",
                chatNotice = "Grant Contacts permission in Permission Manager."
            )
        }

        val matches = findDeduplicatedContacts(recipient)
        if (matches.isEmpty()) {
            return ToolExecutionResult(
                responseText = "WhatsApp failed: no contact found matching '$recipient'.",
                chatNotice = "No contact found for $recipient."
            )
        }

        // Exact full-name match (case-insensitive) takes immediate priority
        val exactMatches = matches.filter {
            it.displayName.trim().equals(recipient.trim(), ignoreCase = true)
        }
        val selected = when {
            exactMatches.size == 1 -> exactMatches.first()
            exactMatches.size > 1 -> exactMatches.first()
            matches.size == 1 -> matches.first()
            else -> null
        }

        if (selected == null) {
            val namesList = matches.take(6).joinToString(", ") { it.displayName }
            return ToolExecutionResult(
                responseText = "multiple contacts found for '$recipient': $namesList. Ask the user which full name to message, then call send_whatsapp_message again with that exact full name.",
                chatNotice = "Multiple contacts: $namesList"
            )
        }

        val last4 = selected.last10.takeLast(4)
        return launchWhatsAppAndArm(waPackage, selected.displayName, selected.phoneDigits, last4, message)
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
                chatNotice = "WhatsApp to $displayName (••••$last4)."
            )
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "could not open WhatsApp"
            ToolExecutionResult(
                responseText = "WhatsApp failed: $reason",
                chatNotice = "WhatsApp error: $reason"
            )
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
                entry.second.add(
                    PhoneCandidate(
                        digits = fullNumber,
                        last10 = last10,
                        isWhatsApp = isWhatsApp,
                        isMobile = isMobile
                    )
                )
            }
        }

        // Collapse each contactId to its best number (com.whatsapp -> TYPE_MOBILE -> first)
        // and deduplicate across contacts that share the exact same last 10 digits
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
                dedupedByLast10[best.last10] = ResolvedContact(
                    contactId = contactId,
                    displayName = name,
                    phoneDigits = best.digits,
                    last10 = best.last10
                )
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
        val candidates = listOf("com.whatsapp", "com.whatsapp.w4b")
        return candidates.firstOrNull { pkg ->
            try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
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
