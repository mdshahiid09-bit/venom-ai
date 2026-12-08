package com.venomai.free.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseRtdbIntegrationTest {

    @Test
    fun rtdbPathsAndLicenseSanitizationAreStrictlyScoped() {
        assertEquals(
            "https://venom-ai-pro-default-rtdb.asia-southeast1.firebasedatabase.app",
            FirebaseRtdbPaths.RTDB_URL
        )
        assertEquals("public/plans", FirebaseRtdbPaths.PUBLIC_PLANS)
        assertEquals("public/maintenance", FirebaseRtdbPaths.PUBLIC_MAINTENANCE)
        assertEquals(
            "licenses_public_status/VENOM_PRO_123admin",
            FirebaseRtdbPaths.licenseStatusPath("VENOM_PRO_123../admin")
        )
    }

    @Test
    fun publicSnapshotParsesPlansAnnouncementsMaintenanceAndFlags() {
        val rawMap = mapOf(
            "app_config" to mapOf(
                "schemaVersion" to 1,
                "displayAppName" to "Venom AI",
                "displayDeveloperName" to "Shahid",
                "updatedAtMs" to 1700000000000L
            ),
            "plans" to mapOf(
                "max" to mapOf("id" to "MAX", "name" to "Max", "priceDisplay" to "₹499/mo", "available" to true, "benefits" to listOf("Priority features")),
                "free" to mapOf("id" to "FREE", "name" to "Free", "priceDisplay" to "₹0", "available" to true, "benefits" to listOf("No login required")),
                "pro" to mapOf("id" to "PRO", "name" to "Pro", "priceDisplay" to "₹199/mo", "available" to true, "benefits" to listOf("Extended usage"))
            ),
            "announcements" to mapOf(
                "a1" to mapOf("title" to "Welcome", "message" to "Venom AI RTDB live", "active" to true),
                "a2" to mapOf("title" to "Draft", "message" to "Hidden", "active" to false)
            ),
            "maintenance" to mapOf("enabled" to true, "title" to "Scheduled", "message" to "Back in 10 min"),
            "version_policy" to mapOf("minVersionCode" to 56, "minVersionName" to "1.0.55", "forceUpdate" to false),
            "feature_flags" to mapOf("girlfriendModeEnabled" to true, "plansScreenEnabled" to true),
            "support" to mapOf("whatsappUrl" to "https://wa.me/910000000000", "telegramUrl" to "https://t.me/venomai")
        )

        val snapshot = RtdbPayloadMapper.parsePublicRootMap(rawMap, syncedAtMs = 123456L)
        assertEquals(1, snapshot.schemaVersion)
        assertEquals(listOf("FREE", "PRO", "MAX"), snapshot.plans.map { it.id })
        assertEquals(1, snapshot.announcements.size)
        assertEquals("Welcome", snapshot.announcements.first().title)
        assertTrue(snapshot.maintenance.enabled)
        assertEquals(56, snapshot.versionPolicy.minVersionCode)
        assertEquals("https://t.me/venomai", snapshot.supportLinks.telegramUrl)
        assertEquals(123456L, snapshot.syncedAtMs)
    }

    @Test
    fun malformedOrNullPublicPayloadFallsBackSafelyWithoutCrashing() {
        val fromNull = RtdbPayloadMapper.parsePublicRootMap(null, syncedAtMs = 500L)
        assertTrue(fromNull.plans.isEmpty())
        assertFalse(fromNull.maintenance.enabled)
        assertEquals(500L, fromNull.syncedAtMs)

        val fromMalformed = RtdbPayloadMapper.parsePublicRootMap("not-a-map", syncedAtMs = 600L)
        assertTrue(fromMalformed.plans.isEmpty())
        assertTrue(fromMalformed.announcements.isEmpty())
    }

    @Test
    fun snapshotRoundTripJsonCacheSerializationWorks() {
        val original = RtdbPublicSnapshot(
            schemaVersion = 1,
            plans = listOf(RemotePlanCatalogItem(id = "FREE", name = "Free", priceDisplay = "₹0", available = true)),
            maintenance = RemoteMaintenanceState(enabled = false, message = "All systems normal"),
            syncedAtMs = 99999L
        )
        val encoded = RtdbPayloadMapper.encodeSnapshot(original)
        val decoded = RtdbPayloadMapper.decodeSnapshot(encoded)
        assertNotNull(decoded)
        assertEquals(original, decoded)
        assertNull(RtdbPayloadMapper.decodeSnapshot("{invalid json"))
    }

    @Test
    fun licenseStatusSnapshotParsesValidAndNullValues() {
        val parsed = RtdbPayloadMapper.parseLicenseStatusMap(
            "KEY_01",
            mapOf(
                "plan" to "pro",
                "status" to "active",
                "isEvaluation" to true,
                "evaluationType" to "RESTRICTED_TRIAL",
                "expiresAtMs" to 1900000000000L,
                "maxDevices" to 1,
                "entitlements" to listOf("pro_voice", "priority_brain")
            )
        )
        assertNotNull(parsed)
        assertEquals("PRO", parsed!!.plan)
        assertEquals("ACTIVE", parsed.status)
        assertTrue(parsed.isEvaluation)
        assertEquals(2, parsed.entitlements.size)

        assertNull(RtdbPayloadMapper.parseLicenseStatusMap("KEY_02", null))
    }

    @Test
    fun sparkRefreshLimiterPreventsExcessivePollingWithinCooldown() {
        val limiter = SparkRefreshLimiter(minIntervalMs = 60_000L)
        assertTrue(limiter.allowRequest(100_000L))
        assertFalse(limiter.allowRequest(110_000L))
        assertFalse(limiter.allowRequest(159_999L))
        assertTrue(limiter.allowRequest(160_000L))
        limiter.reset()
        assertTrue(limiter.allowRequest(160_001L))
    }

    @Test
    fun analyticsAllowlistAndSensitiveKeyBlocklistProtectUserPrivacy() {
        assertEquals("venom_app_started", VenomAnalytics.sanitizeEventName("venom_app_started"))
        assertNull(VenomAnalytics.sanitizeEventName("private_chat_message"))
        assertTrue(VenomAnalytics.isDisallowedKey("api_key"))
        assertTrue(VenomAnalytics.isDisallowedKey("user_transcript"))
        assertTrue(VenomAnalytics.isDisallowedKey("license_key"))
        assertFalse(VenomAnalytics.isDisallowedKey("mode"))
    }

    @Test
    fun rtdbUiStateDefaultsToIdleWithEmptyFallback() {
        val state = RtdbUiState()
        assertEquals(RtdbConnectionState.IDLE, state.connectionState)
        assertFalse(state.isFromCache)
        assertNull(state.lastError)
        assertTrue(state.snapshot.plans.isEmpty())
    }

    @Test
    fun accessDeniedAndOfflineStatesAreDistinct() {
        val offline = RtdbUiState(connectionState = RtdbConnectionState.OFFLINE_CACHED, isFromCache = true)
        val denied = RtdbUiState(connectionState = RtdbConnectionState.ACCESS_DENIED, lastError = "Denied")
        assertTrue(offline.isFromCache)
        assertEquals(RtdbConnectionState.ACCESS_DENIED, denied.connectionState)
        assertNotNull(denied.lastError)
    }

    @Test
    fun maintenanceStateDefaultsSafeWhenUnpublished() {
        val snap = RtdbPayloadMapper.parsePublicRootMap(mapOf("maintenance" to emptyMap<String, Any>()))
        assertFalse(snap.maintenance.enabled)
        assertEquals("", snap.maintenance.message)
    }

    @Test
    fun planUsdDiscountAndInrConversionCalculatesAccurately() {
        val raw = mapOf(
            "plans" to mapOf(
                "pro" to mapOf(
                    "id" to "PRO",
                    "name" to "Pro Plan",
                    "priceUsd" to 10.0,
                    "discountPercent" to 40,
                    "usdToInrRate" to 85.0,
                    "available" to true
                )
            ),
            "support" to mapOf(
                "whatsappUrl" to "https://wa.me/910000000000",
                "instagramUrl" to "https://instagram.com/venomai",
                "telegramUrl" to "https://t.me/venomai"
            )
        )
        val snap = RtdbPayloadMapper.parsePublicRootMap(raw)
        val pro = snap.plans.first()
        assertEquals(40, pro.safeDiscountPercent())
        assertEquals(6.0, pro.effectivePriceUsd(), 0.01)
        assertEquals(510.0, pro.effectivePriceInr(85.0), 0.1)
        assertEquals("https://instagram.com/venomai", snap.supportLinks.instagramUrl)
    }

    @Test
    fun freeVoiceUsageMergeSurvivesClearDataAndResetsNextDay() {
        assertEquals("free_voice_usage/devhash123x", FirebaseRtdbPaths.freeVoiceUsagePath("devhash123../x"))
        // After Clear All Data in same epoch, local=0 but remote has 1800s -> restores 1800s
        assertEquals(1800, FirebaseRtdbRepository.mergeDailyVoiceUsage("2026-12-08", 0, "2026-12-08", 1800, 100L, 100L))
        // After Admin global quota reset (epoch bumped), old epoch remote usage is ignored -> stays at 0
        assertEquals(0, FirebaseRtdbRepository.mergeDailyVoiceUsage("2026-12-08", 0, "2026-12-08", 3600, 200L, 100L))
        // New day -> old remote count ignored, starts fresh from local
        assertEquals(0, FirebaseRtdbRepository.mergeDailyVoiceUsage("2026-12-09", 0, "2026-12-08", 3600))
    }

    @Test
    fun freePlanPolicyParsesQuotaResetAndRewindMetadata() {
        val raw = mapOf(
            "free_plan_policy" to mapOf(
                "dailyVoiceMinutes" to 60,
                "allowToolsOnFree" to false,
                "allowPremiumFeaturesOnFree" to false,
                "allowGirlfriendModeOnFree" to true,
                "freeGirlfriendDailyMinutes" to 15,
                "activeQuotaEpoch" to 1796745000000L,
                "previousQuotaResetEpoch" to 0L,
                "quotaResetRevision" to 3L,
                "quotaActionType" to "RESET",
                "previousDailyVoiceMinutes" to 10,
                "lastQuotaResetAtMs" to 1796745000123L
            )
        )
        val snap = RtdbPayloadMapper.parsePublicRootMap(raw)
        assertTrue(snap.freePlanPolicy.allowGirlfriendModeOnFree)
        assertEquals(15, snap.freePlanPolicy.freeGirlfriendDailyMinutes)
        assertEquals(1796745000000L, snap.freePlanPolicy.activeQuotaEpoch)
        assertEquals(0L, snap.freePlanPolicy.previousQuotaResetEpoch)
        assertEquals(3L, snap.freePlanPolicy.quotaResetRevision)
        assertEquals("RESET", snap.freePlanPolicy.quotaActionType)
        assertEquals(10, snap.freePlanPolicy.previousDailyVoiceMinutes)
        assertEquals(1796745000123L, snap.freePlanPolicy.lastQuotaResetAtMs)
    }
}
