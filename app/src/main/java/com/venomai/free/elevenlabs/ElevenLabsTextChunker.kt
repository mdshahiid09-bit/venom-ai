package com.venomai.free.elevenlabs

import java.text.BreakIterator
import java.util.Locale

data class ChunkerChunk(
    val text: String,
    val flush: Boolean = false
)

data class TurnCompleteEmission(
    val chunks: List<ChunkerChunk>,
    val sendEndOfStream: Boolean
)

/**
 * Pure-JVM streaming text chunker for ElevenLabs stream-input WebSocket (auto_mode=true).
 *
 * Contract:
 * - Appends incoming transcription fragments EXACTLY as received (never inserts or trims spaces).
 * - Consumes each fragment once.
 * - Splits on sentence punctuation (. ! ? । ॥ \n), never on '.' between digits (e.g. 3.14).
 * - When the buffer exceeds ~120 characters without sentence punctuation, cuts at the last
 *   comma or whitespace outside words and outside Unicode grapheme clusters (Devanagari matras).
 * - Strips markdown, emoji, and bracketed stage tags ([laughs], [sighs]) before sending.
 * - Skips empty sanitized chunks. Each emitted chunk ends with exactly one trailing space.
 * - On generationComplete: flushes remainder with flush=true.
 * - On turnComplete: flushes any late remainder with flush=true, then signals "" EXACTLY ONCE.
 */
