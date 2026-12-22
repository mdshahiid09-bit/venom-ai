package com.venomai.free.taskagent

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

sealed class TaskDispatchDecision {
    data class Allowed(val promptHash: String) : TaskDispatchDecision()
    data class BlockedAlreadyRunning(val message: String) : TaskDispatchDecision()
    data class BlockedDuplicate(val message: String) : TaskDispatchDecision()
}

/**
 * Single-flight + 60-second SHA-256 deduplication guard for `task_agent_gateway` -> Antigravity CLI (`agy`).
 * Permanently prevents Gemini Live from dispatching the same website prompt repeatedly.
 */
class TaskDispatchGuard(
    private val dedupWindowMs: Long = 60_000L,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val active = AtomicBoolean(false)
    @Volatile private var lastPromptHash: String = ""
    @Volatile private var lastDispatchedAtMs: Long = 0L

    fun tryAcquire(rawPrompt: String, externalIsRunning: Boolean = false): TaskDispatchDecision {
        val normalized = normalizePrompt(rawPrompt)
        val hash = sha256(normalized)
        val now = nowProvider()

        if (externalIsRunning || active.get()) {
            return TaskDispatchDecision.BlockedAlreadyRunning(
                "ALREADY_RUNNING: Antigravity CLI is already building the website. Do NOT call task_agent_gateway again. Simply inform the user that the build is in progress."
            )
        }
        if (hash == lastPromptHash && (now - lastDispatchedAtMs) in 0 until dedupWindowMs) {
            return TaskDispatchDecision.BlockedDuplicate(
                "DUPLICATE_BLOCKED: This exact website prompt was already dispatched seconds ago. Do NOT re-call task_agent_gateway."
            )
        }
        if (!active.compareAndSet(false, true)) {
            return TaskDispatchDecision.BlockedAlreadyRunning(
                "ALREADY_RUNNING: Antigravity CLI is already building the website. Do NOT call task_agent_gateway again."
            )
        }
        lastPromptHash = hash
        lastDispatchedAtMs = now
        return TaskDispatchDecision.Allowed(hash)
    }

    fun release() {
        active.set(false)
    }

    fun isActive(): Boolean = active.get()

    companion object {
        fun normalizePrompt(raw: String): String =
            raw.trim().lowercase().replace(Regex("\\s+"), " ")

        fun sha256(text: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * Studio-Grade Website Builder helpers:
 * - Resolves whether a prompt is a follow-up edit (reusing `activeWebsiteProjectDir`) vs a brand-new site.
 * - Wraps prompts with strict HTML/CSS/JS vs React+Vite studio quality rules (zero dummy buttons).
 * - Resolves verified preview root (`dist/index.html` for React/Vite, `index.html` for static HTML).
 */
object WebsiteBuilderHelper {

    private val NEW_SITE_HINTS = listOf(
        "new website", "naya website", "nayi website", "another website", "dusri website",
        "from scratch", "brand new site", "create a website", "build a website"
    )

    private val EDIT_HINTS = listOf(
        "header", "footer", "color", "colour", "theme", "dark mode", "light mode",
        "add section", "pricing", "button", "font", "change", "update", "fix",
        "edit", "modify", "isme", "isko", "usme", "badal", "laga do", "lagao", "jod do"
    )

    fun isFollowUpEditIntent(prompt: String, activeProjectDir: String?): Boolean {
        if (activeProjectDir.isNullOrBlank()) return false
        val lower = prompt.trim().lowercase()
        if (NEW_SITE_HINTS.any { lower.contains(it) }) return false
        return EDIT_HINTS.any { lower.contains(it) }
    }

    fun resolveProjectDirectory(
        prompt: String,
        activeWebsiteProjectDir: String?,
        projectsRootDir: String
    ): Pair<String, Boolean> {
        val activeDir = activeWebsiteProjectDir
        if (!activeDir.isNullOrBlank() && isFollowUpEditIntent(prompt, activeDir)) {
            return activeDir to true
        }
        val slug = prompt.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(32)
            .ifBlank { "venom-site" }
        val cleanRoot = projectsRootDir.trimEnd('/')
        return "$cleanRoot/$slug" to false
    }

    fun buildWebsiteMasterPrompt(
        userPrompt: String,
        targetProjectDir: String,
        isInPlaceEdit: Boolean
    ): String {
        val wantsReact = userPrompt.contains("react", ignoreCase = true) ||
            userPrompt.contains("vite", ignoreCase = true)
        val stackRule = if (wantsReact) {
            "Build a production React + Vite app inside `$targetProjectDir`, run `npm install && npm run build`, and ensure `$targetProjectDir/dist/index.html` exists cleanly."
        } else {
            "Build a responsive, studio-grade HTML/CSS/JS website inside `$targetProjectDir` with `index.html`, `styles.css`, and `app.js` (0-second static preview)."
        }
        val editRule = if (isInPlaceEdit) {
            "EDIT IN-PLACE ONLY: Modify the existing website files inside `$targetProjectDir`. Do NOT create a duplicate folder."
        } else {
            "Create all files cleanly inside `$targetProjectDir`."
        }
        return buildString {
            appendLine(userPrompt.trim())
            appendLine()
            appendLine("[STUDIO WEBSITE QUALITY RULES]")
            appendLine("- $editRule")
            appendLine("- $stackRule")
            appendLine("- ZERO dummy/dead buttons: every button, form, modal, filter, and dark/light toggle must work with realistic content and clean SVG icons.")
            appendLine("- STRICT SCOPE: Web files only. NEVER create Android/APK/unrelated files.")
        }.trim()
    }

    /**
     * Returns the verified preview root folder (`dist/` for React/Vite builds, or projectDir for static HTML),
     * or null if no valid `index.html` exists yet.
     */
    fun resolveVerifiedPreviewRoot(projectDir: File): File? {
        if (!projectDir.exists() || !projectDir.isDirectory) return null
        val distDir = File(projectDir, "dist")
        val distIndex = File(distDir, "index.html")
        if (distIndex.exists() && distIndex.length() > 0L) return distDir

        val buildDir = File(projectDir, "build")
        val buildIndex = File(buildDir, "index.html")
        if (buildIndex.exists() && buildIndex.length() > 0L) return buildDir

        val rootIndex = File(projectDir, "index.html")
        if (rootIndex.exists() && rootIndex.length() > 0L) return projectDir
        return null
    }
}
