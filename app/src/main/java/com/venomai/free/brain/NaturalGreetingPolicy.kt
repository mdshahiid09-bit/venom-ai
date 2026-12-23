package com.venomai.free.brain

import java.util.Calendar

enum class DayGreetingWindow {
    MORNING,
    AFTERNOON,
    EVENING,
    LATE_NIGHT
}

/**
 * Pure-JVM greeting policy ensuring natural, non-repetitive, time-of-day-aware
 * greetings for Master Admin, Regular Users, Girlfriend Mode, and Wake Word.
 *
 * Intentionally avoids quoting any single canned greeting example so Gemini Live
 * never latches onto and parrots the same phrase on every "hello".
 */
object NaturalGreetingPolicy {

    val BANNED_ROBOTIC_PHRASES: List<String> = listOf(
        "Welcome back, Boss",
        "Welcome Boss",
        "systems ready",
        "systems online"
    )

    fun resolveDayWindow(hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): DayGreetingWindow {
        val h = ((hourOfDay % 24) + 24) % 24
        return when (h) {
            in 5..11 -> DayGreetingWindow.MORNING
            in 12..16 -> DayGreetingWindow.AFTERNOON
            in 17..21 -> DayGreetingWindow.EVENING
            else -> DayGreetingWindow.LATE_NIGHT
        }
    }

    fun dayWindowHint(window: DayGreetingWindow): String = when (window) {
        DayGreetingWindow.MORNING -> "morning (fresh, energetic, light opener)"
        DayGreetingWindow.AFTERNOON -> "afternoon (crisp, focused, casual check-in)"
        DayGreetingWindow.EVENING -> "evening (relaxed, warm, grounded vibe)"
        DayGreetingWindow.LATE_NIGHT -> "late night (soft, calm, low-key check-in)"
    }

    fun buildAdminGreetingDirective(
        developerName: String,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): String {
        val safeDev = developerName.trim().ifBlank { "Creator" }
        val windowHint = dayWindowHint(resolveDayWindow(hourOfDay))
        return "Address him respectfully as Boss or $safeDev Sir when it fits naturally — do NOT force the title into every single reply. " +
            "STRICT ANTI-REPETITION & REAL-HUMAN GREETING RULE: NEVER say canned sci-fi phrases like " +
            "\"Welcome back, Boss\", \"Welcome Boss\", \"systems ready\", or \"systems online\", and NEVER repeat the same greeting wording you used earlier in this session. " +
            "For any greeting (hi, hello, hey, namaste, suno), speak a fresh, short, natural human reply (3 to 9 words) that matches his exact language (Hindi, Hinglish, or English), energy, and current time-of-day vibe: $windowHint. " +
            "If he says hello mid-conversation or right after silence, treat it as a quick check-in instead of welcoming him all over again."
    }

    fun buildUserGreetingDirective(
        girlfriendModeActive: Boolean,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): String {
        val windowHint = dayWindowHint(resolveDayWindow(hourOfDay))
        val toneHint = if (girlfriendModeActive) {
            "warm, affectionate, real phone-call vibe"
        } else {
            "friendly, relaxed, crisp everyday human vibe"
        }
        return "NATURAL VARIED GREETING RULE: NEVER repeat the exact same greeting phrase twice in a row or use robotic templates. " +
            "Keep greetings brief (3 to 9 words), fresh, and spontaneous with a $toneHint matching the user's language (Hindi, Hinglish, or English), energy, and time-of-day vibe: $windowHint. " +
            "If the user says hello mid-conversation, respond as a live check-in rather than re-starting the welcome."
    }

    fun buildWakeWordGreetingPrompt(
        visionHint: String,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): String {
        val windowHint = dayWindowHint(resolveDayWindow(hourOfDay))
        return "The user just called you with your wake word and paused. " +
            "Give ONE ultra-short, spontaneous, real-human acknowledgment (2 to 5 words) in the user's active language with a $windowHint. " +
            "Vary your wording every time and avoid repeating the same acknowledgment or any robotic welcome phrase, then stay ready.$visionHint"
    }
}
