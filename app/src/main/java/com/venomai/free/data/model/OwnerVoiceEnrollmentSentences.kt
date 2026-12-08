package com.venomai.free.data.model

import kotlin.math.min

enum class EnrollmentLanguage(
    val code: String,
    val displayName: String,
    val speechLocaleTag: String
) {
    HINGLISH("hinglish", "Hinglish", "en-IN"),
    HINDI("hi", "Hindi", "hi-IN"),
    ENGLISH("en", "English", "en-IN"),
    URDU("ur", "Urdu", "ur-PK");

    companion object {
        fun fromCode(code: String?): EnrollmentLanguage {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: HINGLISH
        }
    }
}

data class EnrollmentPromptItem(
    val stepIndex: Int,
    val sentence: String,
    val toneHint: String
)

object OwnerVoiceEnrollmentSentences {

    private val hinglishSentences = listOf(
        "Hey Venom, aaj ka weather aur mera schedule check karke batao.",
        "Subah saat baje ka alarm set kar do aur volume medium rakhna.",
        "Mere phone ki battery kitni bachi hai aur WiFi connected hai kya.",
        "Aaj shaam ko gym jaane ka reminder daal do please.",
        "Kya tum mujhe ek quick summary de sakte ho aaj ki news ki.",
        "Mera bluetooth on kar do aur brightness thoda kam kar do.",
        "Bhai ek kaam karo, mera Do Not Disturb mode abhi chalu karo.",
        "Kal subah jaldi uthna hai isliye raat ko time par yaad dilana.",
        "Sirf meri awaaz suno aur baaki kisi ke command par dhyan mat do.",
        "Venom AI ab ready hai, mera voiceprint lock confirm kar do."
    )

    private val hindiSentences = listOf(
        "नमस्ते वेनम, आज का मौसम और मेरा पूरा कार्यक्रम बताओ।",
        "सुबह सात बजे का अलार्म लगा दो और आवाज़ मध्यम रखना।",
        "मेरे फोन की बैटरी कितनी बची है और वाईफाई चालू है क्या।",
        "आज शाम को पढ़ाई और अभ्यास का रिमाइंडर सेट कर दो।",
        "कृपया मुझे आज की मुख्य खबरों का संक्षिप्त सारांश सुनाओ।",
        "मेरा ब्लूटूथ चालू कर दो और स्क्रीन की चमक थोड़ी कम करो।",
        "अभी के लिए मेरा डू नॉट डिस्टर्ब मोड चालू कर दो।",
        "कल सुबह जल्दी उठना है इसलिए समय पर याद दिला देना।",
        "केवल मेरी आवाज़ पहचानो और किसी अन्य की बात मत सुनो।",
        "वेनम अब तैयार है, मेरी आवाज़ का सुरक्षा लॉक पक्का कर दो।"
    )

    private val englishSentences = listOf(
        "Hey Venom, check today's weather forecast and read my schedule.",
        "Set an alarm for seven in the morning and keep volume balanced.",
        "Tell me how much battery is left and whether WiFi is connected.",
        "Add a reminder for my evening workout at six thirty sharp.",
        "Can you give me a quick summary of my recent notifications.",
        "Turn on Bluetooth right now and lower the screen brightness.",
        "Switch on Do Not Disturb mode until I ask you to stop.",
        "Remind me early tomorrow morning before my first meeting starts.",
        "Listen only to my voice and ignore television or background chatter.",
        "Venom voice lock is ready, please confirm and save my voiceprint."
    )

    private val urduSentences = listOf(
        "ہیلو وینم، آج کا موسم اور میرا پورا شیڈول چیک کر کے بتاؤ۔",
        "صبح سات بجے کا الارم لگا دو اور آواز درمیانی رکھنا۔",
        "میرے فون کی بیٹری کتنی باقی ہے اور وائی فائی آن ہے کیا۔",
        "آج شام کو کام کی یاد دہانی سیٹ کر دو براہ مہربانی۔",
        "کیا تم مجھے آج کی اہم خبروں کا مختصر خلاصہ سنا سکتے ہو۔",
        "میرا بلوٹوتھ آن کر دو اور اسکرین کی روشنی تھوڑی کم کر دو۔",
        "ابھی کے لیے میرا ڈو ناٹ ڈسٹرب موڈ آن کر دو۔",
        "کل صبح جلدی اٹھنا ہے اس لیے وقت پر یاد دلا دینا۔",
        "صرف میری آواز پہچانو اور باقی کسی کی بات پر دھیان نہ دو۔",
        "وینم اب تیار ہے، میری آواز کا سیکیورٹی لاک محفوظ کر دو۔"
    )

    fun sentencesFor(language: EnrollmentLanguage): List<EnrollmentPromptItem> {
        val raw = when (language) {
            EnrollmentLanguage.HINGLISH -> hinglishSentences
            EnrollmentLanguage.HINDI -> hindiSentences
            EnrollmentLanguage.ENGLISH -> englishSentences
            EnrollmentLanguage.URDU -> urduSentences
        }
        return raw.mapIndexed { idx, text ->
            val toneHint = when (idx) {
                in 0..3 -> "Speak in your normal everyday voice"
                in 4..6 -> "Speak in a softer, relaxed close-mic tone"
                else -> "Speak in a clear, confident command tone"
            }
            EnrollmentPromptItem(
                stepIndex = idx,
                sentence = text,
                toneHint = toneHint
            )
        }
    }

    fun normalizeTokens(text: String): List<String> {
        return text.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
    }

    /**
     * Computes normalized word-overlap / edit-distance match percentage (0..100)
     * between the displayed enrollment sentence and the recognized transcript.
     */
    fun computeWordMatchPercent(expectedSentence: String, recognizedTranscript: String): Int {
        val expected = normalizeTokens(expectedSentence)
        val actual = normalizeTokens(recognizedTranscript)
        if (expected.isEmpty() || actual.isEmpty()) return 0

        val n = expected.size
        val m = actual.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) dp[i][0] = i
        for (j in 0..m) dp[0][j] = j

        for (i in 1..n) {
            for (j in 1..m) {
                val cost = if (isFuzzyWordMatch(expected[i - 1], actual[j - 1])) 0 else 1
                dp[i][j] = min(
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost
                )
            }
        }

        val distance = dp[n][m]
        val maxLen = maxOf(n, m).coerceAtLeast(1)
        val similarity = (1f - distance.toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
        return (similarity * 100f).toInt().coerceIn(0, 100)
    }

    private fun isFuzzyWordMatch(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length >= 4 && b.length >= 4) {
            // Allow 1-character phonetic spelling variation (e.g. wifi/waifai, venom/venam)
            val maxDist = 1
            if (kotlin.math.abs(a.length - b.length) > maxDist) return false
            var diffs = 0
            val minLen = min(a.length, b.length)
            for (i in 0 until minLen) {
                if (a[i] != b[i]) diffs++
            }
            diffs += kotlin.math.abs(a.length - b.length)
            return diffs <= maxDist
        }
        return false
    }
}
