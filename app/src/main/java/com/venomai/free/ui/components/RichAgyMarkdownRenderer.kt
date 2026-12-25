package com.venomai.free.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.taskagent.AgySourceCitation
import com.venomai.free.ui.screens.AgySourceCarousel
import com.venomai.free.ui.screens.openInCustomTabOrBrowser
import com.venomai.free.ui.theme.VenomColors
import java.net.URI

/**
 * Pure-Kotlin Markdown block AST for Agy Rich Output (zero raw syntax leakage).
 */
sealed class RichMdBlock {
    data class Heading(val level: Int, val text: String) : RichMdBlock()
    data object Divider : RichMdBlock()
    data class Code(val language: String, val content: String) : RichMdBlock()
    data class BlockQuote(val lines: List<String>) : RichMdBlock()
    data class BulletList(val items: List<String>) : RichMdBlock()
    data class NumberedItem(val number: Int, val title: String, val bodyLines: List<String>) : RichMdBlock()
    data class Checklist(val items: List<Pair<Boolean, String>>) : RichMdBlock()
    data class Table(val headers: List<String>, val rows: List<List<String>>) : RichMdBlock()
    data class Paragraph(val text: String) : RichMdBlock()
}

private val mdHorizontalRuleRegex = Regex("^([-*_])(?:\\s*\\1){2,}$")
private val mdNumberedLineRegex = Regex("^(\\d+)[.)]\\s+(.+)$")
private val mdBulletLineRegex = Regex("^[-*•+]\\s+(.+)$")
private val mdLinkRegex = Regex("\\[([^\\]]+)]\\((https?://[^\\s)]+)\\)")
private val mdBareUrlRegex = Regex("https?://[^\\s)\\]<>\"']+")
private val mdBareDomainRegex = Regex(
    "(?<![/@A-Za-z0-9_-])((?:www\\.)?[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9-]+)*\\.(?:gov\\.in|nic\\.in|co\\.in|org\\.in|gov|edu|org|com|in|io|ai|dev|net|co\\.uk|uk))(?![A-Za-z0-9_-])",
    RegexOption.IGNORE_CASE
)
private val codeFileExtensions = setOf(
    "kt", "kts", "java", "js", "mjs", "ts", "tsx", "jsx", "py", "json", "xml",
    "md", "yaml", "yml", "gradle", "sh", "png", "jpg", "jpeg", "webp", "pdf", "zip", "txt", "apk"
)

/**
 * Normalizes raw model/provider labels so "Antigravity CLI • gemini-helium-high"
 * displays cleanly as "helium-high" without truncation.
 */
fun cleanShortAgyModelBadge(raw: String?): String {
    var clean = raw.orEmpty().trim()
    if (clean.contains("•")) {
        clean = clean.substringAfterLast("•").trim()
    }
    clean = clean
        .removePrefix("Antigravity CLI")
        .removePrefix("models/")
        .removePrefix("gemini-")
        .trim()
    return clean.ifBlank { "auto" }
}

/**
 * Parses Markdown into structured blocks, eliminating raw **bold**, *italic*, `code`,
 * --- dividers, lists, quotes, numbered sections, checklists, and tables.
 */
