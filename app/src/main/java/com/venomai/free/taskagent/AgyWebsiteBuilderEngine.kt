package com.venomai.free.taskagent

import java.io.File

enum class WebsiteTechStack(val label: String, val badge: String) {
    STATIC_HTML("HTML / CSS / JS", "HTML/CSS/JS"),
    REACT_VITE_TAILWIND("React + Vite + Tailwind", "React/Vite")
}

data class WebsiteQualityIssue(
    val file: String,
    val severity: String, // "ERROR" or "WARN"
    val message: String
)

data class WebsiteQualityReport(
    val passed: Boolean,
    val issues: List<WebsiteQualityIssue>,
    val filesChecked: Int,
    val retryHint: String = ""
)

/**
 * Pure-JVM Website Builder intelligence for Agy:
 * - Path sanitization under /storage/emulated/0/VenomProjects/<project-name>/
 * - Vague vs clear website prompt detection + 3-question clarification payload
 * - Smart tech stack auto-pick (HTML/CSS/JS vs React/Vite + Tailwind)
 * - Mandatory studio design standards + parallel subagent build guidance
 * - Automatic HTML/CSS/JS syntax, broken local image/link, and placeholder validation
 * - Concise GitHub Pages / Netlify / Vercel deploy guide generator
 */
object AgyWebsiteBuilderEngine {
    const val DEFAULT_PROJECTS_ROOT = "/storage/emulated/0/VenomProjects"
    const val MAX_AUTO_FIX_RETRIES = 2

    private val WEBSITE_KEYWORDS = listOf(
        "website", "web app", "webapp", "webpage", "landing page", "portfolio",
        "dashboard", "store", "ecommerce", "e-commerce", "blog", "saas", "site bana",
        "html", "css", "react", "vite", "tailwind"
    )

    private val COMPLEX_STACK_KEYWORDS = listOf(
        "react", "vite", "tailwind", "dashboard", "multi-page", "multipage", "multi page",
        "ecommerce", "e-commerce", "online store", "shop", "cart", "checkout", "admin panel",
        "saas", "web app", "webapp", "authentication", "login", "signup", "crud", "booking",
        "social", "chat app", "kanban", "analytics"
    )

    private val CLEAR_TOPIC_KEYWORDS = listOf(
        "portfolio", "restaurant", "cafe", "coffee", "gym", "fitness", "salon", "clinic",
        "hospital", "school", "college", "agency", "startup", "saas", "dashboard", "store",
        "shop", "ecommerce", "e-commerce", "blog", "travel", "hotel", "music", "photography",
        "wedding", "bakery", "nike", "shoe", "clothes", "fashion", "watch", "crypto", "ai",
        "weather", "calculator", "todo", "notes", "resume", "cv", "profile", "gaming", "game",
        "news", "recipe", "food", "pizza", "burger", "car", "real estate", "property", "course",
        "landing page", "pricing", "dark", "neon", "minimal", "modern"
    )

    private val VAGUE_EXACT_PHRASES = setOf(
        "ek website banao", "website banao", "ek site banao", "site banao",
        "build a website", "make a website", "create a website", "make me a website",
        "build website", "create website", "ek web app banao", "new website", "naya website"
    )

    private val BROKEN_PLACEHOLDER_PATTERNS = listOf(
        "via.placeholder.com",
        "placeholder.com/",
        "example.com/image",
        "lorem ipsum",
        "TODO:",
        "FIXME:"
    )

    fun isWebsiteBuildPrompt(prompt: String): Boolean {
        val lower = prompt.trim().lowercase()
        if (lower.length < 6) return false
        return WEBSITE_KEYWORDS.any { it in lower }
    }

