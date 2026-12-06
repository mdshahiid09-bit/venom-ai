package com.venomai.free.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private sealed interface ChangelogBlock {
    data class Heading(val level: Int, val text: String) : ChangelogBlock
    data class BulletItem(val marker: String, val text: String) : ChangelogBlock
    data class CodeBlock(val code: String) : ChangelogBlock
    data class Paragraph(val text: String) : ChangelogBlock
}

@Composable
fun ChangelogMarkdownView(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseChangelogBlocks(markdown) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (blocks.isEmpty()) {
            Text(
                text = "No detailed release notes were provided for this version.",
                style = MaterialTheme.typography.bodyMedium,
                color = ClayColors.TextMuted,
                lineHeight = 20.sp
            )
            return@Column
        }

        blocks.forEach { block ->
            when (block) {
                is ChangelogBlock.Heading -> {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = buildInlineAnnotatedString(block.text, isHeading = true),
                        style = when (block.level) {
                            1 -> MaterialTheme.typography.titleMedium
                            2 -> MaterialTheme.typography.titleSmall
                            else -> MaterialTheme.typography.labelLarge
                        },
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 20.sp
                    )
                }

                is ChangelogBlock.BulletItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (block.marker == "•") {
                            Box(
                                modifier = Modifier
                                    .padding(top = 7.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(ClayColors.AccentBlue)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                        } else {
                            Text(
                                text = block.marker,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ClayColors.AccentBlue,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                        Text(
                            text = buildInlineAnnotatedString(block.text),
                            style = MaterialTheme.typography.bodyMedium,
                            color = ClayColors.TextDark.copy(alpha = 0.88f),
                            lineHeight = 20.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is ChangelogBlock.CodeBlock -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x163B5284))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = block.code,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            color = ClayColors.TextDark,
                            lineHeight = 18.sp
                        )
                    }
                }

                is ChangelogBlock.Paragraph -> {
                    Text(
                        text = buildInlineAnnotatedString(block.text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ClayColors.TextMuted,
                        lineHeight = 20.sp
                    )
                }
            }
        }
    }
}

private fun parseChangelogBlocks(raw: String): List<ChangelogBlock> {
    val normalized = raw.replace("\r\n", "\n").replace("\r", "\n").trim()
    if (normalized.isBlank()) return emptyList()

    val lines = normalized.lines()
    val result = mutableListOf<ChangelogBlock>()
    val paragraphBuffer = StringBuilder()
    val codeBuffer = StringBuilder()
    var inCodeBlock = false

    fun flushParagraph() {
        val text = paragraphBuffer.toString().trim()
        if (text.isNotEmpty()) {
            result.add(ChangelogBlock.Paragraph(text))
        }
        paragraphBuffer.clear()
    }

    val headingRegex = Regex("^(#{1,6})\\s+(.+)$")
    val bulletRegex = Regex("^\\s*[-*•+]\\s+(.+)$")
    val numberedRegex = Regex("^\\s*(\\d+\\.)\\s+(.+)$")
    val hrRegex = Regex("^\\s*([-*_]){3,}\\s*$")

    for (line in lines) {
        val trimmed = line.trim()

        if (trimmed.startsWith("```")) {
            flushParagraph()
            if (inCodeBlock) {
                val code = codeBuffer.toString().trimEnd()
                if (code.isNotEmpty()) result.add(ChangelogBlock.CodeBlock(code))
                codeBuffer.clear()
                inCodeBlock = false
            } else {
                inCodeBlock = true
            }
            continue
        }

        if (inCodeBlock) {
            codeBuffer.append(line).append("\n")
            continue
        }

        if (trimmed.isEmpty() || hrRegex.matches(trimmed)) {
            flushParagraph()
            continue
        }

        val headingMatch = headingRegex.matchEntire(trimmed)
        if (headingMatch != null) {
            flushParagraph()
            val level = headingMatch.groupValues[1].length.coerceIn(1, 3)
            val title = headingMatch.groupValues[2].trim()
            result.add(ChangelogBlock.Heading(level, title))
            continue
        }

        val bulletMatch = bulletRegex.matchEntire(line)
        if (bulletMatch != null) {
            flushParagraph()
            result.add(ChangelogBlock.BulletItem("•", bulletMatch.groupValues[1].trim()))
            continue
        }

        val numberedMatch = numberedRegex.matchEntire(line)
        if (numberedMatch != null) {
            flushParagraph()
            result.add(
                ChangelogBlock.BulletItem(
                    marker = numberedMatch.groupValues[1],
                    text = numberedMatch.groupValues[2].trim()
                )
            )
            continue
        }

        if (paragraphBuffer.isNotEmpty()) paragraphBuffer.append(" ")
        paragraphBuffer.append(trimmed)
    }

    if (inCodeBlock && codeBuffer.isNotEmpty()) {
        result.add(ChangelogBlock.CodeBlock(codeBuffer.toString().trimEnd()))
    }
    flushParagraph()
    return result
}

