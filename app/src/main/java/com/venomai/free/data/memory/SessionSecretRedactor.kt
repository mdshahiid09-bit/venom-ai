package com.venomai.free.data.memory

/**
 * Rule 5 Privacy Shield — Pure-Kotlin automatic secret redactor.
 * Scrubs OTPs, API keys, PATs, passwords, PINs, CVVs, card numbers, and banking secrets
 * BEFORE persisting to encrypted local storage OR injecting into AI prompt context.
 */
object SessionSecretRedactor {

    const val REDACTION_TOKEN = "[REDACTED_SECRET]"

    // API keys, PATs, and bearer tokens
    private val GOOGLE_API_KEY_REGEX = Regex("""\bAIza[0-9A-Za-z\-_]{16,}\b""")
    private val GITHUB_PAT_REGEX = Regex("""\b(?:ghp_[0-9A-Za-z]{16,}|gho_[0-9A-Za-z]{16,}|ghs_[0-9A-Za-z]{16,}|github_pat_[0-9A-Za-z_]{16,})\b""")
    private val SK_KEY_REGEX = Regex("""\bsk-[0-9A-Za-z\-_]{12,}\b""")
    private val BEARER_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9\-._~+/]+=*""")

    // Passwords / passphrases / netbanking secrets
    private val PASSWORD_ASSIGN_REGEX = Regex(
        """(?i)\b(my\s+|the\s+|new\s+|old\s+|netbanking\s+|account\s+|wifi\s+)?(password|passwd|pwd|passphrase)\s*(?:is|=|:|hai)\s*([^\s,;\n"']{3,})"""
    )

    // 4-8 digit OTP / verification code / PIN / mPIN / UPI PIN / ATM PIN near keyword
    private val OTP_PIN_NEAR_KEYWORD_REGEX = Regex(
        """(?i)\b(otp|one[\s\-]?time\s+password|verification\s+code|security\s+code|login\s+code|passcode|mpin|upi\s*pin|atm\s*pin|card\s*pin|pin|cvv|cvc)\s*(?:is|=|:|hai|no\.?|number)?\s*(\d{3,8})\b"""
    )

    // Reversed phrasing: "482910 is my OTP" / "1234 mera pin hai"
    private val OTP_PIN_BEFORE_KEYWORD_REGEX = Regex(
        """(?i)\b(\d{3,8})\s+(?:is\s+(?:my|the)\s+|mera\s+|meri\s+)(otp|verification\s+code|security\s+code|passcode|mpin|upi\s*pin|atm\s*pin|pin|cvv|cvc)\b"""
    )

    // Payment card numbers (13-19 digits, optionally grouped by space or hyphen)
    private val CARD_NUMBER_REGEX = Regex("""\b(?:\d[ -]*?){13,19}\b""")

    // Banking account/secret labels followed by digits
    private val BANK_SECRET_REGEX = Regex(
        """(?i)\b(account\s+number|a/c\s*no\.?|routing\s+number|ifsc\s*(?:code)?)\s*(?:is|=|:|hai)\s*([A-Z0-9\-]{6,22})\b"""
    )

    fun redact(raw: String): String {
        if (raw.isEmpty()) return raw
        var out = raw
        out = GOOGLE_API_KEY_REGEX.replace(out, REDACTION_TOKEN)
        out = GITHUB_PAT_REGEX.replace(out, REDACTION_TOKEN)
        out = SK_KEY_REGEX.replace(out, REDACTION_TOKEN)
        out = BEARER_REGEX.replace(out, "Bearer $REDACTION_TOKEN")
        out = PASSWORD_ASSIGN_REGEX.replace(out) { match ->
            val full = match.value
            val secretVal = match.groupValues[3]
            val idx = full.lastIndexOf(secretVal)
            if (idx >= 0) full.substring(0, idx) + REDACTION_TOKEN else REDACTION_TOKEN
        }
        out = OTP_PIN_NEAR_KEYWORD_REGEX.replace(out) { match ->
            val full = match.value
            val secretVal = match.groupValues[2]
            val idx = full.lastIndexOf(secretVal)
            if (idx >= 0) full.substring(0, idx) + REDACTION_TOKEN else REDACTION_TOKEN
        }
        out = OTP_PIN_BEFORE_KEYWORD_REGEX.replace(out) { match ->
            val full = match.value
            val secretVal = match.groupValues[1]
            full.replaceFirst(secretVal, REDACTION_TOKEN)
        }
        out = BANK_SECRET_REGEX.replace(out) { match ->
            val full = match.value
            val secretVal = match.groupValues[2]
            val idx = full.lastIndexOf(secretVal)
            if (idx >= 0) full.substring(0, idx) + REDACTION_TOKEN else REDACTION_TOKEN
        }
        out = CARD_NUMBER_REGEX.replace(out) { match ->
            val digitsOnly = match.value.filter { it.isDigit() }
            if (digitsOnly.length in 13..19) REDACTION_TOKEN else match.value
        }
        return out
    }

    fun containsSensitiveSecret(raw: String): Boolean = redact(raw) != raw
}