    /**
     * Returns true ONLY for genuinely vague requests like "ek website banao" or "build a website".
     * Clear prompts with a topic, brand, page list, or style start building immediately.
     */
    fun isVagueWebsitePrompt(prompt: String): Boolean {
        val clean = prompt.trim().lowercase().replace(Regex("\\s+"), " ")
        if (!isWebsiteBuildPrompt(clean)) return false
        if (clean in VAGUE_EXACT_PHRASES) return true
        val words = clean.split(" ").filter { it.isNotBlank() }
        val hasSpecificTopic = CLEAR_TOPIC_KEYWORDS.any { clean.contains(it) }
        return words.size <= 4 && !hasSpecificTopic
    }

    fun selectTechStack(prompt: String): WebsiteTechStack {
        val lower = prompt.trim().lowercase()
        return if (COMPLEX_STACK_KEYWORDS.any { lower.contains(it) }) {
            WebsiteTechStack.REACT_VITE_TAILWIND
        } else {
            WebsiteTechStack.STATIC_HTML
        }
    }

    fun sanitizeProjectSlug(raw: String): String {
        val withoutTraversal = raw
            .replace("..", " ")
            .replace('/', ' ')
            .replace('\\', ' ')
            .lowercase()
            .replace(Regex("""\b(ek|bana|banao|build|make|create|new|naya|nayi|for|me|a|an|the|website|site|web\s+app|please|karo|do)\b"""), " ")
        val slug = withoutTraversal
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(36)
            .trimEnd('-')
        return slug.ifBlank { "venom-site" }
    }

    fun resolveWebsiteWorkspaceDir(
        prompt: String,
        activeWebsiteProjectDir: String?,
        projectsRootDir: String = DEFAULT_PROJECTS_ROOT
    ): Pair<String, Boolean> {
        if (!activeWebsiteProjectDir.isNullOrBlank() &&
            WebsiteBuilderHelper.isFollowUpEditIntent(prompt, activeWebsiteProjectDir)
        ) {
            return activeWebsiteProjectDir to true
        }
        val root = projectsRootDir.trim().trimEnd('/').ifBlank { DEFAULT_PROJECTS_ROOT }
        val slug = sanitizeProjectSlug(prompt)
        return "$root/$slug" to false
    }

    fun buildClarificationInterview(originalPrompt: String): AgyInterviewPayload {
        return AgyInterviewPayload(
            id = "web_clarify_${System.currentTimeMillis()}",
            question = "Kis type ki website banani hai?",
            options = listOf(
                AgyInterviewOption("portfolio", "Portfolio / Personal"),
                AgyInterviewOption("business", "Business Landing Page"),
                AgyInterviewOption("store", "E-Commerce Store"),
                AgyInterviewOption("dashboard", "SaaS / Dashboard App")
            ),
            stepIndex = 1,
            totalSteps = 3,
            allowCustomText = true,
            rawSourcePrompt = originalPrompt
        )
    }

    fun buildFollowUpClarificationStep(
        stepIndex: Int,
        originalPrompt: String,
        previousAnswers: Map<String, String>
    ): AgyInterviewPayload? {
        return when (stepIndex) {
            2 -> AgyInterviewPayload(
                id = "web_clarify_style_${System.currentTimeMillis()}",
                question = "Kaunsa visual theme & vibe chahiye?",
                options = listOf(
                    AgyInterviewOption("dark_glass", "Dark Obsidian Glass"),
                    AgyInterviewOption("light_minimal", "Clean Light Minimal"),
                    AgyInterviewOption("bold_neon", "Modern Neon Accent"),
                    AgyInterviewOption("warm_luxury", "Warm Editorial Luxury")
                ),
                stepIndex = 2,
                totalSteps = 3,
                allowCustomText = true,
                rawSourcePrompt = originalPrompt
            )
            3 -> AgyInterviewPayload(
                id = "web_clarify_stack_${System.currentTimeMillis()}",
                question = "Kaunse key features aur tech stack rakhein?",
                options = listOf(
                    AgyInterviewOption("html_fast", "Fast HTML/CSS/JS (instant preview)"),
                    AgyInterviewOption("react_multi", "React/Vite + Tailwind (multi-page)"),
                    AgyInterviewOption("contact_faq", "Contact Form + Pricing + FAQ"),
                    AgyInterviewOption("auto_best", "Auto-pick best for this site")
                ),
                stepIndex = 3,
                totalSteps = 3,
                allowCustomText = true,
                rawSourcePrompt = originalPrompt
            )
            else -> null
        }
    }