fun parseRichMarkdownBlocks(raw: String): List<RichMdBlock> {
    val lines = raw.replace("\r\n", "\n").split('\n')
    val out = ArrayList<RichMdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trim = line.trim()
        when {
            trim.isBlank() -> Unit
            trim.startsWith("```") -> {
                val lang = trim.removePrefix("```").trim().ifBlank { "code" }
                val sb = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    sb.append(lines[i]).append('\n')
                    i++
                }
                out.add(RichMdBlock.Code(lang, sb.toString().trimEnd()))
            }
            mdHorizontalRuleRegex.matches(trim) -> {
                out.add(RichMdBlock.Divider)
            }
            trim.startsWith("### ") -> out.add(RichMdBlock.Heading(3, trim.removePrefix("### ").trim()))
            trim.startsWith("## ") -> out.add(RichMdBlock.Heading(2, trim.removePrefix("## ").trim()))
            trim.startsWith("# ") -> out.add(RichMdBlock.Heading(1, trim.removePrefix("# ").trim()))
            trim.startsWith(">") -> {
                val qLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    qLines.add(lines[i].trim().removePrefix(">").trim())
                    i++
                }
                out.add(RichMdBlock.BlockQuote(qLines.filter { it.isNotBlank() }))
                continue
            }
            trim.startsWith("- [ ] ") || trim.startsWith("- [x] ") || trim.startsWith("- [X] ") -> {
                val items = mutableListOf<Pair<Boolean, String>>()
                while (i < lines.size) {
                    val t = lines[i].trim()
                    when {
                        t.startsWith("- [ ] ") -> items.add(false to t.removePrefix("- [ ] ").trim())
                        t.startsWith("- [x] ") || t.startsWith("- [X] ") -> items.add(true to t.substring(6).trim())
                        else -> break
                    }
                    i++
                }
                out.add(RichMdBlock.Checklist(items))
                continue
            }
            trim.startsWith("|") && trim.count { it == '|' } >= 2 -> {
                val rawRows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|") && lines[i].trim().count { it == '|' } >= 2) {
                    val row = lines[i].trim().trim('|').split('|').map { it.trim() }
                    val isSeparator = row.all { cell -> cell.isNotEmpty() && cell.all { it == '-' || it == ':' || it == ' ' } }
                    if (!isSeparator && row.any { it.isNotBlank() }) {
                        rawRows.add(row)
                    }
                    i++
                }
                if (rawRows.size >= 2) {
                    out.add(RichMdBlock.Table(headers = rawRows.first(), rows = rawRows.drop(1)))
                } else if (rawRows.size == 1) {
                    out.add(RichMdBlock.Paragraph(rawRows.first().joinToString(" • ")))
                }
                continue
            }
            mdNumberedLineRegex.matches(trim) -> {
                val m = mdNumberedLineRegex.matchEntire(trim)!!
                val num = m.groupValues[1].toIntOrNull() ?: 1
                val firstLine = m.groupValues[2].trim()
                val body = mutableListOf<String>()
                i++
                while (i < lines.size) {
                    val nextRaw = lines[i]
                    val nextTrim = nextRaw.trim()
                    if (nextTrim.isBlank()) break
                    if (nextTrim.startsWith("```") || nextTrim.startsWith("#") ||
                        mdHorizontalRuleRegex.matches(nextTrim) ||
                        mdNumberedLineRegex.matches(nextTrim) ||
                        (nextTrim.startsWith("|") && nextTrim.count { it == '|' } >= 2) ||
                        nextTrim.startsWith(">")
                    ) break
                    body.add(nextTrim)
                    i++
                }
                out.add(RichMdBlock.NumberedItem(num, firstLine, body))
                continue
            }
            mdBulletLineRegex.matches(trim) -> {
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val t = lines[i].trim()
                    val m = mdBulletLineRegex.matchEntire(t) ?: break
                    if (t.startsWith("- [ ] ") || t.startsWith("- [x] ") || t.startsWith("- [X] ")) break
                    items.add(m.groupValues[1].trim())
                    i++
                }
                out.add(RichMdBlock.BulletList(items))
                continue
            }
            else -> {
                val sb = StringBuilder(trim)
                while (i + 1 < lines.size) {
                    val next = lines[i + 1].trim()
                    if (next.isBlank() || next.startsWith("```") || next.startsWith("#") ||
                        mdHorizontalRuleRegex.matches(next) ||
                        mdNumberedLineRegex.matches(next) ||
                        mdBulletLineRegex.matches(next) ||
                        next.startsWith(">") ||
                        (next.startsWith("|") && next.count { it == '|' } >= 2)
                    ) break
                    sb.append('\n').append(next)
                    i++
                }
                out.add(RichMdBlock.Paragraph(sb.toString()))
            }
        }
        i++
    }
    return out
}

