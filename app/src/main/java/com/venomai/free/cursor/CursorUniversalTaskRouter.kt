package com.venomai.free.cursor

import android.content.Context
import android.content.Intent
import com.google.firebase.auth.FirebaseAuth
import com.venomai.free.auth.MasterAdminConfig
import com.venomai.free.auth.VenomAuthUser
import com.venomai.free.automation.ScreenVisionPrivacyGuard
import com.venomai.free.data.model.LicenseStatus
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.storage.SecurePreferences
import com.venomai.free.data.tools.VenomAccessibilityService
import kotlinx.coroutines.delay
import java.util.Locale

enum class CursorRouteDecision {
    USE_CURSOR,
    FALLBACK_EXISTING
}

enum class CursorAppCategory {
    YOUTUBE,
    WEB_BROWSER,
    WHATSAPP,
    GENERIC
}

data class CursorEntitlements(
    val isPaidPlan: Boolean,
    val isAdmin: Boolean
) {
    val canAccessCursor: Boolean get() = CursorPathPlanner.canAccessCursor(isPaidPlan, isAdmin)
}

/**
 * Universal Cursor-First Mode router & pure-JVM task planner.
 * When PRO/MAX/Admin + Screen Vision ON + Live Visual AI Cursor Master Toggle ON +
 * Overlay & Accessibility ready, routes ALL on-screen actions visibly through
 * [CursorActionCoordinator]. Falls back seamlessly to existing handlers when OFF.
 */
object CursorUniversalTaskRouter {

    private const val PKG_YOUTUBE = "com.google.android.youtube"
    private const val PKG_YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
    private const val PKG_CHROME = "com.android.chrome"

    private val adKeywords = listOf("sponsored", "promoted", "ad ·", "ad •", "skip in", "advertisement", "shorts")

    private val hindiRandomSongs = listOf(
        "Kesariya Arijit Singh official video",
        "Apna Bana Le Arijit Singh",
        "Chaleya Jawan song official",
        "Tum Hi Ho Arijit Singh",
        "Raataan Lambiyan official song",
        "Heeriye Arijit Singh official",
        "Pehle Bhi Main Animal song",
        "O Maahi Dunki song",
        "Ve Kamleya song official",
        "Sajni Laapataa Ladies song"
    )

    /**
     * Pure-JVM single gate determining whether to execute visibly via cursor or fall back.
     */
    fun shouldUseUniversalCursor(
        masterEnabled: Boolean,
        isPaidPlan: Boolean,
        isAdmin: Boolean,
        canDrawOverlay: Boolean,
        isAccessibilityRunning: Boolean,
        screenVisionEnabled: Boolean,
        userManualOffLock: Boolean
    ): CursorRouteDecision {
        return if (
            masterEnabled &&
            CursorPathPlanner.canAccessCursor(isPaidPlan, isAdmin) &&
            canDrawOverlay &&
            isAccessibilityRunning &&
            screenVisionEnabled &&
            !userManualOffLock
        ) {
            CursorRouteDecision.USE_CURSOR
        } else {
            CursorRouteDecision.FALLBACK_EXISTING
        }
    }