    fun buildWebsiteBuilderDirectives(
        userPrompt: String,
        targetProjectDir: String,
        techStack: WebsiteTechStack,
        isInPlaceEdit: Boolean
    ): String {
        val stackBlock = if (techStack == WebsiteTechStack.REACT_VITE_TAILWIND) {
            "TECH STACK: React + Vite + Tailwind CSS inside `$targetProjectDir`. Spawn parallel subagents (UI Components + Logic/State + Polish/Responsive) for multi-page/complex modules, merge cleanly, run `npm install && npm run build`, and verify `$targetProjectDir/dist/index.html` exists with 0 errors."
        } else {
            "TECH STACK: Clean static HTML/CSS/JS (`index.html`, `styles.css`, `app.js`) inside `$targetProjectDir` for instant zero-build mobile preview."
        }
        val modeLine = if (isInPlaceEdit) {
            "EDIT IN-PLACE ONLY inside `$targetProjectDir`. Modify only affected files; do NOT recreate the project."
        } else {
            "Create all project files cleanly inside `$targetProjectDir`."
        }
        return buildString {
            appendLine(userPrompt.trim())
            appendLine()
            appendLine("[AGY WEBSITE BUILDER STANDARDS]")
            appendLine("- $modeLine")
            appendLine("- $stackBlock")
            appendLine("- DESIGN: Mobile-first responsive (phone, tablet, desktop), smooth animations, subtle glassmorphism/shadows, hover states & micro-interactions, built-in working Dark/Light toggle, Google Fonts typography with accessible contrast.")
            appendLine("- ASSETS: Use real matching AI-generated images saved inside `$targetProjectDir/assets/` plus crisp inline SVG icons/illustrations (ZERO broken image URLs, ZERO placeholder.com, ZERO triangle spam).")
            appendLine("- INTERACTIVITY: Every button, nav menu, filter, form, modal, and theme toggle must work properly (ZERO dead/dummy buttons).")
            appendLine("- QUALITY CHECK: Before finishing, validate HTML/CSS/JS syntax, verify every local `<img src>` / `<script src>` / `<link href>` resolves, and fix any console errors (max 2 self-fix passes).")
            appendLine("- INTERVIEW PROTOCOL: Only if a critical requirement is truly missing, emit a fenced block:")
            appendLine("```venom-interview")
            appendLine("""{"question":"Your concise question","options":["Option A","Option B","Option C"]}""")
            appendLine("```")
        }.trim()
    }

    fun validateWebsiteProject(projectDir: File): WebsiteQualityReport {
        val previewRoot = WebsiteBuilderHelper.resolveVerifiedPreviewRoot(projectDir)
            ?: return WebsiteQualityReport(
                passed = false,
                issues = listOf(WebsiteQualityIssue("index.html", "ERROR", "Missing non-empty index.html in project or dist/ folder.")),
                filesChecked = 0,
                retryHint = "Create a valid non-empty index.html inside ${projectDir.absolutePath} (or dist/index.html for React/Vite)."
            )

        val collected = linkedMapOf<String, String>()
        val targetExts = setOf("html", "htm", "css", "js", "mjs")
        previewRoot.walkTopDown()
            .maxDepth(4)
            .filter { file ->
                file.isFile &&
                    !file.absolutePath.contains("/node_modules/") &&
                    !file.absolutePath.contains("/.git/") &&
                    file.extension.lowercase() in targetExts &&
                    file.length() <= 512_000L
            }
            .take(40)
            .forEach { file ->
                val rel = file.relativeTo(previewRoot).path.replace('\\', '/')
                collected[rel] = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
            }

        val existingRelPaths = previewRoot.walkTopDown()
            .maxDepth(4)
            .filter { it.isFile && !it.absolutePath.contains("/node_modules/") && !it.absolutePath.contains("/.git/") }
            .take(120)
            .map { it.relativeTo(previewRoot).path.replace('\\', '/').lowercase() }
            .toSet()

        return validateWebsiteFiles(collected, existingRelPaths)
    }

