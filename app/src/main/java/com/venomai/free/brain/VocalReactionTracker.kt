package com.venomai.free.brain

/**
 * Thread-safe runtime anti-repeat ring buffer for Girlfriend Mode vocal reactions.
 *
 * Tracks the last [windowSize] (default 5) unique vocal reactions used by Gemini Live
 * across all 5 natural reaction groups, preventing consecutive or recent duplicates.
 * Zero Android TextToSpeech, zero hardcoded canned audio scripts.
 */
class VocalReactionTracker(
    val windowSize: Int = DEFAULT_WINDOW_SIZE
) {
    enum class ReactionGroup(val label: String) {
        SWEET_WARM("Sweet & Warm"),
        EXCITED_HAPPY("Excited & Happy"),
        SURPRISED_PLAYFUL("Surprised & Playful"),
        CARING_EMPATHY("Caring & Empathy"),
        THINKING_LISTENING("Thinking & Listening")
    }

    data class ReactionSpec(
        val id: String,
        val displayLabel: String,
        val group: ReactionGroup,
        val pattern: Regex
    )

    private val lock = Any()
    private val recentIds = ArrayDeque<String>()

    init {
        require(windowSize >= 1) { "windowSize must be >= 1" }
    }

    /**
     * Records a reaction label/id into the bounded anti-repeat ring buffer.
     * Re-recording an existing id moves it to the most-recent position with zero duplicates.
     */
    fun record(reaction: String) {
        val clean = normalizeKey(reaction)
        if (clean.isEmpty()) return
        synchronized(lock) {
            recentIds.remove(clean)
            recentIds.addLast(clean)
            while (recentIds.size > windowSize) {
                recentIds.removeFirst()
            }
        }
    }

    /**
     * Scans spoken/transcribed Gemini Live output text across all 5 natural reaction groups,
     * records every distinct match, and returns the newly recorded reaction IDs in order.
     */
    fun recordFromAssistantText(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val matched = detectReactions(text)
        if (matched.isNotEmpty()) {
            synchronized(lock) {
                matched.forEach { spec ->
                    recentIds.remove(spec.id)
                    recentIds.addLast(spec.id)
                    while (recentIds.size > windowSize) {
                        recentIds.removeFirst()
                    }
                }
            }
        }
        return matched.map { it.id }
    }

    /** Returns a snapshot of recently used reaction IDs (oldest -> newest). */
    fun recentReactions(): List<String> = synchronized(lock) {
        recentIds.toList()
    }

    /** True if the normalized reaction ID/label is inside the active cooldown window. */
    fun isRecentlyUsed(reaction: String): Boolean {
        val clean = normalizeKey(reaction)
        if (clean.isEmpty()) return false
        return synchronized(lock) { clean in recentIds }
    }

    /**
     * Builds a compact silent Gemini Live turn directive listing recently used reactions
     * so the model organically rotates to fresh groups instead of repeating them.
     * Returns null when no reactions have been recorded yet.
     */
    fun buildAvoidRepeatDirective(): String? {
        val snapshot = recentReactions()
        if (snapshot.isEmpty()) return null
        val displayUsed = snapshot.joinToString(", ") { id ->
            REACTION_BY_ID[id]?.displayLabel ?: id
        }
        val usedGroups = snapshot.mapNotNull { REACTION_BY_ID[it]?.group }.toSet()
        val freshGroup = ReactionGroup.entries.firstOrNull { it !in usedGroups }
        val freshHint = freshGroup?.let { grp ->
            " Prefer a fresh reaction from ${grp.label} only if it fits naturally."
        }.orEmpty()
        return "[VOCAL ANTI-REPEAT — DO NOT READ ALOUD]: Recently used reactions (last $windowSize window): " +
            "[$displayUsed]. Do NOT repeat any of these on this turn.$freshHint " +
            "Use 1–2 subtle organic micro-reactions with breathing pauses in the currently selected language, never robotic or childish."
    }

    /** Clears all tracked reactions (called on new session/disconnect). */
    fun reset() {
        synchronized(lock) {
            recentIds.clear()
        }
    }

    companion object {
        const val DEFAULT_WINDOW_SIZE = 5

        val ALL_REACTIONS: List<ReactionSpec> = listOf(
            // 1. Sweet & Warm
            ReactionSpec("aww", "aww", ReactionGroup.SWEET_WARM, Regex("""\ba+w{2,}\b|ऑ+व+|अव्व""")),
            ReactionSpec("oww", "oww", ReactionGroup.SWEET_WARM, Regex("""\bo+w{2,}\b""")),
            ReactionSpec("hayye", "hayye", ReactionGroup.SWEET_WARM, Regex("""\bhay{1,3}e+\b|हाय+""")),
            ReactionSpec("hmm_mm", "hmm-mm", ReactionGroup.SWEET_WARM, Regex("""\bhmm[- ]?mm\b|\bmm[- ]?hmm\b""")),
            ReactionSpec("mmm", "mmm", ReactionGroup.SWEET_WARM, Regex("""(?<![a-z-])m{3,}(?![a-z-])""")),
            ReactionSpec("cute_chuckle", "cute chuckle", ReactionGroup.SWEET_WARM, Regex("""\bhehe+\b|\bhihihi+\b|\bchuckle\b""")),

            // 2. Excited & Happy
            ReactionSpec("oh_yeah", "oh yeah!", ReactionGroup.EXCITED_HAPPY, Regex("""\boh\s+yeah\b""")),
            ReactionSpec("yayy", "yayy!", ReactionGroup.EXCITED_HAPPY, Regex("""\byay+\b|येय+""")),
            ReactionSpec("wahh", "wahh!", ReactionGroup.EXCITED_HAPPY, Regex("""\bwah+\b|वाह+""")),
            ReactionSpec("omg", "omg!", ReactionGroup.EXCITED_HAPPY, Regex("""\bomg\b|\boh my god\b""")),

            // 3. Surprised & Playful
            ReactionSpec("oho", "oho!", ReactionGroup.SURPRISED_PLAYFUL, Regex("""\boho+\b|ओहो+""")),
            ReactionSpec("arre", "arre!", ReactionGroup.SURPRISED_PLAYFUL, Regex("""\bar+e+y?\b(?!\s+yaar)|अरे+(?!\s+यार)""")),
            ReactionSpec("really", "really?", ReactionGroup.SURPRISED_PLAYFUL, Regex("""\breally\b|सच\s*में""")),
            ReactionSpec("achha_ji", "achha ji?", ReactionGroup.SURPRISED_PLAYFUL, Regex("""\bach+h?a\s+ji\b|अच्छा\s+जी""")),
            ReactionSpec("huh", "huh!", ReactionGroup.SURPRISED_PLAYFUL, Regex("""\bhuh\b|हँह""")),

            // 4. Caring & Empathy
            ReactionSpec("oh_no", "oh no", ReactionGroup.CARING_EMPATHY, Regex("""\boh\s+no+\b|ओह\s+नो""")),
            ReactionSpec("arre_yaar", "arre yaar", ReactionGroup.CARING_EMPATHY, Regex("""\bar+e+y?\s+yaar\b|अरे\s+यार""")),
            ReactionSpec("hmph", "hmph", ReactionGroup.CARING_EMPATHY, Regex("""\bhmph+\b|\bhump\b""")),

            // 5. Thinking & Listening
            ReactionSpec("hmmm", "hmmm", ReactionGroup.THINKING_LISTENING, Regex("""(?<![a-z-])hm{2,}(?![a-z-]|[- ]mm)|ह्म्म+""")),
            ReactionSpec("accha", "accha", ReactionGroup.THINKING_LISTENING, Regex("""\bach?ch+a+\b(?!\s+ji)|अच्छा(?!\s+जी)""")),
            ReactionSpec("ruko_na", "ruko na", ReactionGroup.THINKING_LISTENING, Regex("""\bruko\s+na\b|रुको\s+ना""")),
            ReactionSpec("dekhti_hoon", "dekhti hoon", ReactionGroup.THINKING_LISTENING, Regex("""\bdekhti\s+h(?:oon|u)\b|देखती\s+हूँ"""))
        )

        private val REACTION_BY_ID: Map<String, ReactionSpec> = ALL_REACTIONS.associateBy { it.id }

        fun detectReactions(text: String): List<ReactionSpec> {
            val lower = text.lowercase()
            return ALL_REACTIONS.filter { spec -> spec.pattern.containsMatchIn(lower) }
        }

        fun normalizeKey(raw: String): String =
            raw.trim().lowercase()
                .replace(Regex("""[!?.]+$"""), "")
                .replace(Regex("""[\s-]+"""), "_")
    }
}
