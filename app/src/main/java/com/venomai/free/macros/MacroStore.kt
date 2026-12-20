package com.venomai.free.macros

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Local-only SharedPreferences JSON store for Venom AI Voice Macros & Routines.
 * Zero Firebase RTDB usage — preserves Spark Free contract purity.
 */
class MacroStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun listAll(): List<VoiceMacro> {
        val raw = prefs.getString(KEY_MACROS_JSON, null)
        if (raw.isNullOrBlank()) {
            val defaults = MacroCatalog.defaultMacros()
            saveAll(defaults)
            return defaults
        }
        return runCatching { json.decodeFromString<List<VoiceMacro>>(raw) }
            .getOrElse { emptyList() }
    }

    fun saveAll(macros: List<VoiceMacro>) {
        prefs.edit().putString(KEY_MACROS_JSON, json.encodeToString(macros)).apply()
    }

    fun upsert(macro: VoiceMacro): List<VoiceMacro> {
        val current = listAll().toMutableList()
        val idx = current.indexOfFirst { it.id == macro.id }
        if (idx >= 0) current[idx] = macro else current.add(0, macro)
        saveAll(current)
        return current
    }

    fun delete(macroId: String): List<VoiceMacro> {
        val updated = listAll().filterNot { it.id == macroId }
        saveAll(updated)
        return updated
    }

    fun toggleEnabled(macroId: String, enabled: Boolean): List<VoiceMacro> {
        val updated = listAll().map { if (it.id == macroId) it.copy(enabled = enabled) else it }
        saveAll(updated)
        return updated
    }

    fun recordRun(macroId: String, summary: String, nowMs: Long = System.currentTimeMillis()): List<VoiceMacro> {
        val updated = listAll().map {
            if (it.id == macroId) it.copy(lastRunAtMs = nowMs, lastRunSummary = summary) else it
        }
        saveAll(updated)
        return updated
    }

    fun resetPresets(): List<VoiceMacro> {
        val defaults = MacroCatalog.defaultMacros()
        saveAll(defaults)
        return defaults
    }

    fun exportJson(): String = json.encodeToString(listAll())

    companion object {
        private const val PREFS_NAME = "venom_voice_macros_prefs"
        private const val KEY_MACROS_JSON = "voice_macros_list_json"

        fun findMatchingMacro(spokenText: String, macros: List<VoiceMacro>): VoiceMacro? {
            val norm = spokenText.trim().lowercase()
            if (norm.isBlank()) return null
            return macros.firstOrNull { m ->
                m.enabled && m.triggerPhrase.isNotBlank() &&
                    norm.contains(m.triggerPhrase.trim().lowercase())
            }
        }

        fun parseArgsJson(argsJson: String): JsonObject {
            return runCatching {
                Json.parseToJsonElement(argsJson.ifBlank { "{}" }).jsonObject
            }.getOrElse { JsonObject(emptyMap()) }
        }
    }
}

object MacroExecutor {

    /**
     * Executes every step in order via the caller's policy-gated tool executor.
     * Reports honest per-step outcomes — never fabricates success.
     */
    suspend fun run(
        macro: VoiceMacro,
        executeStep: suspend (toolName: String, args: JsonObject) -> Pair<Boolean, String>
    ): MacroExecutionReport {
        if (macro.steps.isEmpty()) {
            return MacroExecutionReport(
                macroName = macro.name,
                results = emptyList(),
                allSucceeded = false,
                summaryText = "${macro.name}: No steps configured."
            )
        }
        val results = ArrayList<MacroStepResult>(macro.steps.size)
        for (step in macro.steps) {
            val args = MacroStore.parseArgsJson(step.argsJson)
            val outcome = runCatching { executeStep(step.toolName, args) }
                .getOrElse { err -> false to (err.localizedMessage ?: "Step execution error") }
            results.add(
                MacroStepResult(
                    stepLabel = step.label.ifBlank { step.toolName },
                    toolName = step.toolName,
                    success = outcome.first,
                    message = outcome.second
                )
            )
        }
        val okCount = results.count { it.success }
        val allOk = okCount == results.size
        val summary = if (allOk) {
            "${macro.name}: $okCount/${results.size} steps completed."
        } else {
            val failed = results.filterNot { it.success }.joinToString("; ") { "${it.stepLabel} (${it.message})" }
            "${macro.name}: $okCount/${results.size} OK • Failed: $failed"
        }
        return MacroExecutionReport(
            macroName = macro.name,
            results = results,
            allSucceeded = allOk,
            summaryText = summary
        )
    }
}
