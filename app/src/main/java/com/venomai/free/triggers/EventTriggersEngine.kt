package com.venomai.free.triggers

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

enum class TriggerEventType(val id: String, val label: String) {
    BATTERY_LOW("battery_low", "Battery <= 20%"),
    BATTERY_FULL("battery_full", "Battery 100% Full"),
    CHARGER_CONNECTED("charger_connected", "Charger Connected"),
    CHARGER_DISCONNECTED("charger_disconnected", "Charger Disconnected"),
    BLUETOOTH_CONNECTED("bluetooth_connected", "Bluetooth Connected"),
    HEADPHONES_CONNECTED("headphones_connected", "Headphones Plugged In"),
    WIFI_CONNECTED("wifi_connected", "Wi-Fi Connected"),
    WIFI_DISCONNECTED("wifi_disconnected", "Wi-Fi Disconnected"),
    TIME_SCHEDULE("time_schedule", "Scheduled Time");

    companion object {
        fun fromId(id: String?): TriggerEventType =
            entries.firstOrNull { it.id == id } ?: BATTERY_LOW
    }
}

enum class TriggerActionType(val id: String, val label: String) {
    SPEAK_ANNOUNCEMENT("speak_announcement", "Venom Spoken Announcement"),
    PLAY_FAVOURITE_SONG("play_favourite_song", "Play Favourite Song"),
    GENERATE_DAILY_STORY("generate_daily_story", "Prepare Daily Story"),
    ENABLE_BATTERY_SAVER("enable_battery_saver", "Enable Ultra Battery Saver"),
    RUN_CUSTOM_PROMPT("run_custom_prompt", "Run Custom Venom Prompt");

    companion object {
        fun fromId(id: String?): TriggerActionType =
            entries.firstOrNull { it.id == id } ?: SPEAK_ANNOUNCEMENT
    }
}

data class EventTriggerRule(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val eventType: TriggerEventType,
    val actionType: TriggerActionType,
    val payloadText: String = "",
    val enabled: Boolean = true,
    val lastFiredAtMs: Long = 0L
)

data class TriggerLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val ruleTitle: String,
    val eventLabel: String,
    val actionOutcome: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class EventTriggersConfig(
    val masterEnabled: Boolean = true,
    val quietHoursEnabled: Boolean = true,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    val cooldownSeconds: Int = 120
)

object EventTriggerTemplates {
    val presets: List<EventTriggerRule> = listOf(
        EventTriggerRule(
            id = "tpl_battery_low",
            title = "Low Battery Shield",
            eventType = TriggerEventType.BATTERY_LOW,
            actionType = TriggerActionType.ENABLE_BATTERY_SAVER,
            payloadText = "Battery 20% se kam ho gayi hai, Ultra Battery Saver active kar diya hai."
        ),
        EventTriggerRule(
            id = "tpl_battery_full",
            title = "Full Charge Alert",
            eventType = TriggerEventType.BATTERY_FULL,
            actionType = TriggerActionType.SPEAK_ANNOUNCEMENT,
            payloadText = "Phone 100% charge ho gaya hai, charger nikaal lo."
        ),
        EventTriggerRule(
            id = "tpl_bt_music",
            title = "Bluetooth Auto Music",
            eventType = TriggerEventType.BLUETOOTH_CONNECTED,
            actionType = TriggerActionType.PLAY_FAVOURITE_SONG,
            payloadText = "Bluetooth connect ho gaya — favourite gaana chala rahi hoon."
        ),
        EventTriggerRule(
            id = "tpl_wifi_brief",
            title = "Home Wi-Fi Morning Brief",
            eventType = TriggerEventType.WIFI_CONNECTED,
            actionType = TriggerActionType.RUN_CUSTOM_PROMPT,
            payloadText = "Mera aaj ka quick summary aur important reminders batao."
        )
    )
}

object EventTriggerEvaluator {
    fun isInQuietHours(
        config: EventTriggersConfig,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): Boolean {
        if (!config.quietHoursEnabled) return false
        val start = config.quietStartHour.coerceIn(0, 23)
        val end = config.quietEndHour.coerceIn(0, 23)
        return if (start <= end) {
            hourOfDay in start until end
        } else {
            hourOfDay >= start || hourOfDay < end
        }
    }

    fun shouldFire(
        rule: EventTriggerRule,
        eventType: TriggerEventType,
        config: EventTriggersConfig,
        nowMs: Long = System.currentTimeMillis(),
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): Boolean {
        if (!config.masterEnabled || !rule.enabled) return false
        if (rule.eventType != eventType) return false
        if (rule.actionType == TriggerActionType.SPEAK_ANNOUNCEMENT && isInQuietHours(config, hourOfDay)) {
            return false
        }
        val cooldownMs = config.cooldownSeconds.coerceAtLeast(10) * 1000L
        if (rule.lastFiredAtMs > 0L && (nowMs - rule.lastFiredAtMs) < cooldownMs) {
            return false
        }
        return true
    }
}

class EventTriggersStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadConfig(): EventTriggersConfig = EventTriggersConfig(
        masterEnabled = prefs.getBoolean(KEY_MASTER, true),
        quietHoursEnabled = prefs.getBoolean(KEY_QUIET_EN, true),
        quietStartHour = prefs.getInt(KEY_QUIET_START, 23),
        quietEndHour = prefs.getInt(KEY_QUIET_END, 7),
        cooldownSeconds = prefs.getInt(KEY_COOLDOWN, 120)
    )

    fun saveConfig(config: EventTriggersConfig) {
        prefs.edit()
            .putBoolean(KEY_MASTER, config.masterEnabled)
            .putBoolean(KEY_QUIET_EN, config.quietHoursEnabled)
            .putInt(KEY_QUIET_START, config.quietStartHour.coerceIn(0, 23))
            .putInt(KEY_QUIET_END, config.quietEndHour.coerceIn(0, 23))
            .putInt(KEY_COOLDOWN, config.cooldownSeconds.coerceIn(10, 3600))
            .apply()
    }

    fun loadRules(): List<EventTriggerRule> {
        val raw = prefs.getString(KEY_RULES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        EventTriggerRule(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            title = o.optString("title", "Trigger"),
                            eventType = TriggerEventType.fromId(o.optString("eventType")),
                            actionType = TriggerActionType.fromId(o.optString("actionType")),
                            payloadText = o.optString("payloadText", ""),
                            enabled = o.optBoolean("enabled", true),
                            lastFiredAtMs = o.optLong("lastFiredAtMs", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveRules(rules: List<EventTriggerRule>) {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("title", r.title)
                    put("eventType", r.eventType.id)
                    put("actionType", r.actionType.id)
                    put("payloadText", r.payloadText)
                    put("enabled", r.enabled)
                    put("lastFiredAtMs", r.lastFiredAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_RULES, arr.toString()).apply()
    }

    fun loadLogs(): List<TriggerLogEntry> {
        val raw = prefs.getString(KEY_LOGS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        TriggerLogEntry(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            ruleTitle = o.optString("ruleTitle"),
                            eventLabel = o.optString("eventLabel"),
                            actionOutcome = o.optString("actionOutcome"),
                            timestampMs = o.optLong("timestampMs", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun appendLog(entry: TriggerLogEntry): List<TriggerLogEntry> {
        val updated = (listOf(entry) + loadLogs()).take(40)
        val arr = JSONArray()
        updated.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("ruleTitle", e.ruleTitle)
                    put("eventLabel", e.eventLabel)
                    put("actionOutcome", e.actionOutcome)
                    put("timestampMs", e.timestampMs)
                }
            )
        }
        prefs.edit().putString(KEY_LOGS, arr.toString()).apply()
        return updated
    }

    companion object {
        private const val PREFS_NAME = "venom_event_triggers_prefs"
        private const val KEY_MASTER = "master_enabled"
        private const val KEY_QUIET_EN = "quiet_enabled"
        private const val KEY_QUIET_START = "quiet_start"
        private const val KEY_QUIET_END = "quiet_end"
        private const val KEY_COOLDOWN = "cooldown_sec"
        private const val KEY_RULES = "rules_json"
        private const val KEY_LOGS = "logs_json"
    }
}

class VenomSystemEventReceiver(
    private val onEvent: (TriggerEventType) -> Unit
) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BATTERY_CHANGED -> {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val pct = (level * 100) / scale
                if (pct in 1..20) onEvent(TriggerEventType.BATTERY_LOW)
                else if (pct >= 100) onEvent(TriggerEventType.BATTERY_FULL)
            }
            Intent.ACTION_POWER_CONNECTED -> onEvent(TriggerEventType.CHARGER_CONNECTED)
            Intent.ACTION_POWER_DISCONNECTED -> onEvent(TriggerEventType.CHARGER_DISCONNECTED)
            BluetoothDevice.ACTION_ACL_CONNECTED -> onEvent(TriggerEventType.BLUETOOTH_CONNECTED)
            Intent.ACTION_HEADSET_PLUG -> {
                if (intent.getIntExtra("state", 0) == 1) onEvent(TriggerEventType.HEADPHONES_CONNECTED)
            }
            ConnectivityManager.CONNECTIVITY_ACTION -> {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
                val hasWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                onEvent(if (hasWifi) TriggerEventType.WIFI_CONNECTED else TriggerEventType.WIFI_DISCONNECTED)
            }
        }
    }

    companion object {
        fun createIntentFilter(): IntentFilter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(Intent.ACTION_HEADSET_PLUG)
            @Suppress("DEPRECATION")
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
        }
    }
}
