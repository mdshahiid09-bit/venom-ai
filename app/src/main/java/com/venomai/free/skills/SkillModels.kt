package com.venomai.free.skills

import kotlinx.serialization.Serializable

@Serializable
enum class SkillTriggerMode(val label: String) {
    AUTO("Auto"),
    ASK("Ask"),
    MANUAL("Manual")
}

@Serializable
enum class SkillCategory(val label: String) {
    CODING("Coding"),
    AUTOMATION("Automation"),
    RESEARCH("Research"),
    PRODUCTIVITY("Productivity"),
    CUSTOM("Custom")
}

@Serializable
enum class SkillSource(val label: String) {
    BUILTIN("Built-in"),
    CUSTOM("Custom"),
    IMPORTED("Imported")
}

@Serializable
data class SkillDefinition(
    val id: String,
    val name: String,
    val description: String,
    val category: SkillCategory = SkillCategory.CUSTOM,
    val triggerMode: SkillTriggerMode = SkillTriggerMode.AUTO,
    val allowedTools: List<String> = emptyList(),
    val body: String = "",
    val enabled: Boolean = true,
    val source: SkillSource = SkillSource.CUSTOM,
    val isPremium: Boolean = false,
    val needsPreviewBeforeEnable: Boolean = false,
    val updatedAtMs: Long = 0L
)

enum class SkillRiskAction(val label: String, val alwaysConfirm: Boolean) {
    TERMINAL("Terminal Command", false),
    FILE_WRITE("File Write", false),
    MESSAGING("Messages / WhatsApp / Email", false),
    INTERNET("Internet Fetch", false),
    DELETE("Delete Action", true)
}

enum class SkillPermissionDecision {
    ALLOW_ONCE,
    ALLOW_SESSION,
    DENY
}

data class SkillScanResult(
    val ok: Boolean,
    val reason: String = ""
)

data class SkillImportResult(
    val ok: Boolean,
    val skill: SkillDefinition? = null,
    val error: String = ""
)