/**
 * Merges structured JSON tool citations with fallback auto-extraction of real inline URLs
 * and (when webSearchEnabled is true) bare domains like pmindia.gov.in / britannica.com / wikipedia.org.
 */
fun extractWebSourceCitations(
    markdown: String,
    existingCitations: List<AgySourceCitation>,
    webSearchEnabled: Boolean
): List<AgySourceCitation> {
    val result = mutableListOf<AgySourceCitation>()
    val seenUrls = LinkedHashSet<String>()
    val seenHosts = LinkedHashSet<String>()

    fun normalizeHost(urlOrDomain: String): String {
        val withScheme = if (urlOrDomain.startsWith("http", true)) urlOrDomain else "https://$urlOrDomain"
        return runCatching { URI(withScheme).host.orEmpty().removePrefix("www.").lowercase() }
            .getOrDefault(urlOrDomain.removePrefix("www.").lowercase())
    }

    existingCitations.forEach { cit ->
        val norm = cit.url.trim().trimEnd('/')
        if (norm.isNotBlank() && seenUrls.add(norm.lowercase())) {
            val host = normalizeHost(norm)
            if (host.isNotBlank()) seenHosts.add(host)
            result.add(cit.copy(index = result.size + 1, siteName = cit.siteName.ifBlank { host }))
        }
    }

    // Strip fenced code blocks before extracting links/domains to avoid false positives
    val proseOnly = markdown.replace(Regex("```[\\s\\S]*?```"), " ")

    // 1. Markdown links [Title](https://...)
    mdLinkRegex.findAll(proseOnly).forEach { m ->
        val title = m.groupValues[1].trim()
        val url = m.groupValues[2].trim().trimEnd('.', ',', ';', ')')
        if (seenUrls.add(url.lowercase())) {
            val host = normalizeHost(url)
            if (host.isNotBlank()) seenHosts.add(host)
            result.add(AgySourceCitation(index = result.size + 1, title = title.ifBlank { host }, url = url, siteName = host))
        }
    }

    // 2. Bare https:// URLs
    mdBareUrlRegex.findAll(proseOnly).forEach { m ->
        val url = m.value.trim().trimEnd('.', ',', ';', ')')
        if (url.contains("localhost") || url.contains("127.0.0.1")) return@forEach
        if (seenUrls.add(url.lowercase())) {
            val host = normalizeHost(url)
            if (host.isNotBlank()) seenHosts.add(host)
            result.add(AgySourceCitation(index = result.size + 1, title = host.ifBlank { url }, url = url, siteName = host))
        }
    }

    // 3. Fallback bare domain extraction when Web Search is active (e.g., pmindia.gov.in, britannica.com)
    if (webSearchEnabled && result.size < 8) {
        mdBareDomainRegex.findAll(proseOnly).forEach { m ->
            val rawDomain = m.groupValues[1].lowercase().removePrefix("www.")
            val ext = rawDomain.substringAfterLast('.', "")
            if (ext in codeFileExtensions || rawDomain.length < 5) return@forEach
            if (seenHosts.add(rawDomain)) {
                val url = "https://$rawDomain"
                if (seenUrls.add(url)) {
                    val niceTitle = rawDomain.substringBefore('.').replaceFirstChar { it.uppercase() }
                    result.add(
                        AgySourceCitation(
                            index = result.size + 1,
                            title = niceTitle,
                            url = url,
                            siteName = rawDomain
                        )
                    )
                }
            }
        }
    }

    return result.take(10)
}

/**
 * Builds AnnotatedString handling ***bold italic***, **bold**, *italic*, `inline code`,
 * [label](url) clickable links, and [1] citation pills.
 */
