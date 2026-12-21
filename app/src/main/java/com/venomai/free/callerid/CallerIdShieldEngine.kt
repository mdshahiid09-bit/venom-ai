package com.venomai.free.callerid

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.venomai.free.MainActivity
import com.venomai.free.R
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@Serializable
enum class CallerRiskLevel(val label: String) {
    SAFE("SAFE"),
    UNKNOWN("UNKNOWN"),
    SPAM_TELEMARKETER("SPAM"),
    HIGH_RISK_SCAM("SCAM / FRAUD")
}

@Serializable
data class CallerShieldConfig(
    val enabled: Boolean = true,
    val announceEnabled: Boolean = true,
    val announceLanguage: String = "Hinglish",
    val announceUnknownOnly: Boolean = false,
    val repeatCount: Int = 1,
    val speechRate: Float = 1.0f,
    val matchActivePersona: Boolean = true,
    val autoRejectScam: Boolean = false,
    val autoSilenceSpam: Boolean = false
)

@Serializable
data class CallerListEntry(
    val normalizedDigits: String,
    val displayNumber: String,
    val label: String = "",
    val addedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class CallerShieldLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val phoneNumber: String,
    val callerName: String,
    val riskLevel: CallerRiskLevel,
    val riskScore: Int,
    val reason: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val actionTaken: String = "Announced"
)

data class CallerEvaluationResult(
    val normalizedDigits: String,
    val displayNumber: String,
    val callerName: String,
    val riskLevel: CallerRiskLevel,
    val riskScore: Int,
    val reason: String,
    val announcementText: String
)

