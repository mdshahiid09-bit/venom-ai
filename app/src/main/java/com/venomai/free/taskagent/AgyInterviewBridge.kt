package com.venomai.free.taskagent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

data class AgyInterviewOption(
    val id: String,
    val label: String,
    val value: String = label
)

data class AgyInterviewPayload(
    val id: String,
    val question: String,
    val options: List<AgyInterviewOption>,
    val stepIndex: Int = 1,
    val totalSteps: Int = 1,
    val allowCustomText: Boolean = true,
    val rawSourcePrompt: String = ""
)

/**
 * Pure-JVM parser and helper for structured Agy interview question/option payloads.
 * Bridges the Popup Interview Card AND Venom Live voice (zero local Android TTS).
 */
object AgyInterviewParser {
    private val FENCED_REGEX = Regex(
        """```venom-interview\s*(\{[\s\S]*?\})\s*```""",
        RegexOption.IGNORE_CASE
    )
    private val TAGGED_REGEX = Regex(
        """\[VENOM_INTERVIEW\]\s*(\{[\s\S]*?\})\s*\[/VENOM_INTERVIEW\]""",
        RegexOption.IGNORE_CASE
    )

    private val interviewJson = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseInterviewPayload(rawText: String): AgyInterviewPayload? {
        if (rawText.isBlank()) return null
        val jsonBody = FENCED_REGEX.find(rawText)?.groupValues?.get(1)
            ?: TAGGED_REGEX.find(rawText)?.groupValues?.get(1)
            ?: return null
        return runCatching {
            val obj = interviewJson.parseToJsonElement(jsonBody).jsonObject
            val question = (obj["question"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val arr = obj["options"] as? JsonArray ?: return null
            val options = buildList {
                arr.forEachIndexed { i, elem ->
                    when (elem) {
                        is JsonPrimitive -> {
                            val lbl = elem.contentOrNull?.trim().orEmpty()
                            if (lbl.isNotEmpty()) add(AgyInterviewOption("opt_${i + 1}", lbl, lbl))
                        }
                        is JsonObject -> {
                            val lbl = (elem["label"] as? JsonPrimitive)?.contentOrNull?.trim()
                                ?.takeIf { it.isNotEmpty() }
                                ?: (elem["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                            val v = (elem["value"] as? JsonPrimitive)?.contentOrNull?.trim()
                                ?.takeIf { it.isNotEmpty() } ?: lbl
                            val id = (elem["id"] as? JsonPrimitive)?.contentOrNull?.trim()
                                ?.takeIf { it.isNotEmpty() } ?: "opt_${i + 1}"
                            if (lbl.isNotEmpty()) add(AgyInterviewOption(id, lbl, v))
                        }
                        else -> Unit
                    }
                }
            }.take(6)
            if (question.isEmpty() || options.isEmpty()) return null
            val idVal = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "interview_${System.currentTimeMillis()}"
            val stepVal = (obj["step"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(1) ?: 1
            val totalVal = (obj["totalSteps"] as? JsonPrimitive)?.intOrNull
                ?: (obj["total_steps"] as? JsonPrimitive)?.intOrNull
                ?: 1
            val allowCustom = (obj["allowCustomText"] as? JsonPrimitive)?.booleanOrNull ?: true
            AgyInterviewPayload(
                id = idVal,
                question = question,
                options = options,
                stepIndex = stepVal,
                totalSteps = totalVal.coerceAtLeast(1),
                allowCustomText = allowCustom
            )
        }.getOrNull()
    }

    /** Strips raw interview JSON blocks from displayed chat prose. */
    fun stripInterviewBlocks(rawText: String): String {
        return rawText
            .replace(FENCED_REGEX, "")
            .replace(TAGGED_REGEX, "")
            .trim()
    }

    /** Formats a natural concise directive so Venom Live speaks the question + options (ZERO Android TTS). */
    fun formatForVenomLiveSpeech(payload: AgyInterviewPayload): String {
        val opts = payload.options.mapIndexed { idx, opt -> "${idx + 1}) ${opt.label}" }.joinToString(", ")
        return "[VOICE INTERVIEW QUESTION — SPEAK NATURALLY ONCE, DO NOT READ TAGS]: " +
            "Ask the user this question naturally in their selected language so they can tap an option on screen OR answer by voice: " +
            "\"${payload.question}\" Options: $opts."
    }

    /** Matches a spoken answer ("option 2", "doosra", "second", or option keywords) to an option button. */
    fun matchVoiceAnswer(utterance: String, payload: AgyInterviewPayload): AgyInterviewOption? {
        val norm = utterance.trim().lowercase().replace(Regex("\\s+"), " ")
        if (norm.isEmpty()) return null
        val ordinalMap = listOf(
            0 to listOf("1", "one", "first", "pehla", "pehli", "option 1", "option one"),
            1 to listOf("2", "two", "second", "doosra", "dusra", "doosri", "option 2", "option two"),
            2 to listOf("3", "three", "third", "teesra", "tisra", "teesri", "option 3", "option three"),
            3 to listOf("4", "four", "fourth", "chautha", "option 4", "option four"),
            4 to listOf("5", "five", "fifth", "paanchva", "option 5", "option five"),
            5 to listOf("6", "six", "sixth", "chhata", "option 6", "option six")
        )
        for ((idx, keys) in ordinalMap) {
            if (idx < payload.options.size && keys.any { norm == it || norm.contains(it) }) {
                return payload.options[idx]
            }
        }
        return payload.options.firstOrNull { opt ->
            val lbl = opt.label.lowercase()
            norm.contains(lbl) || lbl.split(Regex("[^a-z0-9]+")).filter { it.length >= 4 }.any { norm.contains(it) }
        }
    }
}

/**
 * Runtime state bus connecting Agy structured interviews, the Theme-Native Popup Card,
 * and Venom Live voice (accepting either tap or voice answers with zero Android TTS).
 */
object AgyInterviewBus {
    private val _activeInterview = MutableStateFlow<AgyInterviewPayload?>(null)
    val activeInterview: StateFlow<AgyInterviewPayload?> = _activeInterview.asStateFlow()

    private val collectedAnswers = linkedMapOf<String, String>()
    @Volatile private var onAnswerCallback: ((answer: String, allAnswers: Map<String, String>, done: Boolean) -> Unit)? = null
    @Volatile private var liveVoiceAnnouncer: ((directive: String) -> Unit)? = null

    fun registerLiveVoiceAnnouncer(announcer: ((directive: String) -> Unit)?) {
        liveVoiceAnnouncer = announcer
    }

    fun startInterview(
        payload: AgyInterviewPayload,
        resetAnswers: Boolean = true,
        onAnswer: (answer: String, allAnswers: Map<String, String>, done: Boolean) -> Unit
    ) {
        if (resetAnswers) collectedAnswers.clear()
        onAnswerCallback = onAnswer
        _activeInterview.value = payload
        liveVoiceAnnouncer?.invoke(AgyInterviewParser.formatForVenomLiveSpeech(payload))
    }

    fun answerByTap(option: AgyInterviewOption) {
        submitAnswer(option.value)
    }

    fun answerByCustomText(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        submitAnswer(clean)
    }

    fun answerByVoice(utterance: String): Boolean {
        val cur = _activeInterview.value ?: return false
        val matched = AgyInterviewParser.matchVoiceAnswer(utterance, cur)
        if (matched != null) {
            submitAnswer(matched.value)
            return true
        }
        return false
    }

    private fun submitAnswer(answer: String) {
        val cur = _activeInterview.value ?: return
        collectedAnswers[cur.question] = answer
        val cb = onAnswerCallback
        val nextStep = if (cur.id.startsWith("web_clarify")) {
            AgyWebsiteBuilderEngine.buildFollowUpClarificationStep(
                stepIndex = cur.stepIndex + 1,
                originalPrompt = cur.rawSourcePrompt,
                previousAnswers = collectedAnswers.toMap()
            )
        } else null

        if (nextStep != null) {
            _activeInterview.value = nextStep
            liveVoiceAnnouncer?.invoke(AgyInterviewParser.formatForVenomLiveSpeech(nextStep))
            cb?.invoke(answer, collectedAnswers.toMap(), false)
        } else {
            val snapshot = collectedAnswers.toMap()
            _activeInterview.value = null
            onAnswerCallback = null
            cb?.invoke(answer, snapshot, true)
        }
    }

    fun dismiss() {
        _activeInterview.value = null
        onAnswerCallback = null
        collectedAnswers.clear()
    }
}
