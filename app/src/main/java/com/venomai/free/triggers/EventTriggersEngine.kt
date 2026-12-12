package com.venomai.free.triggers

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

enum class TriggerEventType(val id: String, val label: String) {
    CHARGER_CONNECTED("charger_connected", "Charger Connected"),
    CHARGER_DISCONNECTED("charger_disconnected", "Charger Disconnected"),
    BATTERY_LOW("battery_low", "Battery <= 20%"),
    BATTERY_FULL("battery_full", "Battery 100% Full"),
    BLUETOOTH_CONNECTED("bluetooth_connected", "Bluetooth Connected"),
    HEADPHONES_CONNECTED("headphones_connected", "Headphones Plugged In"),
    WIFI_CONNECTED("wifi_connected", "Wi-Fi Connected"),
    WIFI_DISCONNECTED("wifi_disconnected", "Wi-Fi Disconnected"),
    TIME_SCHEDULE("time_schedule", "Scheduled Time");

    companion object {
        fun fromId(id: String?): TriggerEventType =
            entries.firstOrNull { it.id == id } ?: CHARGER_CONNECTED
    }
}

enum class TriggerActionType(val id: String, val label: String) {
    SPEAK_ANNOUNCEMENT("speak_announcement", "Venom Spoken Announcement"),
    PLAY_FAVOURITE_SONG("play_favourite_song", "Play Favourite Song"),
    GENERATE_DAILY_STORY("generate_daily_story", "Prepare Daily Story"),
    ENABLE_BATTERY_SAVER("enable_battery_saver", "Low Battery Alert & Saver"),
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
    val lastFiredAtMs: Long = 0L,
    val isBuiltIn: Boolean = false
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
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    val cooldownSeconds: Int = 3
)

/**
 * In-process bridge between the 24/7 [VenomEventTriggersService] and [VenomViewModel]
 * so the UI reflects live service status & trigger history, and active Gemini Live sessions
 * can speak announcements directly without opening a competing WebSocket.
 */
object EventTriggerRuntimeBus {
    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

    private val _eventsRefresh = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    val eventsRefresh: SharedFlow<Unit> = _eventsRefresh.asSharedFlow()

    @Volatile
    var activeLiveSpeaker: ((String) -> Boolean)? = null

    @Volatile
    var customPromptRunner: ((String) -> Boolean)? = null

    fun setServiceRunning(running: Boolean) {
        _isServiceRunning.value = running
    }

    fun notifyStoreUpdated() {
        _eventsRefresh.tryEmit(Unit)
    }
}

