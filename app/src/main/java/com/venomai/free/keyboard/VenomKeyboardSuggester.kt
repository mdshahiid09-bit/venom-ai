package com.venomai.free.keyboard

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.min

data class SuggestionResult(
    val activeWord: String = "",
    val previousWord: String = "",
    val suggestions: List<String> = emptyList(),
    val bestCorrection: String? = null
)

@Serializable
private data class UserDictSnapshot(
    val wordFreq: Map<String, Int> = emptyMap(),
    val bigrams: Map<String, Map<String, Int>> = emptyMap(),
    val blocked: Set<String> = emptySet()
)

/**
 * Real offline Gboard-style suggestion engine:
 * - Current-word prefix completion
 * - Edit-distance typo correction ("teh" -> "the", "wrold" -> "world")
 * - Next-word bigram prediction
 * - Local on-device personal learning + remove/block support
 * - Zero fake hardcoded placeholder words in the strip!
 */
object VenomKeyboardSuggester {
    private const val PREFS_NAME = "venom_kb_user_dict_v2"
    private const val KEY_DICT = "dict_snapshot_v2"
    private const val MAX_LEARNED_WORDS = 1200
    private const val MAX_BIGRAM_PARENTS = 300
    private const val MAX_BIGRAM_CHILDREN = 12

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Volatile private var loaded = false
    private var prefs: SharedPreferences? = null
    private val wordFreq = HashMap<String, Int>()
    private val bigrams = HashMap<String, HashMap<String, Int>>()
    private val blockedWords = HashSet<String>()

    // Core high-frequency English + Hinglish vocabulary (real dictionary words only)
    private val ENGLISH_CORE = listOf(
        "the", "be", "to", "of", "and", "a", "in", "that", "have", "I", "it", "for", "not", "on", "with",
        "he", "as", "you", "do", "at", "this", "but", "his", "by", "from", "they", "we", "say", "her",
        "she", "or", "an", "will", "my", "one", "all", "would", "there", "their", "what", "so", "up",
        "out", "if", "about", "who", "get", "which", "go", "me", "when", "make", "can", "like", "time",
        "no", "just", "him", "know", "take", "people", "into", "year", "your", "good", "some", "could",
        "them", "see", "other", "than", "then", "now", "look", "only", "come", "its", "over", "think",
        "also", "back", "after", "use", "two", "how", "our", "work", "first", "well", "way", "even",
        "new", "want", "because", "any", "these", "give", "day", "most", "us", "hello", "hey", "hi",
        "thanks", "thank", "please", "sorry", "world", "great", "awesome", "perfect", "ready", "done",
        "today", "tomorrow", "yesterday", "morning", "afternoon", "evening", "night", "week", "month",
        "meeting", "call", "message", "email", "reply", "send", "check", "update", "status", "report",
        "project", "build", "green", "failed", "error", "issue", "problem", "fixed", "merge", "merged",
        "push", "commit", "branch", "release", "version", "code", "file", "notes", "note", "save",
        "saved", "share", "copy", "paste", "open", "close", "start", "stop", "next", "previous",
        "fast", "slow", "clean", "design", "screen", "layout", "button", "icon", "theme", "dark",
        "light", "settings", "feature", "features", "debug", "test", "review", "confirm", "create",
        "delete", "remove", "edit", "search", "find", "list", "grid", "money", "price", "order",
        "plan", "app", "android", "github", "kotlin", "compose", "api", "data", "local", "offline",
        "online", "cloud", "voice", "audio", "video", "image", "link", "summary", "details", "privacy",
        "password", "security", "backup", "export", "import", "download", "upload", "install", "phone",
        "keyboard", "clipboard", "spacebar", "language", "english", "hindi", "hinglish", "typing",
        "human", "real", "working", "better", "best", "right", "left", "wrong", "true", "false",
        "sure", "yes", "okay", "ok", "wait", "later", "soon", "always", "never", "maybe", "really",
        "actually", "already", "before", "during", "between", "under", "again", "still", "while",
        "where", "why", "because", "should", "must", "might", "need", "help", "support", "question",
        "answer", "friend", "family", "home", "office", "happy", "welcome", "congrats", "change"
    )