object CallerIdShieldStore {
    private const val PREFS_NAME = "venom_caller_id_shield_prefs"
    private const val KEY_CONFIG = "shield_config_json"
    private const val KEY_SAFELIST = "shield_safelist_json"
    private const val KEY_BLOCKLIST = "shield_blocklist_json"
    private const val KEY_LOGS = "shield_logs_json"
    private const val MAX_LOGS = 50

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun normalizeDigits(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length > 10 && digits.startsWith("91") && digits.length == 12) {
            digits.takeLast(10)
        } else {
            digits
        }
    }

    fun loadConfig(context: Context): CallerShieldConfig {
        val raw = prefs(context).getString(KEY_CONFIG, null) ?: return CallerShieldConfig()
        return runCatching { json.decodeFromString<CallerShieldConfig>(raw) }
            .getOrDefault(CallerShieldConfig())
    }

    fun saveConfig(context: Context, config: CallerShieldConfig) {
        runCatching {
            prefs(context).edit().putString(KEY_CONFIG, json.encodeToString(config)).apply()
        }
    }

    fun loadSafelist(context: Context): List<CallerListEntry> {
        val raw = prefs(context).getString(KEY_SAFELIST, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<CallerListEntry>>(raw) }.getOrDefault(emptyList())
    }

    fun loadBlocklist(context: Context): List<CallerListEntry> {
        val raw = prefs(context).getString(KEY_BLOCKLIST, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<CallerListEntry>>(raw) }.getOrDefault(emptyList())
    }

    fun addToSafelist(context: Context, rawNumber: String, label: String = "") {
        val norm = normalizeDigits(rawNumber)
        if (norm.length < 4) return
        removeFromBlocklist(context, norm)
        val current = loadSafelist(context).filterNot { it.normalizedDigits == norm }.toMutableList()
        current.add(0, CallerListEntry(norm, rawNumber.trim(), label.trim().ifBlank { "VIP Safe" }))
        prefs(context).edit().putString(KEY_SAFELIST, json.encodeToString(current)).apply()
    }

    fun removeFromSafelist(context: Context, normalizedOrRaw: String) {
        val norm = normalizeDigits(normalizedOrRaw)
        val updated = loadSafelist(context).filterNot { it.normalizedDigits == norm }
        prefs(context).edit().putString(KEY_SAFELIST, json.encodeToString(updated)).apply()
    }

    fun addToBlocklist(context: Context, rawNumber: String, label: String = "") {
        val norm = normalizeDigits(rawNumber)
        if (norm.length < 4) return
        removeFromSafelist(context, norm)
        val current = loadBlocklist(context).filterNot { it.normalizedDigits == norm }.toMutableList()
        current.add(0, CallerListEntry(norm, rawNumber.trim(), label.trim().ifBlank { "Reported Scam" }))
        prefs(context).edit().putString(KEY_BLOCKLIST, json.encodeToString(current)).apply()
    }

    fun removeFromBlocklist(context: Context, normalizedOrRaw: String) {
        val norm = normalizeDigits(normalizedOrRaw)
        val updated = loadBlocklist(context).filterNot { it.normalizedDigits == norm }
        prefs(context).edit().putString(KEY_BLOCKLIST, json.encodeToString(updated)).apply()
    }

    fun loadLogs(context: Context): List<CallerShieldLogEntry> {
        val raw = prefs(context).getString(KEY_LOGS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<CallerShieldLogEntry>>(raw) }.getOrDefault(emptyList())
    }

    fun appendLog(context: Context, entry: CallerShieldLogEntry) {
        val updated = (listOf(entry) + loadLogs(context)).take(MAX_LOGS)
        runCatching {
            prefs(context).edit().putString(KEY_LOGS, json.encodeToString(updated)).apply()
        }
    }

    fun clearLogs(context: Context) {
        prefs(context).edit().remove(KEY_LOGS).apply()
    }

    fun markNumberAsSafe(context: Context, rawNumber: String, label: String = "Verified Safe") {
        addToSafelist(context, rawNumber, label)
        val norm = normalizeDigits(rawNumber)
        val updated = loadLogs(context).map { log ->
            if (normalizeDigits(log.phoneNumber) == norm) {
                log.copy(riskLevel = CallerRiskLevel.SAFE, riskScore = 0, reason = "Marked Safe by user")
            } else log
        }
        prefs(context).edit().putString(KEY_LOGS, json.encodeToString(updated)).apply()
    }

    fun markNumberAsScam(context: Context, rawNumber: String, label: String = "Reported Scam") {
        addToBlocklist(context, rawNumber, label)
        val norm = normalizeDigits(rawNumber)
        val updated = loadLogs(context).map { log ->
            if (normalizeDigits(log.phoneNumber) == norm) {
                log.copy(riskLevel = CallerRiskLevel.HIGH_RISK_SCAM, riskScore = 98, reason = "Marked Scam by user")
            } else log
        }
        prefs(context).edit().putString(KEY_LOGS, json.encodeToString(updated)).apply()
    }
}

object CallerIdShieldEvaluator {

    private val HIGH_RISK_INTL_PREFIXES = listOf(
        "+92", "+234", "+880", "+84", "+254", "+375", "+381", "+216", "+212", "+251"
    )