    /**
     * Pure-JVM YouTube cursor-first plan builder (capped to MAX_STEPS = 8).
     */
    fun buildYouTubePlan(
        action: String,
        query: String = ""
    ): List<CursorActionStep> {
        val norm = action.trim().lowercase(Locale.ROOT).ifBlank { "play" }
        val resolvedQuery = if (norm == "play_random_hindi" ||
            (query.contains("random", ignoreCase = true) && query.contains("hindi", ignoreCase = true))
        ) {
            hindiRandomSongs.first()
        } else {
            query.trim()
        }

        val steps = when (norm) {
            "play", "play_random_hindi" -> {
                if (resolvedQuery.isEmpty()) emptyList()
                else listOf(
                    CursorActionStep(
                        id = "yt_open_search",
                        actionType = CursorActionType.TAP,
                        label = "Search",
                        targetText = "search",
                        fallbackLabels = listOf("search youtube", "खोजें", "सर्च", "menu_item_search", "search_button", "search_icon", "search_box"),
                        errorCodeHint = "search_icon_not_found"
                    ),
                    CursorActionStep(
                        id = "yt_type_query",
                        actionType = CursorActionType.TYPE_TEXT,
                        label = "Type search query",
                        targetText = resolvedQuery,
                        submitAfterType = true,
                        errorCodeHint = "search_input_not_focused"
                    ),
                    CursorActionStep(
                        id = "yt_first_result",
                        actionType = CursorActionType.TAP,
                        label = "First video",
                        targetText = "first video",
                        isFirstNonAdPick = true,
                        waitForResultsMs = 3_000L,
                        fallbackLabels = listOf("video", "play"),
                        errorCodeHint = "result_not_found"
                    )
                )
            }
            "pause" -> listOf(
                CursorActionStep(
                    id = "yt_wake_pause",
                    actionType = CursorActionType.TAP,
                    label = "Wake video controls",
                    targetText = "pause video",
                    optionalWakeControls = true,
                    fallbackLabels = listOf("pause")
                ),
                CursorActionStep(
                    id = "yt_tap_pause",
                    actionType = CursorActionType.TAP,
                    label = "Pause video",
                    targetText = "pause video",
                    fallbackLabels = listOf("pause")
                )
            )
            "resume" -> listOf(
                CursorActionStep(
                    id = "yt_wake_play",
                    actionType = CursorActionType.TAP,
                    label = "Wake video controls",
                    targetText = "play video",
                    optionalWakeControls = true,
                    fallbackLabels = listOf("play")
                ),
                CursorActionStep(
                    id = "yt_tap_play",
                    actionType = CursorActionType.TAP,
                    label = "Play video",
                    targetText = "play video",
                    fallbackLabels = listOf("play")
                )
            )
            "skip_ad", "skip" -> listOf(
                CursorActionStep(
                    id = "yt_skip_ad",
                    actionType = CursorActionType.TAP,
                    label = "Skip ad",
                    targetText = "skip ad",
                    fallbackLabels = listOf("skip", "skip ads")
                )
            )
            "next" -> listOf(
                CursorActionStep(
                    id = "yt_next_wake",
                    actionType = CursorActionType.TAP,
                    label = "Wake video controls",
                    targetText = "next video",
                    optionalWakeControls = true,
                    fallbackLabels = listOf("next")
                ),
                CursorActionStep(
                    id = "yt_tap_next",
                    actionType = CursorActionType.TAP,
                    label = "Next video",
                    targetText = "next video",
                    fallbackLabels = listOf("next")
                )
            )
            "previous", "prev" -> listOf(
                CursorActionStep(
                    id = "yt_prev_wake",
                    actionType = CursorActionType.TAP,
                    label = "Wake video controls",
                    targetText = "previous video",
                    optionalWakeControls = true,
                    fallbackLabels = listOf("previous")
                ),
                CursorActionStep(
                    id = "yt_tap_prev",
                    actionType = CursorActionType.TAP,
                    label = "Previous video",
                    targetText = "previous video",
                    fallbackLabels = listOf("previous")
                )
            )
            else -> emptyList()
        }
        return steps.take(CursorPathPlanner.MAX_STEPS)
    }

