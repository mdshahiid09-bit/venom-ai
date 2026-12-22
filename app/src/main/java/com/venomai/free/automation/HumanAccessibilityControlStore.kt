package com.venomai.free.automation

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object HumanAccessibilityControlStore {
    private const val PREFS_NAME = "venom_human_accessibility_prefs"
    private const val KEY_SPEED_MODE = "speed_mode"
    private const val KEY_CATEGORY_TOGGLES = "category_toggles_json"
    private const val KEY_CUSTOM_APP_RULES = "custom_app_rules_json"
    private const val KEY_SAFETY_LOG = "safety_log_json"

    @Volatile
    private var loaded = false

    private val _config = MutableStateFlow(HumanAccessibilityConfig())
    val config: StateFlow<HumanAccessibilityConfig> = _config.asStateFlow()

    private val _safetyLog = MutableStateFlow<List<SafetyEventLogEntry>>(emptyList())
    val safetyLog: StateFlow<List<SafetyEventLogEntry>> = _safetyLog.asStateFlow()

    private val _pendingAction = MutableStateFlow<PendingSafetyAction?>(null)
    val pendingAction: StateFlow<PendingSafetyAction?> = _pendingAction.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val speedMode = GestureSpeedMode.fromId(prefs.getString(KEY_SPEED_MODE, null))

            val toggles = DangerCategory.values().associateWith { true }.toMutableMap()
            val togglesRaw = prefs.getString(KEY_CATEGORY_TOGGLES, null)
            if (!togglesRaw.isNullOrBlank()) {
                runCatching {
                    val obj = JSONObject(togglesRaw)
                    DangerCategory.values().forEach { cat ->
                        if (obj.has(cat.id)) {
                            toggles[cat] = obj.optBoolean(cat.id, true)
                        }
                    }
                }
            }

            val customRules = mutableMapOf<String, AppControlRule>()
            val rulesRaw = prefs.getString(KEY_CUSTOM_APP_RULES, null)
            if (!rulesRaw.isNullOrBlank()) {
                runCatching {
                    val obj = JSONObject(rulesRaw)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val pkg = keys.next().trim()
                        if (pkg.isNotBlank()) {
                            customRules[pkg] = AppControlRule.fromId(obj.optString(pkg))
                        }
                    }
                }
            }

            val logList = mutableListOf<SafetyEventLogEntry>()
            val logRaw = prefs.getString(KEY_SAFETY_LOG, null)
            if (!logRaw.isNullOrBlank()) {
                runCatching {
                    val arr = JSONArray(logRaw)
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        logList.add(
                            SafetyEventLogEntry(
                                timestampMs = o.optLong("timestampMs", 0L),
                                action = o.optString("action"),
                                targetLabel = o.optString("targetLabel"),
                                packageName = o.optString("packageName"),
                                decision = o.optString("decision"),
                                categoryId = o.optString("categoryId").ifBlank { null },
                                reason = o.optString("reason")
                            )
                        )
                    }
                }
            }

            _config.value = HumanAccessibilityConfig(
                speedMode = speedMode,
                categoryEnabled = toggles,
                customAppRules = customRules
            )
            _safetyLog.value = logList.take(HumanAccessibilityConfig.MAX_SAFETY_LOG_ENTRIES)
            loaded = true
        }
    }

    fun getConfig(context: Context): HumanAccessibilityConfig {
        ensureLoaded(context)
        return _config.value
    }

    fun setSpeedMode(context: Context, mode: GestureSpeedMode) {
        ensureLoaded(context)
        val updated = _config.value.copy(speedMode = mode)
        _config.value = updated
        persistConfig(context, updated)
    }

    fun setCategoryEnabled(context: Context, category: DangerCategory, enabled: Boolean) {
        ensureLoaded(context)
        val nextMap = _config.value.categoryEnabled.toMutableMap().apply { put(category, enabled) }
        val updated = _config.value.copy(categoryEnabled = nextMap)
        _config.value = updated
        persistConfig(context, updated)
    }

    fun setAppRule(context: Context, packageName: String, rule: AppControlRule) {
        val clean = packageName.trim()
        if (clean.isBlank()) return
        ensureLoaded(context)
        val nextRules = _config.value.customAppRules.toMutableMap().apply { put(clean, rule) }
        val updated = _config.value.copy(customAppRules = nextRules)
        _config.value = updated
        persistConfig(context, updated)
    }

    fun removeAppRule(context: Context, packageName: String) {
        ensureLoaded(context)
        val nextRules = _config.value.customAppRules.toMutableMap().apply { remove(packageName.trim()) }
        val updated = _config.value.copy(customAppRules = nextRules)
        _config.value = updated
        persistConfig(context, updated)
    }

    fun recordEvent(context: Context, entry: SafetyEventLogEntry) {
        ensureLoaded(context)
        val updated = AccessibilityControlPolicy.appendSafetyLog(_safetyLog.value, entry)
        _safetyLog.value = updated
        persistLog(context, updated)
    }

    fun clearLog(context: Context) {
        ensureLoaded(context)
        _safetyLog.value = emptyList()
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(KEY_SAFETY_LOG).apply()
    }

    fun setPendingAction(pending: PendingSafetyAction) {
        _pendingAction.value = pending
    }

    fun peekActivePending(nowMs: Long = System.currentTimeMillis()): PendingSafetyAction? {
        val current = _pendingAction.value ?: return null
        if (current.isExpired(nowMs)) {
            _pendingAction.value = null
            return null
        }
        return current
    }

    fun consumePendingAction(nowMs: Long = System.currentTimeMillis()): PendingSafetyAction? {
        val current = peekActivePending(nowMs)
        _pendingAction.value = null
        return current
    }

    fun clearPendingAction() {
        _pendingAction.value = null
    }

    private fun persistConfig(context: Context, cfg: HumanAccessibilityConfig) {
        val togglesObj = JSONObject().apply {
            DangerCategory.values().forEach { cat ->
                put(cat.id, cfg.isCategoryEnabled(cat))
            }
        }
        val rulesObj = JSONObject().apply {
            cfg.customAppRules.forEach { (pkg, rule) ->
                put(pkg, rule.id)
            }
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SPEED_MODE, cfg.speedMode.id)
            .putString(KEY_CATEGORY_TOGGLES, togglesObj.toString())
            .putString(KEY_CUSTOM_APP_RULES, rulesObj.toString())
            .apply()
    }

    private fun persistLog(context: Context, entries: List<SafetyEventLogEntry>) {
        val arr = JSONArray()
        entries.take(HumanAccessibilityConfig.MAX_SAFETY_LOG_ENTRIES).forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("timestampMs", entry.timestampMs)
                    put("action", entry.action)
                    put("targetLabel", entry.targetLabel)
                    put("packageName", entry.packageName)
                    put("decision", entry.decision)
                    put("categoryId", entry.categoryId.orEmpty())
                    put("reason", entry.reason)
                }
            )
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SAFETY_LOG, arr.toString())
            .apply()
    }
}
