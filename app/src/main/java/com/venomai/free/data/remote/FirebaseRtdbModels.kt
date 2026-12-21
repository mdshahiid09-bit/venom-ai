package com.venomai.free.data.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class RtdbConnectionState {
    IDLE,
    SYNCING,
    ONLINE_SYNCED,
    OFFLINE_CACHED,
    ACCESS_DENIED,
    ERROR
}

@Serializable
data class RemoteAppConfig(
    val schemaVersion: Int = FirebaseRtdbPaths.SCHEMA_VERSION,
    val displayAppName: String = "",
    val displayDeveloperName: String = "",
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemotePlanCatalogItem(
    val id: String = "",
    val name: String = "",
    val priceDisplay: String = "",
    val priceInr: Double = 0.0,
    val priceUsd: Double = 0.0,
    val discountPercent: Int = 0,
    val usdToInrRate: Double = 85.0,
    val billingCycle: String = "",
    val available: Boolean = false,
    val benefits: List<String> = emptyList(),
    val dailyLimitNote: String = ""
) {
    fun safeDiscountPercent(): Int = discountPercent.coerceIn(0, 95)

    fun basePriceInr(): Double {
        if (priceInr > 0.0) return priceInr
        if (priceUsd > 0.0) return priceUsd * (if (usdToInrRate > 0.0) usdToInrRate else 85.0)
        return when (id.uppercase()) {
            "PRO" -> 99.0
            "MAX" -> 499.0
            else -> 0.0
        }
    }

    fun effectivePriceUsd(): Double {
        if (priceUsd <= 0.0) return 0.0
        val disc = safeDiscountPercent()
        return if (disc > 0) priceUsd * (100.0 - disc) / 100.0 else priceUsd
    }

    fun effectivePriceInr(liveRate: Double = usdToInrRate): Double {
        val base = if (priceInr > 0.0) {
            priceInr
        } else if (priceUsd > 0.0) {
            priceUsd * (if (liveRate > 0.0) liveRate else 85.0)
        } else {
            basePriceInr()
        }
        if (base <= 0.0) return 0.0
        val disc = safeDiscountPercent()
        return if (disc > 0) base * (100.0 - disc) / 100.0 else base
    }

    fun formatInrSummary(): String {
        val eff = kotlin.math.round(effectivePriceInr()).toInt()
        if (eff <= 0) return "₹0 (Free)"
        val disc = safeDiscountPercent()
        val base = kotlin.math.round(basePriceInr()).toInt()
        val cycle = billingCycle.ifBlank {
            when (id.uppercase()) {
                "PRO" -> "30 Days"
                "MAX" -> "365 Days"
                else -> "Plan"
            }
        }
        return if (disc > 0 && base > eff) "₹$eff / $cycle ($disc% OFF, MRP ₹$base)" else "₹$eff / $cycle"
    }
}

@Serializable
data class RemoteAnnouncement(
    val id: String = "",
    val title: String = "",
    val message: String = "",
    val active: Boolean = false,
    val actionUrl: String = "",
    val updatedAtMs: Long = 0L,
    val imageUrl: String = "",
    val type: String = "general",
    val priority: Int = 0,
    val actionLabel: String = "",
    val audience: String = "all",
    val startAt: Long = 0L,
    val endAt: Long = 0L,
    val dismissPolicy: String = "once",
    val reshowOnEveryOpen: Boolean = false,
    val reshowVersion: Int = 1
)

@Serializable
data class RemoteMaintenanceState(
    val enabled: Boolean = false,
    val title: String = "",
    val message: String = "",
    val scheduledWindow: String = "",
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteVersionPolicy(
    val minVersionCode: Int = 0,
    val minVersionName: String = "",
    val latestVersionName: String = "",
    val forceUpdate: Boolean = false,
    val releaseNotesUrl: String = ""
)

@Serializable
data class RemoteFeatureFlags(
    val girlfriendModeEnabled: Boolean = true,
    val voiceStudioEnabled: Boolean = true,
    val plansScreenEnabled: Boolean = true,
    val announcementsEnabled: Boolean = true
)

@Serializable
data class RemoteFreePlanPolicy(
    val dailyVoiceMinutes: Int = 60,
    val allowToolsOnFree: Boolean = false,
    val allowPremiumFeaturesOnFree: Boolean = false,
    val allowGirlfriendModeOnFree: Boolean = false,
    val freeGirlfriendDailyMinutes: Int = 15,
    val lockMessage: String = "Pehle license key activate karo — tools aur advanced features unlock karne ke liye Plans & License mein apni key daalein.",
    val activeQuotaEpoch: Long = 0L,
    val previousQuotaResetEpoch: Long = -1L,
    val quotaResetRevision: Long = 0L,
    val quotaActionType: String = "NONE",
    val previousDailyVoiceMinutes: Int = 0,
    val lastQuotaResetAtMs: Long = 0L
)

@Serializable
data class RemoteSupportLinks(
    val whatsappUrl: String = "",
    val telegramUrl: String = "",
    val salesBotUrl: String = "",
    val instagramUrl: String = "",
    val supportEmail: String = "",
    val supportNote: String = ""
) {
    fun effectiveSalesBotUrl(): String {
        val primary = salesBotUrl.trim()
        if (primary.isNotBlank()) return normalizeTelegramUrl(primary)
        val tg = telegramUrl.trim()
        if (tg.contains("bot", ignoreCase = true)) return normalizeTelegramUrl(tg)
        return DEFAULT_SALES_BOT_URL
    }

    fun buildSalesBotDeepLink(tier: String): String {
        val base = effectiveSalesBotUrl().trimEnd('/')
        val cleanTier = tier.trim().lowercase()
        val payload = when (cleanTier) {
            "pro", "max" -> "buy_$cleanTier"
            else -> ""
        }
        return if (payload.isBlank() || base.contains("?start=", ignoreCase = true)) {
            base
        } else {
            val sep = if (base.contains("?")) "&" else "?"
            "$base${sep}start=$payload"
        }
    }

    companion object {
        const val DEFAULT_SALES_BOT_URL = "https://t.me/venom_zbot"

        fun normalizeTelegramUrl(raw: String): String {
            val clean = raw.trim()
            if (clean.isBlank()) return DEFAULT_SALES_BOT_URL
            if (clean.startsWith("@")) return "https://t.me/${clean.removePrefix("@")}"
            if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
            return "https://$clean"
        }
    }
}

@Serializable
data class RemoteLicenseStatusSnapshot(
    val keyId: String = "",
    val plan: String = "FREE",
    val status: String = "UNKNOWN",
    val isEvaluation: Boolean = false,
    val evaluationType: String = "",
    val expiresAtMs: Long = 0L,
    val maxDevices: Int = 1,
    val boundDeviceId: String = "",
    val boundUid: String = "",
    val boundEmail: String = "",
    val entitlements: List<String> = emptyList(),
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteUserAccountRecord(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val planTier: String = "FREE",
    val planLabel: String = "Free",
    val licenseKeyId: String = "",
    val licenseStatus: String = "FREE",
    val expiresAtMs: Long = 0L,
    val geminiKeyConfigured: Boolean = false,
    val geminiKeyPreview: String = "",
    val encryptedGeminiApiKey: String = "",
    val boundDeviceId: String = "",
    val appVersion: String = "",
    val lastActiveAtMs: Long = 0L
)

@Serializable
data class RemoteWhatsAppAutomationConfig(
    val enabled: Boolean = false,
    val killSwitch: Boolean = false,
    val bridgeUrl: String = "",
    val bridgeAuthToken: String = "",
    val noticeMessage: String = "",
    val pairingEnabled: Boolean = true,
    val aiAutoReplyEnabled: Boolean = true,
    val smartRulesEnabled: Boolean = true,
    val contactMemoryEnabled: Boolean = true,
    val humanHandoverEnabled: Boolean = true,
    val schedulerEnabled: Boolean = true,
    val crmEnabled: Boolean = true,
    val liveVoiceSendEnabled: Boolean = true,
    val updatedAtMs: Long = 0L
) {
    fun hasValidBridgeCredentials(): Boolean =
        bridgeUrl.trim().startsWith("http") && bridgeAuthToken.trim().length >= 8
}

@Serializable
data class RemoteToolControl(
    val enabled: Boolean = true,
    val minTier: String = "FREE",
    val notice: String = ""
)

@Serializable
data class RemoteSectionControl(
    val enabled: Boolean = true,
    val minTier: String = "FREE",
    val notice: String = ""
)

@Serializable
data class RemoteSafeCoreMode(
    val enabled: Boolean = false,
    val reason: String = "",
    val allowedCoreTools: List<String> = emptyList(),
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteUrgentTicker(
    val enabled: Boolean = false,
    val text: String = "",
    val severity: String = "info",
    val audience: String = "all",
    val actionUrl: String = "",
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteUserGovernanceState(
    val uid: String = "",
    val banned: Boolean = false,
    val banReason: String = "",
    val supportUrl: String = "",
    val warningMessage: String = "",
    val warningId: String = "",
    val directPushTitle: String = "",
    val directPushMessage: String = "",
    val directPushId: String = "",
    val updatedAtMs: Long = 0L
) {
    fun activeNoticeSignature(): String {
        val hasPush = directPushMessage.isNotBlank()
        val hasWarn = warningMessage.isNotBlank()
        if (!hasPush && !hasWarn) return ""
        return if (hasPush) {
            "PUSH:${directPushId.ifBlank { directPushTitle }}:${directPushMessage.hashCode()}"
        } else {
            "WARN:${warningId.ifBlank { updatedAtMs.toString() }}:${warningMessage.hashCode()}"
        }
    }
}

@Serializable
data class RemoteVoiceGreetingsConfig(
    val enabled: Boolean = true,
    val updateAvailablePrompt: String = "",
    val noLicensePrompt: String = "",
    val planExpiredPrompt: String = "",
    val festivalPrompt: String = "",
    val globalSystemPromptAppend: String = "",
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteApiGovernanceConfig(
    val googleAiStudioUrl: String = "https://aistudio.google.com/apikey",
    val youtubeTutorialUrl: String = "",
    val allowedLiveModels: List<String> = emptyList(),
    val blockedModels: List<String> = emptyList(),
    val freeDailyImageQuota: Int = 3,
    val proDailyImageQuota: Int = 25,
    val maxDailyImageQuota: Int = 100,
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteRuntimePolicyConfig(
    val extraVisionBlockedPackages: List<String> = emptyList(),
    val extraVisionBlockedKeywords: List<String> = emptyList(),
    val wakeWordEnabledGlobally: Boolean = true,
    val screenVisionEnabledGlobally: Boolean = true,
    val thermalMildCelsius: Int = 40,
    val thermalAutoCoolCelsius: Int = 44,
    val orbIdleFpsCap: Int = 30,
    val orbActiveFpsCap: Int = 60,
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteFaqItem(
    val id: String = "",
    val question: String = "",
    val answer: String = "",
    val category: String = "General"
)

@Serializable
data class RemoteOnboardingFaqConfig(
    val welcomeHeadline: String = "",
    val welcomeSubheadline: String = "",
    val consentDisclosureText: String = "",
    val privacyPolicyUrl: String = "",
    val faqItems: List<RemoteFaqItem> = emptyList(),
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteDailyStreakConfig(
    val enabled: Boolean = false,
    val bonusMinutesPerDay: Int = 5,
    val maxStreakDays: Int = 7,
    val maxDailyBonusMinutes: Int = 30,
    val milestoneMessage: String = "",
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteReviewPromptConfig(
    val enabled: Boolean = false,
    val minSessionsBeforePrompt: Int = 3,
    val cooldownDays: Int = 14,
    val title: String = "",
    val message: String = "",
    val reviewUrl: String = "",
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteSponsorCardConfig(
    val enabled: Boolean = false,
    val badgeLabel: String = "Partner Spotlight",
    val title: String = "",
    val subtitle: String = "",
    val ctaLabel: String = "Learn More",
    val targetUrl: String = "",
    val audience: String = "all",
    val updatedAtMs: Long = 0L
) {
    fun signature(): String = "${title.hashCode()}:${targetUrl.hashCode()}:$updatedAtMs"
}

@Serializable
data class RemoteFestivalThemeConfig(
    val enabled: Boolean = false,
    val badgeText: String = "",
    val headline: String = "",
    val accentColorHex: String = "#F59E0B",
    val startAtMs: Long = 0L,
    val endAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

@Serializable
data class RemoteSupportTicketSubmission(
    val ticketId: String = "",
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val planTier: String = "FREE",
    val appVersion: String = "",
    val category: String = "General",
    val subject: String = "",
    val message: String = "",
    val status: String = "OPEN",
    val createdAtMs: Long = 0L
)

@Serializable
data class RtdbPublicSnapshot(
    val schemaVersion: Int = FirebaseRtdbPaths.SCHEMA_VERSION,
    val appConfig: RemoteAppConfig = RemoteAppConfig(),
    val plans: List<RemotePlanCatalogItem> = emptyList(),
    val announcements: List<RemoteAnnouncement> = emptyList(),
    val maintenance: RemoteMaintenanceState = RemoteMaintenanceState(),
    val versionPolicy: RemoteVersionPolicy = RemoteVersionPolicy(),
    val featureFlags: RemoteFeatureFlags = RemoteFeatureFlags(),
    val supportLinks: RemoteSupportLinks = RemoteSupportLinks(),
    val freePlanPolicy: RemoteFreePlanPolicy = RemoteFreePlanPolicy(),
    val whatsappAutomation: RemoteWhatsAppAutomationConfig = RemoteWhatsAppAutomationConfig(),
    val toolControls: Map<String, RemoteToolControl> = emptyMap(),
    val sectionControls: Map<String, RemoteSectionControl> = emptyMap(),
    val safeCoreMode: RemoteSafeCoreMode = RemoteSafeCoreMode(),
    val urgentTicker: RemoteUrgentTicker = RemoteUrgentTicker(),
    val voiceGreetings: RemoteVoiceGreetingsConfig = RemoteVoiceGreetingsConfig(),
    val apiGovernance: RemoteApiGovernanceConfig = RemoteApiGovernanceConfig(),
    val runtimePolicy: RemoteRuntimePolicyConfig = RemoteRuntimePolicyConfig(),
    val onboardingFaq: RemoteOnboardingFaqConfig = RemoteOnboardingFaqConfig(),
    val dailyStreak: RemoteDailyStreakConfig = RemoteDailyStreakConfig(),
    val reviewPrompt: RemoteReviewPromptConfig = RemoteReviewPromptConfig(),
    val sponsorCard: RemoteSponsorCardConfig = RemoteSponsorCardConfig(),
    val festivalTheme: RemoteFestivalThemeConfig = RemoteFestivalThemeConfig(),
    val companions: RemoteCompanionsConfig = RemoteCompanionsConfig(),
    val studios: RemoteStudiosConfig = RemoteStudiosConfig(),
    val automationMedia: RemoteAutomationMediaConfig = RemoteAutomationMediaConfig(),
    val monetization: RemoteMonetizationConfig = RemoteMonetizationConfig(),
    val syncedAtMs: Long = 0L
)

data class RtdbUiState(
    val connectionState: RtdbConnectionState = RtdbConnectionState.IDLE,
    val snapshot: RtdbPublicSnapshot = RtdbPublicSnapshot(),
    val isFromCache: Boolean = false,
    val lastError: String? = null
)

object RtdbPayloadMapper {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun encodeSnapshot(snapshot: RtdbPublicSnapshot): String = json.encodeToString(snapshot)

    fun decodeSnapshot(raw: String?): RtdbPublicSnapshot? {
        if (raw.isNullOrBlank()) return null
        return try {
            json.decodeFromString<RtdbPublicSnapshot>(raw)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses a raw RTDB `/public` map (from Firebase DataSnapshot.value) into a strongly-typed
     * [RtdbPublicSnapshot] without ever throwing on missing or malformed fields.
     */
    fun parsePublicRootMap(raw: Any?, syncedAtMs: Long = System.currentTimeMillis()): RtdbPublicSnapshot {
        val root = raw as? Map<*, *> ?: return RtdbPublicSnapshot(syncedAtMs = syncedAtMs)

        val appCfgMap = root["app_config"] as? Map<*, *>
        val appConfig = RemoteAppConfig(
            schemaVersion = asInt(appCfgMap?.get("schemaVersion"), FirebaseRtdbPaths.SCHEMA_VERSION),
            displayAppName = asString(appCfgMap?.get("displayAppName")),
            displayDeveloperName = asString(appCfgMap?.get("displayDeveloperName")),
            updatedAtMs = asLong(appCfgMap?.get("updatedAtMs"))
        )

        val plansMap = root["plans"] as? Map<*, *>
        val plans = plansMap?.entries
            ?.mapNotNull { (k, v) ->
                val item = v as? Map<*, *> ?: return@mapNotNull null
                val id = asString(item["id"]).ifBlank { k?.toString().orEmpty() }
                if (id.isBlank()) return@mapNotNull null
                RemotePlanCatalogItem(
                    id = id.uppercase(),
                    name = asString(item["name"]).ifBlank { id.uppercase() },
                    priceDisplay = asString(item["priceDisplay"]),
                    priceInr = asDouble(item["priceInr"]),
                    priceUsd = asDouble(item["priceUsd"]),
                    discountPercent = asInt(item["discountPercent"], 0).coerceIn(0, 95),
                    usdToInrRate = asDouble(item["usdToInrRate"], 85.0),
                    billingCycle = asString(item["billingCycle"]),
                    available = asBoolean(item["available"], false),
                    benefits = asStringList(item["benefits"]),
                    dailyLimitNote = asString(item["dailyLimitNote"])
                )
            }
            ?.sortedBy {
                when (it.id) {
                    "FREE" -> 0
                    "PRO" -> 1
                    "MAX" -> 2
                    else -> 3
                }
            }
            .orEmpty()

        val annRaw = root["announcements"]
        val announcements = when (annRaw) {
            is Map<*, *> -> annRaw.entries.mapNotNull { (k, v) ->
                parseAnnouncement(k?.toString().orEmpty(), v as? Map<*, *>)
            }
            is List<*> -> annRaw.mapIndexedNotNull { idx, v ->
                parseAnnouncement("ann_$idx", v as? Map<*, *>)
            }
            else -> emptyList()
        }.filter { it.active && (it.title.isNotBlank() || it.message.isNotBlank() || it.imageUrl.isNotBlank()) }

        val maintMap = root["maintenance"] as? Map<*, *>
        val maintenance = RemoteMaintenanceState(
            enabled = asBoolean(maintMap?.get("enabled"), false),
            title = asString(maintMap?.get("title")),
            message = asString(maintMap?.get("message")),
            scheduledWindow = asString(maintMap?.get("scheduledWindow")),
            updatedAtMs = asLong(maintMap?.get("updatedAtMs"))
        )

        val verMap = root["version_policy"] as? Map<*, *>
        val versionPolicy = RemoteVersionPolicy(
            minVersionCode = asInt(verMap?.get("minVersionCode"), 0),
            minVersionName = asString(verMap?.get("minVersionName")),
            latestVersionName = asString(verMap?.get("latestVersionName")),
            forceUpdate = asBoolean(verMap?.get("forceUpdate"), false),
            releaseNotesUrl = asString(verMap?.get("releaseNotesUrl"))
        )

        val flagsMap = root["feature_flags"] as? Map<*, *>
        val featureFlags = RemoteFeatureFlags(
            girlfriendModeEnabled = asBoolean(flagsMap?.get("girlfriendModeEnabled"), true),
            voiceStudioEnabled = asBoolean(flagsMap?.get("voiceStudioEnabled"), true),
            plansScreenEnabled = asBoolean(flagsMap?.get("plansScreenEnabled"), true),
            announcementsEnabled = asBoolean(flagsMap?.get("announcementsEnabled"), true)
        )

        val freePolicyMap = root["free_plan_policy"] as? Map<*, *>
        val freePlanPolicy = RemoteFreePlanPolicy(
            dailyVoiceMinutes = asInt(freePolicyMap?.get("dailyVoiceMinutes"), 60).coerceIn(1, 1440),
            allowToolsOnFree = asBoolean(freePolicyMap?.get("allowToolsOnFree"), false),
            allowPremiumFeaturesOnFree = asBoolean(freePolicyMap?.get("allowPremiumFeaturesOnFree"), false),
            allowGirlfriendModeOnFree = asBoolean(freePolicyMap?.get("allowGirlfriendModeOnFree"), false),
            freeGirlfriendDailyMinutes = asInt(freePolicyMap?.get("freeGirlfriendDailyMinutes"), 15).coerceIn(1, 1440),
            lockMessage = asString(freePolicyMap?.get("lockMessage")).ifBlank {
                "Pehle license key activate karo — tools aur advanced features unlock karne ke liye Plans & License mein apni key daalein."
            },
            activeQuotaEpoch = asLong(freePolicyMap?.get("activeQuotaEpoch"), 0L).coerceAtLeast(0L),
            previousQuotaResetEpoch = asLong(freePolicyMap?.get("previousQuotaResetEpoch"), -1L),
            quotaResetRevision = asLong(freePolicyMap?.get("quotaResetRevision"), 0L).coerceAtLeast(0L),
            quotaActionType = asString(freePolicyMap?.get("quotaActionType")).uppercase().let {
                if (it == "RESET" || it == "REWIND") it else "NONE"
            },
            previousDailyVoiceMinutes = asInt(freePolicyMap?.get("previousDailyVoiceMinutes"), 0).coerceIn(0, 1440),
            lastQuotaResetAtMs = asLong(freePolicyMap?.get("lastQuotaResetAtMs"), 0L).coerceAtLeast(0L)
        )

        val supMap = root["support"] as? Map<*, *>
        val supportLinks = RemoteSupportLinks(
            whatsappUrl = asString(supMap?.get("whatsappUrl")),
            telegramUrl = asString(supMap?.get("telegramUrl")),
            salesBotUrl = asString(supMap?.get("salesBotUrl")).ifBlank {
                asString(supMap?.get("telegramBotUrl"))
            },
            instagramUrl = asString(supMap?.get("instagramUrl")),
            supportEmail = asString(supMap?.get("supportEmail")),
            supportNote = asString(supMap?.get("supportNote"))
        )

        val waMap = root["whatsapp_automation"] as? Map<*, *>
        val whatsappAutomation = RemoteWhatsAppAutomationConfig(
            enabled = asBoolean(waMap?.get("enabled"), false),
            killSwitch = asBoolean(waMap?.get("killSwitch"), false),
            bridgeUrl = asString(waMap?.get("bridgeUrl")).trim().trimEnd('/'),
            bridgeAuthToken = asString(waMap?.get("bridgeAuthToken")).trim(),
            noticeMessage = asString(waMap?.get("noticeMessage")),
            pairingEnabled = asBoolean(waMap?.get("pairingEnabled"), true),
            aiAutoReplyEnabled = asBoolean(waMap?.get("aiAutoReplyEnabled"), true),
            smartRulesEnabled = asBoolean(waMap?.get("smartRulesEnabled"), true),
            contactMemoryEnabled = asBoolean(waMap?.get("contactMemoryEnabled"), true),
            humanHandoverEnabled = asBoolean(waMap?.get("humanHandoverEnabled"), true),
            schedulerEnabled = asBoolean(waMap?.get("schedulerEnabled"), true),
            crmEnabled = asBoolean(waMap?.get("crmEnabled"), true),
            liveVoiceSendEnabled = asBoolean(waMap?.get("liveVoiceSendEnabled"), true),
            updatedAtMs = asLong(waMap?.get("updatedAtMs"))
        )

        val toolControlsMap = (root["tool_controls"] as? Map<*, *>)
            ?.entries
            ?.mapNotNull { (k, v) ->
                val key = k?.toString()?.trim().orEmpty()
                if (key.isBlank()) return@mapNotNull null
                when (v) {
                    is Boolean -> key to RemoteToolControl(enabled = v)
                    is Map<*, *> -> key to RemoteToolControl(
                        enabled = asBoolean(v["enabled"], true),
                        minTier = asString(v["minTier"]).ifBlank { "FREE" }.uppercase(),
                        notice = asString(v["notice"])
                    )
                    else -> null
                }
            }
            ?.toMap()
            .orEmpty()

        val sectionControlsMap = (root["section_controls"] as? Map<*, *>)
            ?.entries
            ?.mapNotNull { (k, v) ->
                val key = k?.toString()?.trim().orEmpty()
                if (key.isBlank()) return@mapNotNull null
                when (v) {
                    is Boolean -> key to RemoteSectionControl(enabled = v)
                    is Map<*, *> -> key to RemoteSectionControl(
                        enabled = asBoolean(v["enabled"], true),
                        minTier = asString(v["minTier"]).ifBlank { "FREE" }.uppercase(),
                        notice = asString(v["notice"])
                    )
                    else -> null
                }
            }
            ?.toMap()
            .orEmpty()

        val safeCoreMap = root["safe_core_mode"] as? Map<*, *>
        val safeCoreMode = RemoteSafeCoreMode(
            enabled = asBoolean(safeCoreMap?.get("enabled"), false),
            reason = asString(safeCoreMap?.get("reason")),
            allowedCoreTools = asStringList(safeCoreMap?.get("allowedCoreTools")),
            updatedAtMs = asLong(safeCoreMap?.get("updatedAtMs"))
        )

        val tickerMap = root["urgent_ticker"] as? Map<*, *>
        val urgentTicker = RemoteUrgentTicker(
            enabled = asBoolean(tickerMap?.get("enabled"), false),
            text = asString(tickerMap?.get("text")).ifBlank { asString(tickerMap?.get("message")) },
            severity = asString(tickerMap?.get("severity")).ifBlank { "info" }.lowercase(),
            audience = asString(tickerMap?.get("audience")).ifBlank { "all" }.lowercase(),
            actionUrl = asString(tickerMap?.get("actionUrl")),
            updatedAtMs = asLong(tickerMap?.get("updatedAtMs"))
        )

        val vgMap = root["voice_greetings"] as? Map<*, *>
        val voiceGreetings = RemoteVoiceGreetingsConfig(
            enabled = asBoolean(vgMap?.get("enabled"), true),
            updateAvailablePrompt = asString(vgMap?.get("updateAvailablePrompt")),
            noLicensePrompt = asString(vgMap?.get("noLicensePrompt")),
            planExpiredPrompt = asString(vgMap?.get("planExpiredPrompt")),
            festivalPrompt = asString(vgMap?.get("festivalPrompt")),
            globalSystemPromptAppend = asString(vgMap?.get("globalSystemPromptAppend")),
            updatedAtMs = asLong(vgMap?.get("updatedAtMs"))
        )

        val apiGovMap = root["api_governance"] as? Map<*, *>
        val apiGovernance = RemoteApiGovernanceConfig(
            googleAiStudioUrl = asString(apiGovMap?.get("googleAiStudioUrl")).ifBlank { "https://aistudio.google.com/apikey" },
            youtubeTutorialUrl = asString(apiGovMap?.get("youtubeTutorialUrl")),
            allowedLiveModels = asStringList(apiGovMap?.get("allowedLiveModels")),
            blockedModels = asStringList(apiGovMap?.get("blockedModels")),
            freeDailyImageQuota = asInt(apiGovMap?.get("freeDailyImageQuota"), 3).coerceIn(0, 500),
            proDailyImageQuota = asInt(apiGovMap?.get("proDailyImageQuota"), 25).coerceIn(0, 1000),
            maxDailyImageQuota = asInt(apiGovMap?.get("maxDailyImageQuota"), 100).coerceIn(0, 5000),
            updatedAtMs = asLong(apiGovMap?.get("updatedAtMs"))
        )

        val rpMap = root["runtime_policy"] as? Map<*, *>
        val runtimePolicy = RemoteRuntimePolicyConfig(
            extraVisionBlockedPackages = asStringList(rpMap?.get("extraVisionBlockedPackages")),
            extraVisionBlockedKeywords = asStringList(rpMap?.get("extraVisionBlockedKeywords")),
            wakeWordEnabledGlobally = asBoolean(rpMap?.get("wakeWordEnabledGlobally"), true),
            screenVisionEnabledGlobally = asBoolean(rpMap?.get("screenVisionEnabledGlobally"), true),
            thermalMildCelsius = asInt(rpMap?.get("thermalMildCelsius"), 40).coerceIn(34, 50),
            thermalAutoCoolCelsius = asInt(rpMap?.get("thermalAutoCoolCelsius"), 44).coerceIn(36, 55),
            orbIdleFpsCap = asInt(rpMap?.get("orbIdleFpsCap"), 30).coerceIn(10, 60),
            orbActiveFpsCap = asInt(rpMap?.get("orbActiveFpsCap"), 60).coerceIn(20, 120),
            updatedAtMs = asLong(rpMap?.get("updatedAtMs"))
        )

        val onbMap = root["onboarding_faq"] as? Map<*, *>
        val rawFaq = onbMap?.get("faqItems")
        val faqItems = when (rawFaq) {
            is List<*> -> rawFaq.mapIndexedNotNull { idx, item ->
                val fm = item as? Map<*, *> ?: return@mapIndexedNotNull null
                val q = asString(fm["question"])
                val a = asString(fm["answer"])
                if (q.isBlank() || a.isBlank()) return@mapIndexedNotNull null
                RemoteFaqItem(
                    id = asString(fm["id"]).ifBlank { "faq_$idx" },
                    question = q,
                    answer = a,
                    category = asString(fm["category"]).ifBlank { "General" }
                )
            }
            is Map<*, *> -> rawFaq.entries.mapNotNull { (k, item) ->
                val fm = item as? Map<*, *> ?: return@mapNotNull null
                val q = asString(fm["question"])
                val a = asString(fm["answer"])
                if (q.isBlank() || a.isBlank()) return@mapNotNull null
                RemoteFaqItem(
                    id = asString(fm["id"]).ifBlank { k?.toString().orEmpty() },
                    question = q,
                    answer = a,
                    category = asString(fm["category"]).ifBlank { "General" }
                )
            }
            else -> emptyList()
        }
        val onboardingFaq = RemoteOnboardingFaqConfig(
            welcomeHeadline = asString(onbMap?.get("welcomeHeadline")),
            welcomeSubheadline = asString(onbMap?.get("welcomeSubheadline")),
            consentDisclosureText = asString(onbMap?.get("consentDisclosureText")),
            privacyPolicyUrl = asString(onbMap?.get("privacyPolicyUrl")),
            faqItems = faqItems,
            updatedAtMs = asLong(onbMap?.get("updatedAtMs"))
        )

        val streakMap = root["daily_streak"] as? Map<*, *>
        val dailyStreak = RemoteDailyStreakConfig(
            enabled = asBoolean(streakMap?.get("enabled"), false),
            bonusMinutesPerDay = asInt(streakMap?.get("bonusMinutesPerDay"), 5).coerceIn(0, 120),
            maxStreakDays = asInt(streakMap?.get("maxStreakDays"), 7).coerceIn(1, 365),
            maxDailyBonusMinutes = asInt(streakMap?.get("maxDailyBonusMinutes"), 30).coerceIn(0, 300),
            milestoneMessage = asString(streakMap?.get("milestoneMessage")),
            updatedAtMs = asLong(streakMap?.get("updatedAtMs"))
        )

        val revMap = root["review_prompt"] as? Map<*, *>
        val reviewPrompt = RemoteReviewPromptConfig(
            enabled = asBoolean(revMap?.get("enabled"), false),
            minSessionsBeforePrompt = asInt(revMap?.get("minSessionsBeforePrompt"), 3).coerceIn(1, 100),
            cooldownDays = asInt(revMap?.get("cooldownDays"), 14).coerceIn(1, 365),
            title = asString(revMap?.get("title")),
            message = asString(revMap?.get("message")),
            reviewUrl = asString(revMap?.get("reviewUrl")),
            updatedAtMs = asLong(revMap?.get("updatedAtMs"))
        )

        val sponMap = root["sponsor_card"] as? Map<*, *>
        val sponsorCard = RemoteSponsorCardConfig(
            enabled = asBoolean(sponMap?.get("enabled"), false),
            badgeLabel = asString(sponMap?.get("badgeLabel")).ifBlank { "Partner Spotlight" },
            title = asString(sponMap?.get("title")),
            subtitle = asString(sponMap?.get("subtitle")),
            ctaLabel = asString(sponMap?.get("ctaLabel")).ifBlank { "Learn More" },
            targetUrl = asString(sponMap?.get("targetUrl")),
            audience = asString(sponMap?.get("audience")).ifBlank { "all" }.lowercase(),
            updatedAtMs = asLong(sponMap?.get("updatedAtMs"))
        )

        val festMap = root["festival_theme"] as? Map<*, *>
        val festivalTheme = RemoteFestivalThemeConfig(
            enabled = asBoolean(festMap?.get("enabled"), false),
            badgeText = asString(festMap?.get("badgeText")),
            headline = asString(festMap?.get("headline")),
            accentColorHex = asString(festMap?.get("accentColorHex")).ifBlank { "#F59E0B" },
            startAtMs = asLong(festMap?.get("startAtMs")),
            endAtMs = asLong(festMap?.get("endAtMs")),
            updatedAtMs = asLong(festMap?.get("updatedAtMs"))
        )

        return RtdbPublicSnapshot(
            schemaVersion = appConfig.schemaVersion,
            appConfig = appConfig,
            plans = plans,
            announcements = announcements,
            maintenance = maintenance,
            versionPolicy = versionPolicy,
            featureFlags = featureFlags,
            supportLinks = supportLinks,
            freePlanPolicy = freePlanPolicy,
            whatsappAutomation = whatsappAutomation,
            toolControls = toolControlsMap,
            sectionControls = sectionControlsMap,
            safeCoreMode = safeCoreMode,
            urgentTicker = urgentTicker,
            voiceGreetings = voiceGreetings,
            apiGovernance = apiGovernance,
            runtimePolicy = runtimePolicy,
            onboardingFaq = onboardingFaq,
            dailyStreak = dailyStreak,
            reviewPrompt = reviewPrompt,
            sponsorCard = sponsorCard,
            festivalTheme = festivalTheme,
            companions = RemoteCompanionsConfig(
                girlfriendGlobalEnabled = asBoolean((root["companions"] as? Map<*, *>)?.get("girlfriendGlobalEnabled"), featureFlags.girlfriendModeEnabled),
                girlfriendAllowedVoices = asStringList((root["companions"] as? Map<*, *>)?.get("girlfriendAllowedVoices")),
                girlfriendSystemPrompt = asString((root["companions"] as? Map<*, *>)?.get("girlfriendSystemPrompt")),
                venomMoodEnabled = asBoolean((root["companions"] as? Map<*, *>)?.get("venomMoodEnabled"), true),
                venomGlobalRulesText = asString((root["companions"] as? Map<*, *>)?.get("venomGlobalRulesText")),
                telegramBotEnabled = asBoolean((root["companions"] as? Map<*, *>)?.get("telegramBotEnabled"), true),
                updatedAtMs = asLong((root["companions"] as? Map<*, *>)?.get("updatedAtMs"))
            ),
            studios = RemoteStudiosConfig(
                unlockedFreeOrbs = asStringList((root["studios"] as? Map<*, *>)?.get("unlockedFreeOrbs")),
                paidOrbLockEnforced = asBoolean((root["studios"] as? Map<*, *>)?.get("paidOrbLockEnforced"), true),
                uiDesignStudioEnabled = asBoolean((root["studios"] as? Map<*, *>)?.get("uiDesignStudioEnabled"), true),
                fourSideNeonGlowMinTier = asString((root["studios"] as? Map<*, *>)?.get("fourSideNeonGlowMinTier")).ifBlank { "FREE" },
                identityLanguageLock = asBoolean((root["studios"] as? Map<*, *>)?.get("identityLanguageLock"), false),
                customInstructionsMinTier = asString((root["studios"] as? Map<*, *>)?.get("customInstructionsMinTier")).ifBlank { "FREE" },
                imageGenFreeDaily = asInt((root["studios"] as? Map<*, *>)?.get("imageGenFreeDaily"), 5),
                imageGenProDaily = asInt((root["studios"] as? Map<*, *>)?.get("imageGenProDaily"), 50),
                imageGenMaxDaily = asInt((root["studios"] as? Map<*, *>)?.get("imageGenMaxDaily"), 200),
                updatedAtMs = asLong((root["studios"] as? Map<*, *>)?.get("updatedAtMs"))
            ),
            automationMedia = RemoteAutomationMediaConfig(
                eventTriggersEnabled = asBoolean((root["automation_media"] as? Map<*, *>)?.get("eventTriggersEnabled"), true),
                maxTriggersPerUser = asInt((root["automation_media"] as? Map<*, *>)?.get("maxTriggersPerUser"), 10),
                taskAgentEnabled = asBoolean((root["automation_media"] as? Map<*, *>)?.get("taskAgentEnabled"), true),
                maxTaskSteps = asInt((root["automation_media"] as? Map<*, *>)?.get("maxTaskSteps"), 12),
                productivityMonitorEnabled = asBoolean((root["automation_media"] as? Map<*, *>)?.get("productivityMonitorEnabled"), true),
                appInstallMonitorEnabled = asBoolean((root["automation_media"] as? Map<*, *>)?.get("appInstallMonitorEnabled"), true),
                commsSocialStudioEnabled = asBoolean((root["automation_media"] as? Map<*, *>)?.get("commsSocialStudioEnabled"), true),
                musicYoutubeControlsEnabled = asBoolean((root["automation_media"] as? Map<*, *>)?.get("musicYoutubeControlsEnabled"), true),
                favoriteContactsEnabled = asBoolean((root["automation_media"] as? Map<*, *>)?.get("favoriteContactsEnabled"), true),
                maxFavoriteContactsFree = asInt((root["automation_media"] as? Map<*, *>)?.get("maxFavoriteContactsFree"), 5),
                maxFavoriteContactsPaid = asInt((root["automation_media"] as? Map<*, *>)?.get("maxFavoriteContactsPaid"), 50),
                updatedAtMs = asLong((root["automation_media"] as? Map<*, *>)?.get("updatedAtMs"))
            ),
            monetization = RemoteMonetizationConfig(
                flashSaleEnabled = asBoolean((root["monetization"] as? Map<*, *>)?.get("flashSaleEnabled"), false),
                flashSaleDiscountPercent = asInt((root["monetization"] as? Map<*, *>)?.get("flashSaleDiscountPercent"), 0),
                flashSaleEndsAtMs = asLong((root["monetization"] as? Map<*, *>)?.get("flashSaleEndsAtMs")),
                flashSaleLabel = asString((root["monetization"] as? Map<*, *>)?.get("flashSaleLabel")),
                referralEnabled = asBoolean((root["monetization"] as? Map<*, *>)?.get("referralEnabled"), false),
                referralBonusDays = asInt((root["monetization"] as? Map<*, *>)?.get("referralBonusDays"), 0),
                referralDiscountPercent = asInt((root["monetization"] as? Map<*, *>)?.get("referralDiscountPercent"), 0),
                updatedAtMs = asLong((root["monetization"] as? Map<*, *>)?.get("updatedAtMs"))
            ),
            syncedAtMs = syncedAtMs
        )
    }

    fun parseUserGovernanceMap(uid: String, raw: Any?): RemoteUserGovernanceState {
        val m = raw as? Map<*, *> ?: return RemoteUserGovernanceState(uid = uid)
        val nestedPush = m["directPush"] as? Map<*, *>
        val warningMsg = asString(m["warningMessage"]).ifBlank { asString(m["warningNotice"]) }
        val warningUpdatedAt = asLong(m["updatedAtMs"])
        val resolvedWarningId = asString(m["warningId"]).ifBlank {
            if (warningMsg.isNotBlank()) "warn_${warningMsg.hashCode()}" else ""
        }
        val pushTitle = asString(m["directPushTitle"]).ifBlank { asString(nestedPush?.get("title")) }
        val pushMessage = asString(m["directPushMessage"]).ifBlank { asString(nestedPush?.get("message")) }
        val pushId = asString(m["directPushId"]).ifBlank { asString(nestedPush?.get("id")) }
        return RemoteUserGovernanceState(
            uid = asString(m["uid"]).ifBlank { uid },
            banned = asBoolean(m["banned"], false),
            banReason = asString(m["banReason"]),
            supportUrl = asString(m["supportUrl"]).ifBlank { asString(m["banSupportUrl"]) },
            warningMessage = warningMsg,
            warningId = resolvedWarningId,
            directPushTitle = pushTitle,
            directPushMessage = pushMessage,
            directPushId = pushId,
            updatedAtMs = if (warningUpdatedAt > 0L) warningUpdatedAt else asLong(nestedPush?.get("sentAtMs"))
        )
    }

    fun parseLicenseStatusMap(keyId: String, raw: Any?): RemoteLicenseStatusSnapshot? {
        val m = raw as? Map<*, *> ?: return null
        return RemoteLicenseStatusSnapshot(
            keyId = asString(m["keyId"]).ifBlank { keyId },
            plan = asString(m["plan"]).ifBlank { "FREE" }.uppercase(),
            status = asString(m["status"]).ifBlank { "UNKNOWN" }.uppercase(),
            isEvaluation = asBoolean(m["isEvaluation"], false),
            evaluationType = asString(m["evaluationType"]),
            expiresAtMs = asLong(m["expiresAtMs"]),
            maxDevices = asInt(m["maxDevices"], 1).coerceAtLeast(1),
            boundDeviceId = asString(m["boundDeviceId"]),
            boundUid = asString(m["boundUid"]),
            boundEmail = asString(m["boundEmail"]),
            entitlements = asStringList(m["entitlements"]),
            updatedAtMs = asLong(m["updatedAtMs"])
        )
    }

    private fun parseAnnouncement(fallbackId: String, map: Map<*, *>?): RemoteAnnouncement? {
        if (map == null) return null
        return RemoteAnnouncement(
            id = asString(map["id"]).ifBlank { fallbackId },
            title = asString(map["title"]),
            message = asString(map["message"]),
            active = asBoolean(map["active"], false),
            actionUrl = asString(map["actionUrl"]),
            updatedAtMs = asLong(map["updatedAtMs"]),
            imageUrl = asString(map["imageUrl"])
                .ifBlank { asString(map["image"]) }
                .ifBlank { asString(map["posterUrl"]) }
                .ifBlank { asString(map["bannerUrl"]) }
                .ifBlank { asString(map["imageBase64"]) }
                .ifBlank { asString(map["mediaUrl"]) },
            type = asString(map["type"]).ifBlank { "general" },
            priority = asInt(map["priority"], 0),
            actionLabel = asString(map["actionLabel"]),
            audience = asString(map["audience"]).ifBlank { "all" },
            startAt = asLong(map["startAt"]),
            endAt = asLong(map["endAt"]),
            dismissPolicy = asString(map["dismissPolicy"]).ifBlank { "once" },
            reshowOnEveryOpen = asBoolean(map["reshowOnEveryOpen"], false),
            reshowVersion = asInt(map["reshowVersion"], 1).coerceAtLeast(1)
        )
    }

    private fun asString(v: Any?): String = (v as? String)?.trim().orEmpty()

    private fun asBoolean(v: Any?, default: Boolean): Boolean = when (v) {
        is Boolean -> v
        is String -> v.equals("true", ignoreCase = true)
        else -> default
    }

    private fun asInt(v: Any?, default: Int): Int = when (v) {
        is Number -> v.toInt()
        is String -> v.trim().toIntOrNull() ?: default
        else -> default
    }

    private fun asDouble(v: Any?, default: Double = 0.0): Double = when (v) {
        is Number -> v.toDouble()
        is String -> v.trim().toDoubleOrNull() ?: default
        else -> default
    }

    private fun asLong(v: Any?, default: Long = 0L): Long = when (v) {
        is Number -> v.toLong()
        is String -> v.trim().toLongOrNull() ?: default
        else -> default
    }

    private fun asStringList(v: Any?): List<String> = when (v) {
        is List<*> -> v.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
        is Map<*, *> -> v.values.mapNotNull { (it as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }
        else -> emptyList()
    }
}