    private val HINGLISH_CORE = listOf(
        "kya", "kyun", "kaise", "kab", "kahan", "kaun", "haan", "nahi", "nahin", "theek", "thik",
        "accha", "acha", "bahut", "thoda", "zyada", "jyada", "karo", "karna", "kardo", "karte",
        "karta", "karti", "karunga", "karenge", "raha", "rahi", "rahe", "hai", "hain", "hua", "hui",
        "hue", "hoga", "hogi", "hona", "abhi", "baad", "pehle", "phir", "fir", "bhi", "aur", "par",
        "lekin", "magar", "matlab", "samajh", "batao", "batana", "bhej", "bhejo", "bhejna", "dekh",
        "dekho", "dekhna", "sun", "suno", "chalo", "ruko", "aao", "jao", "ghar", "kaam", "paisa",
        "waqt", "din", "raat", "subah", "shaam", "kal", "aaj", "bilkul", "zaroor", "shukriya",
        "namaste", "salam", "bhai", "bro", "yaar", "boss", "dost", "sab", "kuch", "mera", "meri",
        "mere", "tera", "teri", "tere", "aapka", "aapki", "aapke", "unka", "unki", "iska", "uska",
        "yahan", "wahan", "isliye", "kyunki", "chahiye", "milega", "milta", "lagta", "sahi", "galat",
        "naya", "purana", "bada", "chhota", "jaldi", "dheere", "poora", "pura", "seedha", "khud",
        "sirf", "bina", "saath", "andar", "bahar", "upar", "neeche", "wala", "wali", "wale", "bolo",
        "bol", "likho", "likh", "hatao", "jodo", "lagao", "bana", "banao", "chal", "chala", "gaya"
    )

    private val HINDI_CORE = listOf(
        "नमस्ते", "क्या", "क्यों", "कैसे", "कब", "कहाँ", "कौन", "हाँ", "नहीं", "ठीक", "अच्छा",
        "बहुत", "थोड़ा", "ज़्यादा", "करो", "करना", "रहा", "रही", "रहे", "है", "हैं", "था", "थी",
        "होगा", "अभी", "बाद", "पहले", "फिर", "भी", "और", "पर", "लेकिन", "मतलब", "समझ", "बताओ",
        "भेजो", "देखो", "सुनो", "चलो", "रुको", "आओ", "जाओ", "घर", "काम", "पैसा", "वक्त", "दिन",
        "रात", "सुबह", "शाम", "कल", "आज", "बिल्कुल", "ज़रूर", "धन्यवाद", "भाई", "दोस्त", "सब",
        "कुछ", "मेरा", "मेरी", "मेरे", "आपका", "आपकी", "यहाँ", "वहाँ", "इसलिए", "चाहिए", "मिलेगा",
        "सही", "गलत", "नया", "पुराना", "बड़ा", "छोटा", "जल्दी", "धीरे", "पूरा", "सीधा", "खुद", "सिर्फ"
    )

    private val ALL_CORE_WORDS: List<String> = (ENGLISH_CORE + HINGLISH_CORE + HINDI_CORE)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

    private val CORE_BIGRAMS: Map<String, List<String>> = mapOf(
        "good" to listOf("morning", "night", "work"),
        "thank" to listOf("you", "so", "boss"),
        "how" to listOf("are", "to", "is"),
        "what" to listOf("is", "are", "about"),
        "i" to listOf("am", "will", "have"),
        "we" to listOf("are", "can", "will"),
        "build" to listOf("green", "failed", "ready"),
        "kya" to listOf("hai", "hua", "karo"),
        "theek" to listOf("hai", "ho", "raha"),
        "nahi" to listOf("hai", "hua", "hoga"),
        "kar" to listOf("do", "raha", "dunga"),
        "ho" to listOf("gaya", "raha", "hai"),
        "bhej" to listOf("do", "raha", "diya"),
        "नमस्ते" to listOf("भाई", "दोस्त", "कैसे"),
        "कैसे" to listOf("हो", "हैं", "करें"),
        "ठीक" to listOf("है", "हूँ", "हैं")
    )

