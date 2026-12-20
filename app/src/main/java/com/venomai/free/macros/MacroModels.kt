package com.venomai.free.macros

import kotlinx.serialization.Serializable

@Serializable
data class MacroStep(
    val id: String = "",
    val toolName: String = "",
    val label: String = "",
    val argsJson: String = "{}"
)

@Serializable
data class VoiceMacro(
    val id: String = "",
    val name: String = "",
    val triggerPhrase: String = "",
    val enabled: Boolean = true,
    val steps: List<MacroStep> = emptyList(),
    val createdAtMs: Long = 0L,
    val lastRunAtMs: Long = 0L,
    val lastRunSummary: String = ""
)

data class MacroStepResult(
    val stepLabel: String,
    val toolName: String,
    val success: Boolean,
    val message: String
)

data class MacroExecutionReport(
    val macroName: String,
    val results: List<MacroStepResult>,
    val allSucceeded: Boolean,
    val summaryText: String
)

data class MacroActionTemplate(
    val toolName: String,
    val label: String,
    val argsJson: String
)

object MacroCatalog {

    val SUPPORTED_ACTIONS: List<MacroActionTemplate> = listOf(
        MacroActionTemplate("set_torch", "Torch ON", """{"on":true}"""),
        MacroActionTemplate("set_torch", "Torch OFF", """{"on":false}"""),
        MacroActionTemplate("set_volume", "Volume 80%", """{"percent":80}"""),
        MacroActionTemplate("set_volume", "Volume 20%", """{"percent":20}"""),
        MacroActionTemplate("set_volume", "Volume Mute (0%)", """{"percent":0}"""),
        MacroActionTemplate("set_brightness", "Brightness 30%", """{"percent":30}"""),
        MacroActionTemplate("set_brightness", "Brightness 80%", """{"percent":80}"""),
        MacroActionTemplate("set_dnd", "DND ON", """{"on":true}"""),
        MacroActionTemplate("set_dnd", "DND OFF", """{"on":false}"""),
        MacroActionTemplate("set_wifi", "Wi-Fi ON", """{"on":true}"""),
        MacroActionTemplate("set_bluetooth", "Bluetooth ON", """{"on":true}"""),
        MacroActionTemplate("dark_mode_tool", "Dark Mode ON", """{"on":true}"""),
        MacroActionTemplate("reading_mode_tool", "Reading Mode ON", """{"on":true}"""),
        MacroActionTemplate("battery_saver_mode_tool", "Battery Saver ON", """{"on":true}"""),
        MacroActionTemplate("open_app", "Open Google Maps", """{"name":"Maps"}""")
    )

    fun defaultMacros(nowMs: Long = System.currentTimeMillis()): List<VoiceMacro> = listOf(
        VoiceMacro(
            id = "preset_night_mode",
            name = "Night Routine",
            triggerPhrase = "night mode chalu karo",
            enabled = true,
            steps = listOf(
                MacroStep("n1", "set_brightness", "Brightness 30%", """{"percent":30}"""),
                MacroStep("n2", "set_volume", "Volume 20%", """{"percent":20}"""),
                MacroStep("n3", "set_dnd", "DND ON", """{"on":true}"""),
                MacroStep("n4", "reading_mode_tool", "Reading Mode ON", """{"on":true}""")
            ),
            createdAtMs = nowMs
        ),
        VoiceMacro(
            id = "preset_focus_mode",
            name = "Focus & Study",
            triggerPhrase = "focus mode on karo",
            enabled = true,
            steps = listOf(
                MacroStep("f1", "set_dnd", "DND ON", """{"on":true}"""),
                MacroStep("f2", "set_volume", "Volume Mute (0%)", """{"percent":0}"""),
                MacroStep("f3", "dark_mode_tool", "Dark Mode ON", """{"on":true}""")
            ),
            createdAtMs = nowMs
        ),
        VoiceMacro(
            id = "preset_driving_prep",
            name = "Driving Prep",
            triggerPhrase = "driving mode chalu karo",
            enabled = true,
            steps = listOf(
                MacroStep("d1", "set_bluetooth", "Bluetooth ON", """{"on":true}"""),
                MacroStep("d2", "set_volume", "Volume 80%", """{"percent":80}"""),
                MacroStep("d3", "open_app", "Open Google Maps", """{"name":"Maps"}""")
            ),
            createdAtMs = nowMs
        )
    )
}