    fun evaluateIncomingCall(
        context: Context,
        rawNumber: String,
        config: CallerShieldConfig,
        isGirlfriendModeActive: Boolean
    ): CallerEvaluationResult {
        val display = rawNumber.trim().ifBlank { "Private Number" }
        val digits = rawNumber.filter { it.isDigit() }
        val norm = CallerIdShieldStore.normalizeDigits(rawNumber)

        // Layer 1: Custom VIP Safelist
        val safeMatch = CallerIdShieldStore.loadSafelist(context)
            .firstOrNull { it.normalizedDigits == norm && norm.isNotEmpty() }
        if (safeMatch != null) {
            val name = safeMatch.label.ifBlank { display }
            val ann = buildAnnouncementText(name, display, CallerRiskLevel.SAFE, config, isGirlfriendModeActive)
            return CallerEvaluationResult(norm, display, name, CallerRiskLevel.SAFE, 0, "VIP Safelist contact", ann)
        }

        // Layer 2: Custom Scam Blocklist
        val blockMatch = CallerIdShieldStore.loadBlocklist(context)
            .firstOrNull { it.normalizedDigits == norm && norm.isNotEmpty() }
        if (blockMatch != null) {
            val name = blockMatch.label.ifBlank { "Blocked Scam Number" }
            val ann = buildAnnouncementText(name, display, CallerRiskLevel.HIGH_RISK_SCAM, config, isGirlfriendModeActive)
            return CallerEvaluationResult(norm, display, name, CallerRiskLevel.HIGH_RISK_SCAM, 98, "In your Scam Blocklist", ann)
        }

        // Layer 3: Android Contacts Lookup
        val contactName = lookupContactName(context, rawNumber)
        if (!contactName.isNullOrBlank()) {
            val ann = buildAnnouncementText(contactName, display, CallerRiskLevel.SAFE, config, isGirlfriendModeActive)
            return CallerEvaluationResult(norm, display, contactName, CallerRiskLevel.SAFE, 5, "Saved in your phone contacts", ann)
        }

        // Layer 4: Multi-Layer TRAI / Telemarketer / Fraud Heuristics
        val isPrivateOrShort = digits.length < 7
        val isRepeatedSpoof = digits.length >= 7 && digits.toSet().size <= 2
        val isHighRiskIntl = HIGH_RISK_INTL_PREFIXES.any { display.startsWith(it) }
        val isTraiTelemarketer = norm.startsWith("140") && norm.length == 10
        val isTraiServiceBank = norm.startsWith("160") && norm.length == 10

        val (callerName, level, score, reason) = when {
            isHighRiskIntl -> Quad(
                "High-Risk International Caller",
                CallerRiskLevel.HIGH_RISK_SCAM,
                88,
                "Unsaved high-risk international prefix"
            )
            isPrivateOrShort || isRepeatedSpoof -> Quad(
                "Suspicious / Hidden Caller",
                CallerRiskLevel.HIGH_RISK_SCAM,
                84,
                "Private, short, or spoofed caller ID pattern"
            )
            isTraiTelemarketer -> Quad(
                "Telemarketer / Promotional Call",
                CallerRiskLevel.SPAM_TELEMARKETER,
                74,
                "TRAI 140-series registered telemarketer"
            )
            isTraiServiceBank -> Quad(
                "Bank / Service Call (160 Series)",
                CallerRiskLevel.UNKNOWN,
                32,
                "TRAI 160-series transactional/service caller — verify before sharing info"
            )
            else -> Quad(
                "Unknown Caller",
                CallerRiskLevel.UNKNOWN,
                42,
                "Not saved in your contacts"
            )
        }

        val ann = buildAnnouncementText(callerName, display, level, config, isGirlfriendModeActive)
        return CallerEvaluationResult(norm, display, callerName, level, score, reason, ann)
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun lookupContactName(context: Context, phoneNumber: String): String? {
        if (phoneNumber.isBlank()) return null
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        return runCatching {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phoneNumber))
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.trim() else null
            }
        }.getOrNull()
    }

    fun buildAnnouncementText(
        callerName: String,
        displayNumber: String,
        riskLevel: CallerRiskLevel,
        config: CallerShieldConfig,
        isGirlfriendModeActive: Boolean
    ): String {
        val last4 = displayNumber.filter { it.isDigit() }.takeLast(4).toCharArray().joinToString(" ")
        val useGf = config.matchActivePersona && isGirlfriendModeActive
        val lang = config.announceLanguage

        if (useGf) {
            return when (riskLevel) {
                CallerRiskLevel.SAFE -> when (lang) {
                    "English" -> "Heyy, $callerName is calling you! Safe contact."
                    "Hindi" -> "सुनो ना! $callerName का कॉल आ रहा है, सेफ कॉन्टैक्ट है।"
                    else -> "Suno na! $callerName ka call aa raha hai, safe contact hai."
                }
                CallerRiskLevel.HIGH_RISK_SCAM -> when (lang) {
                    "English" -> "Oh no! Wait, this looks like a fraud or scam call! Don't pick up or share any OTP."
                    "Hindi" -> "अरे रुको! यह फ्रॉड या स्कैम कॉल लग रहा है, बिल्कुल मत उठाना!"
                    else -> "Arey ruko! Ye number fraud ya scam lag raha hai, mat uthana aur OTP mat dena!"
                }
                CallerRiskLevel.SPAM_TELEMARKETER -> when (lang) {
                    "English" -> "Hmm, it's just a spam telemarketer call, you can ignore it."
                    "Hindi" -> "हम्म... यह स्पैम या टेलीमार्केटर कॉल है, इग्नोर कर दो।"
                    else -> "Hmm... ye spam ya telemarketer call lag raha hai, ignore kar sakte ho."
                }
                CallerRiskLevel.UNKNOWN -> when (lang) {
                    "English" -> "Hey, an unknown number ending in $last4 is calling. Be careful."
                    "Hindi" -> "सुनो, किसी अनजान नंबर से कॉल आ रहा है, थोड़ा ध्यान से बात करना।"
                    else -> "Suno, kisi anjaan number se call aa raha hai, thoda dhyan se baat karna."
                }
            }
        }

        return when (riskLevel) {
            CallerRiskLevel.SAFE -> when (lang) {
                "English" -> "Incoming call from $callerName. Verified safe contact."
                "Hindi" -> "$callerName का कॉल आ रहा है। यह सेफ कॉन्टैक्ट है।"
                else -> "$callerName ka call aa raha hai. Ye safe contact hai."
            }
            CallerRiskLevel.HIGH_RISK_SCAM -> when (lang) {
                "English" -> "Alert! High risk fraud or scam call detected. Do not share OTP or bank details."
                "Hindi" -> "सावधान! यह हाई रिस्क फ्रॉड या स्कैम कॉल है। ओटीपी या बैंक डिटेल बिल्कुल न दें।"
                else -> "Alert! High risk fraud ya scam call hai. Savdhaan rahein, OTP ya bank details mat dena."
            }
            CallerRiskLevel.SPAM_TELEMARKETER -> when (lang) {
                "English" -> "Warning. Promotional spam or telemarketer call detected."
                "Hindi" -> "चेतावनी। यह स्पैम या टेलीमार्केटर कॉल है।"
                else -> "Warning. Ye spam ya telemarketer call hai."
            }
            CallerRiskLevel.UNKNOWN -> when (lang) {
                "English" -> "Incoming call from an unknown number ending in $last4. Not in your contacts."
                "Hindi" -> "अनजान नंबर से कॉल आ रहा है, जिसके आखिरी अंक $last4 हैं।"
                else -> "Anjaan number se call aa raha hai, last digits $last4. Contacts mein saved nahi hai."
            }
        }
    }
}