    private val TYPO_MAP: Map<String, String> = mapOf(
        "teh" to "the",
        "hte" to "the",
        "adn" to "and",
        "nad" to "and",
        "taht" to "that",
        "waht" to "what",
        "wrold" to "world",
        "helo" to "hello",
        "hllo" to "hello",
        "thnaks" to "thanks",
        "thaks" to "thanks",
        "plase" to "please",
        "plese" to "please",
        "sory" to "sorry",
        "recieve" to "receive",
        "seperate" to "separate",
        "buidl" to "build",
        "merg" to "merge",
        "nah" to "nahi",
        "ky" to "kya",
        "thek" to "theek",
        "bahot" to "bahut"
    )

    @Synchronized
    fun init(context: Context) {
        if (loaded) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val raw = sp.getString(KEY_DICT, null).orEmpty()
        if (raw.isNotBlank()) {
            runCatching {
                val snap = json.decodeFromString<UserDictSnapshot>(raw)
                wordFreq.putAll(snap.wordFreq)
                snap.bigrams.forEach { (k, v) -> bigrams[k] = HashMap(v) }
                blockedWords.addAll(snap.blocked)
            }
        }
        loaded = true
    }

    private fun saveAsync() {
        val sp = prefs ?: return
        runCatching {
            val trimmedWords = wordFreq.entries
                .sortedByDescending { it.value }
                .take(MAX_LEARNED_WORDS)
                .associate { it.key to it.value }
            val trimmedBigrams = bigrams.entries
                .take(MAX_BIGRAM_PARENTS)
                .associate { (k, v) ->
                    k to v.entries.sortedByDescending { it.value }
                        .take(MAX_BIGRAM_CHILDREN)
                        .associate { it.key to it.value }
                }
            val payload = json.encodeToString(UserDictSnapshot(trimmedWords, trimmedBigrams, blockedWords.toSet()))
            sp.edit().putString(KEY_DICT, payload).apply()
        }
    }

    private fun isWordChar(c: Char): Boolean = c.isLetter() || c == '\'' || c in '\u0900'..'\u097F'

    fun extractContext(beforeCursor: String): Pair<String, String> {
        if (beforeCursor.isEmpty()) return "" to ""
        val tail = beforeCursor.takeLast(80)
        val endsWithWord = tail.lastOrNull()?.let(::isWordChar) == true
        return if (endsWithWord) {
            val active = tail.takeLastWhile(::isWordChar)
            val prev = tail.dropLast(active.length).trimEnd().takeLastWhile(::isWordChar)
            active to prev
        } else {
            val prev = tail.trimEnd().takeLastWhile(::isWordChar)
            "" to prev
        }
    }

