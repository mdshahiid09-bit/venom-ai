package com.venomai.free.rules

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class VenomRuleItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val enabled: Boolean = true,
    val source: String = "manual", // "manual" or "voice"
    val updatedAtMs: Long = System.currentTimeMillis()
)

object VenomRulesVoiceParser {
    private val VOICE_TRIGGER_REGEX = Regex(
        pattern = "(?i)(?:ab\\s*se\\s*hamesha|ab\\s*se\\s*always|from\\s*now\\s*on\\s*always|hamesha\\s*yaad\\s*rakhna|always\\s*remember\\s*to)\\s+(.+)",
        option = RegexOption.IGNORE_CASE
    )

    private val UNSAFE_OVERRIDE_KEYWORDS = listOf(
        "bypass permission", "ignore permission", "skip permission",
        "bypass safety", "ignore safety", "disable safety",
        "permission bypass", "safety check hatao"
    )

    fun extractVoiceRule(transcript: String): String? {
        val cleaned = transcript.trim()
        if (cleaned.length < 8) return null
        val match = VOICE_TRIGGER_REGEX.find(cleaned) ?: return null
        val extracted = match.groupValues.getOrNull(1)?.trim()?.trimEnd('.', '!', '?') ?: return null
        if (extracted.length < 4) return null
        return extracted.replaceFirstChar { it.uppercaseChar() }
    }

    fun isBlockedBySafetyPolicy(ruleText: String): Boolean {
        val lower = ruleText.lowercase()
        return UNSAFE_OVERRIDE_KEYWORDS.any { lower.contains(it) }
    }

    fun normalizeForDedup(ruleText: String): String =
        ruleText.lowercase().replace(Regex("[^a-z0-9\\s]"), "").replace(Regex("\\s+"), " ").trim()
}

class VenomRulesStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<VenomRuleItem> {
        val raw = prefs.getString(KEY_RULES_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val text = obj.optString("text").trim()
                    if (text.isNotEmpty()) {
                        add(
                            VenomRuleItem(
                                id = obj.optString("id", UUID.randomUUID().toString()),
                                text = text,
                                enabled = obj.optBoolean("enabled", true),
                                source = obj.optString("source", "manual"),
                                updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAll(rules: List<VenomRuleItem>) {
        val arr = JSONArray()
        rules.forEach { rule ->
            arr.put(
                JSONObject().apply {
                    put("id", rule.id)
                    put("text", rule.text)
                    put("enabled", rule.enabled)
                    put("source", rule.source)
                    put("updatedAtMs", rule.updatedAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_RULES_JSON, arr.toString()).apply()
    }

    /**
     * Adds a rule or updates an existing duplicate cleanly.
     * Returns Pair(updatedList, wasDuplicateUpdated).
     */
    fun upsertRule(text: String, source: String = "manual"): Pair<List<VenomRuleItem>, Boolean> {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || VenomRulesVoiceParser.isBlockedBySafetyPolicy(trimmed)) {
            return loadAll() to false
        }
        val current = loadAll().toMutableList()
        val norm = VenomRulesVoiceParser.normalizeForDedup(trimmed)
        val existingIdx = current.indexOfFirst { VenomRulesVoiceParser.normalizeForDedup(it.text) == norm }
        val wasDuplicate = existingIdx >= 0
        if (wasDuplicate) {
            current[existingIdx] = current[existingIdx].copy(
                text = trimmed,
                enabled = true,
                source = source,
                updatedAtMs = System.currentTimeMillis()
            )
        } else {
            current.add(
                0,
                VenomRuleItem(
                    text = trimmed,
                    enabled = true,
                    source = source,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
        saveAll(current)
        return current to wasDuplicate
    }

    fun toggleRule(id: String, enabled: Boolean): List<VenomRuleItem> {
        val updated = loadAll().map { if (it.id == id) it.copy(enabled = enabled) else it }
        saveAll(updated)
        return updated
    }

    fun deleteRule(id: String): List<VenomRuleItem> {
        val updated = loadAll().filterNot { it.id == id }
        saveAll(updated)
        return updated
    }

    fun buildPromptBlock(): String {
        val active = loadAll().filter { it.enabled && !VenomRulesVoiceParser.isBlockedBySafetyPolicy(it.text) }
        if (active.isEmpty()) return ""
        return buildString {
            appendLine("=== [MANDATORY TOP-PRIORITY USER VENOM RULES — STRICT OBEDIENCE REQUIRED] ===")
            appendLine("CRITICAL: You MUST remember and strictly obey EVERY numbered user rule below on EVERY turn (both voice and chat). These rules override default conversational style and persona habits. Only Android permissions, privacy locks, and core safety checks rank higher.")
            active.forEachIndexed { idx, item ->
                appendLine("RULE #${idx + 1} (ACTIVE): ${item.text}")
            }
            appendLine("If the user asks what rules they saved, list these active rules accurately.")
        }.trim()
    }

    companion object {
        private const val PREFS_NAME = "venom_rules_store_prefs"
        private const val KEY_RULES_JSON = "rules_json_v1"
    }
}
