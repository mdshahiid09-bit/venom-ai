package com.venomai.free.data.model

/**
 * User gender choices for Identity & Language Studio.
 * All options are 100% FREE across all plans.
 */
enum class UserGenderOption(
    val id: String,
    val label: String,
    val subtitle: String
) {
    MALE("Male", "Male", "Masculine addressing & verbs"),
    FEMALE("Female", "Female", "Feminine addressing & verbs"),
    BOY("Boy", "Boy", "Friendly youthful masculine tone"),
    GIRL("Girl", "Girl", "Friendly youthful feminine tone"),
    OTHER("Other", "Other", "Respectful gender-neutral tone");

    companion object {
        fun fromId(raw: String?): UserGenderOption? {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty()) return null
            return entries.firstOrNull { it.id.equals(cleaned, ignoreCase = true) || it.label.equals(cleaned, ignoreCase = true) }
        }
    }
}

/**
 * Venom A.I. assistant gender choices (Male / Female).
 * Controls self-reference grammar and optional auto-matching voice selection.
 */
enum class VenomGenderOption(
    val id: String,
    val label: String,
    val subtitle: String,
    val defaultVoiceId: String
) {
    MALE(
        id = "MALE",
        label = "Male",
        subtitle = "Masculine grammar ('kar raha hoon') + Male voice",
        defaultVoiceId = VoiceCatalog.DEFAULT_VOICE_ID
    ),
    FEMALE(
        id = "FEMALE",
        label = "Female",
        subtitle = "Feminine grammar ('kar rahi hoon') + Female voice",
        defaultVoiceId = VoiceCatalog.DEFAULT_GIRLFRIEND_VOICE_ID
    );

    companion object {
        fun fromId(raw: String?): VenomGenderOption {
            val cleaned = raw?.trim().orEmpty()
            return entries.firstOrNull {
                it.id.equals(cleaned, ignoreCase = true) || it.label.equals(cleaned, ignoreCase = true)
            } ?: MALE
        }
    }
}

data class SupportedLanguage(
    val id: String,
    val name: String,
    val nativeName: String,
    val bcp47Code: String,
    val region: String
)

/**
 * 108-language catalog with Hinglish as the default language.
 * 100% FREE across all plans.
 */
object VenomLanguageCatalog {
    const val DEFAULT_LANGUAGE_ID = "hinglish"

    val regions: List<String> = listOf(
        "All",
        "Indian",
        "Global",
        "Asian",
        "European",
        "Middle East",
        "African"
    )