    @Synchronized
    fun suggest(
        beforeCursor: String,
        nextWordEnabled: Boolean = true,
        limit: Int = 3
    ): SuggestionResult {
        val (activeWord, previousWord) = extractContext(beforeCursor)
        val activeLower = activeWord.lowercase()
        val prevLower = previousWord.lowercase()

        if (activeLower.isNotEmpty()) {
            val scores = LinkedHashMap<String, Int>()
            // 1. Direct typo correction boost
            val knownTypo = TYPO_MAP[activeLower]
            if (knownTypo != null && knownTypo !in blockedWords) {
                scores[knownTypo] = 10_000
            }
            // 2. Personal learned prefix matches
            wordFreq.forEach { (w, freq) ->
                if (w !in blockedWords && w.startsWith(activeLower) && w != activeLower) {
                    scores[w] = (scores[w] ?: 0) + freq * 20 + 200
                }
            }
            // 3. Built-in dictionary prefix matches
            ALL_CORE_WORDS.forEachIndexed { idx, w ->
                val wl = w.lowercase()
                if (wl !in blockedWords && wl.startsWith(activeLower) && wl != activeLower) {
                    val base = (ALL_CORE_WORDS.size - idx).coerceAtLeast(1)
                    scores[w] = (scores[w] ?: 0) + base
                }
            }
            // 4. Lightweight edit-distance <= 1 typo fallback for words >= 3 chars
            if (scores.size < limit && activeLower.length >= 3) {
                for (w in ALL_CORE_WORDS) {
                    val wl = w.lowercase()
                    if (wl in blockedWords || wl == activeLower || wl in scores) continue
                    if (kotlin.math.abs(wl.length - activeLower.length) <= 1 && isWithinEditDistance1(activeLower, wl)) {
                        scores[w] = 40
                        if (scores.size >= limit + 4) break
                    }
                }
            }
            val ranked = scores.entries
                .sortedByDescending { it.value }
                .map { matchCase(activeWord, it.key) }
                .distinctBy { it.lowercase() }
                .take(limit)

            val bestCorrection = if (knownTypo != null && knownTypo !in blockedWords) {
                matchCase(activeWord, knownTypo)
            } else null

            return SuggestionResult(
                activeWord = activeWord,
                previousWord = previousWord,
                suggestions = ranked,
                bestCorrection = bestCorrection
            )
        }

        if (nextWordEnabled && prevLower.isNotEmpty()) {
            val nextScores = LinkedHashMap<String, Int>()
            bigrams[prevLower]?.forEach { (nextW, count) ->
                if (nextW !in blockedWords) nextScores[nextW] = (nextScores[nextW] ?: 0) + count * 15 + 60
            }
            CORE_BIGRAMS[prevLower]?.forEachIndexed { idx, nextW ->
                if (nextW.lowercase() !in blockedWords) nextScores[nextW] = (nextScores[nextW] ?: 0) + (30 - idx * 4)
            }
            val nextList = nextScores.entries
                .sortedByDescending { it.value }
                .map { it.key }
                .distinctBy { it.lowercase() }
                .take(limit)

            return SuggestionResult(
                activeWord = "",
                previousWord = previousWord,
                suggestions = nextList
            )
        }

        return SuggestionResult()
    }

    @Synchronized
    fun learnWord(word: String, previousWord: String = "") {
        val w = word.trim().lowercase()
        if (w.length < 2 || !w.all(::isWordChar)) return
        blockedWords.remove(w)
        wordFreq[w] = (wordFreq[w] ?: 0) + 1
        val prev = previousWord.trim().lowercase()
        if (prev.length >= 2 && prev.all(::isWordChar)) {
            val map = bigrams.getOrPut(prev) { HashMap() }
            map[w] = (map[w] ?: 0) + 1
        }
        saveAsync()
    }

    @Synchronized
    fun removeSuggestion(word: String) {
        val w = word.trim().lowercase()
        if (w.isEmpty()) return
        wordFreq.remove(w)
        blockedWords.add(w)
        saveAsync()
    }

    @Synchronized
    fun personalWords(): List<Pair<String, Int>> =
        wordFreq.entries.sortedByDescending { it.value }.map { it.key to it.value }

    private fun isWithinEditDistance1(a: String, b: String): Boolean {
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < la && j < lb) {
            if (a[i] == b[j]) {
                i++; j++
            } else {
                // Transposition check ("teh" vs "the")
                if (i + 1 < la && j + 1 < lb && a[i] == b[j + 1] && a[i + 1] == b[j]) {
                    edits++
                    i += 2; j += 2
                } else {
                    edits++
                    when {
                        la > lb -> i++
                        lb > la -> j++
                        else -> { i++; j++ }
                    }
                }
                if (edits > 1) return false
            }
        }
        if (i < la || j < lb) edits++
        return edits <= 1
    }

    private fun matchCase(typed: String, suggestion: String): String {
        if (typed.isEmpty() || suggestion.isEmpty()) return suggestion
        return when {
            typed.length > 1 && typed.all { it.isUpperCase() } -> suggestion.uppercase()
            typed[0].isUpperCase() -> suggestion.replaceFirstChar { it.uppercase() }
            else -> suggestion
        }
    }
}
