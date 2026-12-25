package com.venomai.free.data.tools

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.venomai.free.data.storage.MemoryStore
import com.venomai.free.data.contacts.FavoriteContact
import com.venomai.free.data.contacts.FavoriteContactMutationResult
import com.venomai.free.data.contacts.FavoriteContactsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import java.util.TimeZone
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
    private val isMemoryPaused: () -> Boolean,
    private val onMemoriesChanged: () -> Unit,
    private val favoriteContactsRepo: FavoriteContactsRepository? = null,
    private val onFavoriteContactsChanged: () -> Unit = {},
    private val chatSessionStore: com.venomai.free.data.chat.ChatSessionHistoryStore? = null,
    private val isCrossSessionRecallEnabled: () -> Boolean = { true },
    private val adminToolHandler: (suspend (String, JsonObject) -> ToolExecutionResult)? = null
) {

    private val appContext = context.applicationContext
    private val whatsAppVoiceGateway by lazy { com.venomai.free.whatsapp.WhatsAppVoiceGateway(appContext) }
    var phase1Executor: Phase1UtilityToolsExecutor? = null

    suspend fun execute(name: String, args: JsonObject): ToolExecutionResult {
        phase1Executor?.let { p1 ->
            if (p1.supports(name)) return p1.execute(name, args)
        }
        // Universal speak-first sync for immediate device action tools (skips set_torch which already awaits, and skips read-only tools)
        val syncActionTools = setOf(
            "set_volume", "set_brightness", "open_app", "toggle_wifi", "toggle_bluetooth",
            "set_dnd", "set_ringer_mode", "take_screenshot", "open_settings", "set_alarm",
            "set_timer", "mute_volume", "unmute_volume", "toggle_flashlight", "launch_app"
        )
        val toolKeyNorm = name.trim().lowercase()
        if (toolKeyNorm in syncActionTools) {
            runCatching { com.venomai.free.data.live.LiveSpeechPlaybackSync.awaitSpeechFinished() }
        }
        return when (name) {
            "set_torch" -> executeSetTorch(args)
            "get_time" -> executeGetTime()
            "get_battery" -> executeGetBattery()
            "get_device_info" -> executeGetDeviceInfo()
            "get_storage_info" -> executeGetStorageInfo(args)
            "get_network_info" -> executeGetNetworkInfo()
            "set_screen_timeout" -> executeSetScreenTimeout(args)
            "set_stream_volume" -> executeSetStreamVolume(args)
            "open_system_settings_panel" -> executeOpenSystemSettingsPanel(args)
            "audio_routing_and_bt_info" -> executeAudioRoutingAndBtInfo(args)
            "smart_thermal_cooling_guard" -> executeSmartThermalCoolingGuard(args)
            "deep_phone_scan" -> executeDeepPhoneScan(args)
            "find_manage_file" -> executeFindManageFile(args)
            "game_mode_vision" -> executeGameModeVision(args)
            "task_queue_gateway" -> executeTaskQueueGateway(args)
            "get_calendar_agenda" -> executeGetCalendarAgenda(args)
            "morning_daily_briefing" -> executeMorningDailyBriefing()
            "focus_pomodoro_coach" -> executeFocusPomodoroCoach(args)
            "save_chat_or_meeting_summary_doc" -> executeSaveSummaryDoc(args)
            "smart_voice_scheduled_reminder" -> executeSmartVoiceScheduledReminder(args)
            "open_app" -> executeOpenApp(args)
            "set_volume" -> executeSetVolume(args)
            "play_youtube" -> executePlayYouTube(args)
            "send_whatsapp_message" -> executeSendWhatsApp(args)
            "send_whatsapp_ai_voice_note" -> executeSendWhatsAppAiVoiceNote(args)
            "remember" -> executeRemember(args)
            "forget" -> executeForget(args)
            "list_memories" -> executeListMemories(args)
            "search_past_sessions" -> executeSearchPastSessions(args)
            "admin_system_audit",
            "admin_inspect_logs",
            "admin_feature_lab",
            "admin_user_plan_inspector",
            "admin_export_diagnostics" -> adminToolHandler?.invoke(name, args)
                ?: ToolExecutionResult("Access denied: Verified Master Admin account required.", "Admin access required", isError = true)
            // Part 3 Tools [2]-[7]
            "set_wifi" -> executeSetWifi(args)
            "get_wifi_status" -> executeGetWifiStatus()
            "set_bluetooth" -> executeSetBluetooth(args)
            "get_bluetooth_status" -> executeGetBluetoothStatus()
            "set_brightness" -> executeSetBrightness(args)
            "get_brightness" -> executeGetBrightness()
            "set_dnd" -> executeSetDnd(args)
            "get_dnd_status" -> executeGetDndStatus()
            "search_contact" -> executeSearchContact(args)
            "call_contact" -> executeCallContact(args)
            "get_recent_notifications" -> executeGetRecentNotifications(args)
            "manage_favorite_contacts" -> executeManageFavoriteContacts(args)
            ExactLocationResolver.TOOL_NAME -> executeGetExactLocation()
            else -> ToolExecutionResult(
                responseText = "Unknown tool: $name",
                chatNotice = "Unknown tool",
                isError = true
            )
        }
    }

    // =========================================================================
    // [2] Tool 5: Wi-Fi ON/OFF & Status
    // =========================================================================
    @Suppress("DEPRECATION")
    private suspend fun executeSetWifi(args: JsonObject): ToolExecutionResult {
        val turnOn = args["on"]?.jsonPrimitive?.booleanOrNull ?: true
        val targetLabel = if (turnOn) "ON" else "OFF"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val opened = launchSettingsSubScreen(Intent(Settings.ACTION_WIFI_SETTINGS), isFloatingPanel = false).isSuccess ||
                    launchSettingsSubScreen(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), isFloatingPanel = true).isSuccess
                if (opened) {
                    ToolExecutionResult(
                        responseText = "Android 10+ restricts apps from toggling Wi-Fi directly. Opened Wi-Fi Settings so the user can turn Wi-Fi $targetLabel manually.",
                        chatNotice = "Wi-Fi settings opened"
                    )
                } else {
                    ToolExecutionResult(
                        responseText = "Unable to open Wi-Fi Settings from background. Please open Wi-Fi settings manually to turn Wi-Fi $targetLabel.",
                        chatNotice = "Wi-Fi settings blocked",
                        isError = true
                    )
                }
            } else {
                val wm = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val ok = wm.setWifiEnabled(turnOn)
                if (ok) {
                    ToolExecutionResult(
                        responseText = "Wi-Fi turned $targetLabel",
                        chatNotice = "Wi-Fi $targetLabel"
                    )
                } else {
                    ToolExecutionResult(
                        responseText = "Failed to toggle Wi-Fi automatically; user must toggle Wi-Fi $targetLabel manually.",
                        chatNotice = "Wi-Fi toggle failed",
                        isError = true
                    )
                }
            }
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "Wi-Fi control error"
            ToolExecutionResult(responseText = "Wi-Fi error: $reason", chatNotice = reason, isError = true)
        }
    }

    @Suppress("DEPRECATION")
    private fun executeGetWifiStatus(): ToolExecutionResult {
        return try {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val enabled = wm.isWifiEnabled
            if (!enabled) {
                return ToolExecutionResult(responseText = "Wi-Fi is OFF", chatNotice = "Wi-Fi OFF")
            }

            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val activeNet = cm.activeNetwork
            val caps = activeNet?.let { cm.getNetworkCapabilities(it) }
            val connectedToWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

            val wifiInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (caps?.transportInfo as? android.net.wifi.WifiInfo) ?: runCatching { wm.connectionInfo }.getOrNull()
            } else {
                runCatching { wm.connectionInfo }.getOrNull()
            }
            val rawSsid = runCatching {
                wifiInfo?.ssid?.trim()?.removePrefix("\"")?.removeSuffix("\"")
            }.getOrNull()
            val validSsid = rawSsid?.takeIf {
                it.isNotBlank() && !it.equals("<unknown ssid>", ignoreCase = true)
            }
            val rssi = wifiInfo?.rssi ?: -127
            val linkSpeedMbps = wifiInfo?.linkSpeed ?: -1
            val freqMhz = wifiInfo?.frequency ?: -1
            val band = when {
                freqMhz in 2400..2500 -> "2.4 GHz"
                freqMhz in 4900..5900 -> "5 GHz"
                freqMhz in 5925..7125 -> "6 GHz"
                else -> ""
            }
            val ipv4 = activeNet?.let { cm.getLinkProperties(it) }?.linkAddresses
                ?.firstOrNull { it.address is java.net.Inet4Address }?.address?.hostAddress
            val details = buildList {
                if (rssi > -120) add("Signal ${rssi} dBm")
                if (linkSpeedMbps > 0) add("${linkSpeedMbps} Mbps")
                if (band.isNotEmpty()) add(band)
                if (!ipv4.isNullOrBlank()) add("IP $ipv4")
            }.joinToString(" • ")

            val result = when {
                connectedToWifi && validSsid != null ->
                    "Wi-Fi is ON, connected to $validSsid" + if (details.isNotEmpty()) " ($details)" else ""
                connectedToWifi ->
                    "Wi-Fi is ON and connected (grant Location permission for network name)" + if (details.isNotEmpty()) " ($details)" else ""
                else -> "Wi-Fi is ON, not connected to any network"
            }
            ToolExecutionResult(responseText = result, chatNotice = result)
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "could not read Wi-Fi status"
            ToolExecutionResult(responseText = "Wi-Fi status error: $reason", chatNotice = reason, isError = true)
        }
    }

    // =========================================================================
    // [3] Tool 6: Bluetooth ON/OFF & Status
    // =========================================================================
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun executeSetBluetooth(args: JsonObject): ToolExecutionResult {
        val turnOn = args["on"]?.jsonPrimitive?.booleanOrNull ?: true
        val targetLabel = if (turnOn) "ON" else "OFF"
        return try {
            val bm = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bm?.adapter
                ?: return ToolExecutionResult(
                    responseText = "Bluetooth hardware is not available on this device.",
                    chatNotice = "no Bluetooth hardware",
                    isError = true
                )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasBluetoothConnectPermission()) {
                openBluetoothSettings()
                return ToolExecutionResult(
                    responseText = "BLUETOOTH_CONNECT permission is not granted. Opened Bluetooth settings so the user can toggle Bluetooth $targetLabel manually.",
                    chatNotice = "Bluetooth settings opened"
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (turnOn && !adapter.isEnabled) {
                    try {
                        appContext.startActivity(
                            Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        return ToolExecutionResult(
                            responseText = "Android 13+ requires user confirmation to turn on Bluetooth. Opened the system Bluetooth enable prompt.",
                            chatNotice = "Bluetooth prompt opened"
                        )
                    } catch (_: Exception) {
                        // Fall through to Bluetooth settings
                    }
                }
                openBluetoothSettings()
                return ToolExecutionResult(
                    responseText = "Android 13+ restricts direct Bluetooth toggling. Opened Bluetooth settings so the user can turn Bluetooth $targetLabel manually.",
                    chatNotice = "Bluetooth settings opened"
                )
            }

            val ok = if (turnOn) adapter.enable() else adapter.disable()
            if (ok) {
                ToolExecutionResult(
                    responseText = "Bluetooth turned $targetLabel",
                    chatNotice = "Bluetooth $targetLabel"
                )
            } else {
                openBluetoothSettings()
                ToolExecutionResult(
                    responseText = "Direct Bluetooth toggle was blocked by Android. Opened Bluetooth settings to toggle $targetLabel manually.",
                    chatNotice = "Bluetooth settings opened"
                )
            }
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "Bluetooth control failed"
            ToolExecutionResult(responseText = "Bluetooth error: $reason", chatNotice = reason, isError = true)
        }
    }

    @SuppressLint("MissingPermission")
    private fun executeGetBluetoothStatus(): ToolExecutionResult {
        return try {
            val bm = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bm?.adapter
                ?: return ToolExecutionResult(
                    responseText = "Bluetooth hardware is not available on this device.",
                    chatNotice = "no Bluetooth",
                    isError = true
                )

            if (!adapter.isEnabled) {
                return ToolExecutionResult(responseText = "Bluetooth is OFF", chatNotice = "Bluetooth OFF")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasBluetoothConnectPermission()) {
                return ToolExecutionResult(
                    responseText = "permission_needed: Bluetooth is ON, grant Nearby Devices (BLUETOOTH_CONNECT) permission to read connected device names.",
                    chatNotice = "Bluetooth ON (permission needed)"
                )
            }

            val gattConnected = try {
                bm.getConnectedDevices(BluetoothProfile.GATT)
                    .mapNotNull { it.name?.trim()?.takeIf(String::isNotEmpty) }
                    .distinct()
            } catch (_: Exception) {
                emptyList()
            }

            val audioConnected = adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED ||
                adapter.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED

            val result = when {
                gattConnected.isNotEmpty() -> "Bluetooth is ON, connected to ${gattConnected.joinToString(", ")}"
                audioConnected -> "Bluetooth is ON, an audio device is connected"
                else -> "Bluetooth is ON, no device currently connected"
            }
            ToolExecutionResult(responseText = result, chatNotice = result)
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "could not read Bluetooth status"
            ToolExecutionResult(responseText = "Bluetooth status error: $reason", chatNotice = reason, isError = true)
        }
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun openBluetoothSettings() {
        try {
            appContext.startActivity(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {}
    }

    // =========================================================================
    // [4] Tool 7: Screen Brightness Control (WRITE_SETTINGS, no SYSTEM_ALERT_WINDOW)
    // =========================================================================
    private fun executeSetBrightness(args: JsonObject): ToolExecutionResult {
        val rawElem = args["percent"]?.jsonPrimitive
        val parsed = rawElem?.doubleOrNull?.roundToInt()
            ?: rawElem?.intOrNull
            ?: rawElem?.contentOrNull?.trim()?.removeSuffix("%")?.toDoubleOrNull()?.roundToInt()
            ?: return ToolExecutionResult(
                responseText = "brightness failed: invalid percent value",
                chatNotice = "invalid percent",
                isError = true
            )
        val clamped = parsed.coerceIn(0, 100)

        if (!Settings.System.canWrite(appContext)) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:${appContext.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intent)
            } catch (_: Exception) {}
            return ToolExecutionResult(
                responseText = "Modify System Settings (WRITE_SETTINGS) permission is required to adjust screen brightness. Opened settings — please allow Venom Ai and try again.",
                chatNotice = "enable Modify System Settings",
                isError = true
            )
        }

        return try {
            val resolver = appContext.contentResolver
            Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val brightnessValue = ((clamped / 100.0) * 255.0).roundToInt().coerceIn(0, 255)
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, brightnessValue)

            val verified = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, brightnessValue)
            val verifiedPct = ((verified * 100.0) / 255.0).roundToInt().coerceIn(0, 100)
            ToolExecutionResult(
                responseText = "Screen brightness set to $verifiedPct%",
                chatNotice = "brightness $verifiedPct%"
            )
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "brightness update failed"
            ToolExecutionResult(responseText = "brightness error: $reason", chatNotice = reason, isError = true)
        }
    }

    private fun executeGetBrightness(): ToolExecutionResult {
        return try {
            val resolver = appContext.contentResolver
            val raw = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, -1)
            val mode = Settings.System.getInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            if (raw < 0) {
                ToolExecutionResult(
                    responseText = "Unable to read screen brightness",
                    chatNotice = "brightness unavailable",
                    isError = true
                )
            } else {
                val pct = ((raw.coerceIn(0, 255) * 100.0) / 255.0).roundToInt()
                val modeStr = if (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) "auto" else "manual"
                ToolExecutionResult(
                    responseText = "Screen brightness is $pct% ($modeStr)",
                    chatNotice = "$pct% ($modeStr)"
                )
            }
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "brightness read failed"
            ToolExecutionResult(responseText = "brightness error: $reason", chatNotice = reason, isError = true)
        }
    }

    // =========================================================================
    // [5] Tool 8: Do Not Disturb & Silent Mode
    // =========================================================================
    private fun executeSetDnd(args: JsonObject): ToolExecutionResult {
        val enabled = args["enabled"]?.jsonPrimitive?.booleanOrNull ?: true
        val mode = args["mode"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase(Locale.ENGLISH) ?: "priority"

        return try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!nm.isNotificationPolicyAccessGranted) {
                try {
                    appContext.startActivity(
                        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {}
                return ToolExecutionResult(
                    responseText = "Do Not Disturb access permission is not granted. Opened Notification Policy Access settings — enable Venom Ai and try again.",
                    chatNotice = "enable DND Access",
                    isError = true
                )
            }

            val filter = if (!enabled) {
                NotificationManager.INTERRUPTION_FILTER_ALL
            } else {
                when (mode) {
                    "total_silence", "none", "silent" -> NotificationManager.INTERRUPTION_FILTER_NONE
                    "alarms_only", "alarms" -> NotificationManager.INTERRUPTION_FILTER_ALARMS
                    else -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
                }
            }

            nm.setInterruptionFilter(filter)
            val verifiedLabel = describeDndFilter(nm.currentInterruptionFilter)
            ToolExecutionResult(
                responseText = "Do Not Disturb status is now: $verifiedLabel",
                chatNotice = verifiedLabel
            )
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "DND control failed"
            ToolExecutionResult(responseText = "DND error: $reason", chatNotice = reason, isError = true)
        }
    }

    private fun executeGetDndStatus(): ToolExecutionResult {
        return try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val label = describeDndFilter(nm.currentInterruptionFilter)
            ToolExecutionResult(
                responseText = "Do Not Disturb status: $label",
                chatNotice = label
            )
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "could not read DND status"
            ToolExecutionResult(responseText = "DND status error: $reason", chatNotice = reason, isError = true)
        }
    }

    private fun describeDndFilter(filter: Int): String {
        return when (filter) {
            NotificationManager.INTERRUPTION_FILTER_ALL -> "OFF (all notifications allowed)"
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "ON (priority only)"
            NotificationManager.INTERRUPTION_FILTER_NONE -> "ON (total silence)"
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> "ON (alarms only)"
            else -> "unknown"
        }
    }

    // =========================================================================
    // [6] Tool 9: Search Phone Contacts
    // =========================================================================
    private fun executeSearchContact(args: JsonObject): ToolExecutionResult {
        val query = args["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (query.isEmpty()) {
            return ToolExecutionResult(
                responseText = "search_contact failed: contact name is empty",
                chatNotice = "empty name",
                isError = true
            )
        }

        val favRepo = favoriteContactsRepo
        if (favRepo != null && favRepo.getSettings().moduleEnabled) {
            val favMatches = favRepo.findMatchingContacts(query)
            if (favMatches.size == 1) {
                val f = favMatches.first()
                val last4 = FavoriteContactsRepository.trailingDigits(f.phoneNumber).takeLast(4)
                val extras = buildList {
                    if (f.nickname.isNotBlank()) add("nickname: ${f.nickname}")
                    if (f.relationship.isNotBlank()) add("relation: ${f.relationship}")
                    if (f.aiInstructions.isNotBlank()) add("AI instructions: ${f.aiInstructions}")
                    if (f.aiRules.isNotBlank()) add("rules: ${f.aiRules}")
                }.joinToString(", ")
                return ToolExecutionResult(
                    responseText = "Favorite contact found: ${f.name} (number ending in $last4${if (extras.isNotEmpty()) "; $extras" else ""})",
                    chatNotice = "${f.name} (••••$last4)"
                )
            } else if (favMatches.size > 1) {
                val listStr = favMatches.joinToString(", ") {
                    "${it.name}${if (it.nickname.isNotBlank()) " (${it.nickname})" else ""}"
                }
                return ToolExecutionResult(
                    responseText = "Multiple favorite contacts match '$query': $listStr. Ask the user to clarify which contact they mean.",
                    chatNotice = "${favMatches.size} favorite matches"
                )
            }
        }

        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_CONTACTS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return ToolExecutionResult(
                responseText = "Contacts permission (READ_CONTACTS) is not granted. Ask the user to grant Contacts in Permission Manager.",
                chatNotice = "Contacts permission needed",
                isError = true
            )
        }

        val matches = findDeduplicatedContacts(query, allowFuzzy = true)
        if (matches.isEmpty()) {
            return ToolExecutionResult(
                responseText = "No contact found matching '$query'.",
                chatNotice = "no contact: $query"
            )
        }

        val exact = matches.filter { it.displayName.trim().equals(query, ignoreCase = true) }
        if (exact.size == 1) {
            val c = exact.first()
            val last4 = c.last10.takeLast(4)
            return ToolExecutionResult(
                responseText = "Contact found: ${c.displayName} (number ending in $last4)",
                chatNotice = "${c.displayName} (••••$last4)"
            )
        }

        val listStr = matches.take(8).joinToString(", ") {
            "${it.displayName} (ending in ${it.last10.takeLast(4)})"
        }
        return ToolExecutionResult(
            responseText = "Found ${matches.size} matching contact(s): $listStr",
            chatNotice = "${matches.size} match(es)"
        )
    }

    // =========================================================================
    // [7] Tool 10: Call Contact (Mandatory Confirmation + ACTION_CALL / ACTION_DIAL)
    // =========================================================================
    private fun executeCallContact(args: JsonObject): ToolExecutionResult {
        val query = args["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val confirmed = args["confirm"]?.jsonPrimitive?.booleanOrNull ?: false

        if (query.isEmpty()) {
            return ToolExecutionResult(
                responseText = "call_contact failed: contact name or number is empty",
                chatNotice = "empty contact",
                isError = true
            )
        }

        val directDigits = query.filter { it.isDigit() }
        val resolvedName: String
        val dialNumber: String
        val last4: String
        var contactNeedsConfirmation = true
        var contactRuleNote = ""

        val favRepo = favoriteContactsRepo
        val favSettings = favRepo?.getSettings()
        val favMatches = if (directDigits.length < 10 && favRepo != null && favSettings?.moduleEnabled == true) {
            favRepo.findMatchingContacts(query)
        } else {
            emptyList()
        }

        if (favMatches.size > 1) {
            val names = favMatches.take(6).joinToString(", ") {
                "${it.name} (ending in ${FavoriteContactsRepository.trailingDigits(it.phoneNumber).takeLast(4)})"
            }
            return ToolExecutionResult(
                responseText = "Multiple favorite contacts match '$query': $names. Ask the user to clarify which exact contact to call.",
                chatNotice = "multiple favorites"
            )
        } else if (favMatches.size == 1) {
            val fav = favMatches.first()
            resolvedName = fav.name
            dialNumber = fav.phoneNumber
            last4 = FavoriteContactsRepository.trailingDigits(fav.phoneNumber).takeLast(4)
            contactNeedsConfirmation = fav.requireCallConfirmation || (favSettings?.confirmBeforeCall != false)
            if (fav.aiRules.isNotBlank()) contactRuleNote = " Note contact rule: ${fav.aiRules}."
        } else if (directDigits.length >= 10) {
            resolvedName = query
            dialNumber = if (directDigits.length == 10) "+91$directDigits" else "+$directDigits"
            last4 = directDigits.takeLast(4)
        } else {
            if (ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.READ_CONTACTS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return ToolExecutionResult(
                    responseText = "Contacts permission (READ_CONTACTS) is not granted. Ask the user to grant Contacts in Permission Manager or speak the phone number.",
                    chatNotice = "Contacts permission needed",
                    isError = true
                )
            }

            val matches = findDeduplicatedContacts(query, allowFuzzy = true)
            if (matches.isEmpty()) {
                return ToolExecutionResult(
                    responseText = "No contact found matching '$query'.",
                    chatNotice = "no contact: $query",
                    isError = true
                )
            }

            val exact = matches.filter { it.displayName.trim().equals(query, ignoreCase = true) }
            val selected = when {
                exact.isNotEmpty() -> exact.first()
                matches.size == 1 -> matches.first()
                else -> null
            }

            if (selected == null) {
                val names = matches.take(6).joinToString(", ") {
                    "${it.displayName} (ending in ${it.last10.takeLast(4)})"
                }
                return ToolExecutionResult(
                    responseText = "Multiple contacts found for '$query': $names. Ask the user to confirm the exact full name before calling.",
                    chatNotice = "multiple contacts"
                )
            }

            resolvedName = selected.displayName
            dialNumber = "+${selected.phoneDigits}"
            last4 = selected.last10.takeLast(4)
        }

        // Mandatory confirmation gate before initiating any call
        if (contactNeedsConfirmation && !confirmed) {
            return ToolExecutionResult(
                responseText = "Confirmation required before calling $resolvedName (number ending in $last4).$contactRuleNote Ask the user to confirm, then call call_contact again with confirm=true.",
                chatNotice = "confirm call: $resolvedName (••••$last4)"
            )
        }

        val hasCallPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        return try {
            val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
            val intent = Intent(action, Uri.parse("tel:${Uri.encode(dialNumber)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (!VenomAccessibilityService.launchActivityFromBackground(intent)) { appContext.startActivity(intent) }

            if (hasCallPerm) {
                ToolExecutionResult(
                    responseText = "Placed call intent for $resolvedName (number ending in $last4). Do not claim the call has connected or completed.",
                    chatNotice = "calling $resolvedName (••••$last4)"
                )
            } else {
                ToolExecutionResult(
                    responseText = "CALL_PHONE permission is not granted, so opened the phone dialer for $resolvedName (number ending in $last4). User can tap Call directly.",
                    chatNotice = "dialer opened: $resolvedName"
                )
            }
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "could not start call"
            ToolExecutionResult(responseText = "Call failed: $reason", chatNotice = reason, isError = true)
        }
    }

    // =========================================================================
    // Existing Part 2 Tools (Unchanged behavior)
    // =========================================================================
    @Volatile private var lastYouTubeQuery: String = ""
    @Volatile private var lastYouTubeAttemptMs: Long = 0L

    private suspend fun executeYouTubeChannelSub(
        channelName: String,
        subscribe: Boolean,
        confirmed: Boolean
    ): ToolExecutionResult {
        if (channelName.isBlank()) {
            return ToolExecutionResult(
                responseText = "Please specify the YouTube channel name (for example, MrBeast).",
                chatNotice = "Missing channel name",
                isError = true
            )
        }
        if (!subscribe && !confirmed) {
            return ToolExecutionResult(
                responseText = "CONFIRMATION_REQUIRED: Ask the user to confirm before unsubscribing from '$channelName' on YouTube. Once confirmed, call play_youtube with action='unsubscribe_channel', query='$channelName', and confirm=true.",
                chatNotice = "Confirm unsubscribe $channelName?"
            )
        }
        if (!VenomAccessibilityService.isRunning()) {
            return ToolExecutionResult(
                responseText = "Venom Accessibility Service is not running. Enable it in Settings -> Accessibility so I can subscribe/unsubscribe on YouTube.",
                chatNotice = "Enable Accessibility",
                isError = true
            )
        }
        val deferred = VenomAccessibilityService.armYouTubeChannelSubscription(
            channelName = channelName,
            subscribe = subscribe,
            setBellAll = subscribe,
            windowMs = 24_000L
        )
        val launched = withTimeoutOrNull(4_000L) { launchYouTubeSearch("$channelName channel") } ?: false
        if (!launched) {
            return ToolExecutionResult(
                responseText = "Could not open YouTube app to find '$channelName'.",
                chatNotice = "YouTube launch failed",
                isError = true
            )
        }
        val outcome = withTimeoutOrNull(24_500L) { deferred.await() }
            ?: VenomAccessibilityService.YouTubeChannelSubResult.CHANNEL_NOT_FOUND_TIMEOUT
        return when (outcome) {
            VenomAccessibilityService.YouTubeChannelSubResult.SUBSCRIBED_BELL_ALL -> ToolExecutionResult(
                responseText = "VERIFIED_SUBSCRIBED_BELL_ALL: Subscribed to '$channelName' on YouTube and set notification bell to All.",
                chatNotice = "Subscribed + Bell All ($channelName)"
            )
            VenomAccessibilityService.YouTubeChannelSubResult.SUBSCRIBED_BELL_SKIPPED -> ToolExecutionResult(
                responseText = "VERIFIED_SUBSCRIBED: Subscribed to '$channelName' on YouTube.",
                chatNotice = "Subscribed ($channelName)"
            )
            VenomAccessibilityService.YouTubeChannelSubResult.ALREADY_SUBSCRIBED_BELL_ALL -> ToolExecutionResult(
                responseText = "ALREADY_SUBSCRIBED_BELL_ALL: '$channelName' was already subscribed; ensured notification bell is set to All.",
                chatNotice = "Bell set to All ($channelName)"
            )
            VenomAccessibilityService.YouTubeChannelSubResult.UNSUBSCRIBED -> ToolExecutionResult(
                responseText = "VERIFIED_UNSUBSCRIBED: Unsubscribed from '$channelName' on YouTube.",
                chatNotice = "Unsubscribed ($channelName)"
            )
            VenomAccessibilityService.YouTubeChannelSubResult.NOT_SUBSCRIBED -> ToolExecutionResult(
                responseText = "NOT_SUBSCRIBED: You are not currently subscribed to '$channelName' on YouTube.",
                chatNotice = "Not subscribed ($channelName)"
            )
            VenomAccessibilityService.YouTubeChannelSubResult.SERVICE_NOT_RUNNING -> ToolExecutionResult(
                responseText = "Accessibility Service stopped while updating YouTube subscription for '$channelName'.",
                chatNotice = "Accessibility stopped",
                isError = true
            )
            VenomAccessibilityService.YouTubeChannelSubResult.CHANNEL_NOT_FOUND_TIMEOUT -> ToolExecutionResult(
                responseText = "Opened YouTube search for '$channelName', but could not auto-complete subscription step within timeout. Please tap manually on screen.",
                chatNotice = "YouTube channel timeout",
                isError = true
            )
        }
    }

    private suspend fun executePlayYouTube(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty().ifBlank { "play" }
        var query = args["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val confirmed = args["confirm"]?.jsonPrimitive?.booleanOrNull == true

        if (action in setOf("subscribe_channel", "subscribe")) {
            return executeYouTubeChannelSub(query, subscribe = true, confirmed = true)
        }
        if (action in setOf("unsubscribe_channel", "unsubscribe")) {
            return executeYouTubeChannelSub(query, subscribe = false, confirmed = confirmed)
        }

        if (action in setOf("pause", "resume", "next", "previous", "stop")) {
            return executeYouTubePlaybackControl(action)
        }

        if (action == "play_random_hindi" ||
            (query.contains("random", ignoreCase = true) && query.contains("hindi", ignoreCase = true))
        ) {
            val hindiPool = listOf(
                "Kesariya Arijit Singh official video",
                "Apna Bana Le Arijit Singh",
                "Chaleya Jawan song official",
                "Tum Hi Ho Arijit Singh",
                "Raataan Lambiyan official song",
                "Heeriye Arijit Singh official",
                "Pehle Bhi Main Animal song",
                "O Maahi Dunki song",
                "Ve Kamleya song official",
                "Tera Ban Jaunga Kabir Singh",
                "Shayad Love Aaj Kal Arijit Singh",
                "Sajni Laapataa Ladies song"
            )
            query = hindiPool.random()
        }

        if (query.isEmpty()) {
            return ToolExecutionResult(
                responseText = "play_youtube needs a song or video name. Ask the user what song they want to play.",
                chatNotice = "Ask song name",
                isError = true
            )
        }

        // Deduplicate rapid repeated triggers for the same query within 3.5 seconds
        val now = System.currentTimeMillis()
        if (query.equals(lastYouTubeQuery, ignoreCase = true) && (now - lastYouTubeAttemptMs) < 3_500L) {
            return ToolExecutionResult(
                responseText = "already loading '$query' on YouTube — please wait a moment",
                chatNotice = "deduplicated: $query"
            )
        }
        lastYouTubeQuery = query
        lastYouTubeAttemptMs = now

        // Fast Path: Resolve exact top non-ad YouTube videoId & deep-link straight to YouTube watch player
        val directResolved = withTimeoutOrNull(3_800L) { resolveYouTubeFirstVideo(query) }
        if (directResolved != null) {
            val (videoId, resolvedTitle) = directResolved
            val launchedDirect = withTimeoutOrNull(4_000L) { launchYouTubeWatchVideo(videoId) } ?: false
            if (launchedDirect) {
                val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                var isAudioActive = audioManager?.isMusicActive == true
                if (!isAudioActive) {
                    for (step in 0 until 14) {
                        kotlinx.coroutines.delay(250L)
                        if (audioManager?.isMusicActive == true) {
                            isAudioActive = true
                            break
                        }
                        if (step == 7 && audioManager != null) {
                            runCatching {
                                audioManager.dispatchMediaKeyEvent(
                                    android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY)
                                )
                                audioManager.dispatchMediaKeyEvent(
                                    android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY)
                                )
                            }
                        }
                    }
                }
                return if (isAudioActive) {
                    ToolExecutionResult(
                        responseText = "playing: $resolvedTitle",
                        chatNotice = "playing: $resolvedTitle"
                    )
                } else {
                    ToolExecutionResult(
                        responseText = "playing: $resolvedTitle (opened directly in YouTube player)",
                        chatNotice = "playing: $resolvedTitle"
                    )
                }
            }
        }

        // Fallback Path: Open YouTube Search Results via ACTION_VIEW + Overlay-Proof Accessibility Auto-Tap
        val accessibilityEnabled = VenomAccessibilityService.isServiceEnabled(appContext)
        val deferred = if (accessibilityEnabled) {
            VenomAccessibilityService.armYouTubeAutoPlay(14_000L, query)
        } else {
            null
        }

        // Stage 1: Search Launch (bounded 4s)
        val launched = withTimeoutOrNull(4_000L) { launchYouTubeSearch(query) } ?: false
        if (!launched) {
            return ToolExecutionResult(
                responseText = "play_youtube failed: could not open YouTube app or browser (check Background/Overlay permission)",
                chatNotice = "YouTube launch failed",
                isError = true
            )
        }

        if (!accessibilityEnabled || deferred == null) {
            return ToolExecutionResult(
                responseText = "search opened for '$query' (enable Venom Accessibility for automatic playback)",
                chatNotice = "search opened: $query"
            )
        }

        // Stage 2: Video Selection (bounded 14.5s)
        val clickedTitle = withTimeoutOrNull(14_500L) { deferred.await() }
        if (clickedTitle.isNullOrBlank()) {
            return ToolExecutionResult(
                responseText = "search opened for '$query', please select a video manually (auto-selection timed out)",
                chatNotice = "search opened, pick manually"
            )
        }

        // Stage 3: Playback Verification (bounded 3.5s)
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        var isAudioActive = audioManager?.isMusicActive == true
        if (!isAudioActive) {
            for (step in 0 until 12) {
                kotlinx.coroutines.delay(250L)
                if (audioManager?.isMusicActive == true) {
                    isAudioActive = true
                    break
                }
            }
        }

        return if (isAudioActive) {
            ToolExecutionResult(
                responseText = "playing: $clickedTitle",
                chatNotice = "playing: $clickedTitle"
            )
        } else {
            ToolExecutionResult(
                responseText = "buffering: selected '$clickedTitle' on YouTube; playback is loading",
                chatNotice = "buffering: $clickedTitle"
            )
        }
    }

    private fun executeYouTubePlaybackControl(action: String): ToolExecutionResult {
        val keyCode = when (action) {
            "pause" -> android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
            "resume" -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY
            "next" -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> android.view.KeyEvent.KEYCODE_MEDIA_STOP
            else -> return ToolExecutionResult("Unsupported playback action: $action", chatNotice = "Unsupported action", isError = true)
        }
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        var dispatched = false
        if (audioManager != null) {
            try {
                audioManager.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, keyCode))
                audioManager.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, keyCode))
                dispatched = true
            } catch (_: Exception) {}
        }
        val uiClicked = if (VenomAccessibilityService.isServiceEnabled(appContext)) {
            VenomAccessibilityService.performYouTubePlayerAction(action)
        } else false

        return if (dispatched || uiClicked) {
            ToolExecutionResult(
                responseText = "youtube playback $action executed",
                chatNotice = "YouTube $action"
            )
        } else {
            ToolExecutionResult(
                responseText = "youtube playback $action failed: no active media session",
                chatNotice = "$action failed",
                isError = true
            )
        }
    }

    private suspend fun resolveYouTubeFirstVideo(query: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val conn = (java.net.URL("https://www.youtube.com/results?search_query=$encoded").openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 3000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                setRequestProperty("Accept-Language", "en-US,en;q=0.9,hi;q=0.8")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val sb = StringBuilder(131072)
                    val buf = CharArray(8192)
                    var total = 0
                    while (total < 650_000) {
                        val n = reader.read(buf)
                        if (n <= 0) break
                        sb.append(buf, 0, n)
                        total += n
                        if (sb.indexOf("\"videoRenderer\":{\"videoId\":\"") >= 0 && total > 140_000) break
                    }
                    sb.toString()
                }
                val withTitle = Regex(
                    "\"videoRenderer\":\\{\"videoId\":\"([A-Za-z0-9_-]{11})\".{0,1200}?\"title\":\\{\"runs\":\\[\\{\"text\":\"([^\"]{1,160})\"",
                    setOf(RegexOption.DOT_MATCHES_ALL)
                ).find(html)
                if (withTitle != null) {
                    val vid = withTitle.groupValues[1]
                    val title = withTitle.groupValues[2]
                        .replace("\\u0026", "&")
                        .replace("\\\"", "\"")
                        .replace("\\\\", "\\")
                        .trim()
                        .ifBlank { query }
                    return@runCatching vid to title
                }
                val idOnly = Regex("\"videoRenderer\":\\{\"videoId\":\"([A-Za-z0-9_-]{11})\"").find(html)
                if (idOnly != null) {
                    return@runCatching idOnly.groupValues[1] to query
                }
                null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private suspend fun launchYouTubeWatchVideo(videoId: String): Boolean {
        val hasBal = isAppInForeground() ||
            VenomAccessibilityService.isRunning() ||
            Settings.canDrawOverlays(appContext)
        if (!hasBal) return false

        val watchUri = Uri.parse("https://www.youtube.com/watch?v=$videoId")
        val ytAppIntent = Intent(Intent.ACTION_VIEW, watchUri).apply {
            setPackage("com.google.android.youtube")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (launchIntentSafelyOnMain(ytAppIntent).isSuccess) return true

        val webIntent = Intent(Intent.ACTION_VIEW, watchUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntentSafelyOnMain(webIntent).isSuccess
    }

    private suspend fun launchYouTubeSearch(query: String): Boolean {
        val hasBal = isAppInForeground() ||
            VenomAccessibilityService.isRunning() ||
            Settings.canDrawOverlays(appContext)
        if (!hasBal) return false

        val encoded = URLEncoder.encode(query, "UTF-8")
        val searchUri = Uri.parse("https://www.youtube.com/results?search_query=$encoded")

        // Prefer ACTION_VIEW search URL inside YouTube app (ACTION_SEARCH often drops query and opens Home)
        val ytViewIntent = Intent(Intent.ACTION_VIEW, searchUri).apply {
            setPackage("com.google.android.youtube")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (launchIntentSafelyOnMain(ytViewIntent).isSuccess) return true

        val ytSearchIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (launchIntentSafelyOnMain(ytSearchIntent).isSuccess) return true

        val webIntent = Intent(Intent.ACTION_VIEW, searchUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntentSafelyOnMain(webIntent).isSuccess
    }

    private suspend fun executeGetRecentNotifications(args: JsonObject): ToolExecutionResult {
        val includeMessagingContent = args["include_messaging_content"]?.jsonPrimitive?.booleanOrNull ?: false

        if (!VenomNotificationListenerService.isNotificationAccessEnabled(appContext)) {
            launchIntentSafelyOnMain(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            return ToolExecutionResult(
                responseText = "permission_needed: Notification Access is disabled. Opened Notification Access settings — enable Venom Ai Notification Reader to read recent notifications.",
                chatNotice = "enable Notification Access",
                isError = true
            )
        }

        val items = VenomNotificationListenerService.getRecentNotifications()
        if (items.isEmpty()) {
            return ToolExecutionResult(
                responseText = "No recent notifications are currently in memory.",
                chatNotice = "0 notifications"
            )
        }

        val summary = items.joinToString(" | ") { item ->
            val bodyPart = when {
                item.isSensitiveRedacted -> "[Sensitive content hidden]"
                item.isMessagingApp && !includeMessagingContent -> "(message text hidden until user explicitly asks to read it)"
                item.text.isNotBlank() -> item.text
                else -> "(no body)"
            }
            val titlePart = if (item.title.isNotBlank()) " — ${item.title}" else ""
            "${item.appName}$titlePart: $bodyPart"
        }

        return ToolExecutionResult(
            responseText = "Recent notifications (${items.size}): $summary",
            chatNotice = "${items.size} notification(s)"
        )
    }

    private fun executeRemember(args: JsonObject): ToolExecutionResult {
        if (isMemoryPaused()) {
            return ToolExecutionResult(
                responseText = "Memory is currently paused by the user. Resume Memory in Settings -> Memories to save new facts.",
                chatNotice = "memory paused",
                isError = true
            )
        }
        val fact = args["fact"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val category = args["category"]?.jsonPrimitive?.contentOrNull?.trim()
        if (fact.isEmpty()) {
            return ToolExecutionResult(
                responseText = "remember failed: empty fact",
                chatNotice = "Nothing to remember",
                isError = true
            )
        }
        val outcome = memoryStore.add(fact, category, isManual = false)
        if (outcome.blockedManualOverwrite) {
            return ToolExecutionResult(
                responseText = "A manually saved memory already exists for this fact ([${outcome.entry?.category}]: ${outcome.entry?.text}) and cannot be overwritten automatically.",
                chatNotice = "manual memory protected",
                isError = false
            )
        }
        if (outcome.limitReached) {
            return ToolExecutionResult(
                responseText = "Memory limit reached (${MemoryStore.MAX_MEMORIES} / ${MemoryStore.MAX_MEMORIES}). Ask the user to delete an existing memory in Smart Memories first.",
                chatNotice = "memory limit full (${MemoryStore.MAX_MEMORIES}/${MemoryStore.MAX_MEMORIES})",
                isError = true
            )
        }
        val savedEntry = outcome.entry
            ?: return ToolExecutionResult(
                responseText = "remember failed: unable to save memory",
                chatNotice = "save failed",
                isError = true
            )
        onMemoriesChanged()
        return if (outcome.wasDuplicateUpdated) {
            ToolExecutionResult(
                responseText = "updated existing memory [${savedEntry.category}]: ${savedEntry.text}",
                chatNotice = "updated [${savedEntry.category}]"
            )
        } else {
            ToolExecutionResult(
                responseText = "remembered [${savedEntry.category}]: ${savedEntry.text}",
                chatNotice = "saved [${savedEntry.category}]"
            )
        }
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
        val removed = memoryStore.remove(about, includeManual = false)
        if (removed.isNotEmpty()) {
            onMemoriesChanged()
            return ToolExecutionResult(
                responseText = "forgot ${removed.size} memory entry(s) matching '$about'",
                chatNotice = "forgot ${removed.size} item(s)"
            )
        }
        val manualProtected = memoryStore.findMatching(about).filter { it.isManual }
        return if (manualProtected.isNotEmpty()) {
            ToolExecutionResult(
                responseText = "Found ${manualProtected.size} manually saved memory entry(s) matching '$about'. Manually saved memories are protected and can only be deleted by the user in Smart Memories.",
                chatNotice = "manual memory protected"
            )
        } else {
            ToolExecutionResult(
                responseText = "no saved memory matched '$about'",
                chatNotice = "no match for $about"
            )
        }
    }

    private fun executeSearchPastSessions(args: JsonObject): ToolExecutionResult {
        if (!isCrossSessionRecallEnabled()) {
            return ToolExecutionResult(
                responseText = "Cross-Session Recall is currently turned OFF by the user in Smart Memories settings.",
                chatNotice = "Cross-Session Recall is OFF"
            )
        }
        val query = args["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val limit = args["limit"]?.jsonPrimitive?.intOrNull?.coerceIn(1, 12) ?: 5

        // Primary: Per-account encrypted SessionMemoryStore v2 (redacted, supports summaries/facts/transcripts)
        val encryptedResult = runCatching {
            val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
            val accountKey = com.venomai.free.data.memory.SessionMemoryStore.resolveAccountKey(uid)
            val store = com.venomai.free.data.memory.SessionMemoryStore.getInstance(context)
            val hits = store.searchPastSessions(accountKey = accountKey, query = query, maxMatches = limit)
            if (hits.isNotEmpty()) {
                com.venomai.free.data.memory.SessionMemoryPolicy.formatSearchHitsForTool(query, hits)
            } else {
                ""
            }
        }.getOrDefault("")

        if (encryptedResult.isNotBlank()) {
            return ToolExecutionResult(
                responseText = encryptedResult,
                chatNotice = if (query.isBlank() || query.equals("recent", ignoreCase = true)) {
                    "Checked recent past sessions"
                } else {
                    "Searched past sessions for '$query'"
                }
            )
        }

        // Legacy fallback for pre-v2 chat history continuity
        val store = chatSessionStore ?: return ToolExecutionResult(
            responseText = if (query.isBlank()) {
                "No saved sessions found for this account yet."
            } else {
                "No saved session matched '${com.venomai.free.data.memory.SessionSecretRedactor.redact(query)}'."
            },
            chatNotice = "No matching past sessions"
        )
        val result = store.searchPastSessions(query = query, maxMatches = limit)
        return ToolExecutionResult(
            responseText = result,
            chatNotice = if (query.isBlank() || query.equals("recent", ignoreCase = true)) {
                "Checked recent past sessions"
            } else {
                "Searched past sessions for '$query'"
            }
        )
    }

    private fun executeListMemories(args: JsonObject = JsonObject(emptyMap())): ToolExecutionResult {
        val category = args["category"]?.jsonPrimitive?.contentOrNull?.trim()
        val all = memoryStore.all(category)
        return if (all.isEmpty()) {
            val label = if (category.isNullOrBlank()) "no memories saved yet" else "no memories saved in category '$category'"
            ToolExecutionResult(responseText = label, chatNotice = "0 memories")
        } else {
            val summary = all.joinToString("; ") { "[${it.category}] ${it.text}" }
            ToolExecutionResult(
                responseText = "saved memories (${all.size}): $summary",
                chatNotice = "${all.size} memories"
            )
        }
    }

    private suspend fun executeSetTorch(args: JsonObject): ToolExecutionResult {
        val turnOn = args["on"]?.jsonPrimitive?.booleanOrNull
            ?: args["enabled"]?.jsonPrimitive?.booleanOrNull
            ?: args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase()?.let { act ->
                when {
                    act in setOf("off", "false", "0", "disable", "band", "stop") -> false
                    act in setOf("on", "true", "1", "enable", "chalu", "start") -> true
                    else -> null
                }
            }
            ?: true
        // Belt-and-suspenders guard: never fire flashlight before a pending delayed multi-step wait expires
        val waitedMs = com.venomai.free.automation.TimedActionSchedulerEngine.pendingDelayGuard.awaitIfPending(
            toolName = "set_torch"
        )
        if (waitedMs > 0L) {
            runCatching { android.util.Log.i("VenomTorch", "Delayed set_torch($turnOn) waited ${waitedMs}ms before hardware call") }
        } else {
            // Natural speak-first sync: let the model's unscripted lead-in begin before toggling hardware
            com.venomai.free.data.live.LiveSpeechPlaybackSync.awaitSpeechFinished()
        }
        return try {
            val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            com.venomai.free.brain.DeviceHomeAwarenessEngine.ensureTorchTrackerRegistered(appContext)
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
                val confirmedDeferred = kotlinx.coroutines.CompletableDeferred<Boolean>()
                val torchCallback = object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        if (cameraId == rearFlashCameraId && enabled == turnOn) {
                            confirmedDeferred.complete(enabled)
                        }
                    }
                }
                val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
                val startMonoMs = System.nanoTime() / 1_000_000L
                cameraManager.registerTorchCallback(torchCallback, mainHandler)
                val confirmedState = try {
                    cameraManager.setTorchMode(rearFlashCameraId, turnOn)
                    withTimeoutOrNull(1_200L) { confirmedDeferred.await() }
                } finally {
                    runCatching { cameraManager.unregisterTorchCallback(torchCallback) }
                }
                val confirmElapsedMs = (System.nanoTime() / 1_000_000L) - startMonoMs
                val liveState = confirmedState ?: com.venomai.free.brain.DeviceHomeAwarenessEngine.isTorchCurrentlyOn()
                runCatching {
                    android.util.Log.i(
                        "VenomTorch",
                        "setTorch(requested=$turnOn) callbackConfirmed=$confirmedState liveState=$liveState confirmElapsedMs=$confirmElapsedMs"
                    )
                }
                val label = if (turnOn) "torch on" else "torch off"
                when {
                    confirmedState == turnOn -> ToolExecutionResult("$label (hardware confirmed)", label)
                    liveState == turnOn -> ToolExecutionResult("$label (confirmed)", label)
                    liveState != null && liveState != turnOn -> ToolExecutionResult(
                        responseText = "torch failed: hardware state remained ${if (liveState) "ON" else "OFF"}",
                        chatNotice = "torch state mismatch",
                        isError = true
                    )
                    else -> ToolExecutionResult(label, label)
                }
            }
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: "camera flash busy"
            ToolExecutionResult(responseText = "torch failed: $reason", chatNotice = reason, isError = true)
        }
    }

    private fun executeGetTime(): ToolExecutionResult {
        val zone = java.time.ZoneId.systemDefault()
        val now = java.time.ZonedDateTime.now(zone)
        val hour24 = now.hour
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        val minute = now.minute
        val amPm = if (hour24 < 12) "AM" else "PM"
        val period = when (hour24) {
            in 0..4 -> "early morning (subah)"
            in 5..11 -> "morning (subah)"
            in 12..16 -> "afternoon (dopahar)"
            in 17..20 -> "evening (shaam)"
            else -> "night (raat)"
        }
        val time12 = now.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
        val time24 = now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH))
        val dateStr = now.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH))
        val tzShort = now.format(java.time.format.DateTimeFormatter.ofPattern("z", Locale.ENGLISH))
        val notice = "$time12 • $dateStr"
        return ToolExecutionResult(
            responseText = "EXACT DEVICE CLOCK RIGHT NOW: $time12 (hour=$hour12, minute=$minute, $amPm, 24h=$time24, $period) | DATE: $dateStr | TIMEZONE: $tzShort (${zone.id}). MUST speak $hour12:$minute $amPm verbatim — NEVER guess, shift timezone, or reuse an old time.",
            chatNotice = notice
        )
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

    private fun executeGetDeviceInfo(): ToolExecutionResult {
        return runCatching {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val memInfo = android.app.ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
            val availRamGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
            val usedRamGb = (totalRamGb - availRamGb).coerceAtLeast(0.0)

            val batIntent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tempTenths = batIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            val tempC = if (tempTenths > 0) String.format(java.util.Locale.US, "%.1f°C", tempTenths / 10.0) else "N/A"
            val healthCode = batIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
                ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
            val healthLabel = when (healthCode) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
                BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
                BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
                else -> "Unknown"
            }

            val dm = appContext.resources.displayMetrics
            val uptimeMins = android.os.SystemClock.elapsedRealtime() / 60_000L
            val upHours = uptimeMins / 60L
            val upRemMins = uptimeMins % 60L

            val brandModel = "${android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${android.os.Build.MODEL}".trim()
            val ramStr = String.format(java.util.Locale.US, "%.2f/%.2f GB free (%.2f GB used%s)", availRamGb, totalRamGb, usedRamGb, if (memInfo.lowMemory) ", LOW RAM" else "")
            val msg = "Device: $brandModel | Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}) | RAM: $ramStr | Battery Temp: $tempC ($healthLabel) | Screen: ${dm.widthPixels}x${dm.heightPixels} (${dm.densityDpi} dpi) | Uptime: ${upHours}h ${upRemMins}m"
            ToolExecutionResult(responseText = msg, chatNotice = "$brandModel • RAM ${String.format(java.util.Locale.US, "%.1f", availRamGb)}GB free")
        }.getOrElse { e ->
            ToolExecutionResult(
                responseText = "Unable to read device info: ${e.localizedMessage ?: "unknown error"}",
                chatNotice = "Device info error",
                isError = true
            )
        }
    }

    private fun executeGetStorageInfo(args: JsonObject = JsonObject(emptyMap())): ToolExecutionResult {
        return runCatching {
            val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
            val runDeep = action in setOf("analyze", "analysis", "breakdown", "scan", "full", "deep")
            if (runDeep) {
                val report = DeviceDiagnosticsAnalyzer.analyzeDeviceStorage(appContext)
                val msg = DeviceDiagnosticsAnalyzer.formatStorageReportText(report)
                val notice = "${DeviceDiagnosticsAnalyzer.formatBytesHuman(report.freeBytes)} free (${report.usedPct}% used)"
                return@runCatching ToolExecutionResult(responseText = msg, chatNotice = notice)
            }
            val dataDir = android.os.Environment.getDataDirectory()
            val stat = android.os.StatFs(dataDir.path)
            val totalBytes = stat.totalBytes.coerceAtLeast(1L)
            val availBytes = stat.availableBytes.coerceAtLeast(0L)
            val usedBytes = (totalBytes - availBytes).coerceAtLeast(0L)
            val freePct = ((availBytes * 100.0) / totalBytes).toInt().coerceIn(0, 100)
            val usedPct = (100 - freePct).coerceIn(0, 100)
            val lowFlag = if (freePct < 10 || (availBytes / (1024.0 * 1024.0 * 1024.0)) < 2.0) " [LOW STORAGE WARNING]" else ""
            val cacheBytes = runCatching { appContext.cacheDir.walkTopDown().maxDepth(3).filter { it.isFile }.take(300).sumOf { it.length() } }.getOrDefault(0L)

            val msg = "Internal Storage: ${DeviceDiagnosticsAnalyzer.formatBytesHuman(availBytes)} free of ${DeviceDiagnosticsAnalyzer.formatBytesHuman(totalBytes)} " +
                "(${DeviceDiagnosticsAnalyzer.formatBytesHuman(usedBytes)} used, $usedPct% used / $freePct% free)$lowFlag | " +
                "Venom Cache: ${DeviceDiagnosticsAnalyzer.formatBytesHuman(cacheBytes)} (pass action='analyze' for full folder breakdown)"
            ToolExecutionResult(
                responseText = msg,
                chatNotice = "${DeviceDiagnosticsAnalyzer.formatBytesHuman(availBytes)} free ($freePct%)"
            )
        }.getOrElse { e ->
            ToolExecutionResult(
                responseText = "Unable to read storage info: ${e.localizedMessage ?: "unknown error"}",
                chatNotice = "Storage info error",
                isError = true
            )
        }
    }

    private fun executeGetNetworkInfo(): ToolExecutionResult {
        return runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                ?: return ToolExecutionResult("Connectivity service unavailable.", "Network unavailable", isError = true)
            val active = cm.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            if (active == null || caps == null) {
                return ToolExecutionResult("Device is currently OFFLINE (no active internet connection).", "Offline")
            }

            val validated = caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val unmetered = caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            val vpn = caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)
            val downKbps = caps.linkDownstreamBandwidthKbps
            val upKbps = caps.linkUpstreamBandwidthKbps

            var transportLabel = "Connected"
            var extraDetail = ""
            if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) {
                transportLabel = "Wi-Fi"
                val wm = appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                @Suppress("DEPRECATION")
                val info = wm?.connectionInfo
                if (info != null) {
                    val speedMbps = info.linkSpeed
                    val rssi = info.rssi
                    val sigQuality = when {
                        rssi >= -55 -> "Excellent"
                        rssi >= -70 -> "Good"
                        rssi >= -82 -> "Fair"
                        else -> "Weak"
                    }
                    extraDetail = "Link ${speedMbps} Mbps, Signal $sigQuality (${rssi} dBm)"
                }
            } else if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) {
                val tm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
                val hasPhonePerm = androidx.core.content.ContextCompat.checkSelfPermission(
                    appContext, android.Manifest.permission.READ_PHONE_STATE
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val netName = if (hasPhonePerm && tm != null) {
                    @Suppress("DEPRECATION")
                    when (tm.dataNetworkType) {
                        android.telephony.TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
                        android.telephony.TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
                        android.telephony.TelephonyManager.NETWORK_TYPE_HSPAP,
                        android.telephony.TelephonyManager.NETWORK_TYPE_HSPA,
                        android.telephony.TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
                        android.telephony.TelephonyManager.NETWORK_TYPE_EDGE,
                        android.telephony.TelephonyManager.NETWORK_TYPE_GPRS -> "2G"
                        else -> "Mobile Data"
                    }
                } else "Mobile Data"
                transportLabel = netName
                val op = tm?.networkOperatorName?.trim().orEmpty()
                if (op.isNotBlank()) extraDetail = "Carrier: $op"
            } else if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)) {
                transportLabel = "Ethernet"
            }

            val localIp = runCatching {
                java.net.NetworkInterface.getNetworkInterfaces()?.toList()
                    ?.flatMap { it.inetAddresses.toList() }
                    ?.firstOrNull { !it.isLoopbackAddress && it is java.net.Inet4Address }
                    ?.hostAddress.orEmpty()
            }.getOrDefault("")

            val parts = buildList {
                add("Network: $transportLabel (${if (validated) "Internet OK" else "Limited/No Internet"})")
                if (extraDetail.isNotBlank()) add(extraDetail)
                add(if (unmetered) "Unmetered" else "Metered")
                if (downKbps > 0) add("Est. cap ${downKbps / 1000} Mbps down / ${upKbps / 1000} Mbps up")
                if (localIp.isNotBlank()) add("IP: $localIp")
                if (vpn) add("VPN Active")
            }
            val msg = parts.joinToString(" | ")
            ToolExecutionResult(responseText = msg, chatNotice = "$transportLabel • ${if (validated) "Online" else "Limited"}")
        }.getOrElse { e ->
            ToolExecutionResult("Unable to read network info: ${e.localizedMessage ?: "unknown error"}", "Network info error", isError = true)
        }
    }

    private suspend fun executeSetScreenTimeout(args: JsonObject): ToolExecutionResult {
        val rawSeconds = args["seconds"]?.jsonPrimitive?.intOrNull
        val rawMinutes = args["minutes"]?.jsonPrimitive?.intOrNull
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()

        val currentMs = runCatching {
            Settings.System.getInt(appContext.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT)
        }.getOrDefault(60_000)

        if (action == "status" || action == "get" || (rawSeconds == null && rawMinutes == null)) {
            val sec = currentMs / 1000
            val label = if (sec >= 60 && sec % 60 == 0) "${sec / 60} min" else "$sec sec"
            return ToolExecutionResult("Current screen timeout is $label ($sec seconds).", "Timeout: $label")
        }

        if (!Settings.System.canWrite(appContext)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${appContext.packageName}"))
            launchIntentSafelyOnMain(intent)
            return ToolExecutionResult(
                "Modify System Settings permission is required to change screen timeout. Opened Settings — please allow it and try again.",
                "Write settings permission needed",
                isError = true
            )
        }

        val requestedSec = (rawSeconds ?: ((rawMinutes ?: 1) * 60)).coerceIn(15, 1800)
        val targetMs = requestedSec * 1000
        val ok = runCatching {
            Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, targetMs)
        }.getOrDefault(false)
        if (!ok) {
            return ToolExecutionResult("Device rejected screen timeout update.", "Timeout failed", isError = true)
        }
        val actualMs = runCatching {
            Settings.System.getInt(appContext.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT)
        }.getOrDefault(targetMs)
        val actualSec = actualMs / 1000
        val label = if (actualSec >= 60 && actualSec % 60 == 0) "${actualSec / 60} minute(s)" else "$actualSec seconds"
        return ToolExecutionResult("Screen timeout set to $label.", "Timeout: $label")
    }

    private fun executeSetStreamVolume(args: JsonObject): ToolExecutionResult {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolExecutionResult("Audio service unavailable.", "Audio error", isError = true)
        val streamRaw = args["stream"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val rawElem = args["percent"]?.jsonPrimitive
        val pctArg = rawElem?.doubleOrNull?.roundToInt()
            ?: rawElem?.intOrNull
            ?: rawElem?.contentOrNull?.trim()?.removeSuffix("%")?.toDoubleOrNull()?.roundToInt()

        val (streamType, streamLabel) = when (streamRaw) {
            "ring", "ringtone", "ringer" -> AudioManager.STREAM_RING to "Ringtone"
            "alarm", "alarms" -> AudioManager.STREAM_ALARM to "Alarm"
            "notification", "notifications", "notif" -> AudioManager.STREAM_NOTIFICATION to "Notification"
            "call", "voice", "voice_call" -> AudioManager.STREAM_VOICE_CALL to "Call"
            "media", "music", "" -> AudioManager.STREAM_MUSIC to "Media"
            else -> return ToolExecutionResult(
                "Unknown stream '$streamRaw'. Supported: media, ringtone, alarm, notification, call.",
                "Invalid stream",
                isError = true
            )
        }

        val maxVol = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        if (pctArg == null || pctArg < 0) {
            val cur = am.getStreamVolume(streamType)
            val curPct = ((cur * 100f) / maxVol).toInt().coerceIn(0, 100)
            return ToolExecutionResult("$streamLabel volume is currently $curPct% ($cur/$maxVol).", "$streamLabel: $curPct%")
        }

        val clampedPct = pctArg.coerceIn(0, 100)
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
        if ((streamType == AudioManager.STREAM_RING || streamType == AudioManager.STREAM_NOTIFICATION) &&
            nm != null && nm.currentInterruptionFilter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL &&
            !nm.isNotificationPolicyAccessGranted
        ) {
            return ToolExecutionResult(
                "Do Not Disturb is active; grant DND access to Venom AI before changing $streamLabel volume.",
                "DND blocks $streamLabel",
                isError = true
            )
        }

        val targetIndex = kotlin.math.round((clampedPct / 100f) * maxVol).toInt().coerceIn(0, maxVol)
        return runCatching {
            am.setStreamVolume(streamType, targetIndex, AudioManager.FLAG_SHOW_UI)
            val verified = am.getStreamVolume(streamType)
            val verifiedPct = ((verified * 100f) / maxVol).roundToInt().coerceIn(0, 100)
            ToolExecutionResult("$streamLabel volume set to $verifiedPct% ($verified/$maxVol).", "$streamLabel: $verifiedPct%")
        }.getOrElse { e ->
            ToolExecutionResult("Failed to set $streamLabel volume: ${e.localizedMessage ?: "restricted by OS"}", "Volume error", isError = true)
        }
    }

    private suspend fun launchSettingsSubScreen(intent: Intent, isFloatingPanel: Boolean = false): Result<Unit> {
        val prevPkg = VenomAccessibilityService.getCurrentForegroundPackage()
        val dispatched = withContext(Dispatchers.Main) {
            try {
                val flags = if (isFloatingPanel) {
                    Intent.FLAG_ACTIVITY_NEW_TASK
                } else {
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                intent.addFlags(flags)

                // 1. Prefer active AccessibilityService FIRST (BAL-exempt on Android 10-15 & synchronous error reporting)
                if (VenomAccessibilityService.isRunning()) {
                    if (VenomAccessibilityService.launchActivityFromBackground(intent)) {
                        return@withContext Result.success(Unit)
                    }
                    return@withContext Result.failure(IllegalStateException("Settings activity not exported or unavailable"))
                }

                // 2. Android 14+ PendingIntent with explicit BAL allow when Accessibility is not active
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val opts = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                    val pi = PendingIntent.getActivity(
                        appContext,
                        (System.currentTimeMillis() and 0x7FFF).toInt(),
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    pi.send(appContext, 0, null, null, null, null, opts.toBundle())
                    return@withContext Result.success(Unit)
                }

                // 3. Direct foreground startActivity
                appContext.startActivity(intent)
                Result.success(Unit)
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }
        if (dispatched.isFailure) return dispatched

        // 4. Real on-screen verification when AccessibilityService is active (prevents fake success claims!)
        if (VenomAccessibilityService.isRunning()) {
            kotlinx.coroutines.delay(500L)
            val afterPkg = VenomAccessibilityService.getCurrentForegroundPackage()
            val stayedInVenom = afterPkg == appContext.packageName && prevPkg == appContext.packageName
            if (stayedInVenom) {
                return Result.failure(IllegalStateException("Screen remained on Venom AI (OS did not open target settings screen)"))
            }
        }
        return Result.success(Unit)
    }

    private suspend fun executeOpenSystemSettingsPanel(args: JsonObject): ToolExecutionResult {
        val rawPanel = args["panel"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val panel = rawPanel
            .replace("settings", "")
            .replace("setting", "")
            .replace("panel", "")
            .replace("_", " ")
            .trim()
            .replace(" ", "_")
            .ifBlank { rawPanel }
        val isQPlus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        // Pair(Intent, isFloatingPanel)
        val candidates: List<Pair<Intent, Boolean>> = when (panel) {
            "wifi", "wi-fi", "wi_fi" -> buildList {
                add(Intent(Settings.ACTION_WIFI_SETTINGS) to false)
                if (isQPlus) add(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) to true)
                add(Intent(Settings.ACTION_WIRELESS_SETTINGS) to false)
            }
            "internet", "sim", "data", "mobile_data", "network" -> buildList {
                if (isQPlus) add(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) to true)
                add(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS) to false)
                add(Intent(Settings.ACTION_WIRELESS_SETTINGS) to false)
                add(Intent(Settings.ACTION_WIFI_SETTINGS) to false)
            }
            "volume", "sound", "audio" -> buildList {
                if (isQPlus) add(Intent(Settings.Panel.ACTION_VOLUME) to true)
                add(Intent(Settings.ACTION_SOUND_SETTINGS) to false)
            }
            "hotspot", "tethering", "portable_hotspot" -> listOf(
                Intent("android.settings.TETHER_SETTINGS") to false,
                Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings") to false,
                Intent().setClassName("com.android.settings", "com.android.settings.SubSettings")
                    .putExtra(":settings:show_fragment", "com.android.settings.TetherSettings") to false,
                Intent(Settings.ACTION_WIRELESS_SETTINGS) to false
            )
            "bluetooth", "bt" -> listOf(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS) to false
            )
            "battery", "power" -> listOf(
                Intent(Intent.ACTION_POWER_USAGE_SUMMARY) to false,
                Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS) to false
            )
            "display", "brightness", "screen" -> listOf(
                Intent(Settings.ACTION_DISPLAY_SETTINGS) to false
            )
            "accessibility" -> listOf(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS) to false
            )
            "location", "gps" -> listOf(
                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS) to false
            )
            "storage" -> listOf(
                Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) to false
            )
            "apps", "applications" -> listOf(
                Intent(Settings.ACTION_APPLICATION_SETTINGS) to false
            )
            "app_info" -> listOf(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${appContext.packageName}")) to false,
                Intent(Settings.ACTION_APPLICATION_SETTINGS) to false
            )
            "security", "privacy" -> listOf(
                Intent(Settings.ACTION_SECURITY_SETTINGS) to false
            )
            "notifications", "notification" -> listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName) to false
            )
            "all", "settings", "" -> listOf(
                Intent(Settings.ACTION_SETTINGS) to false
            )
            else -> return ToolExecutionResult(
                "Unknown panel '$rawPanel'. Supported: wifi, internet, hotspot, bluetooth, battery, display, sound, accessibility, location, storage, apps, app_info, security, notifications.",
                "Unknown panel",
                isError = true
            )
        }

        val label = panel.ifBlank { "settings" }
        var lastError: String? = null
        for ((candidate, isFloating) in candidates) {
            val res = launchSettingsSubScreen(candidate, isFloatingPanel = isFloating)
            if (res.isSuccess) {
                return ToolExecutionResult("Opened $label settings screen directly.", "Opened $label")
            }
            lastError = res.exceptionOrNull()?.localizedMessage
        }
        return ToolExecutionResult(
            "Unable to open $label settings on this device: ${lastError ?: "blocked by OS"}",
            "Panel unavailable",
            isError = true
        )
    }

    @Suppress("DEPRECATION")
    private fun executeAudioRoutingAndBtInfo(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty().ifBlank { "info" }
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolExecutionResult("Audio service unavailable.", "Audio unavailable", isError = true)

        // 1. Permission-free live audio device inspection via AudioManager (works on Android 8-15 without BLUETOOTH_CONNECT)
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        val btTypes = buildSet {
            add(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            add(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(android.media.AudioDeviceInfo.TYPE_BLE_HEADSET)
                add(android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER)
            }
        }
        val btOutputNames = outputs
            .filter { it.type in btTypes }
            .map { it.productName?.toString()?.trim().orEmpty().ifBlank { "Bluetooth Audio" } }
            .distinct()
        val hasWiredHeadset = outputs.any {
            it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET
        }

        // 2. Optional BluetoothManager enrichment (adapter state + battery % if BLUETOOTH_CONNECT is granted)
        val hasBtPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        val bm = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = bm?.adapter
        val btEnabled = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
        val enrichedBtSummaries = mutableListOf<String>()
        if (hasBtPerm && adapter != null && btEnabled) {
            val bonded = runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet())
            val batteryByName = mutableMapOf<String, Int>()
            val connectedBonded = mutableListOf<String>()
            for (dev in bonded) {
                val devName = runCatching { dev.name }.getOrNull().orEmpty().trim()
                if (devName.isBlank()) continue
                val bat = runCatching {
                    val m = dev.javaClass.getMethod("getBatteryLevel")
                    (m.invoke(dev) as? Int)?.takeIf { it in 0..100 }
                }.getOrNull()
                if (bat != null) batteryByName[devName] = bat
                val isConn = runCatching {
                    val m = dev.javaClass.getMethod("isConnected")
                    (m.invoke(dev) as? Boolean) == true
                }.getOrDefault(false)
                if (isConn) connectedBonded.add(devName)
            }
            val mergedNames = (btOutputNames + connectedBonded).distinct()
            for (name in mergedNames) {
                val bat = batteryByName[name]
                enrichedBtSummaries.add(if (bat != null) "$name (Battery: $bat%)" else name)
            }
        } else {
            enrichedBtSummaries.addAll(btOutputNames)
        }

        val btStatusSummary = when {
            enrichedBtSummaries.isNotEmpty() -> "Connected Bluetooth: ${enrichedBtSummaries.joinToString(", ")}"
            !btEnabled && adapter != null -> "Bluetooth is OFF (no Bluetooth device connected)"
            else -> "No Bluetooth audio device connected"
        }

        // 3. Handle audio route switch requests reliably
        if (action in setOf("speaker", "loudspeaker", "bluetooth", "bt", "earpiece", "phone")) {
            val switchOutcome: String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val available = runCatching { am.availableCommunicationDevices }.getOrDefault(emptyList())
                when (action) {
                    "speaker", "loudspeaker" -> {
                        val speakerDev = available.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                        val ok = speakerDev != null && runCatching { am.setCommunicationDevice(speakerDev) }.getOrDefault(false)
                        if (ok) {
                            "Audio output switched to Phone Speaker."
                        } else {
                            runCatching { am.clearCommunicationDevice() }
                            runCatching { am.isSpeakerphoneOn = true }
                            "Audio output set to Phone Speaker."
                        }
                    }
                    "bluetooth", "bt" -> {
                        val btDev = available.firstOrNull {
                            it.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        }
                        if (btDev != null) {
                            val ok = runCatching { am.setCommunicationDevice(btDev) }.getOrDefault(false)
                            if (ok) "Audio output switched to Bluetooth (${btDev.productName})."
                            else "Bluetooth device (${btDev.productName}) is connected, but Android kept the current route."
                        } else if (btOutputNames.isNotEmpty()) {
                            "Bluetooth media device (${btOutputNames.first()}) is connected via A2DP."
                        } else {
                            "Cannot switch to Bluetooth because no Bluetooth audio device is currently connected."
                        }
                    }
                    else -> {
                        val earDev = available.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                        val ok = earDev != null && runCatching { am.setCommunicationDevice(earDev) }.getOrDefault(false)
                        if (ok) "Audio output switched to Earpiece."
                        else {
                            runCatching { am.clearCommunicationDevice() }
                            runCatching { am.isSpeakerphoneOn = false }
                            "Audio output set to Earpiece."
                        }
                    }
                }
            } else {
                when (action) {
                    "speaker", "loudspeaker" -> {
                        runCatching { am.stopBluetoothSco(); am.isBluetoothScoOn = false; am.isSpeakerphoneOn = true }
                        "Audio output switched to Phone Speaker."
                    }
                    "bluetooth", "bt" -> {
                        if (btOutputNames.isEmpty()) {
                            "Cannot switch to Bluetooth because no Bluetooth audio device is currently connected."
                        } else {
                            runCatching { am.isSpeakerphoneOn = false; am.startBluetoothSco(); am.isBluetoothScoOn = true }
                            "Audio output switched to Bluetooth (${btOutputNames.first()})."
                        }
                    }
                    else -> {
                        runCatching { am.stopBluetoothSco(); am.isBluetoothScoOn = false; am.isSpeakerphoneOn = false }
                        "Audio output switched to Earpiece."
                    }
                }
            }
            return ToolExecutionResult(
                responseText = "$switchOutcome $btStatusSummary.",
                chatNotice = "Audio -> $action"
            )
        }

        // 4. Info-only mode
        val activeRoute = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            when (am.communicationDevice?.type) {
                android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker"
                android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
                android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
                android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth (${am.communicationDevice?.productName ?: btOutputNames.firstOrNull() ?: "Headset"})"
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> "Wired/USB Headset"
                else -> when {
                    btOutputNames.isNotEmpty() -> "Bluetooth (${btOutputNames.first()})"
                    hasWiredHeadset -> "Wired/USB Headset"
                    else -> "Phone Speaker"
                }
            }
        } else {
            when {
                am.isBluetoothScoOn || am.isBluetoothA2dpOn || btOutputNames.isNotEmpty() -> "Bluetooth (${btOutputNames.firstOrNull() ?: "Audio"})"
                hasWiredHeadset -> "Wired/USB Headset"
                am.isSpeakerphoneOn -> "Phone Speaker"
                else -> "Phone Speaker / Earpiece"
            }
        }
        val msg = "Active audio output: $activeRoute. $btStatusSummary."
        return ToolExecutionResult(
            responseText = msg,
            chatNotice = enrichedBtSummaries.firstOrNull() ?: activeRoute
        )
    }

    private fun executeSmartThermalCoolingGuard(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty().ifBlank { "status" }
        val (snap, fullReport) = DeviceDiagnosticsAnalyzer.readThermalDetails(appContext)
        val tempStr = if (snap.tempCelsius > 0f) String.format(Locale.ENGLISH, "%.1f°C", snap.tempCelsius) else "unavailable"
        val tips = com.venomai.free.automation.ThermalCoolingEngine.buildContextualTips(snap)

        return when (action) {
            "cool_now", "cool", "cooldown", "cool_down" -> {
                val summary = com.venomai.free.automation.ThermalCoolingEngine.executeRealCoolDown(
                    context = appContext,
                    pauseScreenVision = true,
                    stopIdleLinuxEngine = true
                )
                ToolExecutionResult(
                    responseText = "$fullReport | Actions Applied: $summary",
                    chatNotice = "Cooled ($tempStr)"
                )
            }
            "resume", "normal" -> {
                com.venomai.free.automation.ThermalCoolingEngine.resumeFromCoolDown(appContext)
                ToolExecutionResult(
                    responseText = "Thermal cool-down paused state cleared; Screen Vision resumed. Current phone temperature: $tempStr (${snap.thermalStatusLabel}, severity ${snap.severity.label}).",
                    chatNotice = "Thermal resumed ($tempStr)"
                )
            }
            "analyze", "analysis", "report", "details", "full" -> {
                ToolExecutionResult(
                    responseText = fullReport,
                    chatNotice = "$tempStr • ${snap.severity.label}"
                )
            }
            else -> {
                ToolExecutionResult(
                    responseText = fullReport,
                    chatNotice = "$tempStr • ${snap.thermalStatusLabel} • ${tips.substringBefore(';')}"
                )
            }
        }
    }

    private fun executeGetCalendarAgenda(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty().ifBlank { "read" }
        if (action == "create" || action == "add") {
            val title = args["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "Venom AI Event" }
            val startOffsetMin = (args["start_minutes_from_now"]?.jsonPrimitive?.intOrNull ?: 60).coerceIn(1, 30 * 24 * 60)
            val durationMin = (args["duration_minutes"]?.jsonPrimitive?.intOrNull ?: 30).coerceIn(5, 8 * 60)
            val startMs = System.currentTimeMillis() + startOffsetMin * 60_000L
            val resJson = Phase7ProductivityMediaTools.createCalendarEvent(
                context = appContext,
                title = title,
                description = "Scheduled by Venom AI",
                startMillis = startMs,
                durationMinutes = durationMin.toLong()
            )
            val status = resJson.optString("status")
            val msg = resJson.optString("message").ifBlank { "Calendar event processed." }
            return ToolExecutionResult(
                responseText = msg,
                chatNotice = if (status == "created") "Event saved: $title" else "Calendar: $title",
                isError = status == "error"
            )
        }
        val range = args["range"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty().ifBlank { "today" }
        val hasPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            return ToolExecutionResult(
                responseText = "Calendar permission (READ_CALENDAR) is not granted yet. Tell the user to open Settings -> Productivity & Daily Briefing and tap 'Grant Calendar Access' (or Permission Manager).",
                chatNotice = "Calendar permission needed",
                isError = true
            )
        }
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        val startMs: Long
        val endMs: Long
        when (range) {
            "tomorrow" -> {
                cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                startMs = cal.timeInMillis
                cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                endMs = cal.timeInMillis - 1L
            }
            "week", "7days", "upcoming" -> {
                startMs = cal.timeInMillis
                cal.add(java.util.Calendar.DAY_OF_YEAR, 7)
                endMs = cal.timeInMillis - 1L
            }
            else -> {
                startMs = cal.timeInMillis
                cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                endMs = cal.timeInMillis - 1L
            }
        }
        val events = mutableListOf<String>()
        val timeFmt = SimpleDateFormat("EEE d MMM, h:mm a", Locale.ENGLISH)
        runCatching {
            val builder = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon()
            android.content.ContentUris.appendId(builder, startMs)
            android.content.ContentUris.appendId(builder, endMs)
            val projection = arrayOf(
                android.provider.CalendarContract.Instances.TITLE,
                android.provider.CalendarContract.Instances.BEGIN,
                android.provider.CalendarContract.Instances.ALL_DAY,
                android.provider.CalendarContract.Instances.EVENT_LOCATION
            )
            appContext.contentResolver.query(
                builder.build(),
                projection,
                null,
                null,
                "${android.provider.CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext() && events.size < 15) {
                    val title = cursor.getString(0)?.trim().orEmpty().ifBlank { "Untitled Event" }
                    val begin = cursor.getLong(1)
                    val allDay = cursor.getInt(2) == 1
                    val loc = cursor.getString(3)?.trim().orEmpty()
                    val whenTxt = if (allDay) "All-day" else timeFmt.format(Date(begin))
                    val locTxt = if (loc.isNotBlank()) " @ $loc" else ""
                    events += "$title ($whenTxt$locTxt)"
                }
            }
        }.onFailure { e ->
            return ToolExecutionResult(
                responseText = "Failed to read calendar: ${e.localizedMessage ?: "query error"}",
                chatNotice = "Calendar error",
                isError = true
            )
        }
        if (events.isEmpty()) {
            // Fallback query directly on CalendarContract.Events for OEM phones where Instances table lags
            runCatching {
                val evProj = arrayOf(
                    android.provider.CalendarContract.Events.TITLE,
                    android.provider.CalendarContract.Events.DTSTART,
                    android.provider.CalendarContract.Events.ALL_DAY,
                    android.provider.CalendarContract.Events.EVENT_LOCATION
                )
                val sel = "${android.provider.CalendarContract.Events.DTSTART} >= ? AND ${android.provider.CalendarContract.Events.DTSTART} <= ? AND ${android.provider.CalendarContract.Events.DELETED} != 1"
                appContext.contentResolver.query(
                    android.provider.CalendarContract.Events.CONTENT_URI,
                    evProj,
                    sel,
                    arrayOf(startMs.toString(), endMs.toString()),
                    "${android.provider.CalendarContract.Events.DTSTART} ASC"
                )?.use { cursor ->
                    while (cursor.moveToNext() && events.size < 15) {
                        val title = cursor.getString(0)?.trim().orEmpty().ifBlank { "Untitled Event" }
                        val begin = cursor.getLong(1)
                        val allDay = cursor.getInt(2) == 1
                        val loc = cursor.getString(3)?.trim().orEmpty()
                        val whenTxt = if (allDay) "All-day" else timeFmt.format(Date(begin))
                        val locTxt = if (loc.isNotBlank()) " @ $loc" else ""
                        events += "$title ($whenTxt$locTxt)"
                    }
                }
            }
        }
        return if (events.isEmpty()) {
            ToolExecutionResult("No calendar events scheduled for $range.", "No events ($range)")
        } else {
            ToolExecutionResult(
                responseText = "Calendar agenda for $range (${events.size} events): ${events.joinToString(" | ")}",
                chatNotice = "${events.size} events ($range)"
            )
        }
    }

    private fun executeMorningDailyBriefing(): ToolExecutionResult {
        val parts = mutableListOf<String>()
        val timeRes = executeGetTime()
        parts += timeRes.chatNotice
        if (com.venomai.free.automation.ProductivityToolsEngine.briefingIncludeBatteryThermal) {
            val batRes = executeGetBattery()
            val thermal = com.venomai.free.automation.ThermalCoolingEngine.readSnapshot(appContext)
            val tempTxt = if (thermal.tempCelsius > 0f) String.format(Locale.ENGLISH, "%.1f°C", thermal.tempCelsius) else "N/A"
            parts += "Battery: ${batRes.chatNotice} | Temp: $tempTxt (${thermal.thermalStatusLabel})"
        }
        if (com.venomai.free.automation.ProductivityToolsEngine.briefingIncludeNetwork) {
            val netRes = executeGetNetworkInfo()
            parts += "Network: ${netRes.chatNotice}"
        }
        if (com.venomai.free.automation.ProductivityToolsEngine.briefingIncludeCalendar) {
            val calRes = executeGetCalendarAgenda(
                kotlinx.serialization.json.buildJsonObject {
                    put("range", kotlinx.serialization.json.JsonPrimitive("today"))
                }
            )
            parts += if (!calRes.isError) calRes.responseText else "Calendar: permission not granted"
        }
        val activeRem = com.venomai.free.automation.ProductivityToolsEngine.reminders.value.size
        if (activeRem > 0) parts += "Active voice reminders: $activeRem"
        return ToolExecutionResult(
            responseText = "MORNING DAILY BRIEFING DATA -> ${parts.joinToString(" || ")}. Deliver this warmly in 3-4 concise Hinglish sentences.",
            chatNotice = "Morning Briefing Ready"
        )
    }

    private fun executeFocusPomodoroCoach(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty().ifBlank { "start" }
        val focusMin = args["focus_minutes"]?.jsonPrimitive?.intOrNull
            ?: com.venomai.free.automation.ProductivityToolsEngine.defaultFocusMinutes
        val breakMin = args["break_minutes"]?.jsonPrimitive?.intOrNull
            ?: com.venomai.free.automation.ProductivityToolsEngine.defaultBreakMinutes
        val task = args["task"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        return when (action) {
            "start" -> {
                val st = com.venomai.free.automation.ProductivityToolsEngine.startPomodoro(focusMin, breakMin, task)
                val floatingShown = com.venomai.free.automation.FloatingPomodoroOverlay.show(appContext)
                val taskTxt = if (st.taskLabel.isNotBlank()) " for '${st.taskLabel}'" else ""
                val uiNote = if (floatingShown) {
                    " Draggable floating timer pill is now visible on screen."
                } else {
                    " Grant 'Display over other apps' permission for the floating pill (showing persistent notification countdown fallback)."
                }
                ToolExecutionResult(
                    responseText = "Pomodoro Focus session started: ${st.focusMinutes} minutes focus + ${st.breakMinutes} minutes break$taskTxt.$uiNote I will announce automatically in Gemini Live voice when focus ends.",
                    chatNotice = if (floatingShown) "Pomodoro ${st.focusMinutes}m (floating)" else "Pomodoro ${st.focusMinutes}m (notification)"
                )
            }
            "pause" -> {
                val current = com.venomai.free.automation.ProductivityToolsEngine.pomodoroState.value
                if (current.phase == "IDLE" || current.phase == "DONE" || (!current.isRunning && !current.isPaused)) {
                    return ToolExecutionResult(
                        responseText = "No active focus timer to pause.",
                        chatNotice = "No active timer",
                        isError = true
                    )
                }
                if (current.isPaused) {
                    val rem = com.venomai.free.automation.ProductivityToolsEngine.formatCountdown(current.remainingSeconds)
                    return ToolExecutionResult(
                        responseText = "Focus timer is already paused at $rem (${current.phase}).",
                        chatNotice = "Already paused ($rem)"
                    )
                }
                val st = com.venomai.free.automation.ProductivityToolsEngine.pausePomodoro()
                com.venomai.free.automation.FloatingPomodoroOverlay.syncWithState(appContext)
                ToolExecutionResult(
                    responseText = "Pomodoro paused at ${com.venomai.free.automation.ProductivityToolsEngine.formatCountdown(st.remainingSeconds)} (${st.phase}).",
                    chatNotice = "Pomodoro paused"
                )
            }
            "resume" -> {
                val current = com.venomai.free.automation.ProductivityToolsEngine.pomodoroState.value
                if (current.phase == "IDLE" || current.phase == "DONE" || (!current.isPaused && !current.isRunning)) {
                    return ToolExecutionResult(
                        responseText = "No active focus timer to resume.",
                        chatNotice = "No active timer",
                        isError = true
                    )
                }
                if (current.isRunning) {
                    val rem = com.venomai.free.automation.ProductivityToolsEngine.formatCountdown(current.remainingSeconds)
                    return ToolExecutionResult(
                        responseText = "Focus timer is already running ($rem left).",
                        chatNotice = "Already running ($rem)"
                    )
                }
                val st = com.venomai.free.automation.ProductivityToolsEngine.resumePomodoro()
                com.venomai.free.automation.FloatingPomodoroOverlay.show(appContext)
                ToolExecutionResult(
                    responseText = "Pomodoro resumed (${st.phase}, ${com.venomai.free.automation.ProductivityToolsEngine.formatCountdown(st.remainingSeconds)} left).",
                    chatNotice = "Pomodoro resumed"
                )
            }
            "stop", "cancel" -> {
                com.venomai.free.automation.ProductivityToolsEngine.stopPomodoro()
                com.venomai.free.automation.FloatingPomodoroOverlay.dismiss(appContext)
                ToolExecutionResult("Pomodoro timer stopped and closed.", "Pomodoro stopped")
            }
            else -> {
                val st = com.venomai.free.automation.ProductivityToolsEngine.pomodoroState.value
                val rem = com.venomai.free.automation.ProductivityToolsEngine.formatCountdown(st.remainingSeconds)
                ToolExecutionResult(
                    responseText = "Pomodoro status: ${st.phase} | Running: ${st.isRunning} | Remaining: $rem | Completed sessions today: ${st.completedSessions}.",
                    chatNotice = "${st.phase} ($rem)"
                )
            }
        }
    }

    private fun executeSaveSummaryDoc(args: JsonObject): ToolExecutionResult {
        val title = args["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "Venom_AI_Summary" }
        val content = args["content"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val format = args["format"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "md" }
        if (content.isBlank()) {
            return ToolExecutionResult("Summary content cannot be empty.", "Empty summary", isError = true)
        }
        val saved = com.venomai.free.automation.ProductivityToolsEngine.saveSummaryDocument(
            context = appContext,
            title = title,
            content = content,
            format = format
        )
        return saved.fold(
            onSuccess = { doc ->
                ToolExecutionResult(
                    responseText = "Saved summary document '${doc.title}' to ${doc.filePath}.",
                    chatNotice = "Saved: ${doc.title}"
                )
            },
            onFailure = { e ->
                ToolExecutionResult(
                    responseText = "Failed to save summary file: ${e.localizedMessage ?: "storage error"}",
                    chatNotice = "Save failed",
                    isError = true
                )
            }
        )
    }

    private fun executeSmartVoiceScheduledReminder(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty().ifBlank { "schedule" }
        if (action == "list") {
            val list = com.venomai.free.automation.ProductivityToolsEngine.reminders.value
            if (list.isEmpty()) return ToolExecutionResult("No active scheduled voice reminders.", "No reminders")
            val fmt = SimpleDateFormat("h:mm a", Locale.ENGLISH)
            val txt = list.joinToString(" | ") { "[${it.id}] ${it.message} at ${fmt.format(Date(it.triggerAtMs))}" }
            return ToolExecutionResult("Active voice reminders (${list.size}): $txt", "${list.size} reminders")
        }
        if (action == "cancel") {
            val id = args["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val ok = if (id.isNotBlank()) com.venomai.free.automation.ProductivityToolsEngine.cancelReminder(id) else false
            return if (ok) ToolExecutionResult("Cancelled voice reminder $id.", "Reminder cancelled")
            else ToolExecutionResult("Reminder ID '$id' not found.", "Not found", isError = true)
        }
        val message = args["message"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (message.isBlank()) {
            return ToolExecutionResult("Missing reminder message.", "Missing message", isError = true)
        }
        val delaySec = args["delay_seconds"]?.jsonPrimitive?.intOrNull?.toLong()
            ?: (args["delay_minutes"]?.jsonPrimitive?.intOrNull?.toLong()?.times(60L))
            ?: 60L
        val item = com.venomai.free.automation.ProductivityToolsEngine.scheduleVoiceReminder(message, delaySec)
        val fmt = SimpleDateFormat("h:mm:ss a", Locale.ENGLISH)
        return ToolExecutionResult(
            responseText = "Scheduled Gemini Live voice reminder [${item.id}] for '${item.message}' at ${fmt.format(Date(item.triggerAtMs))}.",
            chatNotice = "Reminder @ ${fmt.format(Date(item.triggerAtMs))}"
        )
    }

    private suspend fun executePlayStoreInstall(appName: String): ToolExecutionResult {
        com.venomai.free.automation.AppInstallMonitorEngine.watchForInstall(appName)
        val encoded = URLEncoder.encode(appName, "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$encoded&c=apps")).apply {
            setPackage("com.android.vending")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val autoTapOn = com.venomai.free.automation.AppInstallMonitorEngine.playStoreAutoTapEnabled
        val deferred = if (autoTapOn) VenomAccessibilityService.armPlayStoreAutoInstall(appName, 18_000L) else null
        val launched = launchIntentSafelyOnMain(intent)
        if (!launched.isSuccess) {
            return ToolExecutionResult(
                responseText = "Failed to open Google Play Store for '$appName'.",
                chatNotice = "Play Store failed",
                isError = true
            )
        }
        if (deferred == null) {
            return ToolExecutionResult(
                responseText = "Opened Google Play Store for '$appName'. Play Store Auto-Tap Install is turned OFF in Settings — please tap Install manually; I will announce via Gemini Live once installed.",
                chatNotice = "Opened Play Store ($appName)"
            )
        }
        val outcome = withTimeoutOrNull(18_500L) { deferred.await() }
            ?: VenomAccessibilityService.PlayStoreInstallResult.BUTTON_NOT_FOUND_TIMEOUT
        return when (outcome) {
            VenomAccessibilityService.PlayStoreInstallResult.INSTALL_STARTED -> ToolExecutionResult(
                responseText = "INSTALL_STARTED: Opened Play Store and tapped Install for '$appName'. Live install monitor is active — I will announce automatically the moment '$appName' finishes installing!",
                chatNotice = "Installing $appName..."
            )
            VenomAccessibilityService.PlayStoreInstallResult.ALREADY_INSTALLED -> ToolExecutionResult(
                responseText = "ALREADY_INSTALLED: '$appName' is already installed on this phone. Ask if the user wants to open it.",
                chatNotice = "$appName already installed"
            )
            VenomAccessibilityService.PlayStoreInstallResult.SERVICE_NOT_RUNNING -> ToolExecutionResult(
                responseText = "Opened Play Store search for '$appName', but Accessibility Service is not running so please tap Install manually. I will still announce once installed.",
                chatNotice = "Tap Install in Play Store"
            )
            VenomAccessibilityService.PlayStoreInstallResult.BUTTON_NOT_FOUND_TIMEOUT -> ToolExecutionResult(
                responseText = "Opened Play Store search for '$appName', but could not auto-tap Install. Please tap Install manually — live monitor is active and will announce once installed.",
                chatNotice = "Opened Play Store ($appName)"
            )
        }
    }

    private suspend fun executeAppUninstall(appName: String, confirmed: Boolean): ToolExecutionResult {
        val pm = appContext.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }
        val match = resolveList.firstOrNull { info ->
            val lbl = info.loadLabel(pm).toString().trim()
            lbl.equals(appName, ignoreCase = true) || lbl.contains(appName, ignoreCase = true)
        } ?: return ToolExecutionResult(
            responseText = "App '$appName' is not installed on this phone.",
            chatNotice = "Not installed",
            isError = true
        )
        val pkg = match.activityInfo.packageName
        val label = match.loadLabel(pm).toString().trim()
        if (!confirmed) {
            return ToolExecutionResult(
                responseText = "CONFIRMATION_REQUIRED: Ask the user to confirm before uninstalling '$label' ($pkg). Once user confirms, call open_app with name='uninstall:$label' and confirm=true.",
                chatNotice = "Confirm uninstall $label?"
            )
        }
        com.venomai.free.automation.AppInstallMonitorEngine.watchForUninstall(pkg, label)
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val deferred = VenomAccessibilityService.armUninstallAutoConfirm(10_000L)
        val launched = launchIntentSafelyOnMain(intent)
        if (!launched.isSuccess) {
            return ToolExecutionResult("Could not open uninstall dialog for '$label'.", "Uninstall failed", isError = true)
        }
        val ok = withTimeoutOrNull(10_500L) { deferred.await() } == true
        return if (ok) {
            ToolExecutionResult(
                responseText = "UNINSTALL_CONFIRMED: Confirmed uninstall for '$label'. Android is removing it now.",
                chatNotice = "Uninstalling $label"
            )
        } else {
            ToolExecutionResult(
                responseText = "Opened Android uninstall prompt for '$label'. Please tap OK/Uninstall on screen if not auto-confirmed.",
                chatNotice = "Confirm uninstall ($label)"
            )
        }
    }

    private suspend fun executeOpenApp(args: JsonObject): ToolExecutionResult {
        val rawAction = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val rawName = args["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val confirmed = args["confirm"]?.jsonPrimitive?.booleanOrNull == true

        // Support Play Store auto-install via open_app(name="install:Instagram") or action="install"
        if (rawAction == "install" || rawAction == "download" ||
            rawName.startsWith("install:", ignoreCase = true) || rawName.startsWith("download:", ignoreCase = true)
        ) {
            val appName = rawName.substringAfter(":", rawName).trim()
            if (appName.isBlank()) {
                return ToolExecutionResult("Missing app name to install from Play Store.", "empty app name", isError = true)
            }
            return executePlayStoreInstall(appName)
        }

        // Support confirmed uninstall via open_app(name="uninstall:Instagram", confirm=true) or action="uninstall"
        if (rawAction == "uninstall" || rawName.startsWith("uninstall:", ignoreCase = true)) {
            val appName = rawName.substringAfter(":", rawName).trim()
            if (appName.isBlank()) {
                return ToolExecutionResult("Missing app name to uninstall.", "empty app name", isError = true)
            }
            return executeAppUninstall(appName, confirmed)
        }

        // If model called open_app with a specific Settings sub-screen (e.g. "Wi-Fi settings", "Hotspot settings"),
        // route directly to executeOpenSystemSettingsPanel instead of launching the generic Settings root app!
        val lowApp = rawName.lowercase()
        val mappedPanel = when {
            lowApp.contains("wi-fi") || lowApp.contains("wifi") -> "wifi"
            lowApp.contains("hotspot") || lowApp.contains("tether") -> "hotspot"
            lowApp.contains("bluetooth") -> "bluetooth"
            lowApp.contains("battery") && lowApp.contains("setting") -> "battery"
            lowApp.contains("display") && lowApp.contains("setting") -> "display"
            lowApp.contains("sound") && lowApp.contains("setting") -> "sound"
            lowApp.contains("accessibility") -> "accessibility"
            lowApp.contains("mobile data") || lowApp.contains("internet setting") -> "internet"
            else -> null
        }
        if (mappedPanel != null) {
            return executeOpenSystemSettingsPanel(
                kotlinx.serialization.json.buildJsonObject {
                    put("panel", kotlinx.serialization.json.JsonPrimitive(mappedPanel))
                }
            )
        }

        val query = rawName
        if (query.isEmpty()) {
            return ToolExecutionResult(
                responseText = "app not found: empty app name",
                chatNotice = "empty app name",
                isError = true
            )
        }

        val pm = appContext.packageManager
        val normalizedQuery = query.lowercase(Locale.ENGLISH)

        // 1. Query all launcher activities (API 33+ compatible)
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        val apps = resolveList
            .map { info ->
                Triple(
                    info.loadLabel(pm).toString().trim(),
                    info.activityInfo.packageName,
                    info.activityInfo.name
                )
            }
            .distinctBy { it.second }

        val scored = apps.map { (label, pkg, actName) ->
            val normLabel = label.lowercase(Locale.ENGLISH)
            val normPkg = pkg.lowercase(Locale.ENGLISH)
            val score = when {
                normLabel == normalizedQuery -> 1000
                normLabel.startsWith(normalizedQuery) -> 880 - (normLabel.length - normalizedQuery.length)
                normLabel.contains(normalizedQuery) -> 760 - (normLabel.length - normalizedQuery.length)
                normalizedQuery.contains(normLabel) && normLabel.length >= 3 -> 700
                normPkg.endsWith(".$normalizedQuery") || normPkg.contains(normalizedQuery) -> 680
                else -> {
                    val dist = levenshtein(normalizedQuery, normLabel)
                    val maxLen = maxOf(normalizedQuery.length, normLabel.length).coerceAtLeast(1)
                    ((1.0 - (dist.toDouble() / maxLen.toDouble())) * 600).toInt()
                }
            }
            Pair(Triple(label, pkg, actName), score)
        }.sortedByDescending { it.second }

        // Verify background launch capability BEFORE claiming success (prevents Android 14/15 silent BAL drops)
        val inForeground = isAppInForeground()
        val hasBackgroundLaunchPermission = inForeground ||
            VenomAccessibilityService.isRunning() ||
            Settings.canDrawOverlays(appContext)

        val best = scored.firstOrNull()
        if (best != null && best.second >= 360) {
            val (label, pkg, actName) = best.first
            if (!hasBackgroundLaunchPermission) {
                val errMsg = "Cannot open $label from background on Android 14/15: enable Venom AI Accessibility Service or 'Display over other apps' in Permission Manager."
                return ToolExecutionResult(responseText = errMsg, chatNotice = "background launch permission needed", isError = true)
            }
            val launchResult = launchAppOnMain(pm, pkg, actName)
            if (launchResult.isSuccess) {
                return ToolExecutionResult(
                    responseText = "opened $label",
                    chatNotice = "opened $label"
                )
            } else {
                val reason = launchResult.exceptionOrNull()?.localizedMessage ?: "system blocked app launch"
                return ToolExecutionResult(
                    responseText = "Failed to open $label: $reason",
                    chatNotice = "open failed",
                    isError = true
                )
            }
        }

        // 2. Expanded fallback for well-known Android apps if launcher query missed them
        val knownPackages = mapOf(
            "chrome" to "com.android.chrome",
            "google chrome" to "com.android.chrome",
            "youtube" to "com.google.android.youtube",
            "yt" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "whatsapp business" to "com.whatsapp.w4b",
            "gmail" to "com.google.android.gm",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "play store" to "com.android.vending",
            "photos" to "com.google.android.apps.photos",
            "instagram" to "com.instagram.android",
            "insta" to "com.instagram.android",
            "telegram" to "org.telegram.messenger",
            "spotify" to "com.spotify.music",
            "youtube music" to "com.google.android.apps.youtube.music",
            "facebook" to "com.facebook.katana",
            "snapchat" to "com.snapchat.android",
            "camera" to "com.android.camera",
            "calculator" to "com.google.android.calculator",
            "clock" to "com.google.android.deskclock",
            "calendar" to "com.google.android.calendar",
            "files" to "com.google.android.apps.nbu.files",
            "contacts" to "com.google.android.contacts",
            "messages" to "com.google.android.apps.messaging",
            "phone" to "com.google.android.dialer"
        )
        val fallbackPkg = knownPackages[normalizedQuery]
        if (fallbackPkg != null) {
            if (!hasBackgroundLaunchPermission) {
                val errMsg = "Cannot open $query from background on Android 14/15: enable Venom AI Accessibility Service or 'Display over other apps' in Permission Manager."
                return ToolExecutionResult(responseText = errMsg, chatNotice = "background launch permission needed", isError = true)
            }
            val res = launchAppOnMain(pm, fallbackPkg, null)
            if (res.isSuccess) {
                return ToolExecutionResult(responseText = "opened $query", chatNotice = "opened $query")
            }
        }

        if (normalizedQuery == "settings" || normalizedQuery == "phone settings") {
            if (!hasBackgroundLaunchPermission) {
                val errMsg = "Cannot open Settings from background on Android 14/15: enable Venom AI Accessibility Service or 'Display over other apps' in Permission Manager."
                return ToolExecutionResult(responseText = errMsg, chatNotice = "background launch permission needed", isError = true)
            }
            val settingsIntent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val res = launchIntentSafelyOnMain(settingsIntent)
            return if (res.isSuccess) {
                ToolExecutionResult(responseText = "opened Settings", chatNotice = "opened Settings")
            } else {
                val reason = res.exceptionOrNull()?.localizedMessage ?: "system blocked launch"
                ToolExecutionResult(responseText = "Failed to open Settings: $reason", chatNotice = "open failed", isError = true)
            }
        }

        val suggestions = scored.take(3).joinToString(", ") { it.first.first }
        val notFound = if (suggestions.isNotBlank()) {
            "app not found: $query. Closest installed apps: $suggestions"
        } else {
            "app not found: $query"
        }
        return ToolExecutionResult(responseText = notFound, chatNotice = notFound, isError = true)
    }

    private fun isAppInForeground(): Boolean {
        return try {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            val procs = am.runningAppProcesses ?: return false
            procs.any {
                it.processName == appContext.packageName &&
                    it.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
            }
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun launchAppOnMain(pm: PackageManager, pkg: String, activityName: String?): Result<Unit> {
        val launchIntent = pm.getLaunchIntentForPackage(pkg) ?: if (activityName != null) {
            Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = ComponentName(pkg, activityName)
            }
        } else {
            null
        } ?: return Result.failure(IllegalStateException("Package $pkg has no launchable activity"))
        return launchIntentSafelyOnMain(launchIntent)
    }

    private suspend fun launchIntentSafelyOnMain(launchIntent: Intent): Result<Unit> {
        return withContext(Dispatchers.Main) {
            try {
                launchIntent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )
                // 1. Prefer active AccessibilityService (exempt from Android 10-15 BAL restrictions)
                if (VenomAccessibilityService.launchActivityFromBackground(launchIntent)) {
                    return@withContext Result.success(Unit)
                }
                // 2. Android 14+ explicit BAL opt-in via PendingIntent when overlay or foreground is active
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val opts = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                    val pi = PendingIntent.getActivity(
                        appContext,
                        (System.currentTimeMillis() and 0x7FFF).toInt(),
                        launchIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    pi.send(appContext, 0, null, null, null, null, opts.toBundle())
                    return@withContext Result.success(Unit)
                }
                // 3. Standard foreground/pre-Android-14 startActivity
                appContext.startActivity(launchIntent)
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun executeSetVolume(args: JsonObject): ToolExecutionResult {
        val requestedStream = args["stream"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        if (requestedStream.isNotBlank() && requestedStream != "all") {
            return executeSetStreamVolume(args)
        }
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
            val musicPct = setStreamToPercent(audioManager, AudioManager.STREAM_MUSIC, clamped, showUi = true)
            val callPct = runCatching {
                setStreamToPercent(audioManager, AudioManager.STREAM_VOICE_CALL, clamped, showUi = false)
            }.getOrDefault(-1)
            val detail = when {
                callPct < 0 -> "media volume set to $musicPct% (voice call stream restricted by system)"
                clamped == 0 && callPct > 0 -> "media volume set to $musicPct% (voice call minimum hardware floor: $callPct%)"
                else -> "volume set to $musicPct% (media: $musicPct%, voice call: $callPct%)"
            }
            ToolExecutionResult(responseText = detail, chatNotice = "$musicPct%")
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

    private suspend fun executeSendWhatsApp(args: JsonObject): ToolExecutionResult {
        val recipient = args["recipient"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val message = args["message"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val confirmed = args["confirm"]?.jsonPrimitive?.booleanOrNull ?: false

        if (recipient.isEmpty()) {
            return ToolExecutionResult(
                responseText = "WhatsApp failed: recipient name or number is required",
                chatNotice = "missing recipient",
                isError = true
            )
        }

        // Step 1: Resolve recipient from Favorite Contacts first
        val favRepo = favoriteContactsRepo
        val favSettings = favRepo?.getSettings()
        if (favRepo != null && favSettings?.moduleEnabled == true) {
            val favMatches = favRepo.findMatchingContacts(recipient)
            if (favMatches.size > 1) {
                val namesList = favMatches.take(6).joinToString(", ") { it.name }
                return ToolExecutionResult(
                    responseText = "Multiple favorite contacts match '$recipient': $namesList. Ask the user to clarify which exact contact to message on WhatsApp.",
                    chatNotice = "multiple: $namesList",
                    isError = true
                )
            } else if (favMatches.size == 1) {
                val fav = favMatches.first()
                if (message.isNotEmpty() && (fav.requireWhatsAppConfirmation || favSettings.confirmBeforeWhatsApp) && !confirmed) {
                    return ToolExecutionResult(
                        responseText = "Confirmation required before sending WhatsApp message to ${fav.name}: \"$message\". Ask the user to confirm, then call send_whatsapp_message with confirm=true.",
                        chatNotice = "confirm WhatsApp: ${fav.name}"
                    )
                }
                val waDigits = normalizeToWhatsAppNumber(fav.effectiveWhatsAppNumber().filter { it.isDigit() })
                if (waDigits.length < 7) {
                    return ToolExecutionResult(
                        responseText = "WhatsApp failed: '${fav.name}' does not have a valid WhatsApp number.",
                        chatNotice = "invalid number",
                        isError = true
                    )
                }
                if (message.isEmpty()) {
                    val waPackage = detectWhatsAppPackage()
                        ?: return ToolExecutionResult(
                            responseText = "WhatsApp failed: WhatsApp is not installed on this phone",
                            chatNotice = "WhatsApp not installed",
                            isError = true
                        )
                    return try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$waDigits")).apply {
                            setPackage(waPackage)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        val res = launchIntentSafelyOnMain(intent)
                        if (res.isSuccess) {
                            ToolExecutionResult(
                                responseText = "Opened WhatsApp chat for ${fav.name}.",
                                chatNotice = "WhatsApp: ${fav.name}"
                            )
                        } else {
                            ToolExecutionResult(
                                responseText = "WhatsApp failed: ${res.exceptionOrNull()?.localizedMessage ?: "unable to open chat"}",
                                chatNotice = "WhatsApp error",
                                isError = true
                            )
                        }
                    } catch (e: Exception) {
                        ToolExecutionResult(
                            responseText = "WhatsApp failed: ${e.localizedMessage ?: "unable to open chat"}",
                            chatNotice = "WhatsApp error",
                            isError = true
                        )
                    }
                }
                return sendWhatsAppPrimaryLinkedOrFallback(fav.name, waDigits, message)
            }
        }

        if (message.isEmpty()) {
            return ToolExecutionResult(
                responseText = "WhatsApp failed: message text is required when contact is not in Favorite Contacts",
                chatNotice = "missing message",
                isError = true
            )
        }

        // Step 2: Direct phone number
        val directDigits = recipient.filter { it.isDigit() }
        if (directDigits.length >= 10) {
            val normalizedPhone = normalizeToWhatsAppNumber(directDigits)
            return sendWhatsAppPrimaryLinkedOrFallback(recipient, normalizedPhone, message)
        }

        // Step 3: Check Linked Device WhatsApp contacts/memories first (works even without READ_CONTACTS)
        val linkedMatches = runCatching { whatsAppVoiceGateway.findLinkedContactByName(recipient) }
            .getOrDefault(emptyList())
        if (linkedMatches.size == 1) {
            val m = linkedMatches.first()
            val normalizedPhone = normalizeToWhatsAppNumber(m.phone.filter { it.isDigit() })
            if (normalizedPhone.length >= 10) {
                val label = m.name.ifBlank { recipient }
                return sendWhatsAppPrimaryLinkedOrFallback(label, normalizedPhone, message)
            }
        }

        // Step 4: Fallback to Android Phone Contacts lookup
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_CONTACTS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            if (linkedMatches.size > 1) {
                val namesList = linkedMatches.take(6).joinToString(", ") { it.name.ifBlank { "+${it.phone}" } }
                return ToolExecutionResult(
                    responseText = "Multiple WhatsApp contacts match '$recipient': $namesList. Ask the user which exact contact to message.",
                    chatNotice = "multiple: $namesList",
                    isError = true
                )
            }
            return ToolExecutionResult(
                responseText = "Contacts permission is not granted and no linked WhatsApp contact matched '$recipient'. Enable Contacts in Permission Manager or provide the 10-digit number.",
                chatNotice = "Contacts permission needed",
                isError = true
            )
        }

        val matches = findDeduplicatedContacts(recipient, allowFuzzy = false)
            .ifEmpty { findDeduplicatedContacts(recipient, allowFuzzy = true) }
        if (matches.isEmpty()) {
            if (linkedMatches.size > 1) {
                val namesList = linkedMatches.take(6).joinToString(", ") { it.name.ifBlank { "+${it.phone}" } }
                return ToolExecutionResult(
                    responseText = "Multiple WhatsApp contacts match '$recipient': $namesList. Ask the user which exact contact to message.",
                    chatNotice = "multiple: $namesList",
                    isError = true
                )
            }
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

        return sendWhatsAppPrimaryLinkedOrFallback(selected.displayName, selected.phoneDigits, message)
    }

    /**
     * PRIMARY: Silently sends the message via the user's in-app Linked Device WhatsApp Bridge
     * (no WhatsApp app opens, no Accessibility needed).
     * FALLBACK: If no Linked Device is paired/ONLINE (or bridge send fails), automatically
     * opens the Android WhatsApp app and uses Accessibility auto-send.
     */
    private suspend fun sendWhatsAppPrimaryLinkedOrFallback(
        displayName: String,
        phoneDigits: String,
        message: String
    ): ToolExecutionResult {
        val silentResult = runCatching {
            whatsAppVoiceGateway.trySilentLinkedSend(
                displayName = displayName,
                normalizedPhoneDigits = phoneDigits,
                message = message,
                source = "LIVE_VOICE"
            )
        }.getOrNull()
        if (silentResult != null) {
            return silentResult
        }

        val waPackage = detectWhatsAppPackage()
            ?: return ToolExecutionResult(
                responseText = "NOT_SENT: WhatsApp app is not installed on this phone.",
                chatNotice = "WhatsApp not available",
                isError = true
            )

        if (!VenomAccessibilityService.isServiceEnabled(appContext)) {
            try {
                appContext.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {}
            return ToolExecutionResult(
                responseText = "NOT_SENT: Direct WhatsApp send needs Venom AI Accessibility Service enabled. Opened Accessibility settings — DO NOT claim the message was sent, and DO NOT mention cloud bridge.",
                chatNotice = "Enable Accessibility",
                isError = true
            )
        }

        if (!VenomAccessibilityService.isRunning()) {
            return ToolExecutionResult(
                responseText = "NOT_SENT: Venom AI Accessibility Service is turned ON in Settings, but Android stopped it in the background. Tell the user honestly the message was NOT sent and ask them to toggle Venom AI Accessibility OFF and ON once in Settings.",
                chatNotice = "Restart Accessibility Service",
                isError = true
            )
        }

        return launchWhatsAppAndArm(waPackage, displayName, phoneDigits, phoneDigits.takeLast(4), message)
    }

    private suspend fun launchWhatsAppAndArm(
        waPackage: String,
        displayName: String,
        phoneDigits: String,
        last4: String,
        message: String
    ): ToolExecutionResult {
        val hasBal = isAppInForeground() ||
            VenomAccessibilityService.isRunning() ||
            Settings.canDrawOverlays(appContext)
        if (!hasBal) {
            val errMsg = "NOT_SENT: Cannot open WhatsApp from background on Android 14/15. Enable Venom AI Accessibility Service or 'Display over other apps' in Permission Manager."
            return ToolExecutionResult(responseText = errMsg, chatNotice = "background launch permission needed", isError = true)
        }
        return try {
            val encodedMsg = URLEncoder.encode(message, "UTF-8")
            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$phoneDigits&text=$encodedMsg")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(waPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val sendDeferred = VenomAccessibilityService.armWhatsAppAutoSend(
                expectedMessage = message,
                windowMs = 10_000L
            )
            val res = launchIntentSafelyOnMain(intent)
            if (!res.isSuccess) {
                VenomAccessibilityService.cancelWhatsAppAutoSend()
                val reason = res.exceptionOrNull()?.localizedMessage ?: "system blocked WhatsApp launch"
                return ToolExecutionResult(
                    responseText = "NOT_SENT: Could not open WhatsApp ($reason). Tell the user honestly the message was NOT sent.",
                    chatNotice = reason,
                    isError = true
                )
            }
            val outcome = withTimeoutOrNull(10_800L) { sendDeferred.await() }
                ?: VenomAccessibilityService.WhatsAppSendResult.SEND_BUTTON_NOT_FOUND_TIMEOUT

            when (outcome) {
                VenomAccessibilityService.WhatsAppSendResult.VERIFIED_SENT -> ToolExecutionResult(
                    responseText = "VERIFIED_SENT: WhatsApp message actually sent to $displayName (number ending in $last4).",
                    chatNotice = "Sent to $displayName (••••$last4)"
                )
                VenomAccessibilityService.WhatsAppSendResult.NOT_ON_WHATSAPP -> ToolExecutionResult(
                    responseText = "NOT_SENT: $displayName (number ending in $last4) is not registered on WhatsApp. Tell the user honestly the message was NOT sent.",
                    chatNotice = "Not on WhatsApp",
                    isError = true
                )
                VenomAccessibilityService.WhatsAppSendResult.SERVICE_NOT_RUNNING -> ToolExecutionResult(
                    responseText = "NOT_SENT: Venom AI Accessibility Service stopped before sending. Tell the user honestly the message was NOT sent and ask them to re-enable Accessibility.",
                    chatNotice = "Accessibility stopped",
                    isError = true
                )
                VenomAccessibilityService.WhatsAppSendResult.SEND_BUTTON_NOT_FOUND_TIMEOUT -> ToolExecutionResult(
                    responseText = "NOT_SENT: WhatsApp opened for $displayName (••••$last4), but auto-send did NOT verify tapping Send. DO NOT claim it was sent — tell the user honestly it was NOT sent and they can tap Send manually or check Accessibility permission.",
                    chatNotice = "Not sent (tap Send manually)",
                    isError = true
                )
            }
        } catch (e: Exception) {
            VenomAccessibilityService.cancelWhatsAppAutoSend()
            val reason = e.localizedMessage ?: "could not open WhatsApp"
            ToolExecutionResult(
                responseText = "NOT_SENT: WhatsApp failed ($reason). Tell the user honestly the message was NOT sent.",
                chatNotice = reason,
                isError = true
            )
        }
    }

    private fun findDeduplicatedContacts(query: String, allowFuzzy: Boolean): List<ResolvedContact> {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.RawContacts.ACCOUNT_TYPE
        )

        val cleanedQuery = query.trim().lowercase(Locale.ENGLISH)
        val selection = if (allowFuzzy) null else "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val selectionArgs = if (allowFuzzy) null else arrayOf("%${query.trim()}%")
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

                if (allowFuzzy) {
                    val norm = displayName.lowercase(Locale.ENGLISH)
                    val isSubstring = norm.contains(cleanedQuery)
                    val wordFuzzy = norm.split(" ").any { word ->
                        word.isNotEmpty() && levenshtein(cleanedQuery, word) <= if (cleanedQuery.length <= 4) 1 else 2
                    }
                    val fullFuzzy = levenshtein(cleanedQuery, norm) <= 2
                    if (!isSubstring && !wordFuzzy && !fullFuzzy) continue
                }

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

    // =========================================================================
    // Favorite Contacts Management Tool (add / update / delete / list / search)
    // =========================================================================
    private fun executeManageFavoriteContacts(args: JsonObject): ToolExecutionResult {
        val repo = favoriteContactsRepo
            ?: return ToolExecutionResult(
                responseText = "Favorite Contacts repository is unavailable.",
                chatNotice = "unavailable",
                isError = true
            )
        val settings = repo.getSettings()
        if (!settings.moduleEnabled) {
            return ToolExecutionResult(
                responseText = "Favorite Contacts module is currently turned OFF in Favorite Contacts Settings.",
                chatNotice = "module disabled",
                isError = true
            )
        }

        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase() ?: "list"
        val query = args["query"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: args["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val confirmed = args["confirm"]?.jsonPrimitive?.booleanOrNull ?: false

        return when (action) {
            "list" -> {
                val contacts = repo.getContacts()
                if (contacts.isEmpty()) {
                    ToolExecutionResult("No favorite contacts saved yet.", "0 favorites")
                } else {
                    val summary = contacts.joinToString("; ") { c ->
                        val nick = if (c.nickname.isNotBlank()) " (${c.nickname})" else ""
                        val rel = if (c.relationship.isNotBlank()) " [${c.relationship}]" else ""
                        val last4 = FavoriteContactsRepository.trailingDigits(c.phoneNumber).takeLast(4)
                        "${c.name}$nick$rel ••••$last4"
                    }
                    ToolExecutionResult("Saved favorite contacts (${contacts.size}): $summary", "${contacts.size} favorites")
                }
            }
            "search" -> {
                if (query.isEmpty()) {
                    return ToolExecutionResult("Please specify a contact name, nickname, or relationship to search.", "empty query", isError = true)
                }
                val matches = repo.findMatchingContacts(query)
                if (matches.isEmpty()) {
                    ToolExecutionResult("No favorite contact found matching '$query'.", "no match")
                } else {
                    val summary = matches.joinToString("; ") { c ->
                        "${c.name}${if (c.nickname.isNotBlank()) " (${c.nickname})" else ""} [relation=${c.relationship.ifBlank { "none" }}, rules=${c.aiRules.ifBlank { "none" }}]"
                    }
                    ToolExecutionResult("Matching favorite contacts (${matches.size}): $summary", "${matches.size} match(es)")
                }
            }
            "add" -> {
                val name = args["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val phone = args["phone"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: args["phoneNumber"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val wa = args["whatsappNumber"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val rel = args["relationship"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val nick = args["nickname"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val instructions = args["aiInstructions"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val rules = args["aiRules"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val labelsRaw = args["labels"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val labels = labelsRaw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                when (val res = repo.addContact(
                    FavoriteContact(
                        name = name,
                        phoneNumber = phone,
                        whatsappNumber = wa,
                        relationship = rel,
                        nickname = nick,
                        customLabels = labels,
                        aiInstructions = instructions,
                        aiRules = rules
                    )
                )) {
                    is FavoriteContactMutationResult.Success -> {
                        onFavoriteContactsChanged()
                        ToolExecutionResult(res.message, "added ${res.contact.name}")
                    }
                    is FavoriteContactMutationResult.Failure -> {
                        ToolExecutionResult("Could not add favorite contact: ${res.error}", res.error, isError = true)
                    }
                }
            }
            "update" -> {
                if (query.isEmpty()) {
                    return ToolExecutionResult("Specify which favorite contact to update.", "missing contact", isError = true)
                }
                val matches = repo.findMatchingContacts(query)
                if (matches.isEmpty()) {
                    return ToolExecutionResult("No favorite contact found matching '$query'.", "not found", isError = true)
                }
                if (matches.size > 1) {
                    val names = matches.joinToString(", ") { it.name }
                    return ToolExecutionResult("Multiple favorite contacts match '$query': $names. Ask the user to clarify which one to update.", "multiple matches")
                }
                val existing = matches.first()
                val newName = args["newName"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: existing.name
                val newPhone = args["phone"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: existing.phoneNumber
                val newWa = args["whatsappNumber"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: existing.whatsappNumber
                val newRel = args["relationship"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: existing.relationship
                val newNick = args["nickname"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: existing.nickname
                val newInstr = args["aiInstructions"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: existing.aiInstructions
                val newRules = args["aiRules"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: existing.aiRules
                when (val res = repo.updateContact(
                    existing.copy(
                        name = newName,
                        phoneNumber = newPhone,
                        whatsappNumber = newWa,
                        relationship = newRel,
                        nickname = newNick,
                        aiInstructions = newInstr,
                        aiRules = newRules
                    )
                )) {
                    is FavoriteContactMutationResult.Success -> {
                        onFavoriteContactsChanged()
                        ToolExecutionResult(res.message, "updated ${res.contact.name}")
                    }
                    is FavoriteContactMutationResult.Failure -> {
                        ToolExecutionResult("Could not update favorite contact: ${res.error}", res.error, isError = true)
                    }
                }
            }
            "delete" -> {
                if (query.isEmpty()) {
                    return ToolExecutionResult("Specify which favorite contact to delete.", "missing contact", isError = true)
                }
                val matches = repo.findMatchingContacts(query)
                if (matches.isEmpty()) {
                    return ToolExecutionResult("No favorite contact found matching '$query'.", "not found", isError = true)
                }
                if (matches.size > 1) {
                    val names = matches.joinToString(", ") { it.name }
                    return ToolExecutionResult("Multiple favorite contacts match '$query': $names. Ask the user to clarify which one to delete.", "multiple matches")
                }
                val target = matches.first()
                if (!confirmed) {
                    return ToolExecutionResult(
                        "Confirmation required before deleting '${target.name}' from Favorite Contacts. Ask user to confirm, then call manage_favorite_contacts(action='delete', query='${target.name}', confirm=true).",
                        "confirm delete: ${target.name}"
                    )
                }
                val ok = repo.deleteContact(target.id)
                if (ok) {
                    onFavoriteContactsChanged()
                    ToolExecutionResult("Deleted ${target.name} from Favorite Contacts.", "deleted ${target.name}")
                } else {
                    ToolExecutionResult("Failed to delete ${target.name}.", "delete failed", isError = true)
                }
            }
            else -> ToolExecutionResult("Unsupported favorite contacts action '$action'. Use list, search, add, update, or delete.", "invalid action", isError = true)
        }
    }

    @Volatile
    private var lastExactLocationCard: com.venomai.free.data.model.ExactLocationCardState? = null

    fun consumeLastExactLocationCard(): com.venomai.free.data.model.ExactLocationCardState? {
        val card = lastExactLocationCard
        lastExactLocationCard = null
        return card
    }

    private suspend fun executeGetExactLocation(): ToolExecutionResult {
        val data = ExactLocationResolver.resolveCurrentLocation(appContext)
        lastExactLocationCard = data.toCardState()
        val voiceText = ExactLocationResolver.buildVoiceToolResponse(data)
        val isErr = data.status != ExactLocationResolver.STATUS_OK
        val notice = when (data.status) {
            ExactLocationResolver.STATUS_OK -> data.formattedShort.ifBlank { "Location locked" }
            ExactLocationResolver.STATUS_GPS_OFF -> "GPS is off"
            ExactLocationResolver.STATUS_PERMISSION_DENIED -> "Location permission off"
            ExactLocationResolver.STATUS_TIMEOUT -> "GPS signal timeout"
            else -> "Location unavailable"
        }
        return ToolExecutionResult(
            responseText = voiceText,
            chatNotice = notice,
            isError = isErr
        )
    }

    private fun executeTaskQueueGateway(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.lowercase()?.trim().orEmpty().ifBlank { "queue_status" }
        return when (action) {
            "queue_add", "add" -> {
                val rawSteps = args["steps"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val stepList = rawSteps.split(",", ";", "\n").map { it.trim() }.filter { it.isNotEmpty() }
                val (ok, msg) = com.venomai.free.data.queue.TaskQueueEngine.queueAdd(appContext, stepList)
                ToolExecutionResult(msg, if (ok) "Queue updated" else "Queue limit", isError = !ok)
            }
            "queue_pause", "pause" -> {
                val msg = com.venomai.free.data.queue.TaskQueueEngine.queuePause(appContext)
                ToolExecutionResult(msg, "Queue paused", isError = false)
            }
            "queue_resume", "resume" -> {
                val msg = com.venomai.free.data.queue.TaskQueueEngine.queueResume(appContext)
                ToolExecutionResult(msg, "Queue resumed", isError = false)
            }
            "queue_skip", "skip" -> {
                val msg = com.venomai.free.data.queue.TaskQueueEngine.queueSkip(appContext)
                ToolExecutionResult(msg, "Step skipped", isError = false)
            }
            "queue_cancel", "cancel" -> {
                val msg = com.venomai.free.data.queue.TaskQueueEngine.queueCancel(appContext)
                ToolExecutionResult(msg, "Queue cancelled", isError = false)
            }
            else -> {
                val msg = com.venomai.free.data.queue.TaskQueueEngine.queueStatus(appContext)
                ToolExecutionResult(msg, "Queue status", isError = false)
            }
        }
    }

    private suspend fun executeDeepPhoneScan(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.lowercase()?.trim().orEmpty().ifBlank { "scan" }
        return when (action) {
            "cancel" -> {
                com.venomai.free.guardian.DeepPhoneScannerEngine.requestCancel()
                ToolExecutionResult("Deep phone scan cancellation requested.", "Scan cancelling", isError = false)
            }
            "status" -> {
                val p = com.venomai.free.guardian.DeepPhoneScannerEngine.progressFlow.value
                val r = com.venomai.free.guardian.DeepPhoneScannerEngine.lastReportFlow.value
                val text = when {
                    p.isRunning -> "Deep scan running: ${p.progressPct}% (${p.currentStep}, ${p.filesScanned} files, ${p.duplicatesFound} duplicate groups)."
                    r != null -> r.toCompactJsonSummary()
                    else -> "No deep scan has been run yet. Call deep_phone_scan(action='scan') to start."
                }
                ToolExecutionResult(text, p.currentStep, isError = false)
            }
            else -> {
                val started = com.venomai.free.guardian.DeepPhoneScannerEngine.startDeepScanAsync(appContext)
                if (started) {
                    ToolExecutionResult(
                        responseText = "LIVE DEEP PHONE SCAN STARTED IN REAL TIME. Immediately tell the user in 1 warm, short sentence (in their active language) that you have started their deep phone scan and will give live updates as each stage completes. Do NOT wait silently.",
                        chatNotice = "Deep Scan started (live)",
                        isError = false
                    )
                } else {
                    val p = com.venomai.free.guardian.DeepPhoneScannerEngine.progressFlow.value
                    ToolExecutionResult(
                        responseText = "Deep phone scan is already running right now at ${p.progressPct}% (${p.currentStep}). Tell the user briefly that the live scan is in progress.",
                        chatNotice = "Deep Scan running (${p.progressPct}%)",
                        isError = false
                    )
                }
            }
        }
    }

    private suspend fun executeFindManageFile(args: JsonObject): ToolExecutionResult {
        val query = args["file_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val exactPath = args["exact_path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val targetPath = args["target_path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.lowercase()?.trim().orEmpty().ifBlank { "search" }
        val confirmed = args["confirmed"]?.jsonPrimitive?.booleanOrNull ?: false
        val doubleConfirmed = args["protected_double_confirmed"]?.jsonPrimitive?.booleanOrNull ?: false

        // Instant Termux-style directory / folder / copy / move ops (zero full-disk walk!)
        when (action) {
            "list", "ls" -> {
                val dir = exactPath.ifBlank { query }
                return com.venomai.free.guardian.ExactFileVaultManager.listDirectoryEntries(dir).fold(
                    onSuccess = { list ->
                        if (list.isEmpty()) ToolExecutionResult("Folder is empty.", "Empty folder", isError = false)
                        else {
                            val summary = list.take(20).joinToString(" | ") { m ->
                                val sz = if (m.name.endsWith("/")) "DIR" else "${"%.1f".format(java.util.Locale.US, m.sizeBytes / 1024.0)}KB"
                                "${m.name} ($sz)"
                            }
                            ToolExecutionResult("Listed ${list.size} item(s): $summary", "${list.size} items", isError = false)
                        }
                    },
                    onFailure = { ToolExecutionResult(it.message ?: "List failed", "List failed", isError = true) }
                )
            }
            "mkdir" -> {
                val dir = exactPath.ifBlank { query }
                if (dir.isBlank()) return ToolExecutionResult("Provide folder path to create.", "Path missing", isError = true)
                return com.venomai.free.guardian.ExactFileVaultManager.createDirectory(dir).fold(
                    onSuccess = { ToolExecutionResult("Created folder: ${it.absolutePath}", "Folder created", isError = false) },
                    onFailure = { ToolExecutionResult(it.message ?: "mkdir failed", "mkdir failed", isError = true) }
                )
            }
            "copy" -> {
                val src = exactPath.ifBlank { query }
                if (src.isBlank() || targetPath.isBlank()) {
                    return ToolExecutionResult("Provide exact_path/file_name and target_path for copy.", "Path missing", isError = true)
                }
                return com.venomai.free.guardian.ExactFileVaultManager.copyFileSafe(src, targetPath).fold(
                    onSuccess = { ToolExecutionResult("Copied to ${it.absolutePath}", "File copied", isError = false) },
                    onFailure = { ToolExecutionResult(it.message ?: "Copy failed", "Copy failed", isError = true) }
                )
            }
            "move", "rename" -> {
                val src = exactPath.ifBlank { query }
                if (src.isBlank() || targetPath.isBlank()) {
                    return ToolExecutionResult("Provide exact_path/file_name and target_path for $action.", "Path missing", isError = true)
                }
                return com.venomai.free.guardian.ExactFileVaultManager.moveOrRenameSafe(src, targetPath, confirmed, doubleConfirmed).fold(
                    onSuccess = { ToolExecutionResult(it, "File moved", isError = false) },
                    onFailure = {
                        if (it.message == "CONFIRMATION_REQUIRED") {
                            ToolExecutionResult("CONFIRMATION REQUIRED before moving/renaming '$src' to '$targetPath'. Ask user to confirm explicitly.", "Confirm move required", isError = false)
                        } else {
                            ToolExecutionResult(it.message ?: "Move failed", "Move failed", isError = true)
                        }
                    }
                )
            }
        }

        // INSTANT FAST-PATH: if exact_path is provided, skip 30,000-file walk completely (<1ms!)
        val directMatch = if (exactPath.isNotBlank()) {
            com.venomai.free.guardian.ExactFileVaultManager.matchFromExactPath(exactPath)
        } else null

        if (directMatch == null && query.isBlank()) {
            return ToolExecutionResult("Please tell me the exact file name or exact_path.", "File name missing", isError = true)
        }

        val matches = if (directMatch != null) {
            listOf(directMatch)
        } else {
            com.venomai.free.guardian.ExactFileVaultManager.searchByExactName(appContext, query)
        }
        if (matches.isEmpty()) {
            val scope = if (com.venomai.free.guardian.DeepPhoneScannerEngine.hasAllFilesAccess()) {
                "accessible storage (excluding Android/data & Android/obb)"
            } else {
                "MediaStore index (grant All Files Access for full Termux-style storage access)"
            }
            return ToolExecutionResult(
                responseText = "No file matching '${exactPath.ifBlank { query }}' found in $scope.",
                chatNotice = "File not found",
                isError = false
            )
        }
        if (action == "search" || (matches.size > 1 && exactPath.isBlank())) {
            val listText = matches.take(5).mapIndexed { i, m ->
                val mb = "%.2f".format(java.util.Locale.US, m.sizeBytes / (1024.0 * 1024.0))
                val protTag = if (m.isProtected) " [PROTECTED]" else ""
                "${i + 1}. ${m.name} ($mb MB)$protTag — ${m.path}"
            }.joinToString(" | ")
            return ToolExecutionResult(
                responseText = "Found ${matches.size} match(es) for '$query': $listText. Confirm exact path before opening or deleting.",
                chatNotice = "${matches.size} file(s) found",
                isError = false
            )
        }
        val target = directMatch ?: if (exactPath.isNotBlank()) {
            matches.firstOrNull { it.path == exactPath } ?: matches.first()
        } else {
            matches.first()
        }
        return when (action) {
            "open" -> {
                when (val res = com.venomai.free.guardian.ExactFileVaultManager.openFileSafely(appContext, target)) {
                    is com.venomai.free.guardian.VaultActionResult.Opened ->
                        ToolExecutionResult("Opened '${res.match.name}' from ${res.match.path}.", "Opened ${res.match.name}", isError = false)
                    is com.venomai.free.guardian.VaultActionResult.Error ->
                        ToolExecutionResult(res.message, "Open failed", isError = true)
                    else -> ToolExecutionResult("Could not open '${target.name}'.", "Open failed", isError = true)
                }
            }
            "delete" -> {
                when (val res = com.venomai.free.guardian.ExactFileVaultManager.deleteFileConfirmed(
                    match = target,
                    userConfirmed = confirmed,
                    protectedZoneDoubleConfirmed = doubleConfirmed,
                    context = appContext
                )) {
                    is com.venomai.free.guardian.VaultActionResult.ConfirmationRequired -> {
                        val mb = "%.2f".format(java.util.Locale.US, res.match.sizeBytes / (1024.0 * 1024.0))
                        val warn = if (res.doubleWarning) " WARNING: PROTECTED ZONE (${res.match.protectedReason}). Double-confirmation required." else ""
                        ToolExecutionResult(
                            responseText = "CONFIRMATION REQUIRED before deleting '${res.match.name}' ($mb MB) at ${res.match.path}.$warn Ask user to confirm explicitly before calling delete again with confirmed=true.",
                            chatNotice = "Confirm delete required",
                            isError = false
                        )
                    }
                    is com.venomai.free.guardian.VaultActionResult.Deleted ->
                        ToolExecutionResult("Deleted '${res.match.name}' from ${res.match.path} after explicit confirmation.", "Deleted ${res.match.name}", isError = false)
                    is com.venomai.free.guardian.VaultActionResult.Error ->
                        ToolExecutionResult(res.message, "Delete failed", isError = true)
                    else -> ToolExecutionResult("Delete blocked by Home Guardian policy.", "Delete blocked", isError = true)
                }
            }
            else -> ToolExecutionResult("Unknown action '$action'. Use search, open, delete, list, mkdir, copy, move, or rename.", "Invalid file action", isError = true)
        }
    }

    private fun executeGameModeVision(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.lowercase()?.trim().orEmpty().ifBlank { "status" }
        val gameName = args["game_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "Gameplay" }
        val ghostTouch = args["ghost_touch"]?.jsonPrimitive?.booleanOrNull ?: true
        val question = args["question"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val health = com.venomai.free.guardian.DeepPhoneScannerEngine.collectDeviceHealth(appContext)
        return when (action) {
            "start", "watch" -> {
                val status = com.venomai.free.guardian.GameCoachVisionEngine.startWatching(
                    gameName = gameName,
                    enableGhostTouch = ghostTouch,
                    currentTempC = health.batteryTempC
                )
                if (status.state == com.venomai.free.guardian.GameCoachState.PAUSED_THERMAL) {
                    ToolExecutionResult(
                        responseText = "Game Coach auto-paused: battery temp is ${"%.1f".format(java.util.Locale.US, health.batteryTempC)}°C (>= 42°C guard). Let phone cool before streaming.",
                        chatNotice = "Thermal guard 42°C",
                        isError = false
                    )
                } else {
                    ToolExecutionResult(
                        responseText = "Game Coach active for ${status.gameName} (~1.2 FPS adaptive, Ghost Touch=$ghostTouch, temp=${"%.1f".format(java.util.Locale.US, health.batteryTempC)}°C). ${com.venomai.free.guardian.GameCoachVisionEngine.buildTacticalPrompt(status.gameName, question)}",
                        chatNotice = "Game Coach ON (${status.gameName})",
                        isError = false
                    )
                }
            }
            "stop", "off" -> {
                com.venomai.free.guardian.GameCoachVisionEngine.stopWatching("Stopped by voice command")
                ToolExecutionResult("Game Coach stopped. Screen watching is OFF.", "Game Coach OFF", isError = false)
            }
            "ghost_on" -> {
                com.venomai.free.guardian.GameCoachVisionEngine.setGhostPassThrough(true)
                ToolExecutionResult("Ghost Pass-Through ON: overlay will not block game touches.", "Ghost Touch ON", isError = false)
            }
            "ghost_off" -> {
                com.venomai.free.guardian.GameCoachVisionEngine.setGhostPassThrough(false)
                ToolExecutionResult("Ghost Pass-Through OFF: overlay is interactive again.", "Ghost Touch OFF", isError = false)
            }
            else -> {
                val s = com.venomai.free.guardian.GameCoachVisionEngine.statusFlow.value
                ToolExecutionResult(
                    responseText = "Game Coach state=${s.state.name}, game=${s.gameName.ifBlank { "none" }}, ghostTouch=${s.ghostPassThroughEnabled}, temp=${"%.1f".format(java.util.Locale.US, health.batteryTempC)}°C, frames=${s.framesSentCount}.",
                    chatNotice = "Game Coach: ${s.state.name}",
                    isError = false
                )
            }
        }
    }

    private suspend fun openWhatsAppChatForVoiceNote(recipient: String): Boolean {
        if (VenomAccessibilityService.isWhatsAppChatOpenFor(recipient)) return true
        val waPackage = detectWhatsAppPackage() ?: return false

        // 1. Check Favorite Contacts first
        val favRepo = favoriteContactsRepo
        val favMatch = favRepo?.takeIf { it.getSettings().moduleEnabled }
            ?.findMatchingContacts(recipient)
            ?.let { list ->
                list.firstOrNull { it.name.equals(recipient.trim(), ignoreCase = true) }
                    ?: list.singleOrNull()
            }
        var waDigits = favMatch?.effectiveWhatsAppNumber()?.filter { it.isDigit() }
            ?.takeIf { it.length >= 7 }
            ?.let { normalizeToWhatsAppNumber(it) }
            .orEmpty()

        // 2. Direct phone number
        if (waDigits.length < 7) {
            val direct = recipient.filter { it.isDigit() }
            if (direct.length >= 10) waDigits = normalizeToWhatsAppNumber(direct)
        }

        // 3. Phone Contacts lookup (when READ_CONTACTS granted)
        if (waDigits.length < 7 && ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            val matches = findDeduplicatedContacts(recipient, allowFuzzy = false)
                .ifEmpty { findDeduplicatedContacts(recipient, allowFuzzy = true) }
            val selected = matches.firstOrNull { it.displayName.trim().equals(recipient.trim(), ignoreCase = true) }
                ?: matches.singleOrNull()
            if (selected != null) {
                waDigits = selected.phoneDigits
            }
        }

        // Open direct chat via wa.me deep-link if we have a phone number
        if (waDigits.length >= 7) {
            val deepLinkIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$waDigits")).apply {
                setPackage(waPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launchIntentSafelyOnMain(deepLinkIntent).isSuccess) {
                val deadline = System.currentTimeMillis() + 5_500L
                while (System.currentTimeMillis() < deadline) {
                    kotlinx.coroutines.delay(350L)
                    VenomAccessibilityService.dismissWhatsAppCallErrorDialog(maxAttempts = 1)
                    if (VenomAccessibilityService.isWhatsAppChatOpenFor(recipient) ||
                        VenomAccessibilityService.isWhatsAppChatOpenFor(waDigits.takeLast(10))
                    ) {
                        return true
                    }
                }
            }
        }

        // 4. Fallback: launch WhatsApp app & search/open recipient chat via Accessibility
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(waPackage)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
        if (launchIntentSafelyOnMain(launchIntent).isFailure) return false
        return VenomAccessibilityService.searchAndOpenWhatsAppChat(recipient)
    }

    private suspend fun executeSendWhatsAppAiVoiceNote(args: JsonObject): ToolExecutionResult {
        val recipient = args["recipient"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val script = args["spoken_script"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val tone = args["tone"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "Auto Active" }
        val directSend = args["direct_send"]?.jsonPrimitive?.booleanOrNull ?: false
        if (recipient.isEmpty() || script.isEmpty()) {
            val msg = "NOT_SENT: Missing recipient or spoken_script for WhatsApp AI voice note."
            return ToolExecutionResult(msg, msg, isError = true)
        }
        val isPaidOrAdmin = com.venomai.free.wavoice.WhatsAppVoiceNoteController.activeEntitlementChecker?.invoke() ?: false
        val safety = com.venomai.free.wavoice.WhatsAppVoiceNoteController.checkLiveSafety(
            context = context,
            isPaidOrAdmin = isPaidOrAdmin
        )
        if (!safety.allowed) {
            val msg = com.venomai.free.wavoice.WhatsAppVoiceNoteEngine.formatExecutionStatusMessage(
                sent = false,
                contactName = recipient,
                detail = safety.userMessage
            )
            return ToolExecutionResult(msg, safety.userMessage, isError = true)
        }
        if (!directSend && !com.venomai.free.wavoice.WhatsAppVoiceNoteEngine.shouldDirectSend(script, true)) {
            val msg = "AI voice note ready for $recipient ($tone): \"$script\". Say 'turant bhej do' or confirm to hold mic and send."
            return ToolExecutionResult(msg, msg, isError = false)
        }
        val result = com.venomai.free.wavoice.WhatsAppVoiceNoteController.executeHoldSpeakAndSend(
            context = context,
            contactName = recipient,
            spokenScript = script,
            toneLabel = tone,
            isPaidOrAdmin = isPaidOrAdmin,
            openChatAction = { target -> openWhatsAppChatForVoiceNote(target) },
            speakAction = { text ->
                com.venomai.free.wavoice.WhatsAppVoiceNoteController.activeSpeakHook?.invoke(text) ?: false
            }
        )
        return ToolExecutionResult(result.message, result.message, isError = !result.success)
    }
}