    /**
     * Pure-JVM Chrome / Web Browser search plan builder.
     */
    fun buildWebSearchPlan(query: String): List<CursorActionStep> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        return listOf(
            CursorActionStep(
                id = "web_tap_bar",
                actionType = CursorActionType.TAP,
                label = "Search bar",
                targetText = "search or type web address",
                fallbackLabels = listOf("search or type url", "url_bar", "address bar", "search_box", "खोजें", "सर्च", "search"),
                errorCodeHint = "search_icon_not_found"
            ),
            CursorActionStep(
                id = "web_type_query",
                actionType = CursorActionType.TYPE_TEXT,
                label = "Type web query",
                targetText = clean,
                submitAfterType = true,
                errorCodeHint = "search_input_not_focused"
            ),
            CursorActionStep(
                id = "web_first_result",
                actionType = CursorActionType.TAP,
                label = "First result",
                targetText = "first result",
                isFirstNonAdPick = true,
                waitForResultsMs = 3_000L,
                errorCodeHint = "result_not_found"
            )
        ).take(CursorPathPlanner.MAX_STEPS)
    }

    /**
     * Pure-JVM Foreground WhatsApp / Messaging UI draft + mandatory Send confirmation plan.
     * NEVER auto-clicks Send silently when [confirmed] is false.
     */
    fun buildWhatsAppUiDraftPlan(
        recipient: String,
        message: String,
        confirmed: Boolean = false
    ): List<CursorActionStep> {
        val cleanRecipient = recipient.trim()
        val cleanMessage = message.trim()
        val steps = mutableListOf<CursorActionStep>()

        if (cleanRecipient.isNotEmpty()) {
            steps += CursorActionStep(
                id = "wa_tap_search",
                actionType = CursorActionType.TAP,
                label = "Search",
                targetText = "search",
                fallbackLabels = listOf("ask meta ai or search", "search chats", "search_button", "search_icon", "खोजें", "सर्च", "search"),
                errorCodeHint = "search_icon_not_found"
            )
            steps += CursorActionStep(
                id = "wa_type_recipient",
                actionType = CursorActionType.TYPE_TEXT,
                label = "Type contact name",
                targetText = cleanRecipient,
                errorCodeHint = "search_input_not_focused"
            )
            steps += CursorActionStep(
                id = "wa_open_chat",
                actionType = CursorActionType.TAP,
                label = cleanRecipient,
                targetText = "first $cleanRecipient"
            )
        }

        if (cleanMessage.isNotEmpty()) {
            steps += CursorActionStep(
                id = "wa_focus_box",
                actionType = CursorActionType.TAP,
                label = "Message box",
                targetText = "message",
                fallbackLabels = listOf("type a message", "message box", "entry")
            )
            steps += CursorActionStep(
                id = "wa_type_draft",
                actionType = CursorActionType.TYPE_TEXT,
                label = "Type message draft",
                targetText = cleanMessage
            )
            steps += CursorActionStep(
                id = "wa_send_confirm_gate",
                actionType = CursorActionType.TAP,
                label = "Send",
                targetText = "send",
                fallbackLabels = listOf("send message", "send"),
                explicitlyConfirmed = confirmed
            )
        }
        return steps.take(CursorPathPlanner.MAX_STEPS)
    }

    /**
     * Pure-JVM selector for the first visible non-ad clickable card/result inside primary content area.
     */
    fun selectFirstNonAdNode(
        nodes: List<CursorUiNodeInfo>,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): CursorResolvedTarget? {
        val candidates = nodes.filter { n ->
            if (!n.isVisibleToUser || n.width < 120 || n.height < 48) return@filter false
            if (n.isEditable) return@filter false
            if (n.center.y < screenHeightPx * 0.14f || n.center.y > screenHeightPx * 0.90f) return@filter false
            val combined = "${n.text} ${n.contentDescription} ${n.contextLabel}".lowercase(Locale.ROOT)
            if (combined.isBlank()) return@filter false
            if (adKeywords.any { kw -> combined.contains(kw) }) return@filter false
            val isNavNoise = combined.trim() in setOf(
                "home", "shorts", "subscriptions", "you", "library", "back", "search", "more", "menu", "filters", "all"
            )
            if (isNavNoise) return@filter false
            n.isClickable || n.area >= (screenWidthPx * screenHeightPx / 45)
        }.sortedWith(compareBy<CursorUiNodeInfo> { it.top }.thenBy { it.left })

        val chosen = candidates.firstOrNull() ?: return null
        val label = chosen.text.ifBlank { chosen.contentDescription }.ifBlank { "First result" }.take(40)
        return CursorResolvedTarget(
            point = CursorHybridTargetResolver.clampTargetToSafeBounds(chosen.center, screenWidthPx, screenHeightPx),
            source = CursorTargetSource.UI_TREE,
            label = label,
            confidence = 0.85f
        )
    }

    /**
     * Pure-JVM detector for active ad countdown / unskippable ad state.
     */
    fun hasAdCountdownOrActive(nodes: List<CursorUiNodeInfo>): Boolean {
        return nodes.any { n ->
            if (!n.isVisibleToUser) return@any false
            val t = "${n.text} ${n.contentDescription}".lowercase(Locale.ROOT)
            t.contains("skip in") || t.contains("ad ·") || t.contains("ad •") || t.contains("video will play after ad")
        }
    }

    // ─── Android Runtime Helpers ──────────────────────────────────────────────────

    fun resolveEntitlements(context: Context): CursorEntitlements {
        val appCtx = context.applicationContext
        val lic = runCatching { SecurePreferences(appCtx).loadCustomerLicenseState() }.getOrNull()
        val fbUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
        val isAdmin = fbUser != null && MasterAdminConfig.isVerifiedMasterAdmin(
            VenomAuthUser(
                uid = fbUser.uid,
                email = fbUser.email.orEmpty(),
                displayName = fbUser.displayName.orEmpty(),
                photoUrl = fbUser.photoUrl?.toString().orEmpty()
            )
        )
        val isPaid = isAdmin || (lic != null && lic.isAdminLicense()) ||
            (lic != null && lic.status == LicenseStatus.ACTIVE && lic.planTier != PlanTier.FREE)
        return CursorEntitlements(isPaidPlan = isPaid, isAdmin = isAdmin)
    }

    fun evaluateRuntimeRoute(context: Context): Pair<CursorRouteDecision, CursorEntitlements> {
        val appCtx = context.applicationContext
        val cfg = CursorSettingsStore.init(appCtx)
        val ent = resolveEntitlements(appCtx)
        val decision = shouldUseUniversalCursor(
            masterEnabled = cfg.masterEnabled,
            isPaidPlan = ent.isPaidPlan,
            isAdmin = ent.isAdmin,
            canDrawOverlay = LiveCursorOverlayController.canDrawOverlay(appCtx),
            isAccessibilityRunning = VenomAccessibilityService.isRunning(),
            screenVisionEnabled = ScreenVisionPrivacyGuard.userScreenVisionEnabled,
            userManualOffLock = ScreenVisionPrivacyGuard.userManualOffLock
        )
        return decision to ent
    }

    fun isCursorFirstActive(context: Context): Boolean =
        evaluateRuntimeRoute(context).first == CursorRouteDecision.USE_CURSOR

    private suspend fun launchPackageAndWait(
        context: Context,
        packageNames: List<String>,
        maxWaitMs: Long = 3_500L
    ): String? {
        val currentPkg = VenomAccessibilityService.getCurrentForegroundPackage()
        if (packageNames.any { currentPkg.equals(it, ignoreCase = true) }) {
            val readyNodes = VenomAccessibilityService.snapshotUiNodesForCursor(maxNodes = 60)
            if (readyNodes.any { it.isClickable }) return currentPkg
        }
        val pm = context.packageManager
        val chosenPkg = packageNames.firstOrNull { pkg ->
            pm.getLaunchIntentForPackage(pkg) != null
        } ?: return null
        val launchIntent = pm.getLaunchIntentForPackage(chosenPkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        } ?: return null

        val launched = VenomAccessibilityService.launchActivityFromBackground(launchIntent) ||
            runCatching { context.startActivity(launchIntent); true }.getOrDefault(false)
        if (!launched) return null

        var waited = 0L
        while (waited < maxWaitMs) {
            delay(150L)
            waited += 150L
            val fg = VenomAccessibilityService.getCurrentForegroundPackage()
            if (fg.equals(chosenPkg, ignoreCase = true)) {
                val nodes = VenomAccessibilityService.snapshotUiNodesForCursor(maxNodes = 60)
                if (nodes.any { it.isClickable }) {
                    android.util.Log.i("VenomCursor", "app ready pkg=$fg after ${waited}ms clickableNodes=${nodes.count { it.isClickable }}")
                    return fg
                }
            }
        }
        val finalFg = VenomAccessibilityService.getCurrentForegroundPackage()
        android.util.Log.w("VenomCursor", "app_not_foreground target=$chosenPkg actual=$finalFg after ${maxWaitMs}ms")
        return if (packageNames.any { finalFg.equals(it, ignoreCase = true) }) finalFg else null
    }

    suspend fun executeYouTubeCursorFlow(
        context: Context,
        action: String,
        query: String
    ): CursorTaskResult? {
        val appCtx = context.applicationContext
        val (decision, ent) = evaluateRuntimeRoute(appCtx)
        if (decision != CursorRouteDecision.USE_CURSOR) return null

        val norm = action.trim().lowercase(Locale.ROOT).ifBlank { "play" }
        val finalQuery = if (norm == "play_random_hindi" ||
            (query.contains("random", ignoreCase = true) && query.contains("hindi", ignoreCase = true))
        ) {
            hindiRandomSongs.random()
        } else query.trim()

        val steps = buildYouTubePlan(if (norm == "play_random_hindi") "play" else norm, finalQuery)
        if (steps.isEmpty()) return null

        val launchedPkg = launchPackageAndWait(appCtx, listOf(PKG_YOUTUBE, PKG_YOUTUBE_MUSIC))
        if (launchedPkg == null) {
            return CursorTaskResult(
                status = CursorTaskStatus.FAILED,
                stepsExecuted = 0,
                retriesUsed = 0,
                message = "YouTube foreground mein load nahi hua. [code=youtube_not_foreground]"
            )
        }

        val res = CursorActionCoordinator.executePlan(
            context = appCtx,
            steps = steps,
            isPaidPlan = ent.isPaidPlan,
            isAdmin = ent.isAdmin,
            taskTitle = "YouTube: $norm"
        )
        if (norm in setOf("skip_ad", "skip") && res.status == CursorTaskStatus.FAILED) {
            val nodes = VenomAccessibilityService.snapshotUiNodesForCursor(maxNodes = 80)
            val msg = if (hasAdCountdownOrActive(nodes)) {
                "Ad abhi countdown mein hai — Skip button abhi ready nahi hai."
            } else {
                "Screen par koi Skip Ad button nahi mila (shayad ad nahi chal raha)."
            }
            return res.copy(message = msg)
        }
        return res
    }

    suspend fun executeChromeWebSearchCursorFlow(
        context: Context,
        query: String
    ): CursorTaskResult? {
        val appCtx = context.applicationContext
        val (decision, ent) = evaluateRuntimeRoute(appCtx)
        if (decision != CursorRouteDecision.USE_CURSOR) return null

        val steps = buildWebSearchPlan(query)
        if (steps.isEmpty()) return null

        val launchedPkg = launchPackageAndWait(appCtx, listOf(PKG_CHROME, "com.brave.browser", "org.mozilla.firefox"))
        if (launchedPkg == null) {
            return CursorTaskResult(
                status = CursorTaskStatus.FAILED,
                stepsExecuted = 0,
                retriesUsed = 0,
                message = "Chrome browser foreground mein load nahi hua. [code=app_not_foreground:chrome]"
            )
        }

        return CursorActionCoordinator.executePlan(
            context = appCtx,
            steps = steps,
            isPaidPlan = ent.isPaidPlan,
            isAdmin = ent.isAdmin,
            taskTitle = "Web Search: $query"
        )
    }

    suspend fun executeWhatsAppDraftCursorFlow(
        context: Context,
        recipient: String,
        message: String,
        confirmed: Boolean
    ): CursorTaskResult? {
        val appCtx = context.applicationContext
        val (decision, ent) = evaluateRuntimeRoute(appCtx)
        if (decision != CursorRouteDecision.USE_CURSOR) return null

        val waPkg = listOf("com.whatsapp", "com.whatsapp.w4b")
        val fgNow = VenomAccessibilityService.getCurrentForegroundPackage()

        // If user just gave explicit voice confirmation while WhatsApp chat with Send button is already open,
        // click Send directly via visible live cursor instead of re-searching and duplicating the draft!
        if (confirmed && waPkg.any { fgNow.equals(it, ignoreCase = true) }) {
            val sendOnly = listOf(
                CursorActionStep(
                    id = "wa_send_confirmed",
                    actionType = CursorActionType.TAP,
                    label = "Send",
                    targetText = "send",
                    fallbackLabels = listOf("send message", "send"),
                    explicitlyConfirmed = true
                )
            )
            return CursorActionCoordinator.executePlan(
                context = appCtx,
                steps = sendOnly,
                isPaidPlan = ent.isPaidPlan,
                isAdmin = ent.isAdmin,
                taskTitle = "WhatsApp: Send confirmed"
            )
        }

        val steps = buildWhatsAppUiDraftPlan(recipient, message, confirmed = confirmed)
        if (steps.isEmpty()) return null

        val launchedPkg = launchPackageAndWait(appCtx, waPkg)
        if (launchedPkg == null) {
            return CursorTaskResult(
                status = CursorTaskStatus.FAILED,
                stepsExecuted = 0,
                retriesUsed = 0,
                message = "WhatsApp foreground mein load nahi hua. [code=app_not_foreground:whatsapp]"
            )
        }

        val res = CursorActionCoordinator.executePlan(
            context = appCtx,
            steps = steps,
            isPaidPlan = ent.isPaidPlan,
            isAdmin = ent.isAdmin,
            taskTitle = "WhatsApp: $recipient"
        )
        if (res.status == CursorTaskStatus.AWAITING_CONFIRMATION && message.isNotBlank()) {
            return res.copy(
                message = "Draft message WhatsApp par type kar diya hai (\"$message\"). Confirm karo — kya main Send par click karun?"
            )
        }
        return res
    }
}
