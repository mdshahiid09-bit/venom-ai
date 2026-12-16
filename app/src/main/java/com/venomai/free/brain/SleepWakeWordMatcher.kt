package com.venomai.free.brain

/**
 * Rolling 4-second wake-phrase matcher for Sleep Standby Mode.
 * Handles streaming word chunks (e.g. "Hey" + " Venom"), Hindi Devanagari ASR
 * ("हे वेनम", "जाग जाओ"), and common Indian-accent phonetic variants ("hey venam", "hey benam").
 */
class SleepWakeWordMatcher(private val windowMs: Long = 4_000L) {

    private val buffer = StringBuilder()
    private var lastChunkAtMs: Long = 0L

    @Synchronized
    fun reset() {
        buffer.setLength(0)
        lastChunkAtMs = 0L
    }

    @Synchronized
    fun appendChunkAndCheckWake(chunk: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val clean = chunk.trim()
        if (clean.isEmpty()) return false
        if (lastChunkAtMs > 0L && (nowMs - lastChunkAtMs) > windowMs) {
            buffer.setLength(0)
        }
        lastChunkAtMs = nowMs
        if (buffer.isNotEmpty()) buffer.append(' ')
        buffer.append(clean)
        if (buffer.length > 160) {
            buffer.delete(0, buffer.length - 160)
        }
        val combined = buffer.toString().lowercase()
        val matched = matchesWakePhrase(combined)
        if (matched) {
            reset()
        }
        return matched
    }

    companion object {
        private val SUBSTRING_TRIGGERS = listOf(
            // English & Hinglish
            "hey venom", "hi venom", "ok venom", "okay venom", "hello venom",
            "venom wake", "wake up", "hey venam", "hey benam", "hey binam",
            "hey venum", "hey phenom", "hey vanam", "hey vinam",
            "jaag jao", "jag jao", "jaag ja", "jag ja", "uth jao", "uth jaao", "utho",
            "sun rahe", "sun rahi",
            // Hindi Devanagari ASR
            "हे वेनम", "हाय वेनम", "ओके वेनम", "वेनम", "वेनॉम", "बेनम", "वेनाम",
            "जाग जाओ", "जाग जा", "उठ जाओ", "उठ जा", "सुन रहे", "सुन रही"
        )

        private val EXACT_WORD_TRIGGERS = setOf("venom", "venam", "venum")

        fun matchesWakePhrase(normalizedLowerText: String): Boolean {
            val text = normalizedLowerText.trim().lowercase()
            if (text.isEmpty()) return false
            if (SUBSTRING_TRIGGERS.any { text.contains(it) }) return true
            val words = text.split(Regex("[\\s,.;:!?]+"))
            return words.any { it in EXACT_WORD_TRIGGERS }
        }
    }
}
