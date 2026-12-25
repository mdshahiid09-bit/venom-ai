package com.venomai.free.taskagent

import android.content.Context
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale

enum class PromptComplexity(val label: String, val initialQuestionCount: Int) {
    SIMPLE("Simple • 10 Qs", 10),
    STANDARD("Standard • 15 Qs", 15),
    COMPLEX("Full-Stack • 22 Qs", 22)
}

data class MasterPromptQuestion(
    val topicKey: String,
    val category: String,
    val question: String,
    val options: List<String>,
    val multiSelect: Boolean = false,
    val isBackendRelated: Boolean = false
)

data class MasterPromptAnswer(
    val topicKey: String,
    val question: String,
    val selectedOptions: List<String> = emptyList(),
    val customText: String = "",
    val skipped: Boolean = false
) {
    val effectiveAnswer: String
        get() {
            if (skipped) return ""
            val parts = mutableListOf<String>()
            if (selectedOptions.isNotEmpty()) parts.add(selectedOptions.joinToString(", "))
            if (customText.isNotBlank()) parts.add(customText.trim())
            return parts.joinToString(" — ")
        }
}

data class MasterPromptResult(
    val fileName: String,
    val savedPath: String,
    val markdown: String,
    val includesBackendSection: Boolean,
    val questionCountAnswered: Int,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class MasterPromptDraft(
    val projectName: String = "",
    val idea: String = "",
    val complexity: PromptComplexity = PromptComplexity.SIMPLE,
    val questions: List<MasterPromptQuestion> = emptyList(),
    val answers: Map<String, MasterPromptAnswer> = emptyMap(),
    val askedTopicKeys: Set<String> = emptySet(),
    val currentIndex: Int = 0
)

/**
 * Pure-Kotlin Adaptive Master Prompt Builder Engine:
 * - Auto-scales interview depth (Simple: 10 Qs, Standard: 15 Qs, Complex Full-Stack: 22 Qs)
 * - Strictly enforces ZERO duplicate topic keys and ZERO duplicate options
 * - Supports dynamic "Add More Questions" expansion
 * - Conditionally includes Backend/Auth/Database/Security section ONLY when requested
 * - Generates clean technical English Markdown ready for Antigravity CLI execution
 */
object MasterPromptBuilderEngine {

    private val complexKeywords = setOf(
        "full-stack", "fullstack", "full stack", "saas", "backend", "api", "database", "db",
        "auth", "login", "signup", "payment", "stripe", "razorpay", "checkout", "ecommerce",
        "marketplace", "admin", "dashboard", "multi-tenant", "realtime", "websocket",
        "firebase", "supabase", "postgres", "mongodb", "production", "scalable", "chat"
    )

    private val standardKeywords = setOf(
        "app", "android", "ios", "react", "next", "flutter", "kotlin", "interactive",
        "animation", "dark mode", "theme", "filter", "search", "booking", "cms", "blog"
    )

    private val backendPositiveTerms = setOf(
        "backend", "api", "rest", "graphql", "firebase", "supabase", "postgres", "mongodb",
        "mysql", "sqlite", "node", "express", "fastapi", "django", "auth", "login", "oauth",
        "database", "cloud", "sync", "payment", "stripe", "razorpay", "server", "rtdb", "firestore"
    )

    /**
     * Master ordered bank of 26 strictly distinct, non-overlapping interview questions.
     */
    private val masterQuestionBank: List<MasterPromptQuestion> = listOf(
        // --- Core 10 (Simple baseline) ---
        MasterPromptQuestion(
            topicKey = "project_name",
            category = "Identity",
            question = "What is the exact name of this app or website?",
            options = listOf("Use idea title", "Minimal SaaS brand", "Personal portfolio brand")
        ),
        MasterPromptQuestion(
            topicKey = "platform_target",
            category = "Platform",
            question = "Which primary platform are we building for?",
            options = listOf("Responsive Web App", "Static Landing Site", "Android Native (Kotlin/Compose)", "Cross-Platform (Flutter/RN)")
        ),
        MasterPromptQuestion(
            topicKey = "target_audience",
            category = "Vision",
            question = "Who is the primary target audience?",
            options = listOf("General consumers", "Developers & tech teams", "Small businesses / SMB", "Students & creators")
        ),
        MasterPromptQuestion(
            topicKey = "core_goal",
            category = "Vision",
            question = "What is the single most important user outcome on day one?",
            options = listOf("Showcase & convert leads", "Fast daily utility workflow", "Content discovery & reading", "Manage data & analytics")
        ),
        MasterPromptQuestion(
            topicKey = "core_features",
            category = "Features",
            question = "Which core features must be included in v1?",
            options = listOf("Hero & feature showcase", "Search & smart filters", "Forms & validation", "Interactive charts/cards"),
            multiSelect = true
        ),
        MasterPromptQuestion(
            topicKey = "visual_style",
            category = "UI/UX",
            question = "Which visual design style should define the UI?",
            options = listOf("Glassmorphism (dark obsidian)", "Clean minimal editorial", "Soft 3D Clay pastel", "High-contrast cyber neon")
        ),
        MasterPromptQuestion(
            topicKey = "theme_mode",
            category = "UI/UX",
            question = "How should light and dark theming work?",
            options = listOf("Auto System Light/Dark", "Dark mode first", "Light mode first", "User toggle switch")
        ),
        MasterPromptQuestion(
            topicKey = "navigation_layout",
            category = "UI/UX",
            question = "Which navigation layout best fits the screens?",
            options = listOf("Single-page smooth scroll", "Top navbar + sections", "Sidebar drawer + workspace", "Bottom tab bar")
        ),
        MasterPromptQuestion(
            topicKey = "language_locale",
            category = "Content",
            question = "What language and copy tone should the interface use?",
            options = listOf("Clean English (professional)", "Friendly conversational English", "English + Hinglish support", "Multi-language (i18n)")
        ),
        MasterPromptQuestion(
            topicKey = "data_persistence_mode",
            category = "Architecture",
            question = "Does this project need a live backend or is it frontend/local only?",
            options = listOf("Frontend / static only (no backend)", "Local device storage only", "Cloud backend & database", "Mock data first, API-ready"),
            isBackendRelated = true
        ),

        // --- Expansion 11–15 (Standard) ---
        MasterPromptQuestion(
            topicKey = "tech_stack",
            category = "Stack",
            question = "Which frontend technology stack do you prefer?",
            options = listOf("Next.js + TypeScript + Tailwind", "React + Vite + Tailwind", "Pure HTML / CSS / JS", "Kotlin + Jetpack Compose")
        ),
        MasterPromptQuestion(
            topicKey = "motion_animations",
            category = "UI/UX",
            question = "What level of motion and micro-interactions do you want?",
            options = listOf("Subtle crisp transitions", "Rich spring animations", "Minimal (performance first)", "Scroll-linked reveals")
        ),
        MasterPromptQuestion(
            topicKey = "responsive_breakpoints",
            category = "UI/UX",
            question = "Which viewport sizes are top priority?",
            options = listOf("Mobile-first + desktop", "Desktop dashboard first", "Phone portrait only", "Full tablet/foldable support")
        ),
        MasterPromptQuestion(
            topicKey = "state_management",
            category = "Architecture",
            question = "How should app state and folder structure be organized?",
            options = listOf("Feature-based modular folders", "MVVM / ViewModel + StateFlow", "Zustand / Redux Toolkit", "Simple component state")
        ),
        MasterPromptQuestion(
            topicKey = "performance_seo",
            category = "Quality",
            question = "Which performance or SEO targets matter most?",
            options = listOf("95+ Lighthouse / Core Web Vitals", "Fast cold start & low RAM", "SEO meta + OpenGraph + Sitemap", "Image lazy-loading & caching")
        ),

        // --- Expansion 16–22+ (Complex / Full-Stack) ---
        MasterPromptQuestion(
            topicKey = "backend_engine",
            category = "Backend",
            question = "Which backend runtime or BaaS should power this project?",
            options = listOf("Node.js / Express REST API", "Supabase (Postgres + Auth)", "Firebase (RTDB / Firestore)", "Python FastAPI"),
            isBackendRelated = true
        ),
        MasterPromptQuestion(
            topicKey = "auth_strategy",
            category = "Security",
            question = "How should user authentication work?",
            options = listOf("No login required", "Google OAuth Sign-In", "Email/Password + Reset", "Role-based Admin + User"),
            isBackendRelated = true
        ),
        MasterPromptQuestion(
            topicKey = "database_schema",
            category = "Backend",
            question = "What are the primary data entities to model?",
            options = listOf("Users & Profiles", "Projects / Tasks / Items", "Orders & Payments", "Posts / Comments / Logs"),
            multiSelect = true,
            isBackendRelated = true
        ),
        MasterPromptQuestion(
            topicKey = "security_guards",
            category = "Security",
            question = "Which security safeguards are mandatory?",
            options = listOf("Input validation & sanitization", "Rate limiting & CORS rules", "Encrypted secret storage", "Strict role/ownership checks"),
            multiSelect = true,
            isBackendRelated = true
        ),
        MasterPromptQuestion(
            topicKey = "error_and_empty_states",
            category = "Quality",
            question = "How should loading, empty, and failure states behave?",
            options = listOf("Skeleton loaders + inline Retry", "Offline banner + auto-sync", "Strict form error highlights", "Toast/snackbar confirmations"),
            multiSelect = true
        ),
        MasterPromptQuestion(
            topicKey = "testing_strategy",
            category = "Testing",
            question = "Which automated checks must verify the build?",
            options = listOf("Unit tests for core logic", "Component / UI tests", "TypeScript + Lint zero warnings", "End-to-end smoke test")
        ),
        MasterPromptQuestion(
            topicKey = "deployment_target",
            category = "Deployment",
            question = "Where will this project be deployed or packaged?",
            options = listOf("Vercel / Netlify", "GitHub Pages (static)", "Docker / VPS / Cloud Run", "Signed Android APK (CI)")
        ),

        // --- Dynamic Extra Bank (for "Add More Questions") ---
        MasterPromptQuestion(
            topicKey = "offline_behavior",
            category = "Reliability",
            question = "How should the app behave when offline?",
            options = listOf("Read-only cached view", "Queue writes until online", "Show honest offline banner", "Not applicable (online only)")
        ),
        MasterPromptQuestion(
            topicKey = "accessibility_standards",
            category = "Accessibility",
            question = "Which accessibility targets should be enforced?",
            options = listOf("WCAG AA contrast + focus rings", "48dp+ touch targets", "Screen-reader labels", "Reduced-motion fallback"),
            multiSelect = true
        ),
        MasterPromptQuestion(
            topicKey = "edge_cases",
            category = "Quality",
            question = "Which edge cases need explicit handling?",
            options = listOf("Long text & narrow phones", "Empty search / zero results", "Double-tap / duplicate submit", "Large media & slow networks"),
            multiSelect = true
        ),
        MasterPromptQuestion(
            topicKey = "delivery_constraints",
            category = "Execution",
            question = "Any strict constraints or things Agy must NOT do?",
            options = listOf("No paid APIs / keys", "No heavy external libraries", "Keep bundle ultra-small", "Never hardcode mock success"),
            multiSelect = true
        )
    )

    fun detectComplexity(idea: String): PromptComplexity {
        val low = idea.trim().lowercase(Locale.ROOT)
        if (low.isBlank()) return PromptComplexity.SIMPLE
        val complexHits = complexKeywords.count { low.contains(it) }
        if (complexHits >= 2 || low.length >= 160) return PromptComplexity.COMPLEX
        if (complexHits == 1 || standardKeywords.count { low.contains(it) } >= 2 || low.length >= 75) {
            return PromptComplexity.STANDARD
        }
        return PromptComplexity.SIMPLE
    }

    /**
     * Builds initial strictly non-duplicate question list scaled to complexity.
     */
    fun createDraft(projectName: String, idea: String, overrideComplexity: PromptComplexity? = null): MasterPromptDraft {
        val complexity = overrideComplexity ?: detectComplexity(idea)
        val initial = selectUniqueQuestions(
            alreadyAskedKeys = emptySet(),
            targetCount = complexity.initialQuestionCount
        )
        return MasterPromptDraft(
            projectName = projectName.trim(),
            idea = idea.trim(),
            complexity = complexity,
            questions = initial,
            answers = emptyMap(),
            askedTopicKeys = initial.map { it.topicKey }.toSet(),
            currentIndex = 0
        )
    }

    /**
     * Dynamically expands the interview with strictly unseen questions (zero duplicates).
     */
    fun appendMoreQuestions(draft: MasterPromptDraft, count: Int = 5): MasterPromptDraft {
        val extras = selectUniqueQuestions(
            alreadyAskedKeys = draft.askedTopicKeys,
            targetCount = count
        )
        if (extras.isEmpty()) return draft
        val mergedQuestions = draft.questions + extras
        val mergedKeys = draft.askedTopicKeys + extras.map { it.topicKey }
        return draft.copy(
            questions = mergedQuestions,
            askedTopicKeys = mergedKeys
        )
    }

    private fun selectUniqueQuestions(alreadyAskedKeys: Set<String>, targetCount: Int): List<MasterPromptQuestion> {
        val seenKeys = alreadyAskedKeys.toMutableSet()
        val picked = mutableListOf<MasterPromptQuestion>()
        for (q in masterQuestionBank) {
            if (picked.size >= targetCount) break
            if (!seenKeys.add(q.topicKey)) continue
            // Guarantee unique, concise options per question
            val uniqueOptions = q.options
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase(Locale.ROOT) }
            picked.add(q.copy(options = uniqueOptions))
        }
        return picked
    }

    fun remainingUniqueQuestionCount(draft: MasterPromptDraft): Int =
        masterQuestionBank.count { it.topicKey !in draft.askedTopicKeys }

    /**
     * Conditional backend rule: returns true ONLY if the user explicitly asked for a backend,
     * database, auth, cloud sync, or payments. Static / frontend-only projects omit Section 4.
     */
    fun requiresBackend(draft: MasterPromptDraft): Boolean {
        val dataModeAns = draft.answers["data_persistence_mode"]?.effectiveAnswer.orEmpty().lowercase(Locale.ROOT)
        if (dataModeAns.contains("frontend / static only") || dataModeAns.contains("local device storage only")) {
            return false
        }
        if (dataModeAns.contains("cloud backend")) return true

        val backendAns = draft.answers["backend_engine"]?.effectiveAnswer.orEmpty().lowercase(Locale.ROOT)
        if (backendAns.isNotBlank() && !backendAns.contains("none")) return true

        val authAns = draft.answers["auth_strategy"]?.effectiveAnswer.orEmpty().lowercase(Locale.ROOT)
        if (authAns.isNotBlank() && !authAns.contains("no login")) return true

        val dbAns = draft.answers["database_schema"]?.effectiveAnswer.orEmpty()
        if (dbAns.isNotBlank()) return true

        val combinedIdea = "${draft.projectName} ${draft.idea}".lowercase(Locale.ROOT)
        return backendPositiveTerms.any { term ->
            Regex("\\b${Regex.escape(term)}\\b").containsMatchIn(combinedIdea)
        }
    }

    fun buildPromptFileName(projectName: String, idea: String): String {
        val raw = projectName.trim().ifBlank {
            idea.trim().split(Regex("\\s+")).take(4).joinToString("-")
        }.ifBlank { "venom-project" }
        val slug = raw.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(40)
            .ifBlank { "venom-project" }
        return "$slug-master-prompt.md"
    }

    /**
     * Formats a question naturally for Venom Live voice readout (zero raw markdown).
     */
    fun formatQuestionForVoice(q: MasterPromptQuestion, stepNumber: Int, totalSteps: Int): String {
        val opts = q.options.take(4).joinToString(", ")
        return "Question $stepNumber of $totalSteps: ${q.question} Options are: $opts. You can also say a custom answer or skip."
    }

    /**
     * Generates the structured, production-ready Master Prompt in clean technical English.
     */
    fun generateMasterPromptMarkdown(draft: MasterPromptDraft): String {
        fun ans(key: String, fallback: String): String =
            draft.answers[key]?.effectiveAnswer?.takeIf { it.isNotBlank() } ?: fallback

        val title = draft.projectName.trim().ifBlank {
            ans("project_name", draft.idea.trim().take(48).ifBlank { "Untitled Project" })
        }
        val includeBackend = requiresBackend(draft)

        return buildString {
            appendLine("# $title — Master Engineering Prompt")
            appendLine()
            appendLine("> Generated by **Venom AI Master Prompt Builder** • Complexity: `${draft.complexity.name}` • Mode: Clean Technical Specification")
            appendLine()

            // Section 1
            appendLine("## 1. Project Vision, Target Audience & Core Features")
            appendLine("- **Project Concept:** ${draft.idea.ifBlank { "Build $title as a polished, production-ready product." }}")
            appendLine("- **Platform:** ${ans("platform_target", "Responsive Web App")}")
            appendLine("- **Target Audience:** ${ans("target_audience", "General users seeking a fast, clean workflow")}")
            appendLine("- **Primary Outcome:** ${ans("core_goal", "Deliver an intuitive, high-conversion day-one experience")}")
            appendLine("- **Core v1 Features:** ${ans("core_features", "Clear navigation, core workflow screens, search/filter, responsive layout")}")
            appendLine("- **Language & Tone:** ${ans("language_locale", "Clean professional English")}")
            appendLine()

            // Section 2
            appendLine("## 2. Tech Stack, Architecture & Folder Structure")
            appendLine("- **Stack:** ${ans("tech_stack", "Modern strongly-typed stack matched to target platform")}")
            appendLine("- **State & Structure:** ${ans("state_management", "Feature-based modular architecture with clean separation of UI, state, and data layers")}")
            appendLine("- **Data Layer Mode:** ${ans("data_persistence_mode", if (includeBackend) "Cloud backend & API" else "Frontend / local state only")}")
            appendLine("- **Recommended Folder Layout:**")
            appendLine("```text")
            appendLine("src/")
            appendLine("  components/     # Reusable UI primitives and cards")
            appendLine("  features/       # Feature-scoped screens, hooks, and view state")
            appendLine("  theme/          # Centralized color, typography, and spacing tokens")
            if (includeBackend) {
                appendLine("  services/       # Typed API clients, auth guards, and validators")
                appendLine("  server/         # Backend routes, middleware, and schema models")
            }
            appendLine("  utils/          # Pure helpers and formatters")
            appendLine("  tests/          # Unit and integration verification")
            appendLine("```")
            appendLine()

            // Section 3
            appendLine("## 3. UI/UX Design Tokens, Responsive Rules & Animations")
            appendLine("- **Visual Style:** ${ans("visual_style", "Clean modern glassmorphism with crisp visual hierarchy")}")
            appendLine("- **Theme Mode:** ${ans("theme_mode", "Auto System Light/Dark support with shared semantic tokens")}")
            appendLine("- **Navigation Pattern:** ${ans("navigation_layout", "Clean responsive header with clear active states")}")
            appendLine("- **Motion & Micro-Interactions:** ${ans("motion_animations", "Subtle crisp transitions with reduced-motion respect")}")
            appendLine("- **Responsive Breakpoints:** ${ans("responsive_breakpoints", "Mobile-first layout scaling smoothly to tablet and desktop")}")
            appendLine("- **Accessibility:** ${ans("accessibility_standards", "WCAG AA contrast, 48dp+ touch targets, descriptive labels")}")
            appendLine()

            // Section 4 — CONDITIONAL Backend Section
            val nextSectionNum = if (includeBackend) {
                appendLine("## 4. Backend, Auth, Database Schema & Security Guards")
                appendLine("- **Backend Runtime / BaaS:** ${ans("backend_engine", "Select minimal reliable backend matching project scale")}")
                appendLine("- **Authentication Strategy:** ${ans("auth_strategy", "Secure session handling with token refresh and honest auth states")}")
                appendLine("- **Core Data Entities:** ${ans("database_schema", "Define normalized schema with explicit validation and indexes")}")
                appendLine("- **Security Safeguards:** ${ans("security_guards", "Input validation, strict access control, CORS policy, zero hardcoded secrets")}")
                appendLine("- **Offline / Sync Policy:** ${ans("offline_behavior", "Graceful offline banner and retry queue without data loss")}")
                appendLine()
                5
            } else {
                4
            }

            // Final Section: Testing, Quality Checks, Deployment & Edge Cases
            appendLine("## $nextSectionNum. Testing, Quality Checks, Deployment & Edge Cases")
            appendLine("- **Performance & SEO:** ${ans("performance_seo", "Fast load times, optimized assets, semantic markup")}")
            appendLine("- **Error, Empty & Loading States:** ${ans("error_and_empty_states", "Skeleton loading, clear empty states, actionable retry banners")}")
            appendLine("- **Edge Cases:** ${ans("edge_cases", "Narrow viewports, long text overflow, empty results, duplicate submit guards")}")
            appendLine("- **Automated Verification:** ${ans("testing_strategy", "Unit tests for core logic, build verification, zero unresolved errors")}")
            appendLine("- **Deployment Target:** ${ans("deployment_target", "Standard reproducible build and deployment pipeline")}")
            appendLine("- **Strict Constraints:** ${ans("delivery_constraints", "No fake/placeholder success states, no hardcoded secrets, verify every feature end-to-end")}")
        }.trimEnd() + "\n"
    }

    /**
     * Auto-saves generated prompt into /storage/emulated/0/VenomProjects/prompts/
     * (safe fallback to app-private filesDir/VenomProjects/prompts/ if external storage is restricted).
     */
    fun savePromptToStorage(context: Context, fileName: String, markdown: String): File {
        val primaryDir = File("/storage/emulated/0/VenomProjects/prompts")
        val targetDir = runCatching {
            if (!primaryDir.exists()) primaryDir.mkdirs()
            if (primaryDir.exists() && primaryDir.canWrite()) primaryDir else null
        }.getOrNull() ?: File(context.applicationContext.filesDir, "VenomProjects/prompts").apply { mkdirs() }

        val target = File(targetDir, fileName)
        target.writeText(markdown, StandardCharsets.UTF_8)
        return target
    }
}
