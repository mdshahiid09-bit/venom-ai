package com.venomai.free.shortcuts

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Pure-JVM catalog, models, mutations, and JSON serialization for Venom AI Shortcuts Hub.
 * Zero Android imports so every rule is 100% unit-testable on the JVM.
 */
enum class ShortcutKind(val wire: String) {
    APP_SECTION("APP_SECTION"),
    VOICE_COMMAND("VOICE_COMMAND");

    companion object {
        fun fromWire(raw: String?): ShortcutKind =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: APP_SECTION
    }
}

enum class ShortcutIconKey(val wire: String, val label: String) {
    GRID("GRID", "Grid"),
    MIC("MIC", "Voice"),
    SPARK("SPARK", "Spark"),
    LAB("LAB", "Lab"),
    NOTES("NOTES", "Notes"),
    SETTINGS("SETTINGS", "Settings"),
    SHIELD("SHIELD", "Shield"),
    BOLT("BOLT", "Bolt"),
    CHAT("CHAT", "Chat"),
    EYE("EYE", "Vision"),
    CAMERA("CAMERA", "Camera"),
    KEY("KEY", "Key");

    companion object {
        fun fromWire(raw: String?): ShortcutIconKey =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: GRID
    }
}

data class ShortcutItem(
    val id: String,
    val label: String,
    val subtitle: String,
    val kind: ShortcutKind,
    val targetKey: String,
    val iconKey: ShortcutIconKey
)

data class SectionTarget(
    val key: String,
    val label: String,
    val category: String,
    val iconKey: ShortcutIconKey
)

object ShortcutsCatalog {

    const val MAX_PINNED_SHORTCUTS = 24

    val ALL_SECTION_TARGETS: List<SectionTarget> = listOf(
        SectionTarget("voice_studio", "Voice Studio", "Voice & Persona", ShortcutIconKey.MIC),
        SectionTarget("girlfriend_mode", "Girlfriend Mode", "Voice & Persona", ShortcutIconKey.SPARK),
        SectionTarget("venom_lab", "Venom Lab", "Labs & Tools", ShortcutIconKey.LAB),
        SectionTarget("venom_alarm", "Venom Alarm Studio", "Labs & Tools", ShortcutIconKey.BOLT),
        SectionTarget("venom_notes", "Venom Notes", "Productivity", ShortcutIconKey.NOTES),
        SectionTarget("models", "AI Models", "AI & Brain", ShortcutIconKey.BOLT),
        SectionTarget("mode_voices", "Mode & Voices", "Voice & Persona", ShortcutIconKey.MIC),
        SectionTarget("interrupt_barge_in", "Interrupt & Barge-In", "Voice & Persona", ShortcutIconKey.MIC),
        SectionTarget("venom_mood", "Venom Mood Studio", "Voice & Persona", ShortcutIconKey.SPARK),
        SectionTarget("thermal_cooling", "Thermal Cooling", "Performance", ShortcutIconKey.BOLT),
        SectionTarget("ultra_battery_saver", "Ultra Battery Saver", "Performance", ShortcutIconKey.BOLT),
        SectionTarget("my_skills", "My Skills", "Labs & Tools", ShortcutIconKey.SPARK),
        SectionTarget("venom_keyboard", "Venom Keyboard", "Labs & Tools", ShortcutIconKey.KEY),
        SectionTarget("advance_brain", "Advance Brain", "AI & Brain", ShortcutIconKey.BOLT),
        SectionTarget("personal_info", "Personal Info", "AI & Brain", ShortcutIconKey.NOTES),
        SectionTarget("custom_instructions", "Custom Instructions", "AI & Brain", ShortcutIconKey.NOTES),
        SectionTarget("venom_rules", "Venom Rules", "AI & Brain", ShortcutIconKey.SHIELD),
        SectionTarget("voice_macros", "Voice Macros", "Automation", ShortcutIconKey.BOLT),
        SectionTarget("screen_vision_control", "Screen Vision Control", "Vision & HUD", ShortcutIconKey.EYE),
        SectionTarget("screen_vision_glow", "Screen Vision Glow", "Vision & HUD", ShortcutIconKey.EYE),
        SectionTarget("jarvis_hud", "JARVIS HUD Studio", "Vision & HUD", ShortcutIconKey.EYE),
        SectionTarget("customization", "Customization", "Appearance", ShortcutIconKey.SPARK),
        SectionTarget("ui_design_studio", "UI Design Studio", "Appearance", ShortcutIconKey.SPARK),
        SectionTarget("owner_voice_id", "Owner Voice ID", "Security", ShortcutIconKey.SHIELD),
        SectionTarget("owner_face_lock", "Owner Face Lock", "Security", ShortcutIconKey.CAMERA),
        SectionTarget("app_lock_privacy", "App Lock & Privacy", "Security", ShortcutIconKey.SHIELD),
        SectionTarget("caller_id_shield", "Caller ID Shield", "Security", ShortcutIconKey.SHIELD),
        SectionTarget("permissions", "Permissions", "System", ShortcutIconKey.SETTINGS),
        SectionTarget("plans_license", "Plans & License", "Account", ShortcutIconKey.KEY),
        SectionTarget("favorite_contacts", "Favorite Contacts", "Communication", ShortcutIconKey.CHAT),
        SectionTarget("image_generate", "Image Studio", "Media", ShortcutIconKey.CAMERA),
        SectionTarget("chat_history", "Chat History", "Productivity", ShortcutIconKey.CHAT),
        SectionTarget("backup_restore", "Backup & Restore", "System", ShortcutIconKey.SETTINGS),
        SectionTarget("settings_hub", "Settings Hub", "System", ShortcutIconKey.SETTINGS),
        SectionTarget("tab_chat", "Chat", "Main Tabs", ShortcutIconKey.CHAT),
        SectionTarget("tab_memories", "Memory", "Main Tabs", ShortcutIconKey.SPARK),
        SectionTarget("tab_modules", "Modules", "Main Tabs", ShortcutIconKey.LAB)
    )

