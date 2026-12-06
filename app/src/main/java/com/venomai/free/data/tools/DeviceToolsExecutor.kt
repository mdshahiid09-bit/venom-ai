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

        // Score every installed launcher app (exact -> startsWith -> contains -> fuzzy edit distance)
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
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val minVol = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(0)
            } else {
                0
            }
            val targetStep = (minVol + ((clamped / 100.0) * (maxVol - minVol)).roundToInt())
                .coerceIn(minVol, maxVol)

            try {
                audioManager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    targetStep,
                    AudioManager.FLAG_SHOW_UI
                )
            } catch (_: SecurityException) {
                // Fallback if Do Not Disturb restricts muting to 0
                val safeStep = targetStep.coerceAtLeast(1)
                audioManager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    safeStep,
                    AudioManager.FLAG_SHOW_UI
                )
            }

            // Read back the actual verified volume from AudioManager
            val currentStep = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val actualPercent = ((currentStep * 100.0) / maxVol).roundToInt().coerceIn(0, 100)
            ToolExecutionResult(
                responseText = "media volume is now $actualPercent% (step $currentStep of $maxVol)",
                chatNotice = "Media volume set to $actualPercent%."
            )
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "volume adjustment failed"
            ToolExecutionResult(
                responseText = "volume failed: $reason",
                chatNotice = "Volume error: $reason"
            )
        }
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

        val phoneDigits = resolveRecipientPhoneDigits(recipient)
            ?: return ToolExecutionResult(
                responseText = "WhatsApp failed: could not find phone number for '$recipient'. Ask the user for the phone number with country code or grant Contacts permission.",
                chatNotice = "No phone number found for $recipient."
            )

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
                responseText = "WhatsApp message queued and sending to $recipient: '$message'",
                chatNotice = "Sending WhatsApp to $recipient."
            )
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "could not open WhatsApp"
            ToolExecutionResult(
                responseText = "WhatsApp failed: $reason",
                chatNotice = "WhatsApp error: $reason"
            )
        }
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

    private fun resolveRecipientPhoneDigits(recipient: String): String? {
        val digitsOnly = recipient.filter { it.isDigit() }
        if (digitsOnly.length >= 10) {
            // Default to India country code (+91) if 10-digit local number
            return if (digitsOnly.length == 10) "91$digitsOnly" else digitsOnly
        }

        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_CONTACTS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf("%$recipient%")

        appContext.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val number = cursor.getString(1).orEmpty()
                val cleaned = number.filter { it.isDigit() }
                if (cleaned.length >= 10) {
                    return if (cleaned.length == 10) "91$cleaned" else cleaned
                }
            }
        }
        return null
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