private val INLINE_TOKEN_REGEX = Regex(
    """\[([^\]]+)\]\((https?://[^\s)]+)\)|(https?://[^\s<>()]+)|(\*\*|__)([^*_]+?)\4|`([^`]+)`|\*([^*]+?)\*"""
)

private fun buildInlineAnnotatedString(
    text: String,
    isHeading: Boolean = false
): AnnotatedString {
    val linkStyle = TextLinkStyles(
        style = SpanStyle(
            color = ClayColors.AccentBlue,
            fontWeight = FontWeight.SemiBold,
            textDecoration = TextDecoration.Underline
        )
    )
    val boldStyle = SpanStyle(
        fontWeight = FontWeight.Bold,
        color = ClayColors.TextDark
    )
    val codeStyle = SpanStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        color = ClayColors.TextDark,
        background = Color(0x1F3B82F6)
    )
    val italicStyle = SpanStyle(
        fontStyle = FontStyle.Italic
    )

    return buildAnnotatedString {
        var cursor = 0
        for (match in INLINE_TOKEN_REGEX.findAll(text)) {
            if (match.range.first > cursor) {
                append(cleanResidualMarkdown(text.substring(cursor, match.range.first)))
            }

            val mdLinkLabel = match.groups[1]?.value
            val mdLinkUrl = match.groups[2]?.value
            val bareUrl = match.groups[3]?.value
            val boldContent = match.groups[5]?.value
            val codeContent = match.groups[6]?.value
            val italicContent = match.groups[7]?.value

            when {
                mdLinkLabel != null && mdLinkUrl != null -> {
                    withLink(LinkAnnotation.Url(url = mdLinkUrl, styles = linkStyle)) {
                        append(cleanResidualMarkdown(mdLinkLabel))
                    }
                }

                bareUrl != null -> {
                    val trimmedUrl = bareUrl.trimEnd('.', ',', ';', ')', ']')
                    val trailing = bareUrl.removePrefix(trimmedUrl)
                    withLink(LinkAnnotation.Url(url = trimmedUrl, styles = linkStyle)) {
                        append(friendlyLabelForUrl(trimmedUrl))
                    }
                    if (trailing.isNotEmpty()) append(trailing)
                }

                boldContent != null -> {
                    if (isHeading) {
                        append(boldContent)
                    } else {
                        withStyle(boldStyle) { append(boldContent) }
                    }
                }

                codeContent != null -> {
                    withStyle(codeStyle) { append(" $codeContent ") }
                }

                italicContent != null -> {
                    withStyle(italicStyle) { append(italicContent) }
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            append(cleanResidualMarkdown(text.substring(cursor)))
        }
    }
}

private fun cleanResidualMarkdown(segment: String): String {
    return segment
        .replace("**", "")
        .replace("__", "")
        .replace("~~", "")
}

private fun friendlyLabelForUrl(url: String): String {
    val compareMatch = Regex("/compare/([^/?#]+)").find(url)
    if (compareMatch != null) {
        return "Compare ${compareMatch.groupValues[1]}"
    }
    val prMatch = Regex("/pull/(\\d+)").find(url)
    if (prMatch != null) {
        return "Pull Request #${prMatch.groupValues[1]}"
    }
    val issueMatch = Regex("/issues/(\\d+)").find(url)
    if (issueMatch != null) {
        return "Issue #${issueMatch.groupValues[1]}"
    }
    val releaseMatch = Regex("/releases/tag/([^/?#]+)").find(url)
    if (releaseMatch != null) {
        return "Release ${releaseMatch.groupValues[1]}"
    }
    val host = url.substringAfter("://").substringBefore("/").removePrefix("www.")
    return if (host.isNotBlank()) "Open $host" else "Open Link"
}