fun buildRichInlineAnnotatedString(
    text: String,
    citations: List<AgySourceCitation>,
    textColor: Color,
    codeBgColor: Color,
    codeTextColor: Color,
    accentColor: Color,
    boldColor: Color = textColor
): AnnotatedString = buildAnnotatedString {
    val tokenRegex = Regex(
        "(\\*\\*\\*(.+?)\\*\\*\\*)|(\\*\\*(.+?)\\*\\*)|(\\*([^*\n]+?)\\*)|(`([^`\n]+?)`)|(\\[([^\\]]+)]\\((https?://[^\\s)]+)\\))|(\\[(\\d+)])",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )
    var cursor = 0
    tokenRegex.findAll(text).forEach { m ->
        if (m.range.first > cursor) {
            append(text.substring(cursor, m.range.first))
        }
        when {
            m.groups[1] != null -> {
                withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, color = boldColor)) {
                    append(m.groupValues[2])
                }
            }
            m.groups[3] != null -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = boldColor)) {
                    append(m.groupValues[4])
                }
            }
            m.groups[5] != null -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = textColor)) {
                    append(m.groupValues[6])
                }
            }
            m.groups[7] != null -> {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        color = codeTextColor,
                        background = codeBgColor
                    )
                ) {
                    append(" ${m.groupValues[8]} ")
                }
            }
            m.groups[9] != null -> {
                val label = m.groupValues[10]
                val url = m.groupValues[11]
                pushStringAnnotation(tag = "URL", annotation = url)
                withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)) {
                    append(label)
                }
                pop()
            }
            m.groups[12] != null -> {
                val num = m.groupValues[13].toIntOrNull()
                val cit = citations.firstOrNull { it.index == num }
                if (cit != null) {
                    pushStringAnnotation(tag = "URL", annotation = cit.url)
                    withStyle(
                        SpanStyle(
                            color = accentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            background = accentColor.copy(alpha = 0.14f)
                        )
                    ) {
                        append(" ${cit.index} ")
                    }
                    pop()
                } else {
                    append(m.value)
                }
            }
        }
        cursor = m.range.last + 1
    }
    if (cursor < text.length) append(text.substring(cursor))
}

private fun highlightCodeBlock(
    code: String,
    keywordColor: Color,
    stringColor: Color,
    commentColor: Color,
    defaultColor: Color,
    numberColor: Color,
    typeColor: Color
): AnnotatedString {
    return buildAnnotatedString {
        val keywords = setOf(
            "fun", "val", "var", "class", "object", "interface", "enum", "sealed", "data", "override",
            "private", "public", "internal", "protected", "suspend", "inline", "companion",
            "return", "if", "else", "when", "for", "while", "do", "break", "continue", "in", "is", "as",
            "const", "let", "function", "async", "await", "export", "import", "from", "default",
            "def", "elif", "lambda", "with", "yield", "pass", "raise", "except", "finally",
            "true", "false", "null", "None", "True", "False", "try", "catch", "throw", "new",
            "select", "where", "insert", "update", "delete", "create", "table", "package", "echo", "fi", "done"
        )
        code.split('\n').forEachIndexed { lineIdx, line ->
            if (lineIdx > 0) append('\n')
            val trim = line.trimStart()
            if (trim.startsWith("//") || trim.startsWith("#") || trim.startsWith("--")) {
                withStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)) { append(line) }
            } else {
                val tokenRegex = Regex("(\"[^\"]*\"|'[^']*'|@[A-Za-z_][A-Za-z0-9_]*|\\b\\d+(?:\\.\\d+)?\\b|\\b[A-Za-z_][A-Za-z0-9_]*\\b)")
                var cursor = 0
                tokenRegex.findAll(line).forEach { m ->
                    if (m.range.first > cursor) append(line.substring(cursor, m.range.first))
                    val tok = m.value
                    when {
                        tok.startsWith("\"") || tok.startsWith("'") ->
                            withStyle(SpanStyle(color = stringColor)) { append(tok) }
                        tok.startsWith("@") ->
                            withStyle(SpanStyle(color = numberColor, fontWeight = FontWeight.Medium)) { append(tok) }
                        tok in keywords ->
                            withStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold)) { append(tok) }
                        tok[0].isDigit() ->
                            withStyle(SpanStyle(color = numberColor)) { append(tok) }
                        tok[0].isUpperCase() && tok.length > 1 ->
                            withStyle(SpanStyle(color = typeColor)) { append(tok) }
                        else ->
                            withStyle(SpanStyle(color = defaultColor)) { append(tok) }
                    }
                    cursor = m.range.last + 1
                }
                if (cursor < line.length) append(line.substring(cursor))
            }
        }
    }
}