object EventTriggerTemplates {
    /**
     * Built-in per-event ON/OFF rules: exactly 1 clean toggle per core system event
     * (no duplicates).
     */
    val builtInSystemToggles: List<EventTriggerRule> = listOf(
        EventTriggerRule(
            id = "sys_charger_connected",
            title = "Charger Connected (Charge Laga)",
            eventType = TriggerEventType.CHARGER_CONNECTED,
            actionType = TriggerActionType.SPEAK_ANNOUNCEMENT,
            payloadText = "Charger connect ho gaya hai, charging start ho gayi.",
            enabled = true,
            isBuiltIn = true
        ),
        EventTriggerRule(
            id = "sys_charger_disconnected",
            title = "Charger Disconnected (Charge Nikla)",
            eventType = TriggerEventType.CHARGER_DISCONNECTED,
            actionType = TriggerActionType.SPEAK_ANNOUNCEMENT,
            payloadText = "Charger nikaal diya gaya hai.",
            enabled = true,
            isBuiltIn = true
        ),
        EventTriggerRule(
            id = "sys_battery_low",
            title = "Low Battery Shield (<= 20%)",
            eventType = TriggerEventType.BATTERY_LOW,
            actionType = TriggerActionType.ENABLE_BATTERY_SAVER,
            payloadText = "Battery 20 percent se kam ho gayi hai, charger laga lo.",
            enabled = true,
            isBuiltIn = true
        ),
        EventTriggerRule(
            id = "sys_battery_full",
            title = "Battery 100% Full Alert",
            eventType = TriggerEventType.BATTERY_FULL,
            actionType = TriggerActionType.SPEAK_ANNOUNCEMENT,
            payloadText = "Phone 100 percent full charge ho gaya hai, charger nikaal lo.",
            enabled = true,
            isBuiltIn = true
        ),
        EventTriggerRule(
            id = "sys_bt_connected",
            title = "Bluetooth Connected -> Play Music",
            eventType = TriggerEventType.BLUETOOTH_CONNECTED,
            actionType = TriggerActionType.PLAY_FAVOURITE_SONG,
            payloadText = "Bluetooth connect ho gaya — favourite gaana chala rahi hoon.",
            enabled = false,
            isBuiltIn = true
        ),
        EventTriggerRule(
            id = "sys_headphones_connected",
            title = "Headphones Plugged In -> Play Music",
            eventType = TriggerEventType.HEADPHONES_CONNECTED,
            actionType = TriggerActionType.PLAY_FAVOURITE_SONG,
            payloadText = "Headphones lag gaye hain — favourite gaana chala rahi hoon.",
            enabled = false,
            isBuiltIn = true
        ),
        EventTriggerRule(
            id = "sys_wifi_connected",
            title = "Wi-Fi Connected Alert",
            eventType = TriggerEventType.WIFI_CONNECTED,
            actionType = TriggerActionType.SPEAK_ANNOUNCEMENT,
            payloadText = "Wi-Fi connect ho gaya hai.",
            enabled = false,
            isBuiltIn = true
        ),
        EventTriggerRule(
            id = "sys_wifi_disconnected",
            title = "Wi-Fi Disconnected Alert",
            eventType = TriggerEventType.WIFI_DISCONNECTED,
            actionType = TriggerActionType.SPEAK_ANNOUNCEMENT,
            payloadText = "Wi-Fi disconnect ho gaya hai.",
            enabled = false,
            isBuiltIn = true
        )
    )

    val presets: List<EventTriggerRule> = listOf(
        EventTriggerRule(
            id = "tpl_wifi_brief",
            title = "Wi-Fi Connected -> Morning Brief",
            eventType = TriggerEventType.WIFI_CONNECTED,
            actionType = TriggerActionType.RUN_CUSTOM_PROMPT,
            payloadText = "Mera aaj ka quick summary aur important reminders batao."
        ),
        EventTriggerRule(
            id = "tpl_charger_story",
            title = "Charger Plugged -> Prepare Daily Story",
            eventType = TriggerEventType.CHARGER_CONNECTED,
            actionType = TriggerActionType.GENERATE_DAILY_STORY,
            payloadText = "Aaj ki daily story poster ready kar rahi hoon."
        )
    )
}

/**
 * Legacy helper retained for binary compatibility; Event Triggers speak exclusively
 * via real Gemini Live native voice in [VenomEventTriggersService].
 */
class VenomSpokenAnnouncer(context: Context) {
    private val appContext = context.applicationContext
    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var ready: Boolean = false
    private val pendingQueue = ConcurrentLinkedQueue<String>()

    private fun ensureInit() {
        if (tts != null) return
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts
                if (engine != null) {
                    val attrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                    engine.setAudioAttributes(attrs)
                    val locales = listOf(Locale("hi", "IN"), Locale("en", "IN"), Locale.US, Locale.getDefault())
                    for (loc in locales) {
                        val res = engine.setLanguage(loc)
                        if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                            break
                        }
                    }
                    engine.setSpeechRate(1.02f)
                    engine.setPitch(1.0f)
                }
                ready = true
                while (true) {
                    val next = pendingQueue.poll() ?: break
                    speakInternal(next, flush = false)
                }
            }
        }
    }

    fun speak(message: String, flush: Boolean = true) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        ensureInit()
        if (!ready) {
            if (flush) pendingQueue.clear()
            pendingQueue.offer(clean)
            return
        }
        speakInternal(clean, flush)
    }

    private fun speakInternal(text: String, flush: Boolean) {
        val engine = tts ?: return
        val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        runCatching {
            engine.speak(text, mode, null, "venom_announce_${System.currentTimeMillis()}")
        }
    }

    fun stop() {
        pendingQueue.clear()
        runCatching { tts?.stop() }
    }

    fun release() {
        pendingQueue.clear()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        ready = false
    }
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
        val cooldownMs = config.cooldownSeconds.coerceAtLeast(2) * 1000L
        if (rule.lastFiredAtMs > 0L && (nowMs - rule.lastFiredAtMs) < cooldownMs) {
            return false
        }
        return true
    }
}

class EventTriggersStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadConfig(): EventTriggersConfig = EventTriggersConfig(
        masterEnabled = prefs.getBoolean(KEY_MASTER, true),
        quietHoursEnabled = prefs.getBoolean(KEY_QUIET_EN, false),
        quietStartHour = prefs.getInt(KEY_QUIET_START, 23),
        quietEndHour = prefs.getInt(KEY_QUIET_END, 7),
        cooldownSeconds = prefs.getInt(KEY_COOLDOWN, 3).coerceIn(2, 3600)
    )

    fun saveConfig(config: EventTriggersConfig) {
        prefs.edit()
            .putBoolean(KEY_MASTER, config.masterEnabled)
            .putBoolean(KEY_QUIET_EN, config.quietHoursEnabled)
            .putInt(KEY_QUIET_START, config.quietStartHour.coerceIn(0, 23))
            .putInt(KEY_QUIET_END, config.quietEndHour.coerceIn(0, 23))
            .putInt(KEY_COOLDOWN, config.cooldownSeconds.coerceIn(2, 3600))
            .apply()
    }

    fun loadRules(): List<EventTriggerRule> {
        val raw = prefs.getString(KEY_RULES, null)
        val saved = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            try {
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
                                lastFiredAtMs = o.optLong("lastFiredAtMs", 0L),
                                isBuiltIn = o.optBoolean("isBuiltIn", false)
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        // Deduplicate & normalize:
        // 1. Preserve exactly the 8 built-in system toggles (keeping user's saved enabled/lastFiredAtMs)
        val savedById = saved.associateBy { it.id }
        val builtInIds = EventTriggerTemplates.builtInSystemToggles.map { it.id }.toSet()
        val builtInPairs = EventTriggerTemplates.builtInSystemToggles.map { it.eventType to it.actionType }.toSet()

        val normalizedBuiltIns = EventTriggerTemplates.builtInSystemToggles.map { tpl ->
            val existing = savedById[tpl.id]
            if (existing != null) {
                tpl.copy(
                    enabled = existing.enabled,
                    lastFiredAtMs = existing.lastFiredAtMs,
                    payloadText = existing.payloadText.ifBlank { tpl.payloadText },
                    isBuiltIn = true
                )
            } else {
                tpl
            }
        }

        // 2. Keep only genuine non-duplicate custom rules (drop legacy seeded copies that duplicate built-ins)
        val seenCustomKeys = mutableSetOf<String>()
        val cleanedCustom = saved.filter { r ->
            if (r.id in builtInIds || r.isBuiltIn) return@filter false
            // Drop legacy duplicate rules that have the exact same (eventType, actionType) as a built-in toggle
            if ((r.eventType to r.actionType) in builtInPairs) return@filter false
            val dedupeKey = "${r.eventType.id}|${r.actionType.id}|${r.payloadText.trim().lowercase()}"
            seenCustomKeys.add(dedupeKey)
        }

        val merged = normalizedBuiltIns + cleanedCustom
        if (merged != saved) {
            saveRules(merged)
        }
        return merged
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
                    put("isBuiltIn", r.isBuiltIn)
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

/**
 * Bulletproof system event receiver that:
 * 1. Seeds initial battery % and plugged state immediately from the sticky battery intent.
 * 2. Tracks BOTH explicit `ACTION_POWER_CONNECTED/DISCONNECTED` AND `BatteryManager.EXTRA_PLUGGED`
 *    + `EXTRA_STATUS` transitions inside `ACTION_BATTERY_CHANGED`, deduping only identical events
 *    so rapid plug -> unplug -> plug transitions ALWAYS fire every single time.
 * 3. Tracks Bluetooth across ACL, Adapter, A2DP, and Headset profile connection broadcasts.
 * 4. Tracks wired headset plug-in cleanly without firing on initial sticky delivery.
 */
class VenomSystemEventReceiver(
    private val onEvent: (TriggerEventType) -> Unit
) : BroadcastReceiver() {
    @Volatile private var lastBatteryPct: Int = -1
    @Volatile private var lastIsPlugged: Boolean? = null
    @Volatile private var lastPowerEventType: TriggerEventType? = null
    @Volatile private var lastPowerEventAtMs: Long = 0L
    @Volatile private var lastBluetoothEventAtMs: Long = 0L
    @Volatile private var lastHeadsetEventAtMs: Long = 0L
    @Volatile private var initialHeadsetStickySeen: Boolean = false

    fun seedInitialState(context: Context) {
        val sticky = runCatching {
            context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return

        val plugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val status = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        lastIsPlugged = (plugged != 0) || (status == BatteryManager.BATTERY_STATUS_CHARGING)

        val level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level >= 0) {
            lastBatteryPct = (level * 100) / scale
        }
    }

    private fun emitPowerEventDeduped(eventType: TriggerEventType) {
        val now = System.currentTimeMillis()
        // Only suppress duplicate delivery of the SAME event within 1.5s;
        // opposite transitions (CONNECTED -> DISCONNECTED) ALWAYS fire immediately!
        if (lastPowerEventType == eventType && (now - lastPowerEventAtMs) < 1500L) {
            return
        }
        lastPowerEventType = eventType
        lastPowerEventAtMs = now
        onEvent(eventType)
    }

    private fun emitBluetoothConnectedDeduped() {
        val now = System.currentTimeMillis()
        if ((now - lastBluetoothEventAtMs) < 3000L) return
        lastBluetoothEventAtMs = now
        onEvent(TriggerEventType.BLUETOOTH_CONNECTED)
    }

    private fun emitHeadphonesConnectedDeduped() {
        val now = System.currentTimeMillis()
        if ((now - lastHeadsetEventAtMs) < 3000L) return
        lastHeadsetEventAtMs = now
        onEvent(TriggerEventType.HEADPHONES_CONNECTED)
    }

    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BATTERY_CHANGED -> {
                val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val isPluggedNow = (plugged != 0) || (status == BatteryManager.BATTERY_STATUS_CHARGING)
                val prevPlugged = lastIsPlugged
                lastIsPlugged = isPluggedNow
                if (prevPlugged != null && prevPlugged != isPluggedNow) {
                    if (isPluggedNow) {
                        emitPowerEventDeduped(TriggerEventType.CHARGER_CONNECTED)
                    } else {
                        emitPowerEventDeduped(TriggerEventType.CHARGER_DISCONNECTED)
                    }
                }

                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                if (level >= 0) {
                    val pct = (level * 100) / scale
                    val prev = lastBatteryPct
                    lastBatteryPct = pct
                    if (prev != -1) {
                        if (pct in 1..20 && prev > 20 && !isPluggedNow) {
                            onEvent(TriggerEventType.BATTERY_LOW)
                        } else if (pct >= 100 && prev < 100 && isPluggedNow) {
                            onEvent(TriggerEventType.BATTERY_FULL)
                        }
                    }
                }
            }
            Intent.ACTION_POWER_CONNECTED -> {
                lastIsPlugged = true
                emitPowerEventDeduped(TriggerEventType.CHARGER_CONNECTED)
            }
            Intent.ACTION_POWER_DISCONNECTED -> {
                lastIsPlugged = false
                emitPowerEventDeduped(TriggerEventType.CHARGER_DISCONNECTED)
            }
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                emitBluetoothConnectedDeduped()
            }
            BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED -> {
                val state = intent.getIntExtra(
                    BluetoothAdapter.EXTRA_CONNECTION_STATE,
                    BluetoothAdapter.STATE_DISCONNECTED
                )
                if (state == BluetoothAdapter.STATE_CONNECTED) {
                    emitBluetoothConnectedDeduped()
                }
            }
            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
            BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                val state = intent.getIntExtra(
                    BluetoothAdapter.EXTRA_STATE,
                    BluetoothAdapter.STATE_DISCONNECTED
                )
                val profileState = intent.getIntExtra(
                    "android.bluetooth.profile.extra.STATE",
                    state
                )
                if (profileState == BluetoothAdapter.STATE_CONNECTED) {
                    emitBluetoothConnectedDeduped()
                }
            }
            Intent.ACTION_HEADSET_PLUG -> {
                if (!initialHeadsetStickySeen) {
                    initialHeadsetStickySeen = true
                    return
                }
                if (intent.getIntExtra("state", 0) == 1) {
                    emitHeadphonesConnectedDeduped()
                }
            }
        }
    }

    companion object {
        fun createIntentFilter(): IntentFilter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(Intent.ACTION_HEADSET_PLUG)
        }
    }
}