    val allLanguages: List<SupportedLanguage> = listOf(
        // Default + Indian & South Asian (24)
        SupportedLanguage("hinglish", "Hinglish (Default)", "हिन्ग्लिश / Hinglish", "hi-IN", "Indian"),
        SupportedLanguage("hindi", "Hindi", "हिन्दी", "hi-IN", "Indian"),
        SupportedLanguage("urdu", "Urdu", "اردو", "ur-PK", "Indian"),
        SupportedLanguage("bengali", "Bengali", "বাংলা", "bn-IN", "Indian"),
        SupportedLanguage("marathi", "Marathi", "मराठी", "mr-IN", "Indian"),
        SupportedLanguage("telugu", "Telugu", "తెలుగు", "te-IN", "Indian"),
        SupportedLanguage("tamil", "Tamil", "தமிழ்", "ta-IN", "Indian"),
        SupportedLanguage("gujarati", "Gujarati", "ગુજરાતી", "gu-IN", "Indian"),
        SupportedLanguage("kannada", "Kannada", "ಕನ್ನಡ", "kn-IN", "Indian"),
        SupportedLanguage("malayalam", "Malayalam", "മലയാളം", "ml-IN", "Indian"),
        SupportedLanguage("punjabi", "Punjabi", "ਪੰਜਾਬੀ", "pa-IN", "Indian"),
        SupportedLanguage("odia", "Odia", "ଓଡ଼ିଆ", "or-IN", "Indian"),
        SupportedLanguage("assamese", "Assamese", "অসমীয়া", "as-IN", "Indian"),
        SupportedLanguage("maithili", "Maithili", "मैथिली", "mai-IN", "Indian"),
        SupportedLanguage("bhojpuri", "Bhojpuri", "भोजपुरी", "bho-IN", "Indian"),
        SupportedLanguage("rajasthani", "Rajasthani", "राजस्थानी", "raj-IN", "Indian"),
        SupportedLanguage("kashmiri", "Kashmiri", "کٲشُر", "ks-IN", "Indian"),
        SupportedLanguage("sindhi", "Sindhi", "سنڌي", "sd-IN", "Indian"),
        SupportedLanguage("konkani", "Konkani", "कोंकणी", "kok-IN", "Indian"),
        SupportedLanguage("manipuri", "Manipuri", "মৈতৈলোন্", "mni-IN", "Indian"),
        SupportedLanguage("nepali", "Nepali", "नेपाली", "ne-NP", "Indian"),
        SupportedLanguage("sinhala", "Sinhala", "සිංහල", "si-LK", "Indian"),
        SupportedLanguage("sanskrit", "Sanskrit", "संस्कृतम्", "sa-IN", "Indian"),
        SupportedLanguage("santali", "Santali", "ᱥᱟᱱᱛᱟᱲᱤ", "sat-IN", "Indian"),

        // Global English & Americas (10)
        SupportedLanguage("en_in", "English (India)", "English (India)", "en-IN", "Global"),
        SupportedLanguage("en_us", "English (US)", "English (US)", "en-US", "Global"),
        SupportedLanguage("en_gb", "English (UK)", "English (UK)", "en-GB", "Global"),
        SupportedLanguage("en_au", "English (Australia)", "English (AU)", "en-AU", "Global"),
        SupportedLanguage("spanish", "Spanish", "Español", "es-ES", "Global"),
        SupportedLanguage("spanish_mx", "Spanish (Latin America)", "Español (LatAm)", "es-MX", "Global"),
        SupportedLanguage("portuguese", "Portuguese", "Português", "pt-BR", "Global"),
        SupportedLanguage("french", "French", "Français", "fr-FR", "Global"),
        SupportedLanguage("esperanto", "Esperanto", "Esperanto", "eo", "Global"),
        SupportedLanguage("haitian_creole", "Haitian Creole", "Kreyòl ayisyen", "ht-HT", "Global"),

        // Middle East & Central Asia (13)
        SupportedLanguage("arabic", "Arabic", "العربية", "ar-SA", "Middle East"),
        SupportedLanguage("persian", "Persian (Farsi)", "فارسی", "fa-IR", "Middle East"),
        SupportedLanguage("turkish", "Turkish", "Türkçe", "tr-TR", "Middle East"),
        SupportedLanguage("hebrew", "Hebrew", "עברית", "he-IL", "Middle East"),
        SupportedLanguage("pashto", "Pashto", "پښتو", "ps-AF", "Middle East"),
        SupportedLanguage("kurdish", "Kurdish", "Kurdî", "ku-TR", "Middle East"),
        SupportedLanguage("azerbaijani", "Azerbaijani", "Azərbaycan", "az-AZ", "Middle East"),
        SupportedLanguage("kazakh", "Kazakh", "Қазақ тілі", "kk-KZ", "Middle East"),
        SupportedLanguage("uzbek", "Uzbek", "Oʻzbek", "uz-UZ", "Middle East"),
        SupportedLanguage("kyrgyz", "Kyrgyz", "Кыргызча", "ky-KG", "Middle East"),
        SupportedLanguage("tajik", "Tajik", "Тоҷикӣ", "tg-TJ", "Middle East"),
        SupportedLanguage("turkmen", "Turkmen", "Türkmen", "tk-TM", "Middle East"),
        SupportedLanguage("armenian", "Armenian", "Հայերեն", "hy-AM", "Middle East"),

        // East & Southeast Asian + Pacific (19)
        SupportedLanguage("chinese_mandarin", "Chinese (Mandarin)", "中文 (普通话)", "zh-CN", "Asian"),
        SupportedLanguage("chinese_traditional", "Chinese (Traditional)", "繁體中文", "zh-TW", "Asian"),
        SupportedLanguage("cantonese", "Cantonese", "粵語", "yue-HK", "Asian"),
        SupportedLanguage("japanese", "Japanese", "日本語", "ja-JP", "Asian"),
        SupportedLanguage("korean", "Korean", "한국어", "ko-KR", "Asian"),
        SupportedLanguage("thai", "Thai", "ไทย", "th-TH", "Asian"),
        SupportedLanguage("vietnamese", "Vietnamese", "Tiếng Việt", "vi-VN", "Asian"),
        SupportedLanguage("indonesian", "Indonesian", "Bahasa Indonesia", "id-ID", "Asian"),
        SupportedLanguage("malay", "Malay", "Bahasa Melayu", "ms-MY", "Asian"),
        SupportedLanguage("filipino", "Filipino (Tagalog)", "Filipino", "fil-PH", "Asian"),
        SupportedLanguage("burmese", "Burmese", "မြန်မာဘာသာ", "my-MM", "Asian"),
        SupportedLanguage("khmer", "Khmer", "ខ្មែរ", "km-KH", "Asian"),
        SupportedLanguage("lao", "Lao", "ລາວ", "lo-LA", "Asian"),
        SupportedLanguage("mongolian", "Mongolian", "Монгол", "mn-MN", "Asian"),
        SupportedLanguage("javanese", "Javanese", "Basa Jawa", "jv-ID", "Asian"),
        SupportedLanguage("sundanese", "Sundanese", "Basa Sunda", "su-ID", "Asian"),
        SupportedLanguage("cebuano", "Cebuano", "Cebuano", "ceb-PH", "Asian"),
        SupportedLanguage("maori", "Maori", "Te Reo Māori", "mi-NZ", "Asian"),
        SupportedLanguage("samoan", "Samoan", "Gagana Sāmoa", "sm-WS", "Asian"),

        // European (29)
        SupportedLanguage("german", "German", "Deutsch", "de-DE", "European"),
        SupportedLanguage("italian", "Italian", "Italiano", "it-IT", "European"),
        SupportedLanguage("dutch", "Dutch", "Nederlands", "nl-NL", "European"),
        SupportedLanguage("russian", "Russian", "Русский", "ru-RU", "European"),
        SupportedLanguage("ukrainian", "Ukrainian", "Українська", "uk-UA", "European"),
        SupportedLanguage("polish", "Polish", "Polski", "pl-PL", "European"),
        SupportedLanguage("czech", "Czech", "Čeština", "cs-CZ", "European"),
        SupportedLanguage("slovak", "Slovak", "Slovenčina", "sk-SK", "European"),
        SupportedLanguage("hungarian", "Hungarian", "Magyar", "hu-HU", "European"),
        SupportedLanguage("romanian", "Romanian", "Română", "ro-RO", "European"),
        SupportedLanguage("bulgarian", "Bulgarian", "Български", "bg-BG", "European"),
        SupportedLanguage("greek", "Greek", "Ελληνικά", "el-GR", "European"),
        SupportedLanguage("swedish", "Swedish", "Svenska", "sv-SE", "European"),
        SupportedLanguage("norwegian", "Norwegian", "Norsk", "nb-NO", "European"),
        SupportedLanguage("danish", "Danish", "Dansk", "da-DK", "European"),
        SupportedLanguage("finnish", "Finnish", "Suomi", "fi-FI", "European"),
        SupportedLanguage("icelandic", "Icelandic", "Íslenska", "is-IS", "European"),
        SupportedLanguage("irish", "Irish", "Gaeilge", "ga-IE", "European"),
        SupportedLanguage("welsh", "Welsh", "Cymraeg", "cy-GB", "European"),
        SupportedLanguage("catalan", "Catalan", "Català", "ca-ES", "European"),
        SupportedLanguage("basque", "Basque", "Euskara", "eu-ES", "European"),
        SupportedLanguage("galician", "Galician", "Galego", "gl-ES", "European"),
        SupportedLanguage("croatian", "Croatian", "Hrvatski", "hr-HR", "European"),
        SupportedLanguage("serbian", "Serbian", "Српски", "sr-RS", "European"),
        SupportedLanguage("bosnian", "Bosnian", "Bosanski", "bs-BA", "European"),
        SupportedLanguage("slovenian", "Slovenian", "Slovenščina", "sl-SI", "European"),
        SupportedLanguage("albanian", "Albanian", "Shqip", "sq-AL", "European"),
        SupportedLanguage("lithuanian", "Lithuanian", "Lietuvių", "lt-LT", "European"),
        SupportedLanguage("latvian", "Latvian", "Latviešu", "lv-LV", "European"),
        SupportedLanguage("estonian", "Estonian", "Eesti", "et-EE", "European"),
        SupportedLanguage("belarusian", "Belarusian", "Беларуская", "be-BY", "European"),
        SupportedLanguage("georgian", "Georgian", "ქართული", "ka-GE", "European"),

        // African (10)
        SupportedLanguage("swahili", "Swahili", "Kiswahili", "sw-KE", "African"),
        SupportedLanguage("hausa", "Hausa", "Hausa", "ha-NG", "African"),
        SupportedLanguage("yoruba", "Yoruba", "Yorùbá", "yo-NG", "African"),
        SupportedLanguage("igbo", "Igbo", "Igbo", "ig-NG", "African"),
        SupportedLanguage("amharic", "Amharic", "አማርኛ", "am-ET", "African"),
        SupportedLanguage("somali", "Somali", "Soomaali", "so-SO", "African"),
        SupportedLanguage("zulu", "Zulu", "isiZulu", "zu-ZA", "African"),
        SupportedLanguage("xhosa", "Xhosa", "isiXhosa", "xh-ZA", "African"),
        SupportedLanguage("afrikaans", "Afrikaans", "Afrikaans", "af-ZA", "African"),
        SupportedLanguage("shona", "Shona", "chiShona", "sn-ZW", "African")
    )

    fun getOrDefault(id: String?): SupportedLanguage {
        val cleaned = id?.trim()?.lowercase().orEmpty()
        if (cleaned.isEmpty()) return allLanguages.first()
        return allLanguages.firstOrNull { it.id == cleaned } ?: allLanguages.first()
    }

    fun findByIdOrQuery(query: String?): SupportedLanguage? {
        val q = query?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return allLanguages.firstOrNull {
            it.id.equals(q, ignoreCase = true) ||
                it.name.equals(q, ignoreCase = true) ||
                it.nativeName.equals(q, ignoreCase = true) ||
                it.bcp47Code.equals(q, ignoreCase = true)
        } ?: allLanguages.firstOrNull {
            it.name.lowercase().contains(q) ||
                it.nativeName.lowercase().contains(q) ||
                it.id.replace("_", " ").contains(q)
        }
    }
}
