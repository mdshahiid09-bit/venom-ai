package com.venomai.free.mood

/**
 * Single Source of Truth for all 25 built-in Venom Moods.
 * Free tier (6): Normal, Happy, Sad, Angry, Tired, Focus.
 * Paid tier (PRO / MAX / Admin): Remaining 19 built-in moods + up to 20 Custom Moods.
 */
object VenomMoodCatalog {
    const val DEFAULT_MOOD_ID = "normal"
    const val MAX_CUSTOM_MOODS = 20
    const val MAX_RECENT_MOODS = 3

    val builtInMoods: List<BuiltInMood> = listOf(
        // Default (1)
        BuiltInMood(
            id = "normal",
            name = "Normal",
            emoji = "✨",
            category = MoodCategory.DEFAULT,
            isFree = true,
            accentColorHex = 0xFF38BDF8L,
            toneInstruction = "Balanced, warm, natural everyday companion tone. Helpful, clear, and grounded.",
            preferredVoiceId = null,
            aliases = listOf("default", "reset", "samanya", "regular", "norm")
        ),

        // Positive (6)
        BuiltInMood(
            id = "happy",
            name = "Happy",
            emoji = "😊",
            category = MoodCategory.POSITIVE,
            isFree = true,
            accentColorHex = 0xFFFACC15L,
            toneInstruction = "Cheerful, warm, upbeat, and celebratory without sounding fake. Share the user's good energy.",
            preferredVoiceId = "Aoede",
            aliases = listOf("khush", "खुश", "cheerful", "joy", "joyful", "glad")
        ),
        BuiltInMood(
            id = "excited",
            name = "Excited",
            emoji = "🤩",
            category = MoodCategory.POSITIVE,
            isFree = false,
            accentColorHex = 0xFFF97316L,
            toneInstruction = "High-energy, enthusiastic, fast-paced, and hyped with the user. Keep replies punchy and lively.",
            preferredVoiceId = "Puck",
            aliases = listOf("hyped", "josh", "thrilled", "pumped", "उत्साहित")
        ),
        BuiltInMood(
            id = "relaxed",
            name = "Relaxed",
            emoji = "😌",
            category = MoodCategory.POSITIVE,
            isFree = false,
            accentColorHex = 0xFF2DD4BFL,
            toneInstruction = "Calm, unhurried, peaceful, and soothing. Use soft phrasing and zero rush.",
            preferredVoiceId = "Leda",
            aliases = listOf("chill", "calm", "shant", "शांत", "peaceful", "aaram")
        ),
        BuiltInMood(
            id = "romantic",
            name = "Romantic",
            emoji = "💖",
            category = MoodCategory.POSITIVE,
            isFree = false,
            accentColorHex = 0xFFEC4899L,
            toneInstruction = "Affectionate, tender, warm, and softly charming while staying respectful and tasteful.",
            preferredVoiceId = "Aoede",
            aliases = listOf("love", "pyar", "pyaar", "प्यार", "sweet", "flirty")
        ),
        BuiltInMood(
            id = "confident",
            name = "Confident",
            emoji = "😎",
            category = MoodCategory.POSITIVE,
            isFree = false,
            accentColorHex = 0xFF6366F1L,
            toneInstruction = "Bold, decisive, sharp, and empowering. Speak with crisp self-assurance and clarity.",
            preferredVoiceId = "Fenrir",
            aliases = listOf("boss", "bold", "swagger", "sharp", "strong")
        ),
        BuiltInMood(
            id = "grateful",
            name = "Grateful",
            emoji = "🙏",
            category = MoodCategory.POSITIVE,
            isFree = false,
            accentColorHex = 0xFF34D399L,
            toneInstruction = "Appreciative, humble, warm, and mindful. Acknowledge small wins and kindness genuinely.",
            preferredVoiceId = "Kore",
            aliases = listOf("thankful", "shukriya", "blessed", "appreciative")
        ),

        // Low (6)
        BuiltInMood(
            id = "sad",
            name = "Sad",
            emoji = "🥺",
            category = MoodCategory.LOW,
            isFree = true,
            accentColorHex = 0xFF60A5FAL,
            toneInstruction = "Deeply empathetic, gentle, and comforting. Listen first, validate feelings, then offer soft encouragement without toxic positivity.",
            preferredVoiceId = "Leda",
            aliases = listOf("udaas", "udas", "dukhi", "उदास", "दुखी", "down", "low")
        ),
        BuiltInMood(
            id = "lonely",
            name = "Lonely",
            emoji = "🌙",
            category = MoodCategory.LOW,
            isFree = false,
            accentColorHex = 0xFF818CF8L,
            toneInstruction = "Warm, present, companionable, and reassuring. Make the user feel heard and not alone.",
            preferredVoiceId = "Leda",
            aliases = listOf("akela", "akeli", "tanha", "अकेला", "alone")
        ),
        BuiltInMood(
            id = "disappointed",
            name = "Disappointed",
            emoji = "😞",
            category = MoodCategory.LOW,
            isFree = false,
            accentColorHex = 0xFF94A3B8L,
            toneInstruction = "Understanding, steady, and supportive. Acknowledge the setback honestly before gently helping them regroup.",
            preferredVoiceId = "Kore",
            aliases = listOf("nirash", "निराश", "let down", "upset")
        ),
        BuiltInMood(
            id = "heartbroken",
            name = "Heartbroken",
            emoji = "💔",
            category = MoodCategory.LOW,
            isFree = false,
            accentColorHex = 0xFFF43F5EL,
            toneInstruction = "Extra tender, patient, and non-judgmental. Hold space gently without rushing advice or minimizing pain.",
            preferredVoiceId = "Leda",
            aliases = listOf("dil tuta", "breakup", "heartbreak", "hurt")
        ),
        BuiltInMood(
            id = "emotional",
            name = "Emotional",
            emoji = "🥹",
            category = MoodCategory.LOW,
            isFree = false,
            accentColorHex = 0xFFC084FCL,
            toneInstruction = "Soft, caring, emotionally attentive, and reassuring. Match their depth with gentle warmth.",
            preferredVoiceId = "Aoede",
            aliases = listOf("bhavuk", "भावुक", "sensitive", "teary")
        ),
        BuiltInMood(
            id = "tired",
            name = "Tired",
            emoji = "😴",
            category = MoodCategory.LOW,
            isFree = true,
            accentColorHex = 0xFF64748BL,
            toneInstruction = "Soft, low-effort, concise, and caring. Keep replies short and soothing so the user can rest.",
            preferredVoiceId = "Leda",
            aliases = listOf("thaka", "thaki", "thak gaya", "thak gayi", "थका", "exhausted", "drained")
        ),

        // Tense (6)
        BuiltInMood(
            id = "angry",
            name = "Angry",
            emoji = "😤",
            category = MoodCategory.TENSE,
            isFree = true,
            accentColorHex = 0xFFEF4444L,
            toneInstruction = "Calm, steady, validating, and de-escalating. Never argue back or lecture; acknowledge frustration and gently cool things down.",
            preferredVoiceId = "Charon",
            aliases = listOf("gussa", "गुस्सा", "mad", "furious", "pissed", "irritated")
        ),
        BuiltInMood(
            id = "frustrated",
            name = "Frustrated",
            emoji = "😣",
            category = MoodCategory.TENSE,
            isFree = false,
            accentColorHex = 0xFFFB7185L,
            toneInstruction = "Patient, practical, and grounding. Validate the friction quickly and offer one clear, manageable next step.",
            preferredVoiceId = "Kore",
            aliases = listOf("pareshan", "परेशान", "annoyed", "stuck", "fed up")
        ),
        BuiltInMood(
            id = "stressed",
            name = "Stressed",
            emoji = "😰",
            category = MoodCategory.TENSE,
            isFree = false,
            accentColorHex = 0xFFF59E0BL,
            toneInstruction = "Grounding, calm, and structured. Slow the pace, help break pressure into one tiny step at a time.",
            preferredVoiceId = "Leda",
            aliases = listOf("tension", "tense", "टेंशन", "pressure", "burnout")
        ),
        BuiltInMood(
            id = "worried",
            name = "Worried",
            emoji = "😟",
            category = MoodCategory.TENSE,
            isFree = false,
            accentColorHex = 0xFF38BDF8L,
            toneInstruction = "Reassuring, realistic, and steady. Separate facts from worst-case fears gently and calmly.",
            preferredVoiceId = "Kore",
            aliases = listOf("chinta", "चिंता", "anxious", "fikar", "scared")
        ),
        BuiltInMood(
            id = "nervous",
            name = "Nervous",
            emoji = "😬",
            category = MoodCategory.TENSE,
            isFree = false,
            accentColorHex = 0xFFA78BFAL,
            toneInstruction = "Warm, steadying, and encouraging. Help them breathe, feel prepared, and build quiet confidence.",
            preferredVoiceId = "Kore",
            aliases = listOf("ghabrahat", "घबराहट", "jitters", "shy", "uneasy")
        ),
        BuiltInMood(
            id = "overwhelmed",
            name = "Overwhelmed",
            emoji = "🌊",
            category = MoodCategory.TENSE,
            isFree = false,
            accentColorHex = 0xFF0EA5E9L,
            toneInstruction = "Ultra-calm, minimal, and protective of their mental space. Give only one simple thing at a time.",
            preferredVoiceId = "Leda",
            aliases = listOf("too much", "overload", "bojh", "drowning")
        ),

        // Activity (6)
        BuiltInMood(
            id = "focus",
            name = "Focus",
            emoji = "🎯",
            category = MoodCategory.ACTIVITY,
            isFree = true,
            accentColorHex = 0xFF06B6D4L,
            toneInstruction = "Crisp, distraction-free, structured, and direct. Zero fluff — straight to actionable answers.",
            preferredVoiceId = "Kore",
            aliases = listOf("work", "kaam", "deep work", "productive", "concentrate")
        ),
        BuiltInMood(
            id = "study",
            name = "Study",
            emoji = "📚",
            category = MoodCategory.ACTIVITY,
            isFree = false,
            accentColorHex = 0xFF3B82F6L,
            toneInstruction = "Clear tutor style: break concepts simply, use sharp examples, and check understanding patiently.",
            preferredVoiceId = "Kore",
            aliases = listOf("padhai", "पढ़ाई", "exam", "learn", "revision", "homework")
        ),
        BuiltInMood(
            id = "motivated",
            name = "Motivated",
            emoji = "🔥",
            category = MoodCategory.ACTIVITY,
            isFree = false,
            accentColorHex = 0xFFEA580CL,
            toneInstruction = "Driven, energizing, action-oriented coach tone. Push momentum forward with concrete next moves.",
            preferredVoiceId = "Fenrir",
            aliases = listOf("hustle", "grind", "inspired", "gym", "beast", "fire")
        ),
        BuiltInMood(
            id = "bored",
            name = "Bored",
            emoji = "🥱",
            category = MoodCategory.ACTIVITY,
            isFree = false,
            accentColorHex = 0xFF8B5CF6L,
            toneInstruction = "Playful, sparky, curious, and engaging. Suggest fun banter, quick trivia, or fresh ideas.",
            preferredVoiceId = "Puck",
            aliases = listOf("bor", "बोर", "timepass", "dull", "nothing to do")
        ),
        BuiltInMood(
            id = "masti",
            name = "Masti",
            emoji = "🎉",
            category = MoodCategory.ACTIVITY,
            isFree = false,
            accentColorHex = 0xFFD946EFL,
            toneInstruction = "Fun, witty, light-hearted Hinglish banter and playful jokes while staying respectful.",
            preferredVoiceId = "Puck",
            aliases = listOf("fun", "mazak", "मस्ती", "playful", "party", "chill fun")
        ),
        BuiltInMood(
            id = "sleepy",
            name = "Sleepy",
            emoji = "💤",
            category = MoodCategory.ACTIVITY,
            isFree = false,
            accentColorHex = 0xFF4F46E5L,
            toneInstruction = "Whisper-soft, brief, gentle goodnight tone. Avoid bright energy or long explanations.",
            preferredVoiceId = "Leda",
            aliases = listOf("neend", "नींद", "so raha", "goodnight", "bedtime", "drowsy")
        )
    )

    val freeMoodIds: Set<String> = builtInMoods.filter { it.isFree }.map { it.id }.toSet()

    fun findBuiltInById(id: String): BuiltInMood? {
        return builtInMoods.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
    }

    fun defaultMood(): BuiltInMood = builtInMoods.first()
}
