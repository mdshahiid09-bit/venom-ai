package com.venomai.free.whatsapp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class LocalContactSummary(
    val phoneDigits: String,
    val displayName: String,
    val relationshipNote: String = "",
    val preferredLanguage: String = "Auto",
    val summaryText: String = "",
    val lastMessagePreview: String = "",
    val abuseFlagCount: Int = 0,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class PendingBlockApproval(
    val phoneDigits: String,
    val displayName: String,
    val reason: String,
    val sampleMessage: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class AdminSalesDeskConfig(
    val enabled: Boolean = true,
    val autoHandoverAtPayment: Boolean = true,
    val licensePlansMessageList: List<String> = DEFAULT_PLANS_LIST
) {
    companion object {
        val DEFAULT_PLANS_LIST = listOf(
            "Venom AI Pro Plan — ₹99 / 1 Month (30 Days): All tools, features, automations, Antigravity CLI coding, Girlfriend Mode, Owner Voice ID, WhatsApp Automation (2 accounts), + all new updates included.",
            "Venom AI Max Plan — ₹499 / 1 Year (365 Days): Everything in Pro Plan + full 1-year validity + all upcoming new updates & tools included.",
            "Free Plan (Lifetime): Venom Live conversation (Hinglish, BYOK Gemini key) within Admin daily talk limit."
        )
    }
}

data class SecurityShieldVerdict(
    val isMoneyOrOtpRisk: Boolean = false,
    val isScamOrFraud: Boolean = false,
    val isAbusive: Boolean = false,
    val ownerAlertSummary: String? = null,
    val suggestedSafeReply: String? = null,
    val shouldRequestOwnerBlockApproval: Boolean = false
)

/**
 * 100% Local-Storage WhatsApp Vault (ZERO Firebase RTDB / Storage usage — Spark Plan safe).
 * Stores downloaded media, per-contact chat summaries, optional bot signature,
 * pending owner block approvals, and Admin-Only Sales & License Desk templates locally on device.
 */
class WhatsAppLocalVault(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val rootDir: File = (appContext.getExternalFilesDir("VenomWhatsApp")
        ?: File(appContext.filesDir, "VenomWhatsApp")).apply { mkdirs() }

    val imagesDir: File get() = File(rootDir, "media/images").apply { mkdirs() }
    val videosDir: File get() = File(rootDir, "media/videos").apply { mkdirs() }
    val filesDirLocal: File get() = File(rootDir, "media/files").apply { mkdirs() }

    // ─── Optional Bot Signature ───────────────────────────────────────────────────

    fun isSignatureEnabled(): Boolean = prefs.getBoolean(KEY_SIG_ENABLED, false)

    fun getSignatureText(): String = prefs.getString(KEY_SIG_TEXT, "— Venom AI Assistant") ?: "— Venom AI Assistant"

    fun saveSignature(enabled: Boolean, text: String) {
        prefs.edit()
            .putBoolean(KEY_SIG_ENABLED, enabled)
            .putString(KEY_SIG_TEXT, text.trim().ifBlank { "— Venom AI Assistant" })
            .apply()
    }

    fun applyOptionalSignature(message: String): String {
        val clean = message.trim()
        if (!isSignatureEnabled() || clean.isEmpty()) return clean
        val sig = getSignatureText().trim()
        if (sig.isEmpty() || clean.endsWith(sig)) return clean
        return "$clean\n\n$sig"
    }

    // ─── Local Media Save (Zero RTDB / Cloud Storage) ─────────────────────────────

    fun saveDownloadedMedia(fileName: String, bytes: ByteArray, category: String = "files"): File {
        val targetDir = when (category.lowercase()) {
            "image", "images", "photo" -> imagesDir
            "video", "videos" -> videosDir
            else -> filesDirLocal
        }
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "wa_${System.currentTimeMillis()}.bin" }
        val outFile = File(targetDir, safeName)
        outFile.writeBytes(bytes)
        return outFile
    }

    // ─── Local Per-Contact Chat History & Long-Term Summaries ─────────────────────

    fun getAllSummaries(): List<LocalContactSummary> {
        val raw = prefs.getString(KEY_SUMMARIES_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        LocalContactSummary(
                            phoneDigits = o.optString("phoneDigits"),
                            displayName = o.optString("displayName"),
                            relationshipNote = o.optString("relationshipNote"),
                            preferredLanguage = o.optString("preferredLanguage", "Auto"),
                            summaryText = o.optString("summaryText"),
                            lastMessagePreview = o.optString("lastMessagePreview"),
                            abuseFlagCount = o.optInt("abuseFlagCount", 0),
                            updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun upsertSummary(summary: LocalContactSummary) {
        val list = getAllSummaries().toMutableList()
        val normPhone = summary.phoneDigits.filter { it.isDigit() }
        val idx = list.indexOfFirst { it.phoneDigits.filter { d -> d.isDigit() } == normPhone && normPhone.isNotEmpty() }
        val normalized = summary.copy(phoneDigits = normPhone, updatedAtMs = System.currentTimeMillis())
        if (idx >= 0) list[idx] = normalized else list.add(0, normalized)
        saveSummaries(list.take(250))
    }

    fun findSummaryByNameOrPhone(query: String): LocalContactSummary? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        val digits = q.filter { it.isDigit() }
        return getAllSummaries().firstOrNull { item ->
            item.displayName.lowercase().contains(q) ||
                (digits.length >= 4 && item.phoneDigits.endsWith(digits))
        }
    }

    fun deleteContactHistory(phoneOrName: String): Boolean {
        val q = phoneOrName.trim().lowercase()
        val before = getAllSummaries()
        val after = before.filterNot {
            it.displayName.lowercase().contains(q) || it.phoneDigits.contains(q.filter { d -> d.isDigit() }.ifEmpty { "___" })
        }
        saveSummaries(after)
        return after.size < before.size
    }

    fun clearAllHistory() {
        prefs.edit().remove(KEY_SUMMARIES_JSON).apply()
    }

    private fun saveSummaries(list: List<LocalContactSummary>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("phoneDigits", s.phoneDigits)
                    put("displayName", s.displayName)
                    put("relationshipNote", s.relationshipNote)
                    put("preferredLanguage", s.preferredLanguage)
                    put("summaryText", s.summaryText)
                    put("lastMessagePreview", s.lastMessagePreview)
                    put("abuseFlagCount", s.abuseFlagCount)
                    put("updatedAtMs", s.updatedAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_SUMMARIES_JSON, arr.toString()).apply()
    }

    // ─── Pending Owner Block Approvals (Never Auto-Block Without Owner Approval) ──

    fun getPendingBlockApprovals(): List<PendingBlockApproval> {
        val raw = prefs.getString(KEY_PENDING_BLOCKS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        PendingBlockApproval(
                            phoneDigits = o.optString("phoneDigits"),
                            displayName = o.optString("displayName"),
                            reason = o.optString("reason"),
                            sampleMessage = o.optString("sampleMessage"),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun queueBlockApproval(item: PendingBlockApproval) {
        val list = getPendingBlockApprovals().filterNot { it.phoneDigits == item.phoneDigits }.toMutableList()
        list.add(0, item)
        savePendingBlocks(list.take(50))
    }

    fun consumePendingBlock(phoneOrName: String): PendingBlockApproval? {
        val q = phoneOrName.trim().lowercase()
        val list = getPendingBlockApprovals().toMutableList()
        val found = list.firstOrNull {
            it.displayName.lowercase().contains(q) || it.phoneDigits.contains(q.filter { d -> d.isDigit() }.ifEmpty { "___" })
        } ?: return null
        list.remove(found)
        savePendingBlocks(list)
        return found
    }

    private fun savePendingBlocks(list: List<PendingBlockApproval>) {
        val arr = JSONArray()
        list.forEach { b ->
            arr.put(
                JSONObject().apply {
                    put("phoneDigits", b.phoneDigits)
                    put("displayName", b.displayName)
                    put("reason", b.reason)
                    put("sampleMessage", b.sampleMessage)
                    put("createdAtMs", b.createdAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_PENDING_BLOCKS_JSON, arr.toString()).apply()
    }

    // ─── Admin-Only Sales & License Desk (NEVER accessible to Free/Pro/Max) ───────

    fun loadAdminSalesDesk(isMasterAdmin: Boolean): AdminSalesDeskConfig {
        if (!isMasterAdmin) return AdminSalesDeskConfig(enabled = false, autoHandoverAtPayment = true, licensePlansMessageList = emptyList())
        val enabled = prefs.getBoolean(KEY_ADMIN_SALES_ENABLED, true)
        val handover = prefs.getBoolean(KEY_ADMIN_SALES_HANDOVER, true)
        val rawList = prefs.getString(KEY_ADMIN_SALES_LIST_JSON, null)
        val items = if (rawList.isNullOrBlank()) {
            AdminSalesDeskConfig.DEFAULT_PLANS_LIST
        } else {
            runCatching {
                val arr = JSONArray(rawList)
                List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
            }.getOrDefault(AdminSalesDeskConfig.DEFAULT_PLANS_LIST)
        }
        return AdminSalesDeskConfig(enabled = enabled, autoHandoverAtPayment = handover, licensePlansMessageList = items)
    }

    fun saveAdminSalesDesk(isMasterAdmin: Boolean, config: AdminSalesDeskConfig) {
        if (!isMasterAdmin) return
        val arr = JSONArray()
        config.licensePlansMessageList.filter { it.isNotBlank() }.forEach { arr.put(it.trim()) }
        prefs.edit()
            .putBoolean(KEY_ADMIN_SALES_ENABLED, config.enabled)
            .putBoolean(KEY_ADMIN_SALES_HANDOVER, config.autoHandoverAtPayment)
            .putString(KEY_ADMIN_SALES_LIST_JSON, arr.toString())
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "venom_whatsapp_local_vault_prefs"
        private const val KEY_SIG_ENABLED = "wa_sig_enabled"
        private const val KEY_SIG_TEXT = "wa_sig_text"
        private const val KEY_SUMMARIES_JSON = "wa_local_summaries_json"
        private const val KEY_PENDING_BLOCKS_JSON = "wa_pending_blocks_json"
        private const val KEY_ADMIN_SALES_ENABLED = "wa_admin_sales_enabled"
        private const val KEY_ADMIN_SALES_HANDOVER = "wa_admin_sales_handover"
        private const val KEY_ADMIN_SALES_LIST_JSON = "wa_admin_sales_list_json"

        const val PRO_MAX_LINKED_ACCOUNT_LIMIT = 2
    }
}

/**
 * Strict Security & Anti-Fraud Shield for WhatsApp Automation 24/7.
 * Handles OTP/Money/UPI/Fraud safely like the real owner, summarizes abuse to Owner,
 * and strictly requires Owner approval before blocking any contact.
 */
object WhatsAppSecurityShield {
    private val OTP_MONEY_REGEX = Regex(
        """(?i)\b(otp|cvv|pin|upi|gpay|phonepe|paytm|paise\s+bhej|money\s+transfer|loan|lottery|kyc\s+update|bank\s+account|qr\s+scan|refund\s+link)\b"""
    )
    private val SCAM_REGEX = Regex(
        """(?i)\b(winner|jackpot|click\s+this\s+link|account\s+blocked|verify\s+immediately|free\s+iphone|double\s+your\s+money|crypto\s+guaranteed)\b"""
    )
    private val ABUSE_REGEX = Regex(
        """(?i)\b(madarchod|behenchod|bhosdike|chutiya|harami|saala|gandu|fuck\s+you|bastard|idiot|scammer|cheat)\b"""
    )
    private val LICENSE_INQUIRY_REGEX = Regex(
        """(?i)\b(license\s*key|licence\s*key|plan\s*buy|pro\s*plan|max\s*plan|subscription|price|kitne\s*ka\s*hai|buy\s*venom|upgrade\s*plan)\b"""
    )
    private val PAYMENT_STAGE_REGEX = Regex(
        """(?i)\b(pay\s*kar|payment|upi\s*id|qr\s*code|scanner\s*bhej|send\s*qr|buy\s*now|lene\s*wala\s*hoon|done\s*final|kahan\s*pay)\b"""
    )

    fun analyzeIncoming(senderName: String, message: String): SecurityShieldVerdict {
        val text = message.trim()
        val isOtpMoney = OTP_MONEY_REGEX.containsMatchIn(text)
        val isScam = SCAM_REGEX.containsMatchIn(text)
        val isAbuse = ABUSE_REGEX.containsMatchIn(text)
        if (!isOtpMoney && !isScam && !isAbuse) return SecurityShieldVerdict()

        val reason = buildList {
            if (isScam) add("Suspected Fraud/Scam")
            if (isOtpMoney) add("Money/OTP/UPI request")
            if (isAbuse) add("Abusive language")
        }.joinToString(" + ")

        val safeReply = when {
            isScam -> "Sorry, main aise unknown links ya offers par reply nahi karta. Please dobara spam mat bhejiye."
            isOtpMoney -> "OTP, UPI ya paise ke len-den ke liye direct Shahid se call ya personal baat kar lijiye — main yeh details chat par share nahi kar sakta."
            else -> "Please tameez se baat kijiye. Aapka message owner ko note kara diya gaya hai."
        }

        return SecurityShieldVerdict(
            isMoneyOrOtpRisk = isOtpMoney,
            isScamOrFraud = isScam,
            isAbusive = isAbuse,
            ownerAlertSummary = "WhatsApp Shield Alert ($senderName): $reason. Message: \"${text.take(140)}\". Block karne ke liye apna approval dein.",
            suggestedSafeReply = safeReply,
            shouldRequestOwnerBlockApproval = isScam || isAbuse
        )
    }

    fun isLicenseInquiry(message: String): Boolean = LICENSE_INQUIRY_REGEX.containsMatchIn(message)

    fun isPaymentStageReached(message: String): Boolean = PAYMENT_STAGE_REGEX.containsMatchIn(message)
}
