package com.venomai.free.buildstudio.web

import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildStudioFallbackExecutor
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.PendingFallbackSwitchPrompt
import kotlin.math.max

data class EditableHtmlElement(
    val index: Int,
    val tagName: String,
    val idAttr: String,
    val classAttr: String,
    val textPreview: String,
    val outerSnippet: String
) {
    fun displayLabel(): String {
        val idPart = if (idAttr.isNotBlank()) "#$idAttr" else ""
        val clsPart = if (classAttr.isNotBlank()) ".${classAttr.split(" ").first()}" else ""
        val preview = if (textPreview.isNotBlank()) " — \"${textPreview.take(42)}\"" else ""
        return "<$tagName$idPart$clsPart>$preview"
    }
}

enum class DiffLineType {
    UNCHANGED,
    ADDED,
    REMOVED
}

data class DiffLine(
    val type: DiffLineType,
    val content: String
)

data class PatchApplyOutcome(
    val success: Boolean,
    val patchedHtml: String = "",
    val patchesApplied: Int = 0,
    val diffLines: List<DiffLine> = emptyList(),
    val providerUsed: BuildProviderType? = null,
    val modelUsed: String? = null,
    val errorMessage: String? = null
)

object WebsitePatchEngine {

    /**
     * Parses semantic & interactive HTML elements for Visual Element Selection without requiring external DOM libs.
     */
    fun extractEditableElements(html: String): List<EditableHtmlElement> {
        val openTagRegex = Regex(
            "<(header|nav|h1|h2|h3|section|article|main|button|form|footer|a|div)\\b([^>]*)>",
            RegexOption.IGNORE_CASE
        )
        val idRegex = Regex("""\bid\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val classRegex = Regex("""\bclass\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

        val results = mutableListOf<EditableHtmlElement>()
        val seenSnippets = mutableSetOf<String>()
        var idx = 0

        for (openMatch in openTagRegex.findAll(html)) {
            val tag = openMatch.groupValues[1].lowercase()
            val attrs = openMatch.groupValues[2]
            val id = idRegex.find(attrs)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val cls = classRegex.find(attrs)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (tag == "div" && id.isEmpty() && cls.isEmpty()) continue

            val closeTag = "</$tag>"
            val closeIdx = html.indexOf(closeTag, startIndex = openMatch.range.last + 1, ignoreCase = true)
            if (closeIdx < 0) continue

            val inner = html.substring(openMatch.range.last + 1, closeIdx)
            val outer = html.substring(openMatch.range.first, closeIdx + closeTag.length).trim()
            if (outer.length > 3500 || !seenSnippets.add(outer.take(180))) continue

            val text = inner.replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(80)

            results.add(
                EditableHtmlElement(
                    index = idx++,
                    tagName = tag,
                    idAttr = id,
                    classAttr = cls,
                    textPreview = text,
                    outerSnippet = outer
                )
            )
            if (results.size >= 40) break
        }
        return results
    }

    fun buildTargetedPatchSystemPrompt(): String {
        return """
            You are a precise HTML/CSS/JS surgical editor.
            Modify ONLY the targeted element or requested section. Do NOT regenerate the whole website.
            Return ONLY one or more patch blocks in this EXACT format:
            <<<SEARCH
            exact existing lines from index.html
            ===
            replacement lines
            >>>
            Ensure every SEARCH block matches the existing HTML character-for-character.
        """.trimIndent()
    }

    fun buildTargetedPatchUserPrompt(
        currentHtml: String,
        editInstruction: String,
        selectedElement: EditableHtmlElement?
    ): String {
        val targetBlock = if (selectedElement != null) {
            "SELECTED ELEMENT:\n${selectedElement.displayLabel()}\nSnippet:\n${selectedElement.outerSnippet}\n\n"
        } else {
            ""
        }
        return """
            $targetBlock
            USER EDIT INSTRUCTION:
            ${editInstruction.trim()}
            
            CURRENT index.html:
            $currentHtml
        """.trimIndent()
    }

    /**
     * Parses `<<<SEARCH ... === ... >>>` blocks and applies targeted replacements safely.
     */
    fun applyTargetedPatches(
        originalHtml: String,
        rawPatchResponse: String
    ): PatchApplyOutcome {
        val blockRegex = Regex("<<<SEARCH\\s*\\n([\\s\\S]*?)\\n===\\s*\\n([\\s\\S]*?)\\n>>>")
        val matches = blockRegex.findAll(rawPatchResponse).toList()
        if (matches.isEmpty()) {
            return PatchApplyOutcome(
                success = false,
                errorMessage = "AI did not return valid <<<SEARCH ... === ... >>> patch blocks. Original website preserved."
            )
        }

        var working = originalHtml
        var applied = 0
        for (m in matches) {
            val search = m.groupValues[1]
            val replace = m.groupValues[2]
            if (search.isEmpty() || !working.contains(search)) {
                return PatchApplyOutcome(
                    success = false,
                    errorMessage = "Targeted patch block did not match existing HTML. Rolled back safely."
                )
            }
            working = working.replaceFirst(search, replace)
            applied++
        }

        if (!working.contains("<html", ignoreCase = true) || !working.contains("</html>", ignoreCase = true)) {
            return PatchApplyOutcome(
                success = false,
                errorMessage = "Patched output broke <html> structure. Rolled back to backup."
            )
        }

        return PatchApplyOutcome(
            success = true,
            patchedHtml = working,
            patchesApplied = applied,
            diffLines = computeLineDiff(originalHtml, working)
        )
    }

    fun computeLineDiff(before: String, after: String): List<DiffLine> {
        val a = before.lines()
        val b = after.lines()
        if (a.size > 800 || b.size > 800) {
            // Bounded prefix/changed-region diff for very large single-file outputs
            val firstDiff = (0 until minOf(a.size, b.size)).firstOrNull { a[it] != b[it] } ?: minOf(a.size, b.size)
            var aEnd = a.size - 1
            var bEnd = b.size - 1
            while (aEnd >= firstDiff && bEnd >= firstDiff && a[aEnd] == b[bEnd]) {
                aEnd--
                bEnd--
            }
            val out = mutableListOf<DiffLine>()
            (max(0, firstDiff - 2) until firstDiff).forEach { out.add(DiffLine(DiffLineType.UNCHANGED, a[it])) }
            (firstDiff..aEnd).forEach { out.add(DiffLine(DiffLineType.REMOVED, a[it])) }
            (firstDiff..bEnd).forEach { out.add(DiffLine(DiffLineType.ADDED, b[it])) }
            ((aEnd + 1)..minOf(a.lastIndex, aEnd + 2)).forEach { out.add(DiffLine(DiffLineType.UNCHANGED, a[it])) }
            return out
        }

        val m = a.size
        val n = b.size
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) 1 + dp[i + 1][j + 1] else max(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val out = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                a[i] == b[j] -> {
                    out.add(DiffLine(DiffLineType.UNCHANGED, a[i]))
                    i++; j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    out.add(DiffLine(DiffLineType.REMOVED, a[i]))
                    i++
                }
                else -> {
                    out.add(DiffLine(DiffLineType.ADDED, b[j]))
                    j++
                }
            }
        }
        while (i < m) out.add(DiffLine(DiffLineType.REMOVED, a[i++]))
        while (j < n) out.add(DiffLine(DiffLineType.ADDED, b[j++]))
        return out.filterIndexed { idx, line ->
            line.type != DiffLineType.UNCHANGED ||
                (idx > 0 && out[idx - 1].type != DiffLineType.UNCHANGED) ||
                (idx < out.lastIndex && out[idx + 1].type != DiffLineType.UNCHANGED)
        }
    }

    suspend fun requestAndApplyTargetedEdit(
        fallbackExecutor: BuildStudioFallbackExecutor,
        config: BuildStudioAiConfigStorage,
        projectId: String?,
        currentHtml: String,
        editInstruction: String,
        selectedElement: EditableHtmlElement? = null,
        onConfirmFallbackSwitch: (suspend (PendingFallbackSwitchPrompt) -> Boolean)? = null
    ): PatchApplyOutcome {
        if (editInstruction.trim().isEmpty()) {
            return PatchApplyOutcome(success = false, errorMessage = "Enter an edit instruction.")
        }
        val aiOutcome = fallbackExecutor.executeInference(
            config = config,
            target = BuildTargetType.WEBSITE,
            prompt = buildTargetedPatchUserPrompt(currentHtml, editInstruction, selectedElement),
            systemPrompt = buildTargetedPatchSystemPrompt(),
            projectId = projectId,
            onConfirmFallbackSwitch = onConfirmFallbackSwitch
        )
        if (!aiOutcome.success || aiOutcome.responseText.isNullOrBlank()) {
            return PatchApplyOutcome(
                success = false,
                providerUsed = aiOutcome.finalProvider,
                modelUsed = aiOutcome.finalModelId,
                errorMessage = aiOutcome.errorSummary ?: "AI edit request failed."
            )
        }
        val patchResult = applyTargetedPatches(currentHtml, aiOutcome.responseText)
        return patchResult.copy(
            providerUsed = aiOutcome.finalProvider,
            modelUsed = aiOutcome.finalModelId
        )
    }
}