    val DEFAULT_SHORTCUTS: List<ShortcutItem> = listOf(
        ShortcutItem(
            id = "def_voice_studio",
            label = "Voice Studio",
            subtitle = "Voice & Persona",
            kind = ShortcutKind.APP_SECTION,
            targetKey = "voice_studio",
            iconKey = ShortcutIconKey.MIC
        ),
        ShortcutItem(
            id = "def_girlfriend_mode",
            label = "Girlfriend Mode",
            subtitle = "Voice & Persona",
            kind = ShortcutKind.APP_SECTION,
            targetKey = "girlfriend_mode",
            iconKey = ShortcutIconKey.SPARK
        ),
        ShortcutItem(
            id = "def_venom_lab",
            label = "Venom Lab",
            subtitle = "Labs & Tools",
            kind = ShortcutKind.APP_SECTION,
            targetKey = "venom_lab",
            iconKey = ShortcutIconKey.LAB
        ),
        ShortcutItem(
            id = "def_venom_notes",
            label = "Venom Notes",
            subtitle = "Productivity",
            kind = ShortcutKind.APP_SECTION,
            targetKey = "venom_notes",
            iconKey = ShortcutIconKey.NOTES
        )
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun findSectionTarget(key: String?): SectionTarget? =
        ALL_SECTION_TARGETS.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) }

    fun filterShortcuts(items: List<ShortcutItem>, query: String): List<ShortcutItem> {
        val q = query.trim()
        if (q.isEmpty()) return items
        return items.filter {
            it.label.contains(q, ignoreCase = true) ||
                it.subtitle.contains(q, ignoreCase = true) ||
                it.targetKey.contains(q, ignoreCase = true)
        }
    }

    fun filterSectionTargets(query: String): List<SectionTarget> {
        val q = query.trim()
        if (q.isEmpty()) return ALL_SECTION_TARGETS
        return ALL_SECTION_TARGETS.filter {
            it.label.contains(q, ignoreCase = true) ||
                it.category.contains(q, ignoreCase = true) ||
                it.key.contains(q, ignoreCase = true)
        }
    }

    fun addShortcut(items: List<ShortcutItem>, newItem: ShortcutItem): List<ShortcutItem> {
        val cleanLabel = newItem.label.trim().take(36)
        val cleanTarget = newItem.targetKey.trim()
        if (cleanLabel.isEmpty() || cleanTarget.isEmpty()) return items
        if (items.size >= MAX_PINNED_SHORTCUTS) return items
        if (newItem.kind == ShortcutKind.APP_SECTION &&
            items.any { it.kind == ShortcutKind.APP_SECTION && it.targetKey == cleanTarget }
        ) {
            return items
        }
        val normalized = newItem.copy(
            label = cleanLabel,
            subtitle = newItem.subtitle.trim().take(48),
            targetKey = cleanTarget
        )
        return items + normalized
    }

    fun updateShortcut(items: List<ShortcutItem>, updated: ShortcutItem): List<ShortcutItem> {
        val cleanLabel = updated.label.trim().take(36)
        val cleanTarget = updated.targetKey.trim()
        if (cleanLabel.isEmpty() || cleanTarget.isEmpty()) return items
        return items.map { cur ->
            if (cur.id == updated.id) {
                updated.copy(
                    label = cleanLabel,
                    subtitle = updated.subtitle.trim().take(48),
                    targetKey = cleanTarget
                )
            } else {
                cur
            }
        }
    }

    fun removeShortcut(items: List<ShortcutItem>, id: String): List<ShortcutItem> =
        items.filterNot { it.id == id }

    fun moveShortcut(items: List<ShortcutItem>, id: String, delta: Int): List<ShortcutItem> {
        val idx = items.indexOfFirst { it.id == id }
        if (idx == -1) return items
        val targetIdx = (idx + delta).coerceIn(0, items.lastIndex)
        if (targetIdx == idx) return items
        val mutable = items.toMutableList()
        val item = mutable.removeAt(idx)
        mutable.add(targetIdx, item)
        return mutable
    }

    fun serializeJson(items: List<ShortcutItem>): String {
        val arr: JsonArray = buildJsonArray {
            items.forEach { item ->
                add(buildJsonObject {
                    put("id", JsonPrimitive(item.id))
                    put("label", JsonPrimitive(item.label))
                    put("subtitle", JsonPrimitive(item.subtitle))
                    put("kind", JsonPrimitive(item.kind.wire))
                    put("targetKey", JsonPrimitive(item.targetKey))
                    put("iconKey", JsonPrimitive(item.iconKey.wire))
                })
            }
        }
        return arr.toString()
    }

    fun deserializeJson(raw: String?): List<ShortcutItem> {
        if (raw.isNullOrBlank()) return DEFAULT_SHORTCUTS
        return runCatching {
            val arr = json.parseToJsonElement(raw).jsonArray
            val parsed = arr.mapNotNull { el ->
                val obj: JsonObject = el.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val label = obj["label"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val subtitle = obj["subtitle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val kind = ShortcutKind.fromWire(obj["kind"]?.jsonPrimitive?.contentOrNull)
                val targetKey = obj["targetKey"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val iconKey = ShortcutIconKey.fromWire(obj["iconKey"]?.jsonPrimitive?.contentOrNull)
                if (id.isEmpty() || label.isEmpty() || targetKey.isEmpty()) {
                    null
                } else {
                    ShortcutItem(id, label, subtitle, kind, targetKey, iconKey)
                }
            }
            if (parsed.isEmpty()) DEFAULT_SHORTCUTS else parsed.take(MAX_PINNED_SHORTCUTS)
        }.getOrElse { DEFAULT_SHORTCUTS }
    }
}
