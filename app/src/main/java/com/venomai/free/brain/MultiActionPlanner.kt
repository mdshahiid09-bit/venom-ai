package com.venomai.free.brain

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class ActionCategory(val priorityOrder: Int) {
    DATA_LOOKUP(0),
    SILENT_SYSTEM(1),
    APP_UI_ACTION(2),
    SENSITIVE_EXTERNAL(3)
}

data class ActionStep(
    val stepId: String,
    val toolName: String,
    val args: JsonObject = buildJsonObject {},
    val category: ActionCategory = ActionCategory.SILENT_SYSTEM,
    val dependsOnStepId: String? = null,
    val outputKey: String? = null,
    val requiresConfirmation: Boolean = false,
    val displayLabel: String = toolName
)

data class MultiActionPlan(
    val planId: String,
    val title: String,
    val steps: List<ActionStep>
) {
    fun hasSensitiveSteps(): Boolean =
        steps.any { it.requiresConfirmation || it.category == ActionCategory.SENSITIVE_EXTERNAL }

    fun sensitiveSteps(): List<ActionStep> =
        steps.filter { it.requiresConfirmation || it.category == ActionCategory.SENSITIVE_EXTERNAL }
}

/**
 * Hybrid Multi-Step Planner & Smart Scheduler:
 * - Classifies tools into DATA_LOOKUP, SILENT_SYSTEM, APP_UI_ACTION, SENSITIVE_EXTERNAL.
 * - Schedules DATA_LOOKUP first, then SILENT_SYSTEM, then sequential APP_UI_ACTION / SENSITIVE_EXTERNAL,
 *   always respecting explicit [ActionStep.dependsOnStepId] edges.
 * - Resolves `{{step_1.output}}` and `$step_1` placeholders from verified producer outputs.
 */
object MultiActionPlanner {

    private val DATA_LOOKUP_TOOLS = setOf(
        "web_search", "get_weather", "get_battery", "get_time",
        "get_screen_info", "recall_memory", "list_notes", "get_calendar_events"
    )

    private val SILENT_SYSTEM_TOOLS = setOf(
        "set_torch", "set_brightness", "set_volume", "toggle_wifi",
        "toggle_bluetooth", "set_dnd", "set_alarm", "set_timer",
        "remember", "save_note", "create_calendar_event", "control_media"
    )

    private val SENSITIVE_TOOLS = setOf(
        "send_whatsapp_message", "make_call", "send_sms", "send_email",
        "delete_file", "delete_note", "clear_memories"
    )

    fun classifyTool(toolName: String): ActionCategory {
        val clean = toolName.trim().lowercase()
        return when {
            clean in SENSITIVE_TOOLS -> ActionCategory.SENSITIVE_EXTERNAL
            clean in DATA_LOOKUP_TOOLS -> ActionCategory.DATA_LOOKUP
            clean in SILENT_SYSTEM_TOOLS -> ActionCategory.SILENT_SYSTEM
            else -> ActionCategory.APP_UI_ACTION
        }
    }

    fun requiresMultiActionQueue(steps: List<ActionStep>): Boolean {
        if (steps.size >= 3) return true
        if (steps.any { !it.dependsOnStepId.isNullOrBlank() }) return true
        val hasAppUi = steps.any {
            it.category == ActionCategory.APP_UI_ACTION || it.category == ActionCategory.SENSITIVE_EXTERNAL
        }
        return steps.size >= 2 && hasAppUi
    }

    /**
     * Topologically orders steps while prioritizing:
     * 1. DATA_LOOKUP  2. SILENT_SYSTEM  3. APP_UI_ACTION  4. SENSITIVE_EXTERNAL
     */
    fun scheduleSmartOrder(steps: List<ActionStep>): List<ActionStep> {
        if (steps.size <= 1) return steps
        val remaining = steps.toMutableList()
        val ordered = mutableListOf<ActionStep>()
        val scheduledIds = mutableSetOf<String>()

        while (remaining.isNotEmpty()) {
            val ready = remaining.filter { step ->
                val dep = step.dependsOnStepId
                dep.isNullOrBlank() || dep in scheduledIds || steps.none { it.stepId == dep }
            }
            val next = if (ready.isNotEmpty()) {
                ready.minBy { it.category.priorityOrder }
            } else {
                // Break any malformed cycle safely in original order
                remaining.first()
            }
            ordered += next
            scheduledIds += next.stepId
            remaining.remove(next)
        }
        return ordered
    }

    private val PLACEHOLDER_REGEX = Regex("""\{\{\s*([a-zA-Z0-9_]+)(?:\.output)?\s*\}\}|\$([a-zA-Z0-9_]+)(?:\.output)?""")

    fun resolveStringPlaceholders(raw: String, outputsByStepId: Map<String, String>): String {
        if (raw.isEmpty() || outputsByStepId.isEmpty()) return raw
        return PLACEHOLDER_REGEX.replace(raw) { match ->
            val key = match.groupValues[1].ifBlank { match.groupValues[2] }
            outputsByStepId[key] ?: match.value
        }
    }

    fun resolveArgs(args: JsonObject, outputsByStepId: Map<String, String>): JsonObject {
        if (outputsByStepId.isEmpty() || args.isEmpty()) return args
        return buildJsonObject {
            args.forEach { (k, v) ->
                put(k, resolveElement(v, outputsByStepId))
            }
        }
    }

    private fun resolveElement(el: JsonElement, outputs: Map<String, String>): JsonElement {
        val prim = el as? JsonPrimitive ?: return el
        if (!prim.isString) return el
        val resolved = resolveStringPlaceholders(prim.content, outputs)
        return JsonPrimitive(resolved)
    }
}