/**
 * Reliable Android 10–15 Audio Device monitor (covers USB-C headphones, 3.5mm wired headsets,
 * and Bluetooth audio earbuds/speakers even when OEMs throttle legacy broadcasts).
 */
class VenomAudioDeviceTriggerMonitor(
    context: Context,
    private val onEvent: (TriggerEventType) -> Unit
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    @Volatile private var registered = false
    @Volatile private var startedAtMs = 0L
    @Volatile private var lastWiredAtMs = 0L
    @Volatile private var lastBtAtMs = 0L

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            // Ignore initial enumeration callback immediately after registration
            if ((System.currentTimeMillis() - startedAtMs) < 1500L) return
            val now = System.currentTimeMillis()
            for (dev in addedDevices) {
                if (!dev.isSink) continue
                when (dev.type) {
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET -> {
                        if ((now - lastWiredAtMs) >= 3000L) {
                            lastWiredAtMs = now
                            onEvent(TriggerEventType.HEADPHONES_CONNECTED)
                        }
                    }
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_BLE_SPEAKER -> {
                        if ((now - lastBtAtMs) >= 3000L) {
                            lastBtAtMs = now
                            onEvent(TriggerEventType.BLUETOOTH_CONNECTED)
                        }
                    }
                }
            }
        }
    }

    fun start() {
        val am = audioManager ?: return
        if (registered) return
        startedAtMs = System.currentTimeMillis()
        runCatching {
            am.registerAudioDeviceCallback(callback, null)
            registered = true
        }
    }

    fun stop() {
        val am = audioManager ?: return
        if (!registered) return
        runCatching { am.unregisterAudioDeviceCallback(callback) }
        registered = false
    }
}

/**
 * Reliable Android 10–15 Wi-Fi state monitor via ConnectivityManager.NetworkCallback.
 * Correctly detects the very first Wi-Fi connection if Wi-Fi was OFF at service start.
 */
class VenomWifiTriggerMonitor(
    context: Context,
    private val onEvent: (TriggerEventType) -> Unit
) {
    private val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    @Volatile private var registered: Boolean = false
    @Volatile private var lastWifiConnected: Boolean = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!lastWifiConnected) {
                lastWifiConnected = true
                onEvent(TriggerEventType.WIFI_CONNECTED)
            }
        }

        override fun onLost(network: Network) {
            if (lastWifiConnected) {
                lastWifiConnected = false
                onEvent(TriggerEventType.WIFI_DISCONNECTED)
            }
        }
    }

    fun start() {
        val manager = cm ?: return
        if (registered) return
        runCatching {
            val activeCaps = manager.getNetworkCapabilities(manager.activeNetwork)
            lastWifiConnected = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            manager.registerNetworkCallback(req, callback)
            registered = true
        }
    }

    fun stop() {
        val manager = cm ?: return
        if (!registered) return
        runCatching { manager.unregisterNetworkCallback(callback) }
        registered = false
    }
}
