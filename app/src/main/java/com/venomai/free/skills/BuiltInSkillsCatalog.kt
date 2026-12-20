package com.venomai.free.skills

/**
 * Locked Built-in Skills catalog (NO Android App builder skill per blueprint).
 */
object BuiltInSkillsCatalog {
    val all: List<SkillDefinition> = listOf(
        SkillDefinition(
            id = "website-builder",
            name = "Website Builder",
            description = "Build clean, responsive HTML/CSS/JS websites, landing pages, and web tools step by step.",
            category = SkillCategory.CODING,
            triggerMode = SkillTriggerMode.AUTO,
            allowedTools = listOf("file_write", "terminal"),
            body = """
                # Website Builder
                1. Plan clean responsive layout (mobile-first CSS grid/flex).
                2. Write semantic HTML5, modern CSS variables, and lightweight vanilla JS.
                3. Verify links, contrast, responsiveness, and zero console errors before finishing.
            """.trimIndent(),
            enabled = true,
            source = SkillSource.BUILTIN
        ),
        SkillDefinition(
            id = "github-actions-build",
            name = "GitHub Actions Build",
            description = "Inspect CI workflow runs, diagnose failed build steps, and suggest minimal verified fixes.",
            category = SkillCategory.AUTOMATION,
            triggerMode = SkillTriggerMode.ASK,
            allowedTools = listOf("internet", "terminal"),
            body = """
                # GitHub Actions Build
                1. Fetch the failing workflow run and pinpoint the exact failed step.
                2. Read compiler/test error lines verbatim without guessing.
                3. Propose the smallest safe fix on a feature branch and re-verify CI green.
            """.trimIndent(),
            enabled = true,
            source = SkillSource.BUILTIN
        ),
        SkillDefinition(
            id = "bug-fix",
            name = "Bug Fix",
            description = "Reproduce crashes, trace root causes cleanly, apply minimal patches, and add regression tests.",
            category = SkillCategory.CODING,
            triggerMode = SkillTriggerMode.AUTO,
            allowedTools = listOf("file_write", "terminal"),
            body = """
                # Bug Fix
                1. Reproduce the issue from logs or stacktrace.
                2. Isolate the single root cause without refactoring unrelated code.
                3. Apply a minimal patch and write a focused unit test to lock the fix.
            """.trimIndent(),
            enabled = true,
            source = SkillSource.BUILTIN
        )
    )
}