/**
 * Announces incoming caller screening alerts via the active Gemini Live voice session,
 * falling back cleanly to a high-priority Android notification when Live Voice is offline.
 * Zero Android local TextToSpeech usage.
 */
object CallerVoiceAnnouncer {
    private const val CHANNEL_ID = "venom_caller_id_channel"
    private val notifSeq = AtomicInteger(6100)

    @Volatile
    private var liveVoiceCallback: ((String) -> Boolean)? = null

    fun registerLiveVoiceCallback(callback: ((String) -> Boolean)?) {
        liveVoiceCallback = callback
    }

    fun clearLiveVoiceCallback() {
        liveVoiceCallback = null
    }

    fun announce(context: Context, text: String, config: CallerShieldConfig): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        val directive = "[CALLER ID ANNOUNCEMENT - ${config.announceLanguage}]: Speak aloud concisely: '$clean'"
        val spokenByLive = runCatching { liveVoiceCallback?.invoke(directive) == true }.getOrDefault(false)
        if (spokenByLive) return true
        postFallbackNotification(context.applicationContext, clean)
        return false
    }

    private fun postFallbackNotification(context: Context, text: String) {
        runCatching {
            val mgr = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Caller ID & Scam Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Incoming call screening alerts when Gemini Live voice is offline"
                }
                mgr.createNotificationChannel(ch)
            }
            val openIntent = PendingIntent.getActivity(
                context,
                notifSeq.get() and 0x7FFF,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_venom_notif)
                .setContentTitle("Caller ID & Scam Shield")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .build()
            mgr.notify(notifSeq.incrementAndGet(), notif)
        }
    }
}