    fun validateWebsiteFiles(
        files: Map<String, String>,
        allExistingRelativePaths: Set<String>? = null
    ): WebsiteQualityReport {
        val issues = mutableListOf<WebsiteQualityIssue>()
        val existingLower = (allExistingRelativePaths ?: files.keys.map { it.lowercase() }.toSet())

        val htmlEntry = files.entries.firstOrNull { it.key.equals("index.html", ignoreCase = true) }
        if (htmlEntry == null || htmlEntry.value.isBlank()) {
            issues += WebsiteQualityIssue("index.html", "ERROR", "Missing or empty index.html.")
        }

        files.forEach { (relPath, content) ->
            val lowerPath = relPath.lowercase()
            val lowerContent = content.lowercase()

            BROKEN_PLACEHOLDER_PATTERNS.forEach { pattern ->
                if (lowerContent.contains(pattern.lowercase())) {
                    issues += WebsiteQualityIssue(relPath, "WARN", "Contains placeholder/unfinished marker: $pattern")
                }
            }

            when {
                lowerPath.endsWith(".html") || lowerPath.endsWith(".htm") -> {
                    if (!lowerContent.contains("<html") || !lowerContent.contains("</html>")) {
                        issues += WebsiteQualityIssue(relPath, "ERROR", "Unclosed or missing <html> tag.")
                    }
                    if (!lowerContent.contains("viewport")) {
                        issues += WebsiteQualityIssue(relPath, "WARN", "Missing responsive viewport meta tag.")
                    }
                    if (Regex("<script\\b", RegexOption.IGNORE_CASE).findAll(content).count() !=
                        Regex("</script>", RegexOption.IGNORE_CASE).findAll(content).count()
                    ) {
                        issues += WebsiteQualityIssue(relPath, "ERROR", "Mismatched <script> / </script> tags.")
                    }
                    if (Regex("<style\\b", RegexOption.IGNORE_CASE).findAll(content).count() !=
                        Regex("</style>", RegexOption.IGNORE_CASE).findAll(content).count()
                    ) {
                        issues += WebsiteQualityIssue(relPath, "ERROR", "Mismatched <style> / </style> tags.")
                    }
                    // Scan local relative src / href assets
                    val assetRefRegex = Regex("""<(?:img|script|link)\b[^>]*(?:src|href)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    assetRefRegex.findAll(content).forEach { m ->
                        val ref = m.groupValues[1].trim()
                        val isLocal = ref.isNotEmpty() &&
                            !ref.startsWith("http://", true) &&
                            !ref.startsWith("https://", true) &&
                            !ref.startsWith("data:", true) &&
                            !ref.startsWith("#") &&
                            !ref.startsWith("mailto:", true) &&
                            !ref.startsWith("tel:", true) &&
                            !ref.startsWith("//")
                        if (isLocal) {
                            val normalized = ref.substringBefore('?').substringBefore('#').removePrefix("./").removePrefix("/").lowercase()
                            if (normalized.isNotEmpty() && normalized !in existingLower) {
                                issues += WebsiteQualityIssue(relPath, "ERROR", "Broken local asset/link reference: $ref")
                            }
                        }
                    }
                }
                lowerPath.endsWith(".css") -> {
                    val opens = content.count { it == '{' }
                    val closes = content.count { it == '}' }
                    if (opens != closes) {
                        issues += WebsiteQualityIssue(relPath, "ERROR", "Unbalanced CSS braces ({=$opens, }=$closes).")
                    }
                }
                lowerPath.endsWith(".js") || lowerPath.endsWith(".mjs") -> {
                    val balErr = checkJsDelimiterBalance(content)
                    if (balErr != null) {
                        issues += WebsiteQualityIssue(relPath, "ERROR", balErr)
                    }
                }
            }
        }

        val hasError = issues.any { it.severity == "ERROR" }
        val retryHint = if (hasError) {
            "Fix these website validation errors in-place and keep working design intact:\n" +
                issues.filter { it.severity == "ERROR" }.take(8).joinToString("\n") { "- ${it.file}: ${it.message}" }
        } else ""

        return WebsiteQualityReport(
            passed = !hasError,
            issues = issues,
            filesChecked = files.size,
            retryHint = retryHint
        )
    }

    private fun checkJsDelimiterBalance(source: String): String? {
        var brace = 0
        var paren = 0
        var bracket = 0
        var inSingle = false
        var inDouble = false
        var inTemplate = false
        var inLineComment = false
        var inBlockComment = false
        var i = 0
        while (i < source.length) {
            val c = source[i]
            val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
            when {
                inLineComment -> if (c == '\n') inLineComment = false
                inBlockComment -> if (c == '*' && next == '/') { inBlockComment = false; i++ }
                inSingle -> if (c == '\\') i++ else if (c == '\'') inSingle = false
                inDouble -> if (c == '\\') i++ else if (c == '"') inDouble = false
                inTemplate -> if (c == '\\') i++ else if (c == '`') inTemplate = false
                c == '/' && next == '/' -> { inLineComment = true; i++ }
                c == '/' && next == '*' -> { inBlockComment = true; i++ }
                c == '\'' -> inSingle = true
                c == '"' -> inDouble = true
                c == '`' -> inTemplate = true
                c == '{' -> brace++
                c == '}' -> brace--
                c == '(' -> paren++
                c == ')' -> paren--
                c == '[' -> bracket++
                c == ']' -> bracket--
            }
            if (brace < 0) return "Unexpected closing '}' in JavaScript."
            if (paren < 0) return "Unexpected closing ')' in JavaScript."
            if (bracket < 0) return "Unexpected closing ']' in JavaScript."
            i++
        }
        return when {
            brace != 0 -> "Unbalanced JS braces (diff=$brace)."
            paren != 0 -> "Unbalanced JS parentheses (diff=$paren)."
            bracket != 0 -> "Unbalanced JS brackets (diff=$bracket)."
            else -> null
        }
    }

    fun buildDeployGuideMarkdown(projectName: String, techStack: WebsiteTechStack): String {
        val isReact = techStack == WebsiteTechStack.REACT_VITE_TAILWIND
        val outputDir = if (isReact) "dist" else "."
        val buildCmd = if (isReact) "npm install && npm run build" else "(none — static HTML)"
        return buildString {
            appendLine("# Deploy Guide — $projectName")
            appendLine()
            appendLine("Tech Stack: **${techStack.label}**")
            appendLine("Build Command: `$buildCmd`")
            appendLine("Publish Directory: `$outputDir`")
            appendLine()
            appendLine("## 1. Netlify (Fastest — Drag & Drop)")
            appendLine("1. Go to https://app.netlify.com/drop")
            appendLine("2. Extract this ZIP and drag the `${if (isReact) "dist/" else "project"}` folder onto the page.")
            appendLine("3. Or connect GitHub repo with build command `$buildCmd` and publish directory `$outputDir`.")
            appendLine()
            appendLine("## 2. Vercel")
            appendLine("1. Push this folder to a GitHub repository.")
            appendLine("2. Import in https://vercel.com/new (auto-detects ${if (isReact) "Vite" else "Static Site"}).")
            appendLine("3. Click **Deploy**.")
            appendLine()
            appendLine("## 3. GitHub Pages")
            appendLine("1. Push this folder to GitHub.")
            appendLine("2. Go to **Settings -> Pages -> Deploy from a branch** (or GitHub Actions for Vite).")
            appendLine("3. Select `${if (isReact) "gh-pages / dist" else "main / root"}` and save.")
        }
    }
}
