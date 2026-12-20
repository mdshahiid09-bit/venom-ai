package com.venomai.free.skills

/**
 * Progressive Discovery `SKILL.md` parser, serializer, and lightweight index builder.
 * Supports YAML frontmatter (`name`, `description`, `category`, `triggerMode`, `allowedTools`) + Markdown body.
 */
object SkillMarkdownCodec {

    fun toSkillMarkdown(skill: SkillDefinition): String {
        val tools = skill.allowedTools.joinToString(", ") { it.trim() }
        return buildString {
            appendLine("---")
            appendLine("name: ${skill.name.trim()}")
            appendLine("description: ${skill.description.trim()}")
            appendLine("category: ${skill.category.name}")
            appendLine("triggerMode: ${skill.triggerMode.name}")
            appendLine("allowedTools: [$tools]")
            appendLine("---")
            appendLine()
            append(skill.body.trim())
            appendLine()
        }
    }

    fun parseSkillMarkdown(
        raw: String,
        source: SkillSource = SkillSource.IMPORTED,
        nowMs: Long = System.currentTimeMillis()
    ): SkillDefinition? {
        val text = raw.replace("\r\n", "\n").trim()
        if (text.isEmpty()) return null

        val fields = mutableMapOf<String, String>()
        val body: String

        if (text.startsWith("---\n")) {
            val endIdx = text.indexOf("\n---", startIndex = 4)
            if (endIdx > 0) {
                val frontmatter = text.substring(4, endIdx)
                frontmatter.lineSequence().forEach { line ->
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val key = line.substring(0, colon).trim().lowercase()
                        val value = line.substring(colon + 1).trim().trim('"', '\'')
                        if (key.isNotEmpty()) fields[key] = value
                    }
                }
                body = text.substring(endIdx + 4).trim()
            } else {
                body = text
            }
        } else {
            body = text
        }

        val name = fields["name"]?.takeIf { it.isNotBlank() }
            ?: body.lineSequence().firstOrNull { it.startsWith("#") }?.trimStart('#', ' ')?.takeIf { it.isNotBlank() }
            ?: return null
        val description = fields["description"]?.takeIf { it.isNotBlank() }
            ?: "Custom SKILL.md instruction"
        val category = fields["category"]?.uppercase()?.let { cat ->
            runCatching { SkillCategory.valueOf(cat) }.getOrNull()
        } ?: SkillCategory.CUSTOM
        val triggerMode = fields["triggermode"]?.uppercase()?.let { tm ->
            runCatching { SkillTriggerMode.valueOf(tm) }.getOrNull()
        } ?: SkillTriggerMode.AUTO
        val allowedTools = fields["allowedtools"]
            ?.trim('[', ']')
            ?.split(',')
            ?.map { it.trim().trim('"', '\'') }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()

        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "skill-${nowMs}" }
        return SkillDefinition(
            id = if (source == SkillSource.BUILTIN) slug else "${source.name.lowercase()}_$slug",
            name = name,
            description = description,
            category = category,
            triggerMode = triggerMode,
            allowedTools = allowedTools,
            body = body,
            enabled = source != SkillSource.IMPORTED, // Imported skills ALWAYS start OFF until previewed
            source = source,
            needsPreviewBeforeEnable = source == SkillSource.IMPORTED,
            updatedAtMs = nowMs
        )
    }

    /**
     * Lightweight progressive discovery index injected into AI context.
     * Full SKILL.md body is loaded ONLY on demand when matched.
     */
    fun buildIndexPrompt(skills: List<SkillDefinition>): String {
        val active = skills.filter { it.enabled }
        if (active.isEmpty()) return ""
        return buildString {
            appendLine("[ACTIVE SKILLS INDEX — load full SKILL.md on demand]")
            active.forEach { s ->
                appendLine("- ${s.name} [${s.triggerMode.name}]: ${s.description}")
            }
        }.trim()
    }
}
