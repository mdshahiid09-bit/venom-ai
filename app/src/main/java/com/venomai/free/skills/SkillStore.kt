package com.venomai.free.skills

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Local privacy-first persistence for Venom Skills + Custom Skills.
 * Code-level limits:
 * - Free plan: Built-in skills + max 2 Custom Skills
 * - Paid plans (PRO / MAX / Admin): Unlimited Custom Skills + .md/.zip Import & Export
 */
class SkillStore(
    private val prefs: SharedPreferences? = null
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var customSkills: List<SkillDefinition> = loadCustom()

    @Volatile
    private var disabledBuiltInIds: Set<String> = loadDisabledBuiltIns()

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    fun listAll(): List<SkillDefinition> {
        val builtins = BuiltInSkillsCatalog.all.map { b ->
            b.copy(enabled = !disabledBuiltInIds.contains(b.id))
        }
        return builtins + customSkills.sortedByDescending { it.updatedAtMs }
    }

    fun customCount(): Int = customSkills.size

    fun buildAiContextIndex(): String = SkillMarkdownCodec.buildIndexPrompt(listAll())

    fun findByQuery(query: String): List<SkillDefinition> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return listAll()
        return listAll().filter {
            it.name.lowercase().contains(q) ||
                it.description.lowercase().contains(q) ||
                it.category.label.lowercase().contains(q)
        }
    }

    fun upsertCustom(skill: SkillDefinition, isPaidPlan: Boolean): SkillImportResult {
        val scan = SkillSecurityGuard.scanContent(skill)
        if (!scan.ok) return SkillImportResult(false, error = scan.reason)

        val existingIdx = customSkills.indexOfFirst { it.id == skill.id }
        if (existingIdx < 0 && !isPaidPlan && customSkills.size >= FREE_CUSTOM_LIMIT) {
            return SkillImportResult(
                false,
                error = "Free plan allows max $FREE_CUSTOM_LIMIT custom skills. Upgrade to PRO/MAX for unlimited skills."
            )
        }
        val clean = skill.copy(
            name = skill.name.trim(),
            description = skill.description.trim(),
            updatedAtMs = System.currentTimeMillis()
        )
        customSkills = customSkills.filterNot { it.id == clean.id } + clean
        persistCustom()
        return SkillImportResult(true, skill = clean)
    }

    fun setEnabled(skillId: String, enabled: Boolean): SkillScanResult {
        val builtIn = BuiltInSkillsCatalog.all.firstOrNull { it.id == skillId }
        if (builtIn != null) {
            disabledBuiltInIds = if (enabled) {
                disabledBuiltInIds - skillId
            } else {
                disabledBuiltInIds + skillId
            }
            persistDisabledBuiltIns()
            return SkillScanResult(true)
        }
        val target = customSkills.firstOrNull { it.id == skillId }
            ?: return SkillScanResult(false, "Skill not found.")
        customSkills = customSkills.map {
            if (it.id == skillId) {
                it.copy(enabled = enabled, needsPreviewBeforeEnable = if (enabled) false else it.needsPreviewBeforeEnable)
            } else it
        }
        persistCustom()
        return SkillScanResult(true)
    }

    fun deleteCustom(skillId: String): Boolean {
        if (BuiltInSkillsCatalog.all.any { it.id == skillId }) return false
        val before = customSkills.size
        customSkills = customSkills.filterNot { it.id == skillId }
        if (customSkills.size != before) {
            persistCustom()
            return true
        }
        return false
    }

    fun importFromMarkdown(raw: String, isPaidPlan: Boolean): SkillImportResult {
        if (!isPaidPlan) {
            return SkillImportResult(false, error = "Import/Export .md & .zip requires PRO, MAX, or Admin plan.")
        }
        val parsed = SkillMarkdownCodec.parseSkillMarkdown(raw, source = SkillSource.IMPORTED)
            ?: return SkillImportResult(false, error = "Invalid SKILL.md format (missing name).")
        val lockedOff = parsed.copy(enabled = false, needsPreviewBeforeEnable = true)
        return upsertCustom(lockedOff, isPaidPlan = true)
    }

    fun importFromZipBytes(zipBytes: ByteArray, isPaidPlan: Boolean): SkillImportResult {
        if (!isPaidPlan) {
            return SkillImportResult(false, error = "Import/Export .md & .zip requires PRO, MAX, or Admin plan.")
        }
        val extracted = SkillSecurityGuard.extractSkillMarkdownFromZip(zipBytes)
        val md = extracted.getOrElse { return SkillImportResult(false, error = it.message ?: "Invalid ZIP archive.") }
        return importFromMarkdown(md, isPaidPlan = true)
    }

    fun exportMarkdown(skill: SkillDefinition): String = SkillMarkdownCodec.toSkillMarkdown(skill)

    private fun loadCustom(): List<SkillDefinition> {
        val raw = prefs?.getString(KEY_CUSTOM_SKILLS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<SkillDefinition>>(raw) }.getOrDefault(emptyList())
    }

    private fun loadDisabledBuiltIns(): Set<String> {
        val raw = prefs?.getString(KEY_DISABLED_BUILTINS, null) ?: return emptySet()
        return runCatching { json.decodeFromString<Set<String>>(raw) }.getOrDefault(emptySet())
    }

    private fun persistCustom() {
        val p = prefs ?: return
        runCatching { p.edit().putString(KEY_CUSTOM_SKILLS, json.encodeToString(customSkills)).apply() }
    }

    private fun persistDisabledBuiltIns() {
        val p = prefs ?: return
        runCatching { p.edit().putString(KEY_DISABLED_BUILTINS, json.encodeToString(disabledBuiltInIds)).apply() }
    }

    companion object {
        const val FREE_CUSTOM_LIMIT = 2
        private const val PREFS_NAME = "venom_skills_store_v1"
        private const val KEY_CUSTOM_SKILLS = "custom_skills_json_v1"
        private const val KEY_DISABLED_BUILTINS = "disabled_builtins_json_v1"
    }
}

object SkillRuntime {
    @Volatile private var storeRef: SkillStore? = null
    val permissionGuard: SkillPermissionGuard = SkillPermissionGuard()

    fun store(context: Context): SkillStore {
        return storeRef ?: synchronized(this) {
            storeRef ?: SkillStore(context.applicationContext).also { storeRef = it }
        }
    }
}
