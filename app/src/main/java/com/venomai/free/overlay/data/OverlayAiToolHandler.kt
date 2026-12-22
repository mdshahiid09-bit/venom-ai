package com.venomai.free.overlay.data

import android.content.Context
import com.venomai.free.data.tools.ToolExecutionResult
import com.venomai.free.overlay.edge.EdgeStyleRegistry
import com.venomai.free.overlay.edge.EdgeVisionOverlayController
import com.venomai.free.overlay.edge.EdgeVisionRepository
import com.venomai.free.data.wakeword.VenomOverlayController
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Shared AI function-call handler for Voice Bottom Sheet Overlay & 4-Side Edge Neon Vision tools.
 * Enforces plan gating and validates all parameters.
 */
object OverlayAiToolHandler {

    val TOOL_NAMES = setOf(
        "list_overlay_styles",
        "set_overlay_style",
        "update_overlay_setting",
        "reset_overlay_style",
        "preview_overlay_style",
        "list_edge_styles",
        "set_edge_style",
        "update_edge_setting",
        "preview_edge_style"
    )

    fun handles(name: String): Boolean = name in TOOL_NAMES

    fun execute(
        context: Context,
        toolName: String,
        args: JsonObject,
        isPaidPlan: Boolean,
        onOpenUpgrade: () -> Unit = {}
    ): ToolExecutionResult {
        OverlaySettingsRepository.init(context)
        EdgeVisionRepository.init(context)

        return when (toolName) {
            "list_overlay_styles" -> {
                val activeId = OverlaySettingsRepository.settingsFlow.value.activeStyleId
                val listStr = OverlayStyleRegistry.styles.joinToString(", ") { s ->
                    val status = when {
                        s.id == activeId -> "active"
                        s.isPremium && !isPaidPlan -> "locked (PRO)"
                        else -> "unlocked"
                    }
                    "${s.name} [${s.id}: $status]"
                }
                ToolExecutionResult(
                    responseText = "Voice overlay styles: $listStr.",
                    chatNotice = "${OverlayStyleRegistry.styles.size} overlay styles"
                )
            }

            "set_overlay_style" -> {
                val raw = readStyleArg(args)
                val cur = OverlaySettingsRepository.settingsFlow.value.activeStyleId
                val unlocked = OverlayStyleRegistry.styles.filter { !it.isPremium || isPaidPlan }
                if (shouldCyclePreset(raw)) {
                    val next = pickNextPreset(cur, unlocked) { it.id }
                        ?: return ToolExecutionResult("No overlay styles available.", "No overlay styles", isError = true)
                    OverlaySettingsRepository.setActiveStyle(context, next.id, isPaidPlan)
                    return ToolExecutionResult(
                        responseText = "Overlay style switched to ${next.name}.",
                        chatNotice = "Overlay -> ${next.name}"
                    )
                }
                if (raw.equals("default", ignoreCase = true)) {
                    OverlaySettingsRepository.setActiveStyle(context, OverlayStyleRegistry.DEFAULT_STYLE_ID, isPaidPlan)
                    return ToolExecutionResult(
                        responseText = "Switched back to default Venom Neon overlay style.",
                        chatNotice = "Overlay -> Venom Neon"
                    )
                }
                val style = OverlayStyleRegistry.findByIdOrName(raw)
                    ?: return ToolExecutionResult(
                        responseText = "Unknown overlay style '$raw'. Available styles: ${OverlayStyleRegistry.styles.joinToString(", ") { it.name }}.",
                        chatNotice = "Unknown overlay style",
                        isError = true
                    )
                if (style.isPremium && !isPaidPlan) {
                    onOpenUpgrade()
                    return ToolExecutionResult(
                        responseText = "${style.name} is a PRO feature. Opened the upgrade screen so you can unlock all 10 premium styles.",
                        chatNotice = "${style.name} locked (PRO)",
                        isError = true
                    )
                }
                OverlaySettingsRepository.setActiveStyle(context, style.id, isPaidPlan)
                ToolExecutionResult(
                    responseText = "Overlay style changed to ${style.name}.",
                    chatNotice = "Overlay -> ${style.name}"
                )
            }

            "update_overlay_setting" -> {
                val key = args["key"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
                val value = args["value"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (key.isEmpty() || value.isEmpty()) {
                    return ToolExecutionResult(
                        responseText = "Both 'key' and 'value' are required for update_overlay_setting.",
                        chatNotice = "Missing parameters",
                        isError = true
                    )
                }
                if (!isPaidPlan && key != "enabled") {
                    onOpenUpgrade()
                    return ToolExecutionResult(
                        responseText = "Customizing overlay '$key' requires a PRO or MAX plan. Opened Plans & License.",
                        chatNotice = "PRO required",
                        isError = true
                    )
                }
                handleOverlaySettingUpdate(context, key, value)
            }

            "reset_overlay_style" -> {
                OverlaySettingsRepository.resetAllToDefault(context)
                ToolExecutionResult(
                    responseText = "Reset voice overlay back to default Venom Neon style.",
                    chatNotice = "Overlay reset to default"
                )
            }

            "preview_overlay_style" -> {
                val raw = readStyleArg(args)
                val style = if (raw.isNullOrBlank()) {
                    OverlayStyleRegistry.getOrDefault(OverlaySettingsRepository.settingsFlow.value.activeStyleId)
                } else {
                    OverlayStyleRegistry.findByIdOrName(raw)
                        ?: return ToolExecutionResult(
                            responseText = "Unknown overlay style '$raw'.",
                            chatNotice = "Unknown style",
                            isError = true
                        )
                }
                val shown = VenomOverlayController.showDemoPreview(context, style.id)
                ToolExecutionResult(
                    responseText = if (shown) "Previewing ${style.name} overlay on screen." else "Enable 'Display over other apps' permission to preview the overlay.",
                    chatNotice = if (shown) "Preview: ${style.name}" else "Overlay permission needed",
                    isError = !shown
                )
            }

            "list_edge_styles" -> {
                val activeId = EdgeVisionRepository.settingsFlow.value.activeStyleId
                val listStr = EdgeStyleRegistry.styles.joinToString(", ") { s ->
                    val status = when {
                        s.id == activeId -> "active"
                        s.isPremium && !isPaidPlan -> "locked (PRO)"
                        else -> "unlocked"
                    }
                    "${s.name} [${s.id}: $status]"
                }
                ToolExecutionResult(
                    responseText = "4-side edge neon styles: $listStr.",
                    chatNotice = "${EdgeStyleRegistry.styles.size} edge styles"
                )
            }

            "set_edge_style" -> {
                val raw = readStyleArg(args)
                val cur = EdgeVisionRepository.settingsFlow.value.activeStyleId
                val unlocked = EdgeStyleRegistry.styles.filter { !it.isPremium || isPaidPlan }
                val style = when {
                    shouldCyclePreset(raw) -> pickNextPreset(cur, unlocked) { it.id }
                        ?: return ToolExecutionResult("No edge styles available.", "No edge styles", isError = true)
                    raw.equals("default", ignoreCase = true) -> EdgeStyleRegistry.styles.firstOrNull { !it.isPremium } ?: EdgeStyleRegistry.styles.first()
                    else -> EdgeStyleRegistry.findByIdOrName(raw)
                        ?: return ToolExecutionResult(
                            responseText = "Unknown edge style '$raw'. Available: ${EdgeStyleRegistry.styles.joinToString(", ") { it.name }}.",
                            chatNotice = "Unknown edge style",
                            isError = true
                        )
                }
                if (style.isPremium && !isPaidPlan) {
                    onOpenUpgrade()
                    return ToolExecutionResult(
                        responseText = "${style.name} is a PRO edge animation. Opened the upgrade screen.",
                        chatNotice = "${style.name} locked (PRO)",
                        isError = true
                    )
                }
                EdgeVisionRepository.update(context) {
                    it.copy(
                        activeStyleId = style.id,
                        savedPremiumStyleId = if (style.isPremium) style.id else it.savedPremiumStyleId
                    )
                }
                val shown = runCatching { EdgeVisionOverlayController.show(context, durationMs = 2600L) }.getOrDefault(false)
                val previewHint = if (shown) "" else " (Grant 'Display over other apps' permission to preview the live edge glow.)"
                ToolExecutionResult(
                    responseText = "4-side edge neon style changed to ${style.name}.$previewHint",
                    chatNotice = "Edge -> ${style.name}"
                )
            }

            "update_edge_setting" -> {
                val key = args["key"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
                val value = args["value"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                when (key) {
                    "direction" -> {
                        val dir = com.venomai.free.overlay.edge.EdgeGlowDirection.entries.firstOrNull {
                            it.name.equals(value, ignoreCase = true) || it.label.equals(value, ignoreCase = true)
                        } ?: return invalidValue(key, value)
                        EdgeVisionRepository.update(context) { it.copy(direction = dir) }
                        EdgeVisionOverlayController.show(context, durationMs = 2600L)
                        ToolExecutionResult("Screen glow direction set to ${dir.label}.", "Direction -> ${dir.label}")
                    }
                    "corner_radius" -> {
                        val r = if (value.equals("auto", ignoreCase = true)) -1f else value.toFloatOrNull()?.coerceIn(0f, 64f) ?: return invalidValue(key, value)
                        EdgeVisionRepository.update(context) { it.copy(cornerRadiusOverrideDp = r) }
                        EdgeVisionOverlayController.show(context, durationMs = 2600L)
                        ToolExecutionResult("Screen glow corner radius updated to ${if (r < 0f) "Auto" else "${r.toInt()}dp"}.", "Corner radius updated")
                    }
                    "voice_trigger" -> {
                        val b = value.toBooleanStrictOrNull() ?: return invalidValue(key, value)
                        EdgeVisionRepository.update(context) { it.copy(triggerOnVoiceListening = b) }
                        ToolExecutionResult("Voice listening edge glow trigger turned ${if (b) "ON" else "OFF"}.", "Voice glow ${if (b) "ON" else "OFF"}")
                    }
                    "enabled" -> {
                        val b = value.toBooleanStrictOrNull() ?: return invalidValue(key, value)
                        EdgeVisionRepository.update(context) { it.copy(enabled = b) }
                        ToolExecutionResult("Screen edge glow turned ${if (b) "ON" else "OFF"}.", "Edge ${if (b) "ON" else "OFF"}")
                    }
                    "thickness" -> {
                        val f = value.toFloatOrNull()?.coerceIn(2f, 8f) ?: return invalidValue(key, value)
                        EdgeVisionRepository.update(context) { it.copy(thicknessDp = f) }
                        ToolExecutionResult("Edge line thickness set to ${f}dp.", "Thickness ${f}dp")
                    }
                    "speed" -> {
                        val f = value.toFloatOrNull()?.coerceIn(0.4f, 2.5f) ?: return invalidValue(key, value)
                        EdgeVisionRepository.update(context) { it.copy(speedMultiplier = f) }
                        ToolExecutionResult("Edge animation speed set to ${f}x.", "Speed ${f}x")
                    }
                    "color" -> {
                        val hex = parseColorHex(value) ?: return invalidValue(key, value)
                        EdgeVisionRepository.update(context) { it.copy(customPrimaryHex = hex) }
                        ToolExecutionResult("Edge neon color updated to $value.", "Color -> $value")
                    }
                    else -> ToolExecutionResult("Unsupported edge setting '$key'. Use enabled, thickness, speed, or color.", "Invalid key", isError = true)
                }
            }

            "preview_edge_style" -> {
                val raw = readStyleArg(args)
                val style = if (raw.isNullOrBlank()) {
                    EdgeStyleRegistry.getOrDefault(EdgeVisionRepository.settingsFlow.value.activeStyleId)
                } else {
                    EdgeStyleRegistry.findByIdOrName(raw)
                        ?: return ToolExecutionResult("Unknown edge style '$raw'.", "Unknown edge style", isError = true)
                }
                val ok = EdgeVisionOverlayController.show(context, durationMs = 4000L, overrideStyleId = style.id)
                ToolExecutionResult(
                    responseText = if (ok) "Previewing ${style.name} around your screen edges." else "Enable 'Display over other apps' permission first.",
                    chatNotice = if (ok) "Edge preview: ${style.name}" else "Permission needed",
                    isError = !ok
                )
            }

            else -> ToolExecutionResult("Unknown overlay tool: $toolName", "Unknown tool", isError = true)
        }
    }

    private fun readStyleArg(args: JsonObject): String {
        for (k in listOf("style_id", "style", "name", "preset")) {
            val v = args[k]?.jsonPrimitive?.contentOrNull?.trim()
            if (!v.isNullOrBlank()) return v
        }
        return ""
    }

    internal fun shouldCyclePreset(raw: String?): Boolean {
        val norm = raw?.trim()?.lowercase().orEmpty()
        return norm.isEmpty() || norm in setOf("next", "change", "switch", "cycle", "random", "badlo")
    }

    internal fun <T> pickNextPreset(currentId: String, items: List<T>, idOf: (T) -> String): T? {
        if (items.isEmpty()) return null
        val idx = items.indexOfFirst { idOf(it) == currentId }
        return if (idx < 0) items.first() else items[(idx + 1) % items.size]
    }

    private fun handleOverlaySettingUpdate(context: Context, key: String, value: String): ToolExecutionResult {
        return when (key) {
            "color", "accent_color" -> {
                val hex = parseColorHex(value) ?: return invalidValue(key, value)
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(primaryColorHex = hex) }
                ToolExecutionResult("Overlay color updated to $value.", "Color -> $value")
            }
            "height", "sheet_height" -> {
                val h = when (value.lowercase()) {
                    "small", "chhoti", "compact" -> OverlaySheetHeight.SMALL
                    "medium", "normal" -> OverlaySheetHeight.MEDIUM
                    "large", "badi", "tall" -> OverlaySheetHeight.LARGE
                    else -> return invalidValue(key, value)
                }
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(sheetHeight = h) }
                ToolExecutionResult("Overlay sheet height set to ${h.label}.", "Height -> ${h.label}")
            }
            "waveform" -> {
                val wf = when (value.lowercase()) {
                    "bars" -> OverlayWaveformType.BARS
                    "line" -> OverlayWaveformType.LINE
                    "dots" -> OverlayWaveformType.DOTS
                    "circular", "circle" -> OverlayWaveformType.CIRCULAR
                    else -> return invalidValue(key, value)
                }
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(waveformType = wf) }
                ToolExecutionResult("Waveform changed to ${wf.label}.", "Waveform -> ${wf.label}")
            }
            "glow" -> {
                val g = value.toFloatOrNull()?.coerceIn(0f, 1f) ?: return invalidValue(key, value)
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(glowIntensity = g) }
                ToolExecutionResult("Overlay glow set to ${(g * 100).toInt()}%.", "Glow -> ${(g * 100).toInt()}%")
            }
            "animation_speed", "speed" -> {
                val s = value.toFloatOrNull()?.coerceIn(0.5f, 2.2f) ?: return invalidValue(key, value)
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(animationSpeed = s) }
                ToolExecutionResult("Animation speed set to ${s}x.", "Speed -> ${s}x")
            }
            "timeout", "auto_dismiss" -> {
                val sec = value.toIntOrNull()?.coerceIn(3, 20) ?: return invalidValue(key, value)
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(autoDismissSeconds = sec) }
                ToolExecutionResult("Auto-dismiss timeout set to ${sec}s.", "Timeout -> ${sec}s")
            }
            "sound" -> {
                val b = value.toBooleanStrictOrNull() ?: return invalidValue(key, value)
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(soundEnabled = b) }
                ToolExecutionResult("Overlay sound turned ${if (b) "ON" else "OFF"}.", "Sound ${if (b) "ON" else "OFF"}")
            }
            "haptic" -> {
                val b = value.toBooleanStrictOrNull() ?: return invalidValue(key, value)
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(hapticEnabled = b) }
                ToolExecutionResult("Overlay haptic turned ${if (b) "ON" else "OFF"}.", "Haptic ${if (b) "ON" else "OFF"}")
            }
            "dim", "background_dim" -> {
                val b = value.toBooleanStrictOrNull() ?: return invalidValue(key, value)
                OverlaySettingsRepository.updateActiveStyleConfig(context) { it.copy(backgroundDimEnabled = b) }
                ToolExecutionResult("Background dim turned ${if (b) "ON" else "OFF"}.", "Dim ${if (b) "ON" else "OFF"}")
            }
            else -> ToolExecutionResult(
                "Unsupported overlay setting '$key'. Use color, height, waveform, glow, speed, timeout, sound, haptic, or dim.",
                "Invalid key",
                isError = true
            )
        }
    }

    private fun invalidValue(key: String, value: String) = ToolExecutionResult(
        responseText = "Invalid value '$value' for '$key'.",
        chatNotice = "Invalid value",
        isError = true
    )

    private fun parseColorHex(raw: String): Long? {
        return when (raw.lowercase().trim()) {
            "red", "laal" -> 0xFFFF1744L
            "cyan" -> 0xFF00E5FFL
            "blue", "neela" -> 0xFF2979FFL
            "green", "hara" -> 0xFF39FF14L
            "purple", "violet" -> 0xFFA855F7L
            "pink", "magenta" -> 0xFFEC4899L
            "gold", "yellow", "peela" -> 0xFFFFD600L
            "orange" -> 0xFFFF6D00L
            "white", "safed" -> 0xFFFFFFFFL
            else -> {
                val cleaned = raw.removePrefix("#").trim()
                when (cleaned.length) {
                    6 -> cleaned.toLongOrNull(16)?.let { 0xFF000000L or it }
                    8 -> cleaned.toLongOrNull(16)
                    else -> null
                }
            }
        }
    }
}
