package com.venomai.free.data.remote

/**
 * Canonical Firebase Realtime Database (RTDB) paths for Venom AI (`venom-ai-pro`).
 * Spark Free (₹0) constraints:
 * - RTDB ONLY (+ optional Analytics).
 * - ZERO Firebase Storage, ZERO Cloud Functions, ZERO end-user Firebase Auth.
 * - End-user Venom AI app only performs read-only access on published public nodes
 *   and specific per-key license status nodes (never privileged writes).
 */
object FirebaseRtdbPaths {
    const val RTDB_URL: String = "https://venom-ai-pro-default-rtdb.asia-southeast1.firebasedatabase.app"
    const val SCHEMA_VERSION: Int = 1

    const val PUBLIC_ROOT: String = "public"
    const val PUBLIC_APP_CONFIG: String = "public/app_config"
    const val PUBLIC_PLANS: String = "public/plans"
    const val PUBLIC_FREE_PLAN_POLICY: String = "public/free_plan_policy"
    const val PUBLIC_ANNOUNCEMENTS: String = "public/announcements"
    const val PUBLIC_MAINTENANCE: String = "public/maintenance"
    const val PUBLIC_VERSION_POLICY: String = "public/version_policy"
    const val PUBLIC_FEATURE_FLAGS: String = "public/feature_flags"
    const val PUBLIC_SUPPORT: String = "public/support"
    const val PUBLIC_WHATSAPP_AUTOMATION: String = "public/whatsapp_automation"
    const val PUBLIC_TOOL_CONTROLS: String = "public/tool_controls"
    const val PUBLIC_SECTION_CONTROLS: String = "public/section_controls"
    const val PUBLIC_SAFE_CORE_MODE: String = "public/safe_core_mode"
    const val PUBLIC_URGENT_TICKER: String = "public/urgent_ticker"
    const val PUBLIC_VOICE_GREETINGS: String = "public/voice_greetings"
    const val PUBLIC_API_GOVERNANCE: String = "public/api_governance"
    const val PUBLIC_RUNTIME_POLICY: String = "public/runtime_policy"
    const val PUBLIC_ONBOARDING_FAQ: String = "public/onboarding_faq"
    const val PUBLIC_DAILY_STREAK: String = "public/daily_streak"
    const val PUBLIC_REVIEW_PROMPT: String = "public/review_prompt"
    const val PUBLIC_SPONSOR_CARD: String = "public/sponsor_card"
    const val PUBLIC_FESTIVAL_THEME: String = "public/festival_theme"

    /**
     * Per-key read-only status node for Part 4 customer license verification.
     * Parent node `/licenses_public_status` MUST have `.read = false` in RTDB rules
     * so unauthenticated clients cannot enumerate keys.
     */
    const val LICENSES_PUBLIC_STATUS_ROOT: String = "licenses_public_status"
    const val LICENSE_DEVICE_BINDINGS_ROOT: String = "license_device_bindings"
    const val FREE_VOICE_USAGE_ROOT: String = "free_voice_usage"
    const val USERS_ROOT: String = "users"
    const val SUPPORT_TICKETS_ROOT: String = "support_tickets"

    /** Admin-only paths — NEVER readable or writable by Venom AI end-user app. */
    const val ADMIN_RECORDS_ROOT: String = "admin_records"
    const val ADMIN_ALLOWLIST_ROOT: String = "admin_allowlist"
    const val ADMIN_AUDIT_LOGS_ROOT: String = "admin_audit_logs"

    fun licenseStatusPath(sanitizedKeyId: String): String {
        val clean = sanitizedKeyId.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        return "$LICENSES_PUBLIC_STATUS_ROOT/$clean"
    }

    fun licenseDeviceBindingsPath(sanitizedKeyId: String): String {
        val clean = sanitizedKeyId.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        return "$LICENSE_DEVICE_BINDINGS_ROOT/$clean"
    }

    fun userProfilePath(uid: String): String {
        val clean = uid.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        return "$USERS_ROOT/$clean"
    }

    fun freeVoiceUsagePath(deviceHash: String): String {
        val clean = deviceHash.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        return "$FREE_VOICE_USAGE_ROOT/$clean"
    }

    fun supportTicketPath(ticketId: String): String {
        val clean = ticketId.trim().replace(Regex("[^A-Za-z0-9_-]"), "")
        return "$SUPPORT_TICKETS_ROOT/$clean"
    }
}