@Composable
private fun RichLinkOrLongPressText(
    text: AnnotatedString,
    style: TextStyle,
    onUrlClick: (String) -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    var layoutResult by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        style = style,
        onTextLayout = { layoutResult = it },
        modifier = modifier.pointerInput(text, onLongPress) {
            detectTapGestures(
                onTap = { pos ->
                    val layout = layoutResult ?: return@detectTapGestures
                    val offset = layout.getOffsetForPosition(pos)
                    text.getStringAnnotations(tag = "URL", start = offset, end = offset)
                        .firstOrNull()?.item?.let(onUrlClick)
                },
                onLongPress = if (onLongPress != null) {
                    { onLongPress() }
                } else null
            )
        }
    )
}

@Composable
fun RichAgyMarkdownRenderer(
    markdown: String,
    citations: List<AgySourceCitation> = emptyList(),
    webSearchEnabled: Boolean = false,
    onRunCode: ((String) -> Unit)? = null,
    onApplyDiff: ((String) -> Unit)? = null,
    onFeedback: (String) -> Unit = {},
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseRichMarkdownBlocks(markdown) }
    val resolvedCitations = remember(markdown, citations, webSearchEnabled) {
        extractWebSourceCitations(markdown, citations, webSearchEnabled)
    }
    val numberedCount = remember(blocks) { blocks.count { it is RichMdBlock.NumberedItem } }
    val isLongStructured = markdown.length > 220 ||
        numberedCount >= 2 ||
        blocks.any { it is RichMdBlock.Heading || it is RichMdBlock.Code || it is RichMdBlock.Table }

    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val tabColor = VenomColors.MidnightSurface.toArgb()

    val codeBg = VenomColors.CyanAccent.copy(alpha = 0.13f)
    val codeText = VenomColors.CyanAccent
    val accent = VenomColors.CyanAccent
    val primaryText = VenomColors.TextPrimary

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEachIndexed { idx, block ->
            when (block) {
                is RichMdBlock.Divider -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .height(1.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        VenomColors.GlassBorder.copy(alpha = 0.7f),
                                        VenomColors.CyanAccent.copy(alpha = 0.45f),
                                        VenomColors.GlassBorder.copy(alpha = 0.7f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }

                is RichMdBlock.Heading -> {
                    val fontSize = when {
                        !isLongStructured -> 15.5.sp
                        block.level == 1 -> 19.sp
                        block.level == 2 -> 17.sp
                        else -> 15.5.sp
                    }
                    Text(
                        text = buildRichInlineAnnotatedString(block.text, resolvedCitations, primaryText, codeBg, codeText, accent),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = fontSize, lineHeight = fontSize * 1.32f),
                        fontWeight = FontWeight.Bold,
                        color = primaryText
                    )
                }

                is RichMdBlock.Paragraph -> {
                    val annotated = remember(block.text, resolvedCitations, primaryText) {
                        buildRichInlineAnnotatedString(block.text, resolvedCitations, primaryText, codeBg, codeText, accent)
                    }
                    val bodySize = if (isLongStructured) 15.sp else 14.5.sp
                    RichLinkOrLongPressText(
                        text = annotated,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = bodySize,
                            lineHeight = bodySize * 1.5f,
                            color = primaryText
                        ),
                        onUrlClick = { url -> openInCustomTabOrBrowser(context, url, tabColor) },
                        onLongPress = onLongPress
                    )
                }

                is RichMdBlock.BlockQuote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(14.dp))
                            .background(ClayColors.SurfaceSoft)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .fillMaxHeight()
                                .background(VenomColors.CyanAccent)
                        )
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            block.lines.forEach { qLine ->
                                Text(
                                    text = buildRichInlineAnnotatedString(qLine, resolvedCitations, VenomColors.TextSecondary, codeBg, codeText, accent),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                                    fontStyle = FontStyle.Italic,
                                    color = VenomColors.TextSecondary
                                )
                            }
                        }
                    }
                }

                is RichMdBlock.BulletList -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        block.items.forEach { item ->
                            val annotated = remember(item, resolvedCitations, primaryText) {
                                buildRichInlineAnnotatedString(item, resolvedCitations, primaryText, codeBg, codeText, accent)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 2.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 8.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(VenomColors.CyanAccent)
                                )
                                RichLinkOrLongPressText(
                                    text = annotated,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = if (isLongStructured) 14.5.sp else 14.sp,
                                        lineHeight = 21.sp,
                                        color = primaryText
                                    ),
                                    onUrlClick = { url -> openInCustomTabOrBrowser(context, url, tabColor) },
                                    onLongPress = onLongPress,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                is RichMdBlock.NumberedItem -> {
                    val wrapInCard = isLongStructured && numberedCount >= 2
                    val content: @Composable () -> Unit = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(VenomColors.VioletAccent.copy(alpha = 0.16f))
                                    .border(1.dp, VenomColors.VioletAccent.copy(alpha = 0.4f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${block.number}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    color = VenomColors.VioletAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                val titleAnnotated = remember(block.title, resolvedCitations, primaryText) {
                                    buildRichInlineAnnotatedString(block.title, resolvedCitations, primaryText, codeBg, codeText, accent)
                                }
                                RichLinkOrLongPressText(
                                    text = titleAnnotated,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 14.5.sp,
                                        lineHeight = 21.sp,
                                        color = primaryText
                                    ),
                                    onUrlClick = { url -> openInCustomTabOrBrowser(context, url, tabColor) },
                                    onLongPress = onLongPress
                                )
                                block.bodyLines.forEach { bLine ->
                                    val isSubBullet = mdBulletLineRegex.matches(bLine)
                                    val cleanLine = if (isSubBullet) mdBulletLineRegex.matchEntire(bLine)!!.groupValues[1].trim() else bLine
                                val lineAnn = remember(cleanLine, resolvedCitations, primaryText) {
                                        buildRichInlineAnnotatedString(cleanLine, resolvedCitations, VenomColors.TextSecondary, codeBg, codeText, accent, boldColor = primaryText)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.Top) {
                                        if (isSubBullet) {
                                            Box(
                                                modifier = Modifier
                                                    .padding(top = 8.dp)
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(VenomColors.CyanAccent.copy(alpha = 0.85f))
                                            )
                                        }
                                        RichLinkOrLongPressText(
                                            text = lineAnn,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontSize = 13.5.sp,
                                                lineHeight = 20.sp,
                                                color = VenomColors.TextSecondary
                                            ),
                                            onUrlClick = { url -> openInCustomTabOrBrowser(context, url, tabColor) },
                                            onLongPress = onLongPress,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (wrapInCard) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .clip(RoundedCornerShape(16.dp))
                                .background(ClayColors.SurfaceWhite)
                                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(VenomColors.VioletAccent.copy(alpha = 0.72f))
                            )
                            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)) {
                                content()
                            }
                        }
                    } else {
                        content()
                    }
                }

                is RichMdBlock.Code -> {
                    val isDiff = block.language.equals("diff", true) || block.content.contains("diff --git")
                    val kwColor = VenomColors.VioletAccent
                    val strColor = VenomColors.EmeraldAccent
                    val cmtColor = VenomColors.TextMuted
                    val defColor = VenomColors.TextPrimary
                    val numColor = VenomColors.AmberAccent
                    val typColor = VenomColors.CyanAccent
                    val delColor = VenomColors.CrimsonAccent
                    val highlighted = remember(block.content, isDiff, kwColor, strColor, cmtColor, defColor, numColor, typColor, delColor) {
                        if (isDiff) {
                            buildAnnotatedString {
                                block.content.split('\n').forEachIndexed { li, l ->
                                    if (li > 0) append('\n')
                                    val c = when {
                                        l.startsWith("+") && !l.startsWith("+++") -> strColor
                                        l.startsWith("-") && !l.startsWith("---") -> delColor
                                        l.startsWith("@@") -> typColor
                                        else -> defColor
                                    }
                                    withStyle(SpanStyle(color = c)) { append(l) }
                                }
                            }
                        } else {
                            highlightCodeBlock(
                                code = block.content,
                                keywordColor = kwColor,
                                stringColor = strColor,
                                commentColor = cmtColor,
                                defaultColor = defColor,
                                numberColor = numColor,
                                typeColor = typColor
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(ClayColors.SurfaceWhite)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                            .padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = block.language.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                                color = VenomColors.CyanAccent,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                var copiedCode by remember(block.content) { mutableStateOf(false) }
                                LaunchedEffect(copiedCode) {
                                    if (copiedCode) {
                                        kotlinx.coroutines.delay(5000L)
                                        copiedCode = false
                                    }
                                }
                                Text(
                                    text = if (copiedCode) "Copied ✓" else "Copy",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (copiedCode) VenomColors.EmeraldAccent else VenomColors.TextSecondary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable {
                                        clipboard.setText(AnnotatedString(block.content))
                                        copiedCode = true
                                        onFeedback("Code copied.")
                                    }
                                )
                                if (onRunCode != null && !isDiff) {
                                    Text(
                                        text = "Run",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VenomColors.EmeraldAccent,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable { onRunCode(block.content) }
                                    )
                                }
                                if (onApplyDiff != null && isDiff) {
                                    Text(
                                        text = "Apply diff",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VenomColors.VioletAccent,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable { onApplyDiff(block.content) }
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ClayColors.SurfaceSoft)
                                .padding(10.dp)
                                .horizontalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = highlighted,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.5.sp
                                )
                            )
                        }
                    }
                }

                is RichMdBlock.Table -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(ClayColors.SurfaceWhite)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                            .padding(8.dp)
                            .horizontalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(VenomColors.CyanAccent.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            block.headers.forEach { h ->
                                Text(
                                    text = buildRichInlineAnnotatedString(h, resolvedCitations, VenomColors.CyanAccent, codeBg, codeText, accent),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = VenomColors.CyanAccent,
                                    modifier = Modifier.widthIn(min = 84.dp, max = 180.dp)
                                )
                            }
                        }
                        block.rows.forEachIndexed { rIdx, row ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (rIdx % 2 == 1) ClayColors.SurfaceSoft else Color.Transparent)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                block.headers.indices.forEach { cIdx ->
                                    val cell = row.getOrElse(cIdx) { "" }
                                    Text(
                                        text = buildRichInlineAnnotatedString(cell, resolvedCitations, primaryText, codeBg, codeText, accent),
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                        color = primaryText,
                                        modifier = Modifier.widthIn(min = 84.dp, max = 180.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                is RichMdBlock.Checklist -> {
                    val checkedState = remember(idx, block.items) {
                        mutableStateListOf<Boolean>().apply { block.items.forEach { add(it.first) } }
                    }
                    GlassCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
                        block.items.forEachIndexed { itemIdx, (_, label) ->
                            val isDone = checkedState.getOrElse(itemIdx) { false }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (itemIdx in checkedState.indices) checkedState[itemIdx] = !isDone
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(if (isDone) VenomColors.EmeraldAccent else Color.Transparent)
                                        .border(1.5.dp, if (isDone) VenomColors.EmeraldAccent else VenomColors.GlassBorder, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isDone) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = buildRichInlineAnnotatedString(label, resolvedCitations, if (isDone) VenomColors.TextMuted else primaryText, codeBg, codeText, accent),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (isDone) VenomColors.TextMuted else primaryText
                                )
                            }
                        }
                    }
                }
            }
        }

        if (resolvedCitations.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            AgySourceCarousel(
                citations = resolvedCitations,
                onCopyLink = { url ->
                    clipboard.setText(AnnotatedString(url))
                    onFeedback("Source link copied.")
                },
                onFeedback = onFeedback
            )
        }
    }
}