class ElevenLabsTextChunker(
    private val softMaxChars: Int = DEFAULT_SOFT_MAX_CHARS,
    private val hardMaxChars: Int = DEFAULT_HARD_MAX_CHARS
) {
    private val buffer = StringBuilder()
    private var endOfStreamSent = false

    fun appendFragment(fragment: String): List<ChunkerChunk> {
        if (fragment.isEmpty() || endOfStreamSent) return emptyList()
        buffer.append(fragment)
        return drainReadyChunks(forceFlush = false)
    }

    fun onGenerationComplete(): List<ChunkerChunk> {
        if (endOfStreamSent) return emptyList()
        return drainReadyChunks(forceFlush = true)
    }

    fun onTurnComplete(): TurnCompleteEmission {
        if (endOfStreamSent) {
            return TurnCompleteEmission(chunks = emptyList(), sendEndOfStream = false)
        }
        val lateChunks = drainReadyChunks(forceFlush = true)
        endOfStreamSent = true
        return TurnCompleteEmission(chunks = lateChunks, sendEndOfStream = true)
    }

    fun hasBufferedText(): Boolean = buffer.isNotEmpty()

    fun reset() {
        buffer.setLength(0)
        endOfStreamSent = false
    }

    private fun drainReadyChunks(forceFlush: Boolean): List<ChunkerChunk> {
        val out = mutableListOf<ChunkerChunk>()
        while (buffer.isNotEmpty()) {
            // If an unclosed bracketed stage tag (e.g. "[lau") is in flight, wait briefly for ']'
            if (!forceFlush && hasShortPendingStageTag(buffer)) {
                break
            }
            val splitEnd = findNextSplitEnd(buffer, forceFlush)
            if (splitEnd <= 0) break

            val rawSlice = buffer.substring(0, splitEnd)
            buffer.delete(0, splitEnd)

            val cleaned = sanitizeForSpeech(rawSlice)
            if (cleaned.isNotEmpty()) {
                out += ChunkerChunk(text = "$cleaned ", flush = forceFlush && buffer.isEmpty())
            }
        }
        return out
    }

    private fun findNextSplitEnd(sb: CharSequence, forceFlush: Boolean): Int {
        val len = sb.length
        if (len == 0) return 0

        // 1. Prefer earliest complete sentence boundary (. ! ? । ॥ \n), skipping decimals (digit.digit) and URLs/domains.
        for (i in 0 until len) {
            val ch = sb[i]
            if (isSentencePunctuation(ch)) {
                if (ch == '.' && (isDecimalDot(sb, i) || isInsideUrlOrMarkdownLink(sb, i))) continue
                var end = i + 1
                // Keep consecutive sentence punctuation (e.g. "?!", "..", "...") together.
                while (end < len && isSentencePunctuation(sb[end]) && sb[end] != '\n') {
                    end++
                }
                // Include trailing closing quote/paren right after sentence punctuation.
                while (end < len && (sb[end] == '"' || sb[end] == '\'' || sb[end] == ')' || sb[end] == '”' || sb[end] == '’')) {
                    end++
                }
                // Don't split mid-grapheme if a combining mark immediately follows (rare, defensive).
                end = advanceToGraphemeEnd(sb, end)
                // If this was just a single '.', wait one char to confirm it isn't a decimal like "3." + "14"!
                if (!forceFlush && ch == '.' && end == len && i > 0 && sb[i - 1].isDigit()) {
                    return 0
                }
                return end
            }
        }

        // 2. No sentence punctuation yet — check soft max (~120 chars).
        if (!forceFlush && len >= softMaxChars) {
            val commaOrSpaceCut = findLastCommaOrWhitespaceCut(sb, minOf(len, hardMaxChars))
            if (commaOrSpaceCut > 0) {
                return advanceToGraphemeEnd(sb, commaOrSpaceCut)
            }
            // No comma/space yet: wait until a boundary arrives, unless past hard cap.
            if (len >= hardMaxChars) {
                return floorToGraphemeBoundary(sb, hardMaxChars)
            }
            return 0
        }

        // 3. Explicit flush (generationComplete / turnComplete).
        return if (forceFlush) len else 0
    }

    private fun findLastCommaOrWhitespaceCut(sb: CharSequence, limit: Int): Int {
        var lastComma = -1
        var lastSpace = -1
        var inBracket = false
        for (i in 0 until limit) {
            val ch = sb[i]
            if (ch == '[') inBracket = true
            else if (ch == ']') inBracket = false
            if (inBracket) continue
            if (ch == ',' || ch == '،' || ch == '、' || ch == ';' || ch == ':') {
                lastComma = i + 1
            } else if (ch.isWhitespace()) {
                lastSpace = i + 1
            }
        }
        return when {
            lastComma > 0 && lastComma >= limit / 3 -> lastComma
            lastSpace > 0 -> lastSpace
            lastComma > 0 -> lastComma
            else -> -1
        }
    }

    private fun hasShortPendingStageTag(sb: CharSequence): Boolean {
        val lastOpen = sb.lastIndexOf('[')
        if (lastOpen < 0) return false
        val lastClose = sb.lastIndexOf(']')
        if (lastClose > lastOpen) return false
        return (sb.length - lastOpen) <= MAX_PENDING_STAGE_TAG_LEN
    }

    private fun isSentencePunctuation(ch: Char): Boolean =
        ch == '.' || ch == '!' || ch == '?' || ch == '।' || ch == '॥' || ch == '\n'

    private fun isDecimalDot(sb: CharSequence, dotIndex: Int): Boolean {
        val prev = if (dotIndex > 0) sb[dotIndex - 1] else return false
        val next = if (dotIndex + 1 < sb.length) sb[dotIndex + 1] else return false
        return prev.isDigit() && next.isDigit()
    }

    private fun isInsideUrlOrMarkdownLink(sb: CharSequence, dotIndex: Int): Boolean {
        val next = if (dotIndex + 1 < sb.length) sb[dotIndex + 1] else return false
        if (next.isWhitespace()) return false
        // Scan back to the start of the current whitespace-delimited token or markdown link `](`
        var start = dotIndex
        while (start > 0 && !sb[start - 1].isWhitespace()) {
            start--
        }
        val tokenPrefix = sb.subSequence(start, dotIndex + 1).toString().lowercase(Locale.ROOT)
        if (tokenPrefix.contains("http://") || tokenPrefix.contains("https://") || tokenPrefix.contains("www.") || tokenPrefix.contains("](")) {
            return true
        }
        val prev = if (dotIndex > 0) sb[dotIndex - 1] else return false
        return prev.isLetterOrDigit() && next.isLetter() && sb.subSequence(start, minOf(sb.length, dotIndex + 4)).contains("/")
    }

    private fun advanceToGraphemeEnd(sb: CharSequence, index: Int): Int {
        val text = sb.toString()
        if (index <= 0) return 0
        if (index >= text.length) return text.length
        val bi = BreakIterator.getCharacterInstance(Locale.ROOT)
        bi.setText(text)
        if (bi.isBoundary(index)) return index
        val next = bi.following(index)
        return if (next == BreakIterator.DONE) text.length else next
    }

    private fun floorToGraphemeBoundary(sb: CharSequence, index: Int): Int {
        val text = sb.toString()
        if (index <= 0) return 0
        if (index >= text.length) return text.length
        val bi = BreakIterator.getCharacterInstance(Locale.ROOT)
        bi.setText(text)
        if (bi.isBoundary(index)) return index
        val prev = bi.preceding(index)
        return if (prev == BreakIterator.DONE || prev <= 0) text.length else prev
    }

    companion object {
        const val DEFAULT_SOFT_MAX_CHARS = 120
        const val DEFAULT_HARD_MAX_CHARS = 240
        private const val MAX_PENDING_STAGE_TAG_LEN = 40

        private val STAGE_TAG_REGEX = Regex("""\[[^\]]*]""")
        private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)]\((https?://[^)]+)\)""")
        private val FENCED_CODE_MARKER_REGEX = Regex("""```[A-Za-z0-9_+\-]*""")
        private val HEADING_PREFIX_REGEX = Regex("""(?m)^\s{0,3}#{1,6}\s+""")
        private val BULLET_PREFIX_REGEX = Regex("""(?m)^\s*[-*•]\s+""")
        private val MULTI_SPACE_REGEX = Regex("""\s+""")

        /**
         * Strips bracketed stage tags, markdown markers, and emoji/pictographs while preserving
         * Devanagari (including all matras/virama/danda), Latin text, digits, and speech punctuation.
         */
        fun sanitizeForSpeech(raw: String): String {
            if (raw.isBlank()) return ""
            var s = raw
            // Unwrap markdown links [label](url) -> label before stripping bracketed stage tags
            s = MARKDOWN_LINK_REGEX.replace(s, "$1")
            s = STAGE_TAG_REGEX.replace(s, " ")
            s = FENCED_CODE_MARKER_REGEX.replace(s, " ")
            s = HEADING_PREFIX_REGEX.replace(s, "")
            s = BULLET_PREFIX_REGEX.replace(s, "")
            s = s.replace("**", "")
                .replace("__", "")
                .replace("~~", "")
                .replace("`", "")
                .replace("*", "")
                .replace("_", "")
                .replace(">", " ")
            s = stripEmojiAndSymbols(s)
            s = MULTI_SPACE_REGEX.replace(s, " ").trim()
            // Skip pure punctuation leftovers (e.g. "[]" stripped down to ".")
            val hasSpeakableContent = s.any { it.isLetterOrDigit() }
            return if (hasSpeakableContent) s else ""
        }

        private fun stripEmojiAndSymbols(input: String): String {
            val out = StringBuilder(input.length)
            var i = 0
            while (i < input.length) {
                val cp = input.codePointAt(i)
                val charCount = Character.charCount(cp)
                if (!isEmojiOrNonSpeechSymbol(cp)) {
                    out.appendCodePoint(cp)
                } else {
                    out.append(' ')
                }
                i += charCount
            }
            return out.toString()
        }

        private fun isEmojiOrNonSpeechSymbol(cp: Int): Boolean {
            // Preserve Devanagari block including matras, virama, danda (। ॥), digits.
            if (cp in 0x0900..0x097F) return false
            // Zero-width joiner / variation selectors / skin-tone modifiers used in emoji sequences.
            if (cp == 0xFE0F || cp == 0xFE0E || cp == 0x200D || cp == 0x20E3) return true
            if (cp in 0x1F3FB..0x1F3FF) return true
            // Major emoji / pictograph Unicode blocks.
            if (cp in 0x1F000..0x1FAFF) return true
            if (cp in 0x2600..0x27BF) return true
            if (cp in 0x2300..0x23FF) return true
            if (cp in 0x2B00..0x2BFF) return true
            val type = Character.getType(cp)
            return type == Character.OTHER_SYMBOL.toInt()
        }
    }
}
