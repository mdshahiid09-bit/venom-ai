package com.venomai.free.automation

/**
 * Privacy guard that detects Banking, UPI, Password Manager, and 2FA Authenticator
 * foreground apps so Screen Vision frame capture AND 4-side neon glow auto-pause
 * immediately whenever sensitive financial or credential screens are open.
 *
 * Phase B: Also merges live Admin RTDB `public/runtime_policy` extra blocked packages,
 * extra blocked keywords, and the global Screen Vision kill-switch.
 */
object ScreenVisionPrivacyGuard {

    /**
     * Global single-source-of-truth lock for whether Screen Vision is currently allowed.
     * Enforced across BOTH continuous frame capture AND on-demand read_screen_tool.
     */
    @Volatile
    var userScreenVisionEnabled: Boolean = true

    @Volatile
    var userManualOffLock: Boolean = false

    @Volatile
    var remoteScreenVisionDisabled: Boolean = false

    @Volatile
    var pausedSensitiveApp: String? = null

    @Volatile
    private var remoteBlockedPackages: List<String> = emptyList()

    @Volatile
    private var remoteBlockedKeywords: List<String> = emptyList()

    fun updateRemotePolicy(
        screenVisionEnabledGlobally: Boolean,
        extraPackages: List<String>,
        extraKeywords: List<String>
    ) {
        remoteScreenVisionDisabled = !screenVisionEnabledGlobally
        remoteBlockedPackages = extraPackages
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        remoteBlockedKeywords = extraKeywords
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    fun isScreenVisionBlocked(): Boolean =
        remoteScreenVisionDisabled ||
            userManualOffLock ||
            !userScreenVisionEnabled ||
            !pausedSensitiveApp.isNullOrBlank()

    fun blockReasonMessage(): String {
        if (remoteScreenVisionDisabled) {
            return "BLOCKED: Screen Vision is temporarily paused globally by owner runtime policy. Do NOT read or describe the screen."
        }
        val sensitive = pausedSensitiveApp
        return if (userManualOffLock || !userScreenVisionEnabled) {
            "SCREEN_VISION_OFF: Screen Vision is currently turned OFF by the user. Do NOT say there is a system error and do NOT guess screen content. Politely say: 'Screen Vision is OFF right now — say \"screen vision on\" if you want me to look at your screen.'"
        } else if (!sensitive.isNullOrBlank()) {
            "PRIVACY_PAUSED: Screen Vision is automatically paused for privacy on sensitive app ($sensitive). Do NOT say there is a system error and do NOT read or describe this screen."
        } else {
            ""
        }
    }

    private data class SensitivePattern(val token: String, val displayName: String)

    private val packagePatterns = listOf(
        // UPI & Payment Apps
        SensitivePattern("nbu.paisa", "Google Pay (UPI)"),
        SensitivePattern("phonepe", "PhonePe (UPI)"),
        SensitivePattern("paytm", "Paytm (UPI)"),
        SensitivePattern("npci.upiapp", "BHIM UPI"),
        SensitivePattern("dreamplug", "CRED"),
        SensitivePattern("mobikwik", "MobiKwik"),
        SensitivePattern("freecharge", "Freecharge"),
        SensitivePattern("bharatpe", "BharatPe"),
        SensitivePattern("razorpay", "Razorpay"),
        SensitivePattern("paypal", "PayPal"),
        SensitivePattern("revolut", "Revolut"),
        SensitivePattern("transferwise", "Wise"),
        // Indian & Global Banking Apps
        SensitivePattern("com.sbi.", "SBI YONO / Banking"),
        SensitivePattern("yonosbi", "SBI YONO"),
        SensitivePattern("hdfc", "HDFC Bank"),
        SensitivePattern("icici", "ICICI iMobile"),
        SensitivePattern("imobile", "ICICI iMobile"),
        SensitivePattern("com.axis.", "Axis Mobile"),
        SensitivePattern("kotak", "Kotak Bank"),
        SensitivePattern("msf.kbank", "Kotak Bank"),
        SensitivePattern("pnbone", "PNB One"),
        SensitivePattern("canarabank", "Canara Bank"),
        SensitivePattern("bobworld", "Bank of Baroda"),
        SensitivePattern("idfcfirst", "IDFC FIRST Bank"),
        SensitivePattern("indusind", "IndusInd Bank"),
        SensitivePattern("yesbank", "YES Bank"),
        SensitivePattern("unionbank", "Union Bank"),
        SensitivePattern("federalbank", "Federal Bank"),
        SensitivePattern("chase.sig", "Chase Bank"),
        SensitivePattern("citimobile", "Citi Mobile"),
        SensitivePattern("wellsfargo", "Wells Fargo"),
        SensitivePattern("bankofamerica", "Bank of America"),
        // Password Managers & 2FA Authenticators
        SensitivePattern("bitwarden", "Bitwarden Vault"),
        SensitivePattern("onepassword", "1Password"),
        SensitivePattern("keepass", "KeePass Vault"),
        SensitivePattern("dashlane", "Dashlane"),
        SensitivePattern("lastpass", "LastPass"),
        SensitivePattern("nordpass", "NordPass"),
        SensitivePattern("proton.android.pass", "Proton Pass"),
        SensitivePattern("authenticator2", "Google Authenticator"),
        SensitivePattern("azureauthenticator", "Microsoft Authenticator"),
        SensitivePattern("authy", "Authy 2FA"),
        SensitivePattern("aegis", "Aegis 2FA")
    )

    private val labelKeywords = listOf(
        SensitivePattern("google pay", "Google Pay (UPI)"),
        SensitivePattern("gpay", "Google Pay (UPI)"),
        SensitivePattern("phonepe", "PhonePe (UPI)"),
        SensitivePattern("paytm", "Paytm (UPI)"),
        SensitivePattern("bhim", "BHIM UPI"),
        SensitivePattern("yono", "SBI YONO"),
        SensitivePattern("hdfc bank", "HDFC Bank"),
        SensitivePattern("icici", "ICICI Bank"),
        SensitivePattern("axis mobile", "Axis Bank"),
        SensitivePattern("kotak", "Kotak Bank"),
        SensitivePattern("netbanking", "NetBanking"),
        SensitivePattern("upi pin", "UPI PIN Screen"),
        SensitivePattern("enter pin", "PIN Screen"),
        SensitivePattern("authenticator", "2FA Authenticator"),
        SensitivePattern("password manager", "Password Manager"),
        SensitivePattern("bitwarden", "Bitwarden Vault"),
        SensitivePattern("1password", "1Password")
    )

    /**
     * Returns a friendly sensitive-app label if [activeAppInfo] (package name or label)
     * belongs to a Banking, UPI, Password, 2FA, or Admin-blocked app; returns null otherwise.
     */
    fun detectSensitiveApp(activeAppInfo: String?): String? {
        val raw = activeAppInfo?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val lower = raw.lowercase()
        // Never pause on Venom AI itself
        if (lower.contains("com.venomai")) return null

        for (p in packagePatterns) {
            if (lower.contains(p.token)) return p.displayName
        }
        for (k in labelKeywords) {
            if (lower.contains(k.token)) return k.displayName
        }
        for (pkg in remoteBlockedPackages) {
            if (lower.contains(pkg)) return "Protected App ($pkg)"
        }
        for (kw in remoteBlockedKeywords) {
            if (lower.contains(kw)) return "Protected Screen ($kw)"
        }
        return null
    }
}
