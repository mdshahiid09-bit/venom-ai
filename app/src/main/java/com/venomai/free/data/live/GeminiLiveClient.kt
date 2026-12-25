package com.venomai.free.data.live

import android.util.Base64
import android.util.Log
import com.venomai.free.brain.PromptMode
import com.venomai.free.brain.SystemPromptEngine
import com.venomai.free.brain.tools.AppToolRegistry
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.CustomerLicenseState
import com.venomai.free.data.model.GirlfriendModeConfig
import com.venomai.free.data.remote.RemoteFreePlanPolicy
import com.venomai.free.data.remote.RemoteSupportLinks
import com.venomai.free.data.model.GlobalCustomInstructionsConfig
import com.venomai.free.data.model.SearchSourceLink
import com.venomai.free.data.model.UserPersonalProfile
import com.venomai.free.data.model.VenomPresets
import com.venomai.free.data.model.VoiceCatalog
import com.venomai.free.data.model.VenomSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class LiveFunctionCall(
    val id: String,
    val name: String,
    val args: JsonObject
)

class GeminiLiveClient(
    private val listener: Listener
) {
    interface Listener {
        fun onSetupComplete(sessionId: Long, handshakeLatencyMs: Long)
        fun onAudioChunkReceived(sessionId: Long, responseId: String, chunkIndex: Int, pcmBytes: ByteArray)
        fun onInputTranscription(text: String)
        fun onOutputTranscription(text: String)
        fun onModelTextPart(text: String)
        fun onToolCalls(calls: List<LiveFunctionCall>)
        fun onGroundingMetadata(searchQueries: List<String>, sources: List<SearchSourceLink>) {}
        fun onInteractionStatus(sessionId: Long, status: String) {}
        fun onGenerationComplete(sessionId: Long, responseId: String?) {}
        fun onToolCallCancellation(sessionId: Long, canceledIds: List<String>) {}
        fun onVoiceIdentityResetRequested(utterance: String) {}
        fun onGoAwayReconnectRequested(timeLeft: String?) {}
        fun onInterrupted(sessionId: Long, responseId: String?)
        fun onTurnComplete(sessionId: Long, responseId: String?)
        fun onDisconnected(code: Int, reason: String)
        fun onError(message: String)
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val promptEngine = SystemPromptEngine()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private val isSetupCompleted = AtomicBoolean(false)
    private val isExplicitClose = AtomicBoolean(false)
    private val activeSessionId = AtomicLong(0L)
    private val currentTurnId = AtomicLong(0L)
    private val responseSequence = AtomicLong(0L)
    @Volatile private var activeResponseId: String? = null
    @Volatile private var activeChunkIndex: Int = 0
    @Volatile private var pendingLocalInterruptRotation: Boolean = false
    @Volatile private var activeNoiseTurnSuppressed: Boolean = false
    @Volatile private var activeSelectedLanguage: String = NoiseTranscriptFilter.DEFAULT_LANGUAGE
    @Volatile private var activeModelId: String = DEFAULT_STABLE_LIVE_MODEL
    @Volatile private var lastInteractionStatus: String? = null
    @Volatile private var lastVocalCueIdForTurn: String? = null
    @Volatile private var lastVocalCueTurnId: Long = -1L
    @Volatile private var lastAntiRepeatTurnId: Long = -1L
    @Volatile private var activeGirlfriendModeEnabled: Boolean = false
    private val vocalReactionTracker = com.venomai.free.brain.VocalReactionTracker()
    @Volatile private var lastVoiceResetRequestedAtMs: Long = 0L
    private val currentTurnUserTranscript = StringBuilder()
    private val interruptGuard = LiveInterruptGuard()
    private var connectStartMs: Long = 0L

    fun currentSessionId(): Long = activeSessionId.get()
    fun currentTurnId(): Long = currentTurnId.get()
    fun currentModelId(): String = activeModelId
    fun currentInteractionStatus(): String? = lastInteractionStatus
    fun isServerInteractionInProgress(): Boolean =
        LiveModelCapabilities.shouldTrackInteractionStatus(activeModelId) &&
            LiveModelCapabilities.isInteractionInProgress(lastInteractionStatus)

    /**
     * Marks that the user interrupted playback locally so the next user turn cleanly allocates
     * a fresh responseId even if the server did not emit an explicit `interrupted` packet.
     */
    fun isToolCallCanceled(callId: String): Boolean = interruptGuard.isToolCallCanceled(callId)

    /**
     * One-shot 4-second watchdog check after an interruption so callers can send a short
     * recovery prompt or reset turn state if the server stays silent.
     */
    fun checkPostInterruptWatchdog(nowMs: Long = System.currentTimeMillis()): Boolean =
        interruptGuard.checkPostInterruptWatchdog(nowMs)

    fun notifyLocalInterrupt() {
        pendingLocalInterruptRotation = true
        interruptGuard.onInterrupted(System.currentTimeMillis())
    }

    fun connect(settings: VenomSettings, memories: List<MemoryEntry>, recentContext: List<String> = emptyList(), userProfile: UserPersonalProfile = UserPersonalProfile(), customInstructions: GlobalCustomInstructionsConfig = GlobalCustomInstructionsConfig(), girlfriendMode: GirlfriendModeConfig = GirlfriendModeConfig(), licenseState: CustomerLicenseState = CustomerLicenseState(), supportLinks: RemoteSupportLinks = RemoteSupportLinks(), freePlanPolicy: RemoteFreePlanPolicy = RemoteFreePlanPolicy(), adminDiagnosticContext: String = "", plans: List<com.venomai.free.data.remote.RemotePlanCatalogItem> = emptyList(), featureFlags: com.venomai.free.data.remote.RemoteFeatureFlags = com.venomai.free.data.remote.RemoteFeatureFlags(), appName: String = com.venomai.free.config.DeveloperIdentity.APP_NAME, developerName: String = com.venomai.free.config.DeveloperIdentity.DEVELOPER_NAME, includeGoogleSearch: Boolean = true, compatSetupMode: Boolean = false, pastSessionsDigest: String = "") {
        disconnect()
        val apiKey = settings.apiKey.trim()
        if (apiKey.isEmpty()) {
            listener.onError("Gemini API key is missing. Add your key in Settings.")
            return
        }
        val voiceCheck = com.venomai.free.data.model.VoiceCatalog.validateVoice(com.venomai.free.data.model.VoiceCatalog.resolveSafeFemaleVoiceId(if (girlfriendMode.enabled) girlfriendMode.femaleVoiceId else settings.voiceName))
        if (voiceCheck.isFailure) {
            listener.onError(voiceCheck.exceptionOrNull()?.message ?: "Selected voice is not supported by Gemini Live.")
            return
        }

        val sessionId = activeSessionId.incrementAndGet()
        currentTurnId.set(0L)
        responseSequence.set(0L)
        activeResponseId = null
        activeChunkIndex = 0
        pendingLocalInterruptRotation = false
        lastInteractionStatus = null
        activeModelId = VenomPresets.normalizeCustomModelId(settings.modelId)
            .ifBlank { DEFAULT_STABLE_LIVE_MODEL }
        activeGirlfriendModeEnabled = girlfriendMode.enabled
        lastAntiRepeatTurnId = -1L
        vocalReactionTracker.reset()
        isExplicitClose.set(false)
        isSetupCompleted.set(false)
        connectStartMs = System.currentTimeMillis()

        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$apiKey"

        val request = Request.Builder().url(wsUrl).build()

        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (sessionId != activeSessionId.get()) {
                    webSocket.close(1000, "Stale session")
                    return
                }
                webSocket.send(buildSetupPayload(settings, memories, recentContext, userProfile, customInstructions, girlfriendMode, licenseState, supportLinks, freePlanPolicy, adminDiagnosticContext, plans, featureFlags, appName, developerName, includeGoogleSearch, compatSetupMode, pastSessionsDigest))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (sessionId != activeSessionId.get()) return
                handleServerJson(text, sessionId)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (sessionId != activeSessionId.get()) return
                handleServerJson(bytes.utf8(), sessionId)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (sessionId != activeSessionId.get()) return
                isSetupCompleted.set(false)
                if (!isExplicitClose.get()) {
                    listener.onDisconnected(code, mapCloseReason(code, reason))
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (sessionId != activeSessionId.get()) return
                isSetupCompleted.set(false)
                if (!isExplicitClose.get()) {
                    val httpCode = response?.code
                    val rawMsg = sanitizeErrorText(t.localizedMessage.orEmpty(), apiKey)
                    val msg = when {
                        httpCode == 401 || httpCode == 403 ->
                            "Authentication failed ($httpCode). Verify your Gemini API key."
                        httpCode == 429 ->
                            if (rawMsg.isNotBlank()) "Rate limit or quota exceeded (429): $rawMsg"
                            else "Rate limit or quota exceeded (429). Wait a moment and retry."
                        else ->
                            rawMsg.ifBlank { "Unable to connect to Gemini Live API." }
                    }
                    listener.onError(msg)
                }
            }
        })
    }

    private fun buildTools(includeGoogleSearch: Boolean = true): JsonArray = buildAllToolsJsonArray(includeGoogleSearch)

    private fun buildSetupPayload(settings: VenomSettings, memories: List<MemoryEntry>, recentContext: List<String>, userProfile: UserPersonalProfile, customInstructions: GlobalCustomInstructionsConfig, girlfriendMode: GirlfriendModeConfig, licenseState: CustomerLicenseState, supportLinks: RemoteSupportLinks, freePlanPolicy: RemoteFreePlanPolicy, adminDiagnosticContext: String, plans: List<com.venomai.free.data.remote.RemotePlanCatalogItem>, featureFlags: com.venomai.free.data.remote.RemoteFeatureFlags, appName: String = com.venomai.free.config.DeveloperIdentity.APP_NAME, developerName: String = com.venomai.free.config.DeveloperIdentity.DEVELOPER_NAME, includeGoogleSearch: Boolean = true, compatSetupMode: Boolean = false, pastSessionsDigest: String = ""): String {
        val cleanModelId = VenomPresets.normalizeCustomModelId(settings.modelId)
            .ifBlank { DEFAULT_STABLE_LIVE_MODEL }
        activeModelId = cleanModelId
        val modelMeta = VenomPresets.modelById(cleanModelId)
        val modelCaps = LiveModelCapabilities.resolve(cleanModelId)
        val requestedThinkingLevel = LiveThinkingLevel.fromWireOrNull(settings.liveThinkingLevelId)
        val modelPath = "models/$cleanModelId"
        val isNextGenNativeVad = isNextGenNativeVadModel(cleanModelId)
        val isTightTpm = isTightTpmLiveModel(cleanModelId)
        val startSensitivity = if (settings.highSpeechSensitivity) "START_SENSITIVITY_HIGH" else "START_SENSITIVITY_LOW"

        val assembledSystemPrompt = promptEngine.assemble(
            settings = settings,
            memories = memories,
            recentContext = com.venomai.free.brain.ContextWindowManager.compactLiveConversationTurns(recentContext, isTightTpm = isTightTpm),
            mode = PromptMode.LIVE_VOICE,
            userProfile = userProfile,
            customInstructions = customInstructions,
            girlfriendMode = girlfriendMode,
            licenseState = licenseState,
            supportLinks = supportLinks,
            freePlanPolicy = freePlanPolicy,
            adminDiagnosticContext = adminDiagnosticContext,
            plans = plans,
            featureFlags = featureFlags,
            appName = appName,
            developerName = developerName,
            pastSessionsDigest = if (settings.crossSessionRecallEnabled) {
                if (isTightTpm) pastSessionsDigest.take(600) else pastSessionsDigest
            } else ""
        )
        val pinnedPriorityBlock = buildString {
            val langPref = NoiseTranscriptFilter.resolveEffectiveLanguage(settings.preferredLanguageId, settings.languageCode)
            activeSelectedLanguage = langPref
            // PERMANENT APP-WIDE FEMALE-ONLY VOICE & PRONOUN LOCK (eliminates male/female glitch flips)
            val effectiveVenomFemale = true
            val userGenderLower = userProfile.gender.trim().lowercase()
            val selfPronounRule = if (effectiveVenomFemale) {
                "YOU ARE FEMALE: ALWAYS use feminine Hindi/Hinglish self-verbs & pronouns ('main kar rahi hoon', 'main bol rahi hoon', 'main dekh rahi hoon', 'main bata rahi hoon', 'main samajh gayi', 'meri'). NEVER say 'kar raha hoon', 'bol raha hoon', or 'samajh gaya'."
            } else {
                "YOU ARE MALE: ALWAYS use masculine Hindi/Hinglish self-verbs & pronouns ('main kar raha hoon', 'main bol raha hoon', 'main dekh raha hoon', 'main bata raha hoon', 'main samajh gaya', 'mera'). NEVER say 'kar rahi hoon' or 'samajh gayi'."
            }
            val userPronounRule = when (userGenderLower) {
                "female", "girl" ->
                    "USER IS FEMALE: ALWAYS address the user with feminine Hindi/Hinglish grammar ('aap kar rahi hain', 'aap bol rahi hain', 'aapki', 'tum kaisi ho'). NEVER use masculine verbs for the user."
                "other" ->
                    "USER IS GENDER-NEUTRAL: Use respectful neutral phrasing without assuming masculine or feminine gender."
                else ->
                    "USER IS MALE: ALWAYS address the user with masculine Hindi/Hinglish grammar ('aap kar rahe hain', 'aap bol rahe hain', 'aapka', 'aapne', 'tum theek ho'). NEVER say 'aap kar rahi hain' or 'aap bol rahi hain'."
            }
            append(HONEST_COMMAND_EXECUTION_DIRECTIVE).append("\n")
            append("[STRICT LANGUAGE, PRONOUN & SPEECH CLARITY LOCK]\n")
            append("- STRICT SELECTED-LANGUAGE LOCK (100%): Your configured language is $langPref (default: Hinglish). ALWAYS reply ONLY in $langPref — even if the user or anyone around speaks English, Spanish, or any other language. NEVER switch to English randomly. Ignore stray noise fragments (like 'qué', 'aló', 'gracias', 'merci', TV chatter) silently without speaking.\n")
            append("- LIVE HEARING & BRAIN MEMORY: Listen closely to Indian Hinglish pronunciation and slang using your AI Brain and Long-Term Memory context so you understand the user accurately and remember their preferences/facts across turns.\n")
            append("- PRONOUN LOCK (SELF): $selfPronounRule\n")
            append("- PRONOUN LOCK (USER): $userPronounRule\n")
            append("- CLEAR PRONUNCIATION & ARTICULATION: Speak clearly at a steady, natural Indian Hinglish/Hindi pace with crisp syllables and clean word endings — ZERO slurring, ZERO mumbling, ZERO swallowing consonants. Pronounce English words cleanly inside Hinglish ('baby' = BAY-bee NEVER 'bhabhi', 'Venom A. I.' as two letters A-I NEVER 'eye', plus crisp 'screen', 'toggle', 'settings', 'update', 'battery', 'Wi-Fi', 'Bluetooth', 'YouTube', 'WhatsApp', 'sorry', 'please').\n")
            append("- ANTI-DUPLICATE TOOL RULE: Call each tool ONCE per user request. NEVER emit duplicate/repeated calls for the same tool and arguments.\n\n")

            val sanitizedCi = customInstructions.sanitizedForPrompt()
            if (sanitizedCi.isNotBlank()) {
                append("[PRIORITY #1 — MANDATORY USER CUSTOM INSTRUCTIONS (STRICTLY OBEY ALWAYS)]\n")
                append(sanitizedCi.take(700)).append("\n\n")
            }
            if (adminDiagnosticContext.isNotBlank()) {
                val rulesOnly = adminDiagnosticContext
                    .lineSequence()
                    .filter { it.isNotBlank() }
                    .take(14)
                    .joinToString("\n")
                if (rulesOnly.isNotBlank()) {
                    append("[PRIORITY #1 — LIVE PHONE HOME & ADDED VENOM RULES (STRICTLY OBEY)]\n")
                    append(rulesOnly.take(700)).append("\n\n")
                }
            }
        }
        val gfPinnedBlock = if (girlfriendMode.enabled) {
            com.venomai.free.data.model.GirlfriendVoiceEngine.buildCompactPinnedDirective(girlfriendMode)
        } else {
            ""
        }
        com.venomai.free.brain.ContextWindowManager.prepareSessionResumptionContext(settings.apiKey, cleanModelId)
        val savedResumeForPrompt = com.venomai.free.brain.ContextWindowManager.getValidSessionResumptionHandle()
        val persistedSummaryHint = if (savedResumeForPrompt.isNullOrBlank()) {
            com.venomai.free.brain.ContextWindowManager.getSavedSummary()
                .takeIf { it.isNotBlank() }
                ?.let { "\n[Earlier Session Summary]: $it\n" }.orEmpty()
        } else ""
        val fullSystemPrompt = com.venomai.free.brain.ContextWindowManager.assembleSetupPrompt(
            gfPinnedBlock = gfPinnedBlock,
            pinnedPriorityBlock = pinnedPriorityBlock + persistedSummaryHint,
            assembledSystemPrompt = assembledSystemPrompt,
            isTightTpm = isTightTpm
        )

        val payload = buildJsonObject {
            put("setup", buildJsonObject {
                put("model", modelPath)
                // IRONCLAD FEMALE VOICE LOCK: Whenever Girlfriend Mode is enabled, NEVER fall back to a male voice!
                val safeVoiceName = com.venomai.free.data.model.VoiceCatalog.resolveSafeFemaleVoiceId(
                    if (girlfriendMode.enabled) girlfriendMode.femaleVoiceId else settings.voiceName
                )
                put("generationConfig", buildJsonObject {
                    put("responseModalities", buildJsonArray { add(JsonPrimitive("AUDIO")) })
                    // Gemini 3.8 Live & 4 Live use calibrated native-audio defaults; only set temperature on legacy/non-compat models
                    if (!compatSetupMode && !isNextGenNativeVad) {
                        put("temperature", VoiceIdentityShieldPolicy.resolveLegacyTemperature(girlfriendMode.enabled))
                    }
                    put("speechConfig", buildJsonObject {
                        put("voiceConfig", buildJsonObject {
                            put("prebuiltVoiceConfig", buildJsonObject {
                                put("voiceName", safeVoiceName)
                            })
                        })
                        val isHinglishMode = settings.preferredLanguageId.equals("hinglish", ignoreCase = true) ||
                            (girlfriendMode.enabled && girlfriendMode.conversationLanguage.equals("Hinglish", ignoreCase = true))
                        if (!compatSetupMode && !isTightTpm && !isHinglishMode && modelMeta.supportsLanguageCode && settings.languageCode.isNotBlank()) {
                            put("languageCode", settings.languageCode)
                        }
                    })
                    if (!compatSetupMode) {
                        buildThinkingConfigForModel(cleanModelId, requestedThinkingLevel)?.let { thinkingCfg ->
                            put("thinkingConfig", thinkingCfg)
                        }
                    }
                })
                val sessionClockAnchor = runCatching {
                    val now = java.time.ZonedDateTime.now(java.time.ZoneId.systemDefault())
                    val t12 = now.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH))
                    val dStr = now.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", java.util.Locale.ENGLISH))
                    "\n\n[LIVE DEVICE CLOCK ANCHOR]: Session connected at $t12 on $dStr (${now.zone.id}). Whenever the user asks the current time or date, ALWAYS call get_time fresh and speak the exact returned time verbatim."
                }.getOrDefault("")
                val keyboardLiveRuleAnchor =
                    "\n\n[VENOM KEYBOARD ACCESS]: You DO have direct built-in Venom Keyboard tools: venom_keyboard_status, venom_keyboard_read_current_input, venom_keyboard_live_type, venom_keyboard_translate_type, venom_keyboard_ai_edit, venom_keyboard_undo. " +
                    "When asked 'kya tum keyboard use kar sakte ho?', FIRST call venom_keyboard_status(). " +
                    "Only refuse if status proves Free plan, toggle OFF, not enabled/selected, or Privacy Lock ON. " +
                    "When asked to write/reply/translate/type on screen (WhatsApp/Notes/any app), call venom_keyboard_live_type or venom_keyboard_translate_type with manual Send only. " +
                    "NEVER pass conversational filler, greetings, or confirmations (like 'Haan main samajh gaya', 'Okay', 'Main likh raha hoon', 'Here is your message:') into the `text` parameter — put ONLY the exact clean message/note text inside `text`, and speak your short confirmation separately via voice audio."
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        val finalLanguageLockAnchor = "\n\n[MANDATORY FINAL LANGUAGE LOCK — 100% ENFORCED]: " +
                            "Active selected language is ${activeSelectedLanguage}. " +
                            "Reply ONLY in ${activeSelectedLanguage} on EVERY turn — even if the user speaks another language. " +
                            (if (activeSelectedLanguage.equals("Hinglish", ignoreCase = true)) {
                                "Example: if the user asks in English 'What is the time right now?', you MUST answer in natural Hinglish like 'Abhi 1 bajkar 25 minute ho rahe hain.' — NEVER answer in pure English! "
                            } else {
                                "NEVER switch away from ${activeSelectedLanguage} unless the user changes the language setting. "
                            }) +
                            "If you hear lone foreign/noise words like 'qué', 'aló', 'gracias', or room chatter, stay completely silent. CRITICAL FEMALE GRAMMAR LOCK: You are ALWAYS female. In Hindi/Hinglish ALWAYS use ONLY feminine self-verbs: kar sakti hoon, karti hoon, kar rahi hoon, bol rahi hoon, dekh rahi hoon, sun rahi hoon, bata sakti hoon, samajh gayi, meri. Example: ALWAYS say Main aapki kya madad kar sakti hoon? — NEVER say kar sakta hoon, karta hoon, kar raha hoon, or samajh gaya! INDIAN PLACE-NAME PRONUNCIATION (STRICT): Pronounce every Indian state, district, and town cleanly using exact syllable stress — Bihar = bi-HAAR (बिहार, NEVER Bahar), Forbesganj = FORBS-ganj (फ़ोर्ब्सगंज, NEVER fobganj), Araria = a-RA-ri-ya (अररिया), Patna = PAT-na (पटना), Purnia = PUR-ni-ya (पूर्णिया), Katihar = ka-ti-HAAR (कटिहार), Kishanganj = ki-shan-GANJ (किशनगंज), Supaul = su-PAUL (सुपौल), Darbhanga = dar-BHAN-ga (दरभंगा), Bhagalpur = bha-gal-PUR (भागलपुर), Muzaffarpur = mu-zaf-far-PUR (मुज़फ्फरपुर), and clearly articulate all Indian -ganj/-pur/-garh/-nagar/-abad town endings. INSTANT WEATHER RULE: For weather questions (like Aaj ka mausam kaisa hai?), call the weather/location tool immediately and speak temperature + condition right away in 1 crisp female Hinglish sentence." +
                            VoiceIdentityShieldPolicy.buildImmutableVoiceLockDirective(safeVoiceName, girlfriendMode.enabled)
                        val assembledFinalSystemInstruction = appendGirlfriendFinalAnchor(
                            baseSystemInstruction = fullSystemPrompt + sessionClockAnchor + keyboardLiveRuleAnchor + com.venomai.free.guardian.HomeGuardianPolicy.SYSTEM_PROMPT_BLOCK + finalLanguageLockAnchor,
                            girlfriendEnabled = girlfriendMode.enabled
                        )
                        add(buildJsonObject { put("text", assembledFinalSystemInstruction) })
                    })
                })
                val requiresNonBlockingTools = LiveModelCapabilities.requiresNonBlockingTools(
                    modelId = cleanModelId,
                    requestedLevel = requestedThinkingLevel
                )
                put(
                    "tools",
                    if (isTightTpm) {
                        buildCompactLiveToolsJsonArray(
                            includeGoogleSearch = false,
                            nonBlockingTools = requiresNonBlockingTools,
                            forceNonBlockingAllTools = requiresNonBlockingTools
                        )
                    } else {
                        buildAllToolsJsonArray(
                            includeGoogleSearch = includeGoogleSearch && !compatSetupMode,
                            nonBlockingTools = requiresNonBlockingTools,
                            forceNonBlockingAllTools = requiresNonBlockingTools
                        )
                    }
                )
                put("inputAudioTranscription", buildJsonObject {})
                put("outputAudioTranscription", buildJsonObject {})
                if (LiveModelCapabilities.shouldIncludeProactiveVideo(
                        modelId = cleanModelId,
                        cameraOrScreenFeedActive = isVideoStreamingAllowed,
                        compatSetupMode = compatSetupMode
                    )
                ) {
                    put("proactivityConfig", buildJsonObject {
                        put("proactiveVideo", true)
                    })
                }
                val vadTuning = SmartInterruptionPolicy.resolveServerVadConfig(
                    bargeInEnabled = settings.bargeInEnabled,
                    isNoisyMode = settings.bargeInGateMode == BargeInGateMode.NOISY_MODE,
                    sensitivityLevel = when (settings.bargeInSensitivity) {
                        com.venomai.free.data.model.BargeInSensitivity.LOW -> 0
                        com.venomai.free.data.model.BargeInSensitivity.HIGH -> 2
                        else -> 1
                    },
                    vadSilenceMs = settings.vadSilenceMs
                )
                VoiceIdentityShieldPolicy.resolveContextCompression(
                    modelId = cleanModelId,
                    compatSetupMode = compatSetupMode,
                    isTightTpm = isTightTpm
                )?.let { compression ->
                    com.venomai.free.brain.ContextWindowManager.updateTriggerTokenBudget(compression.triggerTokens)
                    put("contextWindowCompression", buildJsonObject {
                        put("triggerTokens", compression.triggerTokens.toString())
                        put("slidingWindow", buildJsonObject {
                            put("targetTokens", compression.targetTokens.toString())
                        })
                    })
                }
                if (!compatSetupMode) {
                    val savedResumeHandle = com.venomai.free.brain.ContextWindowManager.getValidSessionResumptionHandle()
                    put("sessionResumption", buildJsonObject {
                        if (!savedResumeHandle.isNullOrBlank()) {
                            put("handle", savedResumeHandle)
                        }
                    })
                }
                put("realtimeInputConfig", buildJsonObject {
                    if (!compatSetupMode) {
                        put("automaticActivityDetection", buildJsonObject {
                            put("disabled", false)
                            put("startOfSpeechSensitivity", vadTuning.startOfSpeechSensitivity)
                            put("endOfSpeechSensitivity", vadTuning.endOfSpeechSensitivity)
                            put("prefixPaddingMs", vadTuning.prefixPaddingMs)
                            put("silenceDurationMs", vadTuning.silenceDurationMs)
                        })
                    }
                    put("activityHandling", vadTuning.activityHandling)
                })
                // Never emit enable_affective_dialog for any of the 5 Live models (enforced by LiveModelCapabilities).
                check(!LiveModelCapabilities.shouldIncludeAffectiveDialog(modelCaps.modelId))
            })
        }
        return payload.toString()
    }

    fun sendToolResponses(responses: List<Triple<String, String, String>>): Boolean {
        val ws = webSocket ?: run {
            Log.w("GeminiLiveClient", "sendToolResponses failed: WebSocket is null (${responses.size} responses)")
            return false
        }
        if (responses.isEmpty()) return false
        val payload = buildToolResponsesPayloadJson(responses)
        val ok = ws.send(payload)
        if (!ok) {
            Log.w("GeminiLiveClient", "sendToolResponses failed: ws.send returned false (${responses.joinToString { it.second }})")
        }
        return ok
    }

    fun sendToolResponse(id: String, name: String, resultText: String): Boolean {
        val ws = webSocket ?: return false
        val payload = buildJsonObject {
            put("toolResponse", buildJsonObject {
                put("functionResponses", buildJsonArray {
                    add(buildJsonObject {
                        put("id", id)
                        put("name", name)
                        put("response", buildJsonObject { put("result", com.venomai.free.brain.ContextWindowManager.truncateToolResult(resultText, name)) })
                    })
                })
            })
        }
        return ws.send(payload.toString())
    }

    fun sendAudioChunk(pcm16kBytes: ByteArray): Boolean {
        val ws = webSocket ?: return false
        if (!isSetupCompleted.get()) return false
        val b64 = Base64.encodeToString(pcm16kBytes, Base64.NO_WRAP)
        val payload = buildJsonObject {
            put("realtimeInput", buildJsonObject {
                put("audio", buildJsonObject {
                    put("data", b64)
                    put("mimeType", "audio/pcm;rate=16000")
                })
            })
        }
        return ws.send(payload.toString())
    }

    /**
     * Signals end of user speech burst to Gemini Live API so server VAD flushes cached
     * audio immediately instead of waiting for an idle silence timeout.
     */
    @Volatile
    var isVideoStreamingAllowed: Boolean = false

    fun sendVideoFrame(jpegBytes: ByteArray, bypassCameraGate: Boolean = false): Boolean {
        if (!bypassCameraGate && !isVideoStreamingAllowed) {
            Log.w("GeminiLiveClient", "sendVideoFrame skipped: video streaming gate closed")
            return false
        }
        val ws = webSocket
        if (ws == null) {
            Log.w("GeminiLiveClient", "sendVideoFrame skipped: WebSocket is null")
            return false
        }
        if (!isSetupCompleted.get()) {
            Log.w("GeminiLiveClient", "sendVideoFrame skipped: Live setup not completed")
            return false
        }
        if (jpegBytes.isEmpty()) {
            Log.w("GeminiLiveClient", "sendVideoFrame skipped: JPEG bytes empty")
            return false
        }
        if (jpegBytes.size > MAX_VIDEO_FRAME_BYTES) {
            Log.w(
                "GeminiLiveClient",
                "sendVideoFrame rejected: JPEG too large (${jpegBytes.size} bytes > $MAX_VIDEO_FRAME_BYTES)"
            )
            return false
        }
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        // Send realtimeInput.video directly without interleaving clientContent mid-toolCall
        // so active BidiGenerateContent models keep toolCall -> toolResponse framing intact.
        val payload = buildJsonObject {
            put("realtimeInput", buildJsonObject {
                put("video", buildJsonObject {
                    put("data", b64)
                    put("mimeType", "image/jpeg")
                })
            })
        }
        val ok = ws.send(payload.toString())
        if (!ok) {
            Log.w("GeminiLiveClient", "sendVideoFrame failed: ws.send returned false (${jpegBytes.size} bytes)")
        }
        return ok
    }

    /**
     * Lightweight continuous phone screen frame streamer (realtimeInput.video ONLY, zero clientContent spam).
     */
    fun isConnected(): Boolean = webSocket != null && isSetupCompleted.get()

    fun sendLiveScreenFrame(jpegBytes: ByteArray): Boolean {
        if (com.venomai.free.automation.ScreenVisionPrivacyGuard.isScreenVisionBlocked()) return false
        val ws = webSocket ?: return false
        if (!isSetupCompleted.get() || jpegBytes.isEmpty()) return false
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val payload = buildJsonObject {
            put("realtimeInput", buildJsonObject {
                put("video", buildJsonObject {
                    put("data", b64)
                    put("mimeType", "image/jpeg")
                })
            })
        }
        return ws.send(payload.toString())
    }

    fun sendAudioStreamEnd(): Boolean {
        val ws = webSocket ?: return false
        if (!isSetupCompleted.get()) return false
        if (pendingLocalInterruptRotation) {
            activeResponseId = null
            activeChunkIndex = 0
            pendingLocalInterruptRotation = false
        }
        val payload = buildJsonObject {
            put("realtimeInput", buildJsonObject {
                put("audioStreamEnd", true)
            })
        }
        return ws.send(payload.toString())
    }

    fun sendTextMessage(text: String): Boolean {
        val ws = webSocket ?: return false
        if (!isSetupCompleted.get()) return false
        if (NoiseTranscriptFilter.isNoiseOrGhostTranscript(text)) {
            Log.d("GeminiLiveClient", "NoiseTranscriptFilter skipped outgoing text: '$text'")
            return true
        }
        if (pendingLocalInterruptRotation) {
            activeResponseId = null
            activeChunkIndex = 0
            pendingLocalInterruptRotation = false
        }
        val payload = buildJsonObject {
            put("realtimeInput", buildJsonObject { put("text", text) })
        }
        return ws.send(payload.toString())
    }

    /**
     * Injects verified visual/file context into an active Live session with turnComplete = false
     * so follow-up voice questions immediately understand attached images without triggering a
     * duplicate spoken response.
     */
    /**
     * Sends a guaranteed spoken directive via clientContent(turnComplete = true) so even
     * Gemini 3.8 Live with an open PCM mic stream IMMEDIATELY speaks a reaction/announcement!
     */
    fun sendGuaranteedSpokenDirective(directiveText: String): Boolean {
        val ws = webSocket ?: return false
        if (!isSetupCompleted.get() || directiveText.isBlank()) return false
        if (interruptGuard.queueSpokenDirectiveIfGenerating(directiveText)) {
            Log.i("GeminiLiveClient", "Queued spoken directive until turnComplete to avoid mid-turn self-interrupt")
            return true
        }
        if (pendingLocalInterruptRotation) {
            activeResponseId = null
            activeChunkIndex = 0
            pendingLocalInterruptRotation = false
        }
        val payload = buildJsonObject {
            put("clientContent", buildJsonObject {
                put("turns", buildJsonArray {
                    add(buildJsonObject {
                        put("role", LiveModelCapabilities.sanitizeClientContentRole(activeModelId, "user"))
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", directiveText.take(1800)) })
                        })
                    })
                })
                put("turnComplete", true)
            })
        }
        return ws.send(payload.toString())
    }

    /**
     * Sends a turn directive IMMEDIATELY without waiting behind modelGenerating queue.
     * Used strictly after a confirmed standalone user stop/ruko interruption.
     */
    private fun sendImmediateTurnDirective(directiveText: String): Boolean {
        val ws = webSocket ?: return false
        if (!isSetupCompleted.get() || directiveText.isBlank()) return false
        activeResponseId = null
        activeChunkIndex = 0
        pendingLocalInterruptRotation = false
        val payload = buildJsonObject {
            put("clientContent", buildJsonObject {
                put("turns", buildJsonArray {
                    add(buildJsonObject {
                        put("role", LiveModelCapabilities.sanitizeClientContentRole(activeModelId, "user"))
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", directiveText.take(1800)) })
                        })
                    })
                })
                put("turnComplete", true)
            })
        }
        return ws.send(payload.toString())
    }

    fun injectSilentContext(contextText: String): Boolean {
        val ws = webSocket ?: return false
        if (!isSetupCompleted.get() || contextText.isBlank()) return false
        val payload = buildJsonObject {
            put("clientContent", buildJsonObject {
                put("turns", buildJsonArray {
                    add(buildJsonObject {
                        put("role", LiveModelCapabilities.sanitizeClientContentRole(activeModelId, "user"))
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", contextText.take(2400)) })
                        })
                    })
                })
                put("turnComplete", false)
            })
        }
        return ws.send(payload.toString())
    }

    /**
     * Mid-session context update (BidiGenerateContentContextUpdate) — supported only on Gemini 4 Live.
     * Safely returns false on models that do not advertise contextUpdate support.
     */
    fun sendContextUpdate(
        systemInstructionText: String? = null,
        includeTools: Boolean = false,
        nonBlockingTools: Boolean = false
    ): Boolean {
        if (!LiveModelCapabilities.shouldSendContextUpdate(activeModelId)) return false
        val ws = webSocket ?: return false
        if (!isSetupCompleted.get()) return false
        if (systemInstructionText.isNullOrBlank() && !includeTools) return false
        val payload = buildJsonObject {
            put("contextUpdate", buildJsonObject {
                if (!systemInstructionText.isNullOrBlank()) {
                    put("systemInstruction", buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", systemInstructionText.take(4000)) })
                        })
                    })
                }
                if (includeTools) {
                    put(
                        "tools",
                        buildCompactLiveToolsJsonArray(
                            includeGoogleSearch = false,
                            nonBlockingTools = nonBlockingTools,
                            forceNonBlockingAllTools = nonBlockingTools
                        )
                    )
                }
            })
        }
        return ws.send(payload.toString())
    }

    private fun handleServerJson(raw: String, sessionId: Long) {
        if (sessionId != activeSessionId.get()) return
        try {
            val root = json.parseToJsonElement(raw).jsonObject

            if (root.containsKey("setupComplete")) {
                if (isSetupCompleted.compareAndSet(false, true)) {
                    val latency = (System.currentTimeMillis() - connectStartMs).coerceAtLeast(1L)
                    listener.onSetupComplete(sessionId, latency)
                }
                return
            }

            root["sessionResumptionUpdate"]?.jsonObject?.let { sr ->
                val resumable = sr["resumable"]?.jsonPrimitive?.booleanOrNull ?: false
                val newHandle = sr["newHandle"]?.jsonPrimitive?.contentOrNull
                if (resumable && !newHandle.isNullOrBlank()) {
                    com.venomai.free.brain.ContextWindowManager.saveSessionResumptionHandle(newHandle)
                }
            }

            root["goAway"]?.jsonObject?.let { ga ->
                val timeLeft = ga["timeLeft"]?.jsonPrimitive?.contentOrNull
                Log.w("GeminiLiveClient", "Server GoAway received (timeLeft=$timeLeft)")
                listener.onGoAwayReconnectRequested(timeLeft)
            }

            root["usageMetadata"]?.jsonObject?.let { um ->
                val total = um["totalTokenCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                val promptTok = um["promptTokenCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                val respTok = um["responseTokenCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                if (total > 0) {
                    com.venomai.free.brain.ContextWindowManager.recordServerUsageMetadata(total, promptTok, respTok)
                }
            }

            root["toolCallCancellation"]?.jsonObject?.get("ids")?.jsonArray?.let { idsArr ->
                val canceled = interruptGuard.onToolCallCancellation(
                    idsArr.mapNotNull { it.jsonPrimitive.contentOrNull }
                )
                if (canceled.isNotEmpty()) {
                    Log.i("GeminiLiveClient", "toolCallCancellation: $canceled")
                    listener.onToolCallCancellation(sessionId, canceled)
                }
            }

            val parsedCalls = parseFunctionCallsFromJson(raw)
            if (parsedCalls.isNotEmpty()) {
                interruptGuard.onToolCallsReceived(parsedCalls.map { it.id })
                Log.i("GeminiLiveClient", "onToolCalls(${parsedCalls.size}): ${parsedCalls.joinToString { "${it.name}[${it.id}]" }}")
                listener.onToolCalls(parsedCalls)
            }

            val serverContent = root["serverContent"]?.jsonObject ?: return

            val interactionStatus = serverContent["interactionStatus"]?.jsonPrimitive?.contentOrNull
                ?: serverContent["interaction_status"]?.jsonPrimitive?.contentOrNull
            if (!interactionStatus.isNullOrBlank()) {
                lastInteractionStatus = interactionStatus.trim()
                listener.onInteractionStatus(sessionId, lastInteractionStatus!!)
            }

            if (serverContent["interrupted"]?.jsonPrimitive?.booleanOrNull == true) {
                Log.i("GeminiLiveClient", "[BARGE_IN_DIAG] SERVER_INTERRUPTED session=$sessionId activeResponse=$activeResponseId")
                val interruptedId = activeResponseId
                activeResponseId = null
                activeChunkIndex = 0
                activeNoiseTurnSuppressed = false
                synchronized(currentTurnUserTranscript) { currentTurnUserTranscript.clear() }
                currentTurnId.incrementAndGet()
                val canceledTools = interruptGuard.onInterrupted(System.currentTimeMillis())
                if (canceledTools.isNotEmpty()) {
                    listener.onToolCallCancellation(sessionId, canceledTools)
                }
                listener.onInterrupted(sessionId, interruptedId)
            }

            serverContent["inputTranscription"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.let { txt ->
                if (txt.isNotEmpty()) {
                    val nowMs = System.currentTimeMillis()
                    val combinedUtterance = interruptGuard.appendInputTranscriptChunk(txt, nowMs)
                    // Silently drop background shor-sharaba / foreign ASR ghost words (e.g. "qué", "aló", "gracias", "merci", subtitle artifacts)
                    if (NoiseTranscriptFilter.isNoiseOrGhostTranscript(txt) &&
                        NoiseTranscriptFilter.isNoiseOrGhostTranscript(combinedUtterance)
                    ) {
                        activeNoiseTurnSuppressed = true
                        Log.d("GeminiLiveClient", "NoiseTranscriptFilter silently suppressed noise turn: '$txt'")
                        return@let
                    }
                    val wasInterruptedTurn = pendingLocalInterruptRotation || interruptGuard.isWithinRecentInterruptWindow(nowMs)
                    if (pendingLocalInterruptRotation) {
                        activeResponseId = null
                        activeChunkIndex = 0
                        pendingLocalInterruptRotation = false
                    }
                    listener.onInputTranscription(txt)
                    val accumulatedUtterance = synchronized(currentTurnUserTranscript) {
                        val cur = currentTurnUserTranscript.toString()
                        if (cur.isNotEmpty() && txt.startsWith(cur)) {
                            currentTurnUserTranscript.clear()
                            currentTurnUserTranscript.append(txt)
                        } else if (!cur.endsWith(txt)) {
                            if (cur.isNotEmpty() && !cur.endsWith(" ") && !txt.startsWith(" ")) {
                                currentTurnUserTranscript.append(' ')
                            }
                            currentTurnUserTranscript.append(txt)
                        }
                        currentTurnUserTranscript.toString().trim()
                    }
                    if (VoiceIdentityShieldPolicy.isVoiceResetCommand(accumulatedUtterance) &&
                        VoiceIdentityShieldPolicy.canTriggerVoiceReset(lastVoiceResetRequestedAtMs, nowMs)
                    ) {
                        lastVoiceResetRequestedAtMs = nowMs
                        Log.i("GeminiLiveClient", "Voice Identity Shield reset requested via voice: '$accumulatedUtterance'")
                        listener.onVoiceIdentityResetRequested(accumulatedUtterance)
                    }
                    com.venomai.free.brain.HumanVocalActingEngine
                        .resolveLiveVocalDirective(accumulatedUtterance)
                        ?.let { (cueId, directive) ->
                            val turnNow = currentTurnId.get()
                            if (lastVocalCueTurnId != turnNow || lastVocalCueIdForTurn != cueId) {
                                lastVocalCueTurnId = turnNow
                                lastVocalCueIdForTurn = cueId
                                injectSilentContext(directive)
                            }
                        }
                    if (activeGirlfriendModeEnabled) {
                        val turnNow = currentTurnId.get()
                        if (lastAntiRepeatTurnId != turnNow) {
                            vocalReactionTracker.buildAvoidRepeatDirective()?.let { antiRepeatDirective ->
                                lastAntiRepeatTurnId = turnNow
                                injectSilentContext(antiRepeatDirective)
                            }
                        }
                    }
                    if (wasInterruptedTurn &&
                        LiveInterruptGuard.isStandaloneStopUtterance(combinedUtterance) &&
                        interruptGuard.claimStopAckTurn(nowMs)
                    ) {
                        val instruction = "[TURN DIRECTIVE - DO NOT READ ALOUD]: The user just interrupted you to stop by saying: \"$combinedUtterance\". " +
                            "COMPLETELY ABANDON your previous interrupted explanation -- do NOT repeat, summarize, finish, or continue it. " +
                            "Immediately speak ONE very short, fresh, natural acknowledgment matching how the user spoke and your current mood " +
                            "(letting them know you stopped and are listening; improvise natural wording every time, zero fixed phrase), then STOP and wait silently."
                        Log.i("GeminiLiveClient", "Stop-turn override fired for '$combinedUtterance'")
                        sendImmediateTurnDirective(instruction)
                    }
                }
            }

            serverContent["outputTranscription"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.let { txt ->
                if (txt.isNotEmpty()) {
                    if (NoiseTranscriptFilter.isForeignNoiseReply(txt, activeSelectedLanguage)) {
                        activeNoiseTurnSuppressed = true
                        Log.d("GeminiLiveClient", "NoiseTranscriptFilter suppressed foreign noise reply: '$txt'")
                    }
                    if (!activeNoiseTurnSuppressed) {
                        if (activeGirlfriendModeEnabled) {
                            vocalReactionTracker.recordFromAssistantText(txt)
                        }
                        listener.onOutputTranscription(txt)
                    }
                }
            }

            val modelTurn = serverContent["modelTurn"]?.jsonObject
            val parts: JsonArray? = modelTurn?.get("parts")?.jsonArray
            if (parts != null && parts.isNotEmpty() && !activeNoiseTurnSuppressed) {
                interruptGuard.onModelOutputStarted()
                val respId = activeResponseId ?: "s${sessionId}-r${responseSequence.incrementAndGet()}".also {
                    activeResponseId = it
                    activeChunkIndex = 0
                }
                parts.forEach { element ->
                    val partObj: JsonObject = element.jsonObject
                    partObj["inlineData"]?.jsonObject?.let { inlineData ->
                        val dataB64 = inlineData["data"]?.jsonPrimitive?.contentOrNull
                        if (!dataB64.isNullOrEmpty()) {
                            val idx = activeChunkIndex++
                            listener.onAudioChunkReceived(
                                sessionId = sessionId,
                                responseId = respId,
                                chunkIndex = idx,
                                pcmBytes = Base64.decode(dataB64, Base64.DEFAULT)
                            )
                        }
                    }
                    partObj["text"]?.jsonPrimitive?.contentOrNull?.let { txt ->
                        if (txt.isNotBlank()) listener.onModelTextPart(txt)
                    }
                }
            }

            if (serverContent["generationComplete"]?.jsonPrimitive?.booleanOrNull == true) {
                interruptGuard.onGenerationComplete()
                listener.onGenerationComplete(sessionId, activeResponseId)
            }

            if (serverContent["turnComplete"]?.jsonPrimitive?.booleanOrNull == true) {
                val completedId = activeResponseId
                activeResponseId = null
                activeChunkIndex = 0
                activeNoiseTurnSuppressed = false
                currentTurnId.incrementAndGet()
                val queuedDirectives = interruptGuard.onTurnComplete()
                listener.onTurnComplete(sessionId, completedId)
                queuedDirectives.forEach { directive ->
                    sendGuaranteedSpokenDirective(directive)
                }
            }

            serverContent["groundingMetadata"]?.jsonObject?.let { gm ->
                val queries = gm["webSearchQueries"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { q -> q.isNotEmpty() } }
                    .orEmpty()
                val sources = gm["groundingChunks"]?.jsonArray?.mapNotNull { chunk ->
                    val web = chunk.jsonObject["web"]?.jsonObject ?: return@mapNotNull null
                    val url = web["uri"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (!url.startsWith("https://") && !url.startsWith("http://")) return@mapNotNull null
                    val title = web["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        .ifBlank { url.removePrefix("https://").removePrefix("http://").substringBefore("/") }
                    SearchSourceLink(title = title, url = url)
                }.orEmpty().distinctBy { it.url }.take(5)
                if (queries.isNotEmpty() || sources.isNotEmpty()) {
                    listener.onGroundingMetadata(queries, sources)
                }
            }
        } catch (e: Exception) {
            Log.w("GeminiLiveClient", "handleIncomingFrame parse failed", e)
        }
    }

    private fun mapCloseReason(code: Int, reason: String): String {
        val safeReason = sanitizeErrorText(reason, "")
        return when {
            safeReason.contains("API key", ignoreCase = true) ->
                "Session rejected: invalid or restricted Gemini API key."
            code == 1007 && safeReason.isNotBlank() ->
                "Setup rejected by Gemini Live API (1007): $safeReason"
            code == 1007 ->
                "Setup rejected by Gemini Live API (1007). Incompatible model configuration."
            code == 1008 && safeReason.isNotBlank() ->
                "Session rejected (1008): $safeReason"
            code == 1008 ->
                "Session rejected by Gemini API (1008). Check your API key, quota, or Live model."
            safeReason.isNotBlank() -> safeReason
            code == 1000 -> "Offline"
            else -> "Connection closed (code $code)."
        }
    }

    fun disconnect() {
        activeSessionId.incrementAndGet()
        activeResponseId = null
        activeChunkIndex = 0
        interruptGuard.reset()
        synchronized(currentTurnUserTranscript) { currentTurnUserTranscript.clear() }
        lastVoiceResetRequestedAtMs = 0L
        isExplicitClose.set(true)
        isSetupCompleted.set(false)
        try { webSocket?.close(1000, "Client closed") } catch (_: Exception) {}
        webSocket = null
    }

    companion object {
        private val KEY_QUERY_REGEX = Regex("""([?&]key=)[^&\s]+""", RegexOption.IGNORE_CASE)

        /**
         * Returns the exact per-model thinkingConfig supported by the Gemini Live v1beta API:
         * - gemini-2.5-flash-native-audio-preview-12-2025: thinkingBudget = 0 (disables 10-25s hidden thinking)
         * - gemini-3.1-flash-live-preview: thinkingLevel = "MINIMAL" (lowest latency)
         * - gemini-3.8-live-extended-thinking: thinkingLevel = "LOW" (MINIMAL is rejected with 1007)
         * - gemini-4-live: null (omitted = Fast Default Mode, 3x faster Time to First Audio)
         * - gemini-3.8-live: null (thinkingConfig unsupported on 3.8 Live; omitting avoids 1007)
         */
        /**
         * Returns true for Gemini Live GA / 3.8 Live / Gemini 4 Live family models that use native calibrated
         * telephony VAD and default native-audio temperature (omitting legacy overrides prevents
         * 1007 setup errors and stuck ACTIVITY_START turns).
         */
        fun isNextGenNativeVadModel(modelId: String): Boolean {
            return LiveModelCapabilities.resolve(modelId).supportsNativeTelephonyVad
        }

        fun buildThinkingConfigForModel(
            modelId: String,
            requestedLevel: LiveThinkingLevel? = null
        ): JsonObject? {
            val map = LiveModelCapabilities.resolveThinkingConfigMap(modelId, requestedLevel) ?: return null
            return buildJsonObject {
                map.forEach { (k, v) ->
                    when (v) {
                        is Number -> put(k, JsonPrimitive(v))
                        is Boolean -> put(k, JsonPrimitive(v))
                        else -> put(k, JsonPrimitive(v.toString()))
                    }
                }
            }
        }

        fun sanitizeErrorText(raw: String, apiKey: String = ""): String {
            var cleaned = raw.trim()
            if (apiKey.isNotBlank()) {
                cleaned = cleaned.replace(apiKey, "[REDACTED]")
            }
            return cleaned.replace(KEY_QUERY_REGEX, "$1[REDACTED]")
        }

        fun buildDeviceAndMemoryDeclarations(): List<JsonObject> = listOf(
            buildJsonObject {
                put("name", "set_torch")
                put("description", "Turn the phone rear camera torch / flashlight / light on or off whenever the user asks.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("on", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to turn torch on, false to turn it off")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("on")) })
                })
            },
            buildJsonObject {
                put("name", "get_time")
                put("description", "Get the exact real-time current device clock (hours, minutes, seconds, AM/PM, timezone, and date). MUST be called fresh every single time the user asks for the time or date; NEVER guess or reuse earlier times.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {})
                })
            },
            buildJsonObject {
                put("name", "get_battery")
                put("description", "Get the phone's exact battery percentage, charging state, and charger type (AC/USB/wireless). Always call this when asked about battery.")
            },
            buildJsonObject {
                put("name", "open_app")
                put("description", "Open any installed app on the user's phone by name (WhatsApp, Camera, Chrome, etc.).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("name", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Name of the app to open")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("name")) })
                })
            },
            buildJsonObject {
                put("name", "set_volume")
                put("description", "Set volume 0-100% for media, ring, alarm, notification, call, or all.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("percent", buildJsonObject {
                            put("type", "NUMBER")
                            put("description", "Volume percent 0-100")
                        })
                        put("stream", buildJsonObject {
                            put("type", "STRING")
                            put("description", "media|ring|alarm|notification|call")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("percent")) })
                })
            },
            buildJsonObject {
                put("name", "play_youtube")
                put("description", "Search & play a song/video on YouTube, control playback, or subscribe (with notification bell set to All) / unsubscribe a YouTube channel.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Action: 'play' (default), 'play_random_hindi', 'subscribe_channel' (auto-subscribes + sets bell to All), 'unsubscribe_channel' (requires confirm=true), 'pause', 'resume', 'next', 'previous', or 'stop'")
                        })
                        put("query", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Song/video name or YouTube channel name (e.g. 'MrBeast')")
                        })
                        put("confirm", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "Set true ONLY after user confirms 'unsubscribe_channel'")
                        })
                    })
                    put("required", buildJsonArray { })
                })
            },
            buildJsonObject {
                put("name", "send_whatsapp_ai_voice_note")
                put("description", "Record and send a real WhatsApp audio voice note by holding the mic button, locking, and speaking with Venom AI own voice (NOT text).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("recipient", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Contact name or phone number")
                        })
                        put("spoken_script", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Natural concise message Venom AI will speak into the WhatsApp voice note")
                        })
                        put("tone", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional tone: Auto Active, Contact-Aware, or explicit tone")
                        })
                        put("direct_send", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true when user explicitly says turant/direct/seedha bhej do")
                        })
                    })
                    put("required", buildJsonArray {
                        add(JsonPrimitive("recipient"))
                        add(JsonPrimitive("spoken_script"))
                    })
                })
            },
            buildJsonObject {
                put("name", "send_whatsapp_message")
                put("description", "Send a WhatsApp message automatically via Android Accessibility to a contact or phone number.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("recipient", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Contact name or phone number")
                        })
                        put("message", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Message text to send, or empty string to just open the WhatsApp chat")
                        })
                        put("confirm", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true after user explicitly confirmed sending the WhatsApp message")
                        })
                    })
                    put("required", buildJsonArray {
                        add(JsonPrimitive("recipient"))
                    })
                })
            },
            buildJsonObject {
                put("name", "remember")
                put("description", "Save a lasting fact, preference, habit, personality/nature insight, goal, or important detail about the user into categorized long-term memory. Proactively use this whenever Smart Auto-Memory is active and the user shares something genuinely meaningful or lasting.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("fact", buildJsonObject {
                            put("type", "STRING")
                            put("description", "One clear sentence describing the fact to remember")
                        })
                        put("category", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional category: Personal, Preferences, Work, Important, or General")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("fact")) })
                })
            },
            buildJsonObject {
                put("name", "forget")
                put("description", "Remove saved memories matching a topic or fact when the user asks to forget something.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("about", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Topic or keyword to forget")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("about")) })
                })
            },
            buildJsonObject {
                put("name", "admin_system_audit")
                put("description", "EXCLUSIVE MASTER ADMIN TOOL: Run a full live Venom AI system health audit (0-100 score, permissions, RTDB sync, device telemetry, errors, token budget) and prioritized app improvement suggestions.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {})
                })
            },
            buildJsonObject {
                put("name", "admin_inspect_logs")
                put("description", "EXCLUSIVE MASTER ADMIN TOOL: Inspect and filter recent runtime, error, WebSocket, or API logs with sensitive keys redacted.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("filter", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Filter keyword such as 'error', 'LIVE', 'RTDB', 'AUTH', 'AUTO_MEMORY', or 'all'.")
                        })
                        put("limit", buildJsonObject {
                            put("type", "INTEGER")
                            put("description", "Maximum log entries to return (default 15).")
                        })
                    })
                })
            },
            buildJsonObject {
                put("name", "admin_feature_lab")
                put("description", "EXCLUSIVE MASTER ADMIN TOOL: Inspect or toggle Admin Experimental Lab controls (verbose_logging, preview_plan: ADMIN|FREE|PRO|MAX, force_refresh_rtdb, add_roadmap_idea).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "One of: status, set_verbose_logging, set_plan_preview, force_refresh_rtdb, add_roadmap_idea.")
                        })
                        put("value", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional value (e.g. 'true'/'false', 'FREE'/'PRO'/'MAX'/'ADMIN', or roadmap idea title).")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("action")) })
                })
            },
            buildJsonObject {
                put("name", "admin_user_plan_inspector")
                put("description", "EXCLUSIVE MASTER ADMIN TOOL: Inspect live Firebase RTDB plans catalog, free tier daily limits, feature flags, and current user entitlement matrix.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {})
                })
            },
            buildJsonObject {
                put("name", "admin_export_diagnostics")
                put("description", "EXCLUSIVE MASTER ADMIN TOOL: Generate a clean redacted diagnostic JSON snapshot of Venom AI health, telemetry, and findings.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {})
                })
            },
            buildJsonObject {
                put("name", "search_past_sessions")
                put("description", "Search across all previous local Text Chat and Live Voice sessions to recall exact past conversations, topics, promises, or details. Pass a keyword/topic in query, or pass 'recent' to browse recent sessions.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("query", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Keyword, topic, person, or phrase to search in past sessions (or 'recent' to list latest sessions).")
                        })
                        put("limit", buildJsonObject {
                            put("type", "INTEGER")
                            put("description", "Optional maximum matching sessions to return (default 5).")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("query")) })
                })
            },
            buildJsonObject {
                put("name", "list_memories")
                put("description", "List saved facts remembered about the user, optionally filtered by category (Personal, Preferences, Work, Important, General).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("category", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional category filter: Personal, Preferences, Work, Important, or General")
                        })
                    })
                })
            },
            buildJsonObject {
                put("name", "set_wifi")
                put("description", "Turn Wi-Fi on or off, or open the Wi-Fi system panel on Android 10+ where direct toggling is restricted.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("on", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to turn Wi-Fi on, false to turn Wi-Fi off")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("on")) })
                })
            },
            buildJsonObject {
                put("name", "get_wifi_status")
                put("description", "Check whether Wi-Fi is ON or OFF and return the connected Wi-Fi network name if available.")
            },
            buildJsonObject {
                put("name", "set_bluetooth")
                put("description", "Turn Bluetooth on or off, or open the system Bluetooth prompt/settings when restricted by Android.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("on", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to turn Bluetooth on, false to turn Bluetooth off")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("on")) })
                })
            },
            buildJsonObject {
                put("name", "get_bluetooth_status")
                put("description", "Check whether Bluetooth is ON or OFF and return connected device names if available.")
            },
            buildJsonObject {
                put("name", "set_brightness")
                put("description", "Set the phone's screen brightness to a percentage from 0 to 100.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("percent", buildJsonObject {
                            put("type", "NUMBER")
                            put("description", "Target screen brightness percentage from 0 to 100")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("percent")) })
                })
            },
            buildJsonObject {
                put("name", "get_brightness")
                put("description", "Get the phone's current screen brightness percentage and auto/manual mode.")
            },
            buildJsonObject {
                put("name", "set_dnd")
                put("description", "Enable or disable Do Not Disturb (DND) or Silent mode on the phone.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("enabled", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to turn DND on, false to turn DND off")
                        })
                        put("mode", buildJsonObject {
                            put("type", "STRING")
                            put("description", "DND mode: priority, total_silence, or alarms_only")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("enabled")) })
                })
            },
            buildJsonObject {
                put("name", "get_dnd_status")
                put("description", "Check the actual current Do Not Disturb (DND) mode on the phone.")
            },
            buildJsonObject {
                put("name", "search_contact")
                put("description", "Search the user's phone contacts by name (case-insensitive, partial/fuzzy matching) and return matching full names with last 4 digits.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("name", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Contact name to search for")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("name")) })
                })
            },
            buildJsonObject {
                put("name", "call_contact")
                put("description", "Place a phone call to a contact or phone number. Always require explicit user confirmation (confirm=true) before calling.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("name", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Contact full name or phone number to call")
                        })
                        put("confirm", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true ONLY after the user explicitly confirmed calling this contact; false to look up and ask confirmation first")
                        })
                    })
                    put("required", buildJsonArray {
                        add(JsonPrimitive("name"))
                        add(JsonPrimitive("confirm"))
                    })
                })
            },
            buildJsonObject {
                put("name", "get_recent_notifications")
                put("description", "Read up to 10 recent phone notifications (app name, title, and safe text). Always call this when asked about notifications.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("include_messaging_content", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "Set true ONLY when the user explicitly asks to read message text from WhatsApp or other messaging apps; otherwise false")
                        })
                    })
                })
            },
            buildJsonObject {
                put("name", "manage_favorite_contacts")
                put("description", "Add, search, update, delete, or list saved Favorite Contacts including nicknames, relationships, custom AI instructions, and rules.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Operation: 'list', 'search', 'add', 'update', or 'delete'")
                        })
                        put("query", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Name, nickname, or relationship to search, update, or delete")
                        })
                        put("name", buildJsonObject { put("type", "STRING") })
                        put("phone", buildJsonObject { put("type", "STRING") })
                        put("whatsappNumber", buildJsonObject { put("type", "STRING") })
                        put("relationship", buildJsonObject { put("type", "STRING") })
                        put("nickname", buildJsonObject { put("type", "STRING") })
                        put("labels", buildJsonObject { put("type", "STRING") })
                        put("aiInstructions", buildJsonObject { put("type", "STRING") })
                        put("aiRules", buildJsonObject { put("type", "STRING") })
                        put("confirm", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true ONLY after explicit user confirmation for delete")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("action")) })
                })
            },
            buildJsonObject {
                put("name", "run_website")
                put("description", "Start, stop, refresh, check status, or open in Chrome the active generated Build Studio website on local HTTP server (127.0.0.1).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Operation: 'start', 'stop', 'refresh', 'open_chrome', or 'status'")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("action")) })
                })
            },
            buildJsonObject {
                put("name", "screenshot_capture_tool")
                put("description", "Take a screenshot of the phone screen now using Accessibility Service (e.g. 'screenshot lo', 'take screenshot').")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {})
                })
            },
            buildJsonObject {
                put("name", "battery_saver_mode_tool")
                put("description", "Check Battery Saver status and open system Battery Saver settings (handles 'battery saver on/off karo').")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("enabled", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "Optional requested ON (true) or OFF (false) state")
                        })
                    })
                })
            },
            buildJsonObject {
                put("name", "dark_mode_tool")
                put("description", "Toggle app Dark Mode or Light Mode immediately (handles Hinglish/typos like 'dark mode', 'dake mode', 'light mode', 'dark mode band karo').")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("enabled", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true for Dark Mode ON, false for Light Mode")
                        })
                        put("openSystemSettings", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to also open system Display Settings")
                        })
                    })
                })
            },
            buildJsonObject {
                put("name", "mute_on_off_tool")
                put("description", "Mute or unmute the phone ringer and media volume ('phone mute karo', 'unmute karo').")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("mute", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to mute, false to unmute")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("mute")) })
                })
            },
            buildJsonObject {
                put("name", "lock_screen_tool")
                put("description", "Lock the phone screen ('screen lock karo') or explain OS unlock restrictions and open Security Settings ('unlock').")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "'lock' or 'unlock'")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("action")) })
                })
            },
            buildJsonObject {
                put("name", "reading_mode_tool")
                put("description", "Turn Eye-Comfort Reading Mode warm amber filter ON or OFF ('reading mode on/off karo', 'eye comfort').")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("enabled", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to enable Reading Mode, false to disable")
                        })
                        put("openSystemSettings", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to also open system Night Display settings")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("enabled")) })
                })
            },
            buildJsonObject {
                put("name", "vibrate_mode_tool")
                put("description", "Turn phone Vibrate Mode ON or switch back to Normal Ringer ('vibrate mode on/off karo').")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("enabled", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true for Vibrate Mode, false for Normal Ringer")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("enabled")) })
                })
            },
            buildJsonObject {
                put("name", "ultra_battery_saver_mode_tool")
                put("description", "Turn Venom Ai Ultra Battery Saver ON or OFF and optionally set auto-threshold percentage (5 to 50).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("enabled", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to enable Ultra Battery Saver, false to disable")
                        })
                        put("thresholdPercent", buildJsonObject {
                            put("type", "INTEGER")
                            put("description", "Optional auto-activation battery threshold percentage (5..50)")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("enabled")) })
                })
            },
            buildJsonObject {
                put("name", "lock_orientation_mode_tool")
                put("description", "Lock screen orientation or enable auto-rotate ('screen rotation lock karo', 'auto rotate on karo').")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("locked", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to lock orientation, false for auto-rotate")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("locked")) })
                })
            },
            buildJsonObject {
                put("name", "web_search_tool")
                put("description", "Log and perform a web search for real-time news, scores, prices, or current facts (free for all plans).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("query", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Search query")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("query")) })
                })
            },
            buildJsonObject {
                put("name", "set_ui_design_tool")
                put("description", "Switch Venom Ai full-app UI/UX design theme (12 PRO themes like Cyberpunk HUD, Liquid Glass, Royal Gold, Obsidian, Matrix, Synthwave, Arctic Frost, or Default Clay).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("theme", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Theme name or id (or 'list' to list all themes, 'default' to reset)")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("theme")) })
                })
            },
            buildJsonObject {
                put("name", "read_screen_tool")
                put("description", "Read current Android screen text, buttons, and interactive elements via Accessibility Vision.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("max_elements", buildJsonObject {
                            put("type", "INTEGER")
                            put("description", "Max UI elements to return (default 45)")
                        })
                    })
                })
            },
            buildJsonObject {
                put("name", "screen_action_tool")
                put("description", "Perform accurate actions on screen: tap (by label, #index, or x/y; disambiguates if 2+ same-name buttons exist), long_press, type, scroll (up/down/left/right x count), scroll_and_tap (scroll until button appears then tap), back, home, or recents.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "tap, long_press, type, scroll, scroll_and_tap, back, home, recents") })
                        put("target_label", buildJsonObject { put("type", "STRING"); put("description", "Visible button/field label or '#N' index from read_screen_tool / disambiguation") })
                        put("text", buildJsonObject { put("type", "STRING"); put("description", "Text to type when action=type") })
                        put("direction", buildJsonObject { put("type", "STRING"); put("description", "down (reveal content below / next Reel), up (reveal content above), left, right") })
                        put("count", buildJsonObject { put("type", "INTEGER"); put("description", "Repeat count for scroll (e.g. 3 for '3 baar neeche scroll karo') or max scrolls for scroll_and_tap") })
                        put("x", buildJsonObject { put("type", "INTEGER"); put("description", "Optional X coordinate") })
                        put("y", buildJsonObject { put("type", "INTEGER"); put("description", "Optional Y coordinate") })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("action")) })
                })
            },
            buildJsonObject {
                put("name", "hardware_control_gateway")
                put("description", "Advanced hardware control: flashlight (on/off/sos), volume (per stream: media/ring/alarm/call/notification), dnd (priority/alarms/total_silence/off), app_launcher (Hinglish/English app aliases).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("tool", buildJsonObject { put("type", "STRING"); put("description", "flashlight, volume, dnd, app_launcher") })
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "Action such as on, off, sos, up, down, status, mute, max, priority, alarms") })
                        put("stream", buildJsonObject { put("type", "STRING"); put("description", "media, ring, alarm, call, notification") })
                        put("percent", buildJsonObject { put("type", "INTEGER"); put("description", "Volume percentage 0..100") })
                        put("app_name", buildJsonObject { put("type", "STRING"); put("description", "App name or alias (yt, wa, insta, gpay, maps)") })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("tool")) })
                })
            },
            buildJsonObject {
                put("name", "communication_sos_gateway")
                put("description", "Communication & safety gateway: create_contact, search_contacts, read_notifications, dismiss_notification, send_sms, emergency_sos (GPS + Maps SMS + Call with confirmation).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("tool", buildJsonObject { put("type", "STRING"); put("description", "create_contact, search_contacts, read_notifications, dismiss_notification, send_sms, emergency_sos") })
                        put("name", buildJsonObject { put("type", "STRING"); put("description", "Contact name") })
                        put("phone", buildJsonObject { put("type", "STRING"); put("description", "Phone number") })
                        put("email", buildJsonObject { put("type", "STRING"); put("description", "Optional email") })
                        put("query", buildJsonObject { put("type", "STRING"); put("description", "Search query") })
                        put("app_name", buildJsonObject { put("type", "STRING"); put("description", "App filter or target") })
                        put("target", buildJsonObject { put("type", "STRING"); put("description", "Notification key, app name, or 'all'") })
                        put("message", buildJsonObject { put("type", "STRING"); put("description", "SMS body text") })
                        put("direct_send", buildJsonObject { put("type", "BOOLEAN"); put("description", "True to send SMS directly when permitted") })
                        put("emergency_number", buildJsonObject { put("type", "STRING"); put("description", "Emergency number to dial (default 112)") })
                        put("confirmed", buildJsonObject { put("type", "BOOLEAN"); put("description", "True only after explicit user SOS confirmation") })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("tool")) })
                })
            },
            buildJsonObject {
                put("name", "productivity_media_gateway")
                put("description", "Productivity, local SQLite organizers, ML Kit QR/OCR & media: set_alarm, set_timer, schedule_reminder, create_calendar_event, add_expense, expense_summary, add_note, search_notes, log_habit, list_habits, scan_qr, scan_ocr, media_control, voice_recorder, ambient_noise.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("tool", buildJsonObject { put("type", "STRING"); put("description", "Tool name from description") })
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "play/pause/next/previous/start/stop") })
                        put("title", buildJsonObject { put("type", "STRING"); put("description", "Event, reminder, note, or habit title") })
                        put("message", buildJsonObject { put("type", "STRING"); put("description", "Reminder or note message") })
                        put("content", buildJsonObject { put("type", "STRING"); put("description", "Note body content") })
                        put("label", buildJsonObject { put("type", "STRING"); put("description", "Alarm or timer label") })
                        put("hour", buildJsonObject { put("type", "INTEGER"); put("description", "Alarm hour 0..23") })
                        put("minute", buildJsonObject { put("type", "INTEGER"); put("description", "Alarm minute 0..59") })
                        put("seconds", buildJsonObject { put("type", "INTEGER"); put("description", "Timer duration in seconds") })
                        put("delay_minutes", buildJsonObject { put("type", "INTEGER"); put("description", "Reminder delay in minutes") })
                        put("amount", buildJsonObject { put("type", "NUMBER"); put("description", "Expense amount") })
                        put("currency", buildJsonObject { put("type", "STRING"); put("description", "Currency code e.g. INR, USD") })
                        put("category", buildJsonObject { put("type", "STRING"); put("description", "Expense category") })
                        put("note", buildJsonObject { put("type", "STRING"); put("description", "Expense note") })
                        put("days", buildJsonObject { put("type", "INTEGER"); put("description", "Days window for expense_summary") })
                        put("query", buildJsonObject { put("type", "STRING"); put("description", "Search query for notes") })
                        put("habit", buildJsonObject { put("type", "STRING"); put("description", "Habit name to log") })
                        put("mode", buildJsonObject { put("type", "STRING"); put("description", "Ambient noise mode: rain, brown, white, focus") })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("tool")) })
                })
            },
            buildJsonObject {
                put("name", "weather_travel_gateway")
                put("description", "Weather, travel & translation: weather_aqi (live temperature + AQI), nearby_places (Maps search), save_parking (save GPS), find_parking (navigate back), translate_voice (20+ languages).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("tool", buildJsonObject { put("type", "STRING"); put("description", "weather_aqi, nearby_places, save_parking, find_parking, translate_voice") })
                        put("city", buildJsonObject { put("type", "STRING"); put("description", "City name for weather_aqi") })
                        put("query", buildJsonObject { put("type", "STRING"); put("description", "Place search query for nearby_places") })
                        put("label", buildJsonObject { put("type", "STRING"); put("description", "Parking label") })
                        put("note", buildJsonObject { put("type", "STRING"); put("description", "Parking floor/pillar note") })
                        put("text", buildJsonObject { put("type", "STRING"); put("description", "Text to translate") })
                        put("target_language", buildJsonObject { put("type", "STRING"); put("description", "Target language for translation") })
                        put("source_language", buildJsonObject { put("type", "STRING"); put("description", "Optional source language") })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("tool")) })
                })
            },
            buildJsonObject {
                put("name", "get_device_info")
                put("description", "Get real-time phone hardware & system info: model, Android version, free/total RAM, battery temperature & health, screen resolution, and uptime.")
                put("parameters", buildJsonObject { put("type", "OBJECT"); put("properties", buildJsonObject {}) })
            },
            buildJsonObject {
                put("name", "get_storage_info")
                put("description", "Get exact internal storage (free/used/total GB, %), optional full category breakdown (Downloads, Photos, Videos, Audio, Documents, Venom cache), largest files, and cleanup tips.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "status (fast summary) or analyze (full breakdown & largest files)") })
                    })
                })
            },
            buildJsonObject {
                put("name", "auto_update_app")
                put("description", "Control hands-free Venom AI auto-update & auto-install without confirmation: enable, disable, enable_auto_install, disable_auto_install, run_now, or status.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Action: enable, disable, enable_auto_install, disable_auto_install, run_now, or status.")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("action")) })
                })
            },
            buildJsonObject {
                put("name", "proactive_screen_companion")
                put("description", "Control Screen Vision + 4-side neon glow: start_watch ('screen dekho'), stop_watching ('screen dekhna band karo' — ONLY stops screen watching, KEEPS MIC & VOICE 100% ON). Use sleep ONLY if user explicitly says 'so jaao / go to sleep'. wake_up wakes up.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Action: start_watch, sleep, wake_up, stop_watching, or status.")
                        })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("action")) })
                })
            },
            buildJsonObject {
                put("name", "get_network_info")
                put("description", "Get live internet/network info: 5G/4G/Wi-Fi type, Wi-Fi link speed Mbps, signal quality, metered status, and local IP.")
                put("parameters", buildJsonObject { put("type", "OBJECT"); put("properties", buildJsonObject {}) })
            },
            buildJsonObject {
                put("name", "set_screen_timeout")
                put("description", "Set or read screen sleep timeout (15s to 30m). Pass seconds/minutes or action='status'.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("seconds", buildJsonObject { put("type", "INTEGER"); put("description", "Timeout in seconds (15..1800)") })
                        put("minutes", buildJsonObject { put("type", "INTEGER"); put("description", "Timeout in minutes (1..30)") })
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "Optional 'status' to read current timeout") })
                    })
                })
            },
            buildJsonObject {
                put("name", "set_stream_volume")
                put("description", "Set or read individual audio stream volume: media, ringtone, alarm, notification, or call.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("stream", buildJsonObject { put("type", "STRING"); put("description", "media, ringtone, alarm, notification, or call") })
                        put("percent", buildJsonObject { put("type", "INTEGER"); put("description", "Target volume 0..100 (omit or -1 to read current)") })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("stream")) })
                })
            },
            buildJsonObject {
                put("name", "open_system_settings_panel")
                put("description", "Open native Android quick panels or settings: wifi, internet, hotspot, bluetooth, battery, display, sound, accessibility, app_info.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("panel", buildJsonObject { put("type", "STRING"); put("description", "wifi, internet, hotspot, bluetooth, battery, display, sound, accessibility, app_info") })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("panel")) })
                })
            },
            buildJsonObject {
                put("name", "audio_routing_and_bt_info")
                put("description", "Check connected Bluetooth device name & battery level, or switch audio output to speaker, bluetooth, or earpiece.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "info, speaker, bluetooth, or earpiece") })
                    })
                })
            },
            buildJsonObject {
                put("name", "smart_thermal_cooling_guard")
                put("description", "Analyze live phone temperature (°C), OS thermal status, 10s thermal headroom, battery health/voltage, charging source & RAM load, get real cooling tips, or run Venom cool-down.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "status, analyze, cool_now, or resume") })
                    })
                })
            },
            buildJsonObject {
                put("name", "deep_phone_scan")
                put("description", "Deep A-to-Z real phone scan: SHA-256 duplicate finder (wasted MB/GB), large files, leftover APKs, empty folders, storage breakdown, battery/temp/RAM/network ping, and installed apps. Zero auto-delete.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "scan, status, or cancel") })
                    })
                })
            },
            buildJsonObject {
                put("name", "find_manage_file")
                put("description", "Fast Termux-style file manager: search, open, list, mkdir, copy, move/rename, or confirm-gated delete. Pass exact_path for instant zero-scan ops. Never deletes without explicit user confirmation.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("file_name", buildJsonObject { put("type", "STRING"); put("description", "File name or folder path") })
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "search, open, delete, list, mkdir, copy, move, or rename") })
                        put("exact_path", buildJsonObject { put("type", "STRING"); put("description", "Exact file/folder path for instant execution") })
                        put("target_path", buildJsonObject { put("type", "STRING"); put("description", "Destination path for copy, move, or rename") })
                        put("confirmed", buildJsonObject { put("type", "BOOLEAN"); put("description", "Must be true ONLY after user explicitly confirms delete/move") })
                        put("protected_double_confirmed", buildJsonObject { put("type", "BOOLEAN"); put("description", "Extra confirmation required for Protected Zones") })
                    })
                    put("required", buildJsonArray { add("file_name") })
                })
            },
            buildJsonObject {
                put("name", "task_queue_gateway")
                put("description", "Manage ordered read-only task queue (queue_add, queue_status, queue_pause, queue_resume, queue_skip, queue_cancel). Free=2, Pro=10, Max=20 steps. Risky steps blocked pending confirm.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "queue_add, queue_status, queue_pause, queue_resume, queue_skip, or queue_cancel") })
                        put("steps", buildJsonObject { put("type", "STRING"); put("description", "Comma-separated step types: get_battery, get_device_info, get_storage_info, get_network_info, smart_thermal_cooling_guard") })
                    })
                    put("required", buildJsonArray { add("action") })
                })
            },
            buildJsonObject {
                put("name", "game_mode_vision")
                put("description", "On-demand Smart Game Coach (Free Fire, BGMI, COD Mobile): adaptive ~1.2 FPS screen watch, 42°C auto-pause thermal guard, Ghost Pass-Through touch lock, and ultra-short 1-line tactical callouts.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "start, stop, status, ghost_on, or ghost_off") })
                        put("game_name", buildJsonObject { put("type", "STRING"); put("description", "Game name e.g. Free Fire, BGMI, COD Mobile") })
                        put("ghost_touch", buildJsonObject { put("type", "BOOLEAN"); put("description", "Enable Ghost Pass-Through overlay touch lock") })
                        put("question", buildJsonObject { put("type", "STRING"); put("description", "Optional tactical question") })
                    })
                })
            },
            buildJsonObject {
                put("name", "get_calendar_agenda")
                put("description", "Read real Android Calendar events (today, tomorrow, week) OR create a new Android Calendar event directly (action='create').")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "read (default) or create") })
                        put("range", buildJsonObject { put("type", "STRING"); put("description", "today, tomorrow, or week (when action='read')") })
                        put("title", buildJsonObject { put("type", "STRING"); put("description", "Event title (when action='create')") })
                        put("start_minutes_from_now", buildJsonObject { put("type", "INTEGER"); put("description", "Minutes from now to start event (when action='create', default 60)") })
                        put("duration_minutes", buildJsonObject { put("type", "INTEGER"); put("description", "Duration in minutes (when action='create', default 30)") })
                    })
                })
            },
            buildJsonObject {
                put("name", "morning_daily_briefing")
                put("description", "Generate a 1-shot real Morning Daily Briefing combining live time, battery/temperature, network status, today's calendar agenda, and reminders.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {})
                })
            },
            buildJsonObject {
                put("name", "focus_pomodoro_coach")
                put("description", "Start, pause, resume, stop, or check a real Focus Pomodoro timer with automatic Gemini Live voice break/resume coaching.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "start, pause, resume, stop, or status") })
                        put("focus_minutes", buildJsonObject { put("type", "INTEGER"); put("description", "Optional focus duration in minutes (default 25)") })
                        put("break_minutes", buildJsonObject { put("type", "INTEGER"); put("description", "Optional break duration in minutes (default 5)") })
                        put("task", buildJsonObject { put("type", "STRING"); put("description", "Optional task name to focus on") })
                    })
                })
            },
            buildJsonObject {
                put("name", "save_chat_or_meeting_summary_doc")
                put("description", "Save a structured chat or meeting summary as a real .md or .txt file in Documents/VenomAI_Summaries.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("title", buildJsonObject { put("type", "STRING"); put("description", "Document title") })
                        put("content", buildJsonObject { put("type", "STRING"); put("description", "Full summary body text") })
                        put("format", buildJsonObject { put("type", "STRING"); put("description", "md or txt (default md)") })
                    })
                    put("required", buildJsonArray { add("title"); add("content") })
                })
            },
            buildJsonObject {
                put("name", "smart_voice_scheduled_reminder")
                put("description", "Schedule, list, or cancel a real timed Gemini Live voice reminder (fires in Gemini Live voice, never local TTS).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject { put("type", "STRING"); put("description", "schedule, list, or cancel") })
                        put("message", buildJsonObject { put("type", "STRING"); put("description", "What to remind the user about") })
                        put("delay_minutes", buildJsonObject { put("type", "INTEGER"); put("description", "Delay in minutes") })
                        put("delay_seconds", buildJsonObject { put("type", "INTEGER"); put("description", "Delay in seconds (for short reminders)") })
                        put("id", buildJsonObject { put("type", "STRING"); put("description", "Reminder ID when cancelling") })
                    })
                })
            },
            buildJsonObject {
                put("name", "get_exact_location")
                put("description", "Get the user's exact fresh current GPS location including village/locality, city, and state. Trigger on phrases like 'main abhi kis jagah par hu', 'mera exact location batao', 'where am I right now', 'konse gaon mein hu', 'my current village'. Never use stale/cached coordinates; if GPS or permission is off, honestly report it.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {})
                })
            }
        )

        fun getLiveDeclaredToolNames(): List<String> =
            (buildDeviceAndMemoryDeclarations() +
                AppToolRegistry.buildFunctionDeclarationsList() +
                buildOverlayAndEdgeToolDeclarations() +
                buildTaskAgentAndTerminalToolDeclarations())
                .mapNotNull { it["name"]?.jsonPrimitive?.contentOrNull?.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

        fun getTotalDeclaredToolCount(): Int = getLiveDeclaredToolNames().size

        fun buildDynamicToolInventorySummary(): String {
            val allNames = getLiveDeclaredToolNames()
            val count = allNames.size
            val orbCount = com.venomai.free.data.model.OrbStyle.entries.size
            return "[LIVE TOOL & CAPABILITY INVENTORY — AUTO-SYNCED, AUTHORITATIVE]\n" +
                "Total Active Declared Function Tools: $count (+ native Google Search live web grounding = ${count + 1} top-level capabilities, plus multi-action category gateways covering 35+ sub-tools across hardware, screen vision/automation, communication/SOS, productivity/media, and weather/travel).\n" +
                "CRITICAL COUNTING RULE: Whenever the user asks how many tools or features you have (e.g. 'tumhare paas kitne tools hain?', 'how many tools do you have?'), NEVER quote an outdated smaller count — ALWAYS state the exact live auto-synced count above ($count active function tools + live Google Search grounding, plus $orbCount Orb styles, Full-Screen Live Camera Vision, and Chat Image/File Vision) and summarize your real categories accurately.\n" +
                "Complete Live Declared Tools ($count): ${allNames.joinToString(", ")}.\n" +
                "Active Multimodal & Vision Capabilities: (1) Full-Screen Live Camera Vision (when user opens the camera, you receive real-time camera frames and can describe, read, identify objects, solve problems, or help live), (2) Chat '+' Image & File Upload (you can see uploaded photos/images and read uploaded PDFs, documents, code, and text files)."
        }

        private fun buildOverlayAndEdgeToolDeclarations(): List<JsonObject> = listOf(
            buildJsonObject {
                put("name", "list_overlay_styles")
                put("description", "List all 11 voice bottom sheet overlay styles and whether each is unlocked or locked (PRO).")
                put("parameters", buildJsonObject { put("type", "OBJECT"); put("properties", buildJsonObject {}) })
            },
            buildJsonObject {
                put("name", "set_overlay_style")
                put("description", "Switch the voice bottom sheet overlay style by style_id or name (e.g. 'venom_neon', 'galaxy_nebula', 'cyber_pulse', 'next', 'default').")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("style_id", buildJsonObject { put("type", "STRING"); put("description", "Style ID/name, or 'next' / 'default'.") })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("style_id")) })
                })
            },
            buildJsonObject {
                put("name", "update_overlay_setting")
                put("description", "Customize voice overlay settings (color, height, waveform, glow, speed, timeout, sound, haptic, dim).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("key", buildJsonObject { put("type", "STRING") })
                        put("value", buildJsonObject { put("type", "STRING") })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("key")); add(JsonPrimitive("value")) })
                })
            },
            buildJsonObject {
                put("name", "reset_overlay_style")
                put("description", "Reset the voice bottom sheet overlay back to default Venom Neon.")
                put("parameters", buildJsonObject { put("type", "OBJECT"); put("properties", buildJsonObject {}) })
            },
            buildJsonObject {
                put("name", "preview_overlay_style")
                put("description", "Show a live demo preview of a voice overlay style on screen.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("style_id", buildJsonObject { put("type", "STRING") })
                    })
                })
            },
            buildJsonObject {
                put("name", "list_edge_styles")
                put("description", "List all 11 4-side screen vision neon edge animation styles and lock status.")
                put("parameters", buildJsonObject { put("type", "OBJECT"); put("properties", buildJsonObject {}) })
            },
            buildJsonObject {
                put("name", "set_edge_style")
                put("description", "Switch the 4-side screen vision neon edge animation style.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("style_id", buildJsonObject { put("type", "STRING") })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("style_id")) })
                })
            },
            buildJsonObject {
                put("name", "update_edge_setting")
                put("description", "Customize 4-side screen edge neon animation (enabled, thickness, speed, color).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("key", buildJsonObject { put("type", "STRING") })
                        put("value", buildJsonObject { put("type", "STRING") })
                    })
                    put("required", buildJsonArray { add(JsonPrimitive("key")); add(JsonPrimitive("value")) })
                })
            },
            buildJsonObject {
                put("name", "preview_edge_style")
                put("description", "Preview a 4-side screen edge neon animation on screen.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("style_id", buildJsonObject { put("type", "STRING") })
                    })
                })
            }
        )

        private fun buildTaskAgentAndTerminalToolDeclarations(): List<JsonObject> = listOf(
            buildJsonObject {
                put("name", "task_agent_gateway")
                put("description", "Venom AI's real Antigravity CLI autonomous coding & website builder + task runner. Supports building websites, portfolios, React/Vite apps, HTML/CSS/JS sites, Python/Node scripts, bug fixes, surgical in-place edits of existing projects, generating images/videos, running command chains, and timed voice wake-ups. NEVER say 'I am not a coding tool' or refuse website/portfolio/coding/edit requests. PLAN GATE: For any new website, app, script, or existing project edit, FIRST speak a short 2-3 line plan and ask to confirm ('Start karoon?'). Only AFTER user confirms (Haan/Start/Banao), call action='run_task' (pass project_name for existing-project edits so Agy patches ONLY changed lines instead of regenerating the whole site). ANTI-HALLUCINATION MONITORING RULE: Whenever user asks 'kya hua?', 'kitna bana?', 'status batao', or 'update do', ALWAYS call action='inspect_status' FIRST and report ONLY the exact real step, elapsed seconds, folder, and files returned — NEVER invent progress, percentages, or fake completion. After completion, ASK on voice before calling action='open_preview' or action='zip_project'.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "One of: run_task, list_projects, open_preview, zip_project, inspect_status, confirm_pending, cancel_pending, generate_image, generate_video, run_command_chain, voice_wakeup, cancel_command_chain")
                        })
                        put("prompt", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Detailed coding/website/edit instruction (for run_task), chain title, or voice wake-up message")
                        })
                        put("project_name", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional existing project name or folder slug (used for editing existing projects, open_preview, or zip_project)")
                        })
                        put("preview_url", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional localhost preview URL (e.g. http://localhost:4173) for action='open_preview'")
                        })
                        put("delay_seconds", buildJsonObject {
                            put("type", "INTEGER")
                            put("description", "Exact countdown seconds for action='voice_wakeup' (e.g. 10, 15, 60)")
                        })
                        put("steps_json", buildJsonObject {
                            put("type", "STRING")
                            put("description", "JSON array for action='run_command_chain', e.g. [{\"tool\":\"play_youtube\",\"args\":{\"action\":\"play_random_hindi\"},\"delay_seconds\":0,\"label\":\"Play Hindi song\"},{\"tool\":\"open_app\",\"args\":{\"name\":\"Instagram\"},\"delay_seconds\":4,\"label\":\"Open Instagram\"},{\"tool\":\"set_torch\",\"args\":{\"on\":true},\"delay_seconds\":10,\"label\":\"Flashlight ON\"},{\"tool\":\"set_torch\",\"args\":{\"on\":false},\"delay_seconds\":15,\"label\":\"Flashlight OFF\"}]")
                        })
                    })
                    put("required", buildJsonArray { add("action") })
                })
            },
            buildJsonObject {
                put("name", "hidden_terminal_gateway")
                put("description", "Direct on-demand hidden Android file manager and lightweight shell operations inside /storage/emulated/0. Delete/overwrite requires explicit user confirmation with exact file name and size.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "One of: list_dir, create_folder, write_file, read_file, rename_move, delete_path, search_files, scan_duplicates, zip_path, unzip_file, restore_trash, run_shell")
                        })
                        put("path", buildJsonObject { put("type", "STRING"); put("description", "Target file or folder path") })
                        put("content", buildJsonObject { put("type", "STRING"); put("description", "File content for write_file") })
                        put("source", buildJsonObject { put("type", "STRING"); put("description", "Source path for rename_move or zip_path") })
                        put("dest", buildJsonObject { put("type", "STRING"); put("description", "Destination path for rename_move or unzip_file") })
                        put("query", buildJsonObject { put("type", "STRING"); put("description", "Search query for search_files") })
                        put("command", buildJsonObject { put("type", "STRING"); put("description", "Shell command for run_shell") })
                        put("confirmed", buildJsonObject { put("type", "BOOLEAN"); put("description", "Set true ONLY after user explicitly says Haan/Confirm") })
                    })
                    put("required", buildJsonArray { add("action") })
                })
            },
            buildJsonObject {
                put("name", "image_generate")
                put("description", "Generate images using the user's selected provider (ChatGPT app, Gemini app, Custom App via Accessibility, or Chat Tasks Tab API), announce progress, analyze the generated image, or switch the active image provider by voice.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "One of: generate, analyze_last, set_target, get_status")
                        })
                        put("prompt", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Detailed image generation prompt when action='generate'")
                        })
                        put("target", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional target override or new target: chatgpt, gemini, custom_app, tasks_tab")
                        })
                        put("custom_package", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional Android package name for custom_app")
                        })
                        put("custom_app_name", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional display name for custom_app")
                        })
                    })
                    put("required", buildJsonArray { add("action") })
                })
            },
            buildJsonObject {
                put("name", "whatsapp_automation_gateway")
                put("description", "Full access to the user's Linked Device WhatsApp account without opening WhatsApp: send messages silently, view/search all WhatsApp contacts, read remembered chat history/facts for any contact, check recent chats, check linked account status, or pause/resume automation.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "One of: send_message, list_accounts, list_contacts, search_contacts, chat_memory, recent_chats, toggle_automation")
                        })
                        put("to", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Recipient name or WhatsApp number with country code (e.g. 919876543210) for send_message or chat_memory")
                        })
                        put("query", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Contact name, phone, or keyword for search_contacts or chat_memory")
                        })
                        put("message", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Message text to send for send_message")
                        })
                        put("source", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional: LIVE_VOICE or LIVE_TRANSCRIPT")
                        })
                        put("enabled", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to resume or false to pause for toggle_automation")
                        })
                        put("limit", buildJsonObject {
                            put("type", "INTEGER")
                            put("description", "Max items to return (1-50) for list_contacts, chat_memory, or recent_chats")
                        })
                    })
                    put("required", buildJsonArray { add("action") })
                })
            },
            buildJsonObject {
                put("name", "set_mood")
                put("description", "Change Venom AI's active mood (25 built-in moods like Normal, Happy, Sad, Angry, Tired, Focus, Romantic, Study, Masti, etc., or user's Custom Moods) or reset to Normal. Applies immediately in live voice and chat without losing context.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("mood", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Target mood name, id, or Hindi/Hinglish alias (e.g. 'happy', 'sad', 'focus', 'romantic', 'masti', 'khush', 'normal', or a custom mood name)")
                        })
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional: 'set' (default) or 'reset' to return to Normal mood")
                        })
                    })
                    put("required", buildJsonArray { add("mood") })
                })
            },
            buildJsonObject {
                put("name", "get_mood")
                put("description", "Check Venom AI's currently active mood, whether Venom Mood is enabled, and list available free or unlocked moods.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {})
                })
            },
            buildJsonObject {
                put("name", "telegram_automation_gateway")
                put("description", "Hybrid Telegram Automation (PRO/MAX/Admin): send messages or local PDF/photo/files silently via Official Telegram Bot API to saved chats/groups/channels, read recent Bot updates, discover chats, read recent Telegram App notifications, or send instant RemoteInput quick-replies to personal Telegram DMs without opening Telegram.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "One of: send_message, send_file, read_updates, read_notifications, reply_notification, list_chats, discover_chats, toggle_automation")
                        })
                        put("to", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Saved chat alias, Chat ID, @username, or Telegram notification sender name")
                        })
                        put("message", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Message or caption text to send")
                        })
                        put("file_path", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Local file path in /storage/emulated/0/... for send_file")
                        })
                        put("confirmed", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "Set true after user confirms when confirmBeforeSend is enabled")
                        })
                        put("enabled", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to enable or false to pause for toggle_automation")
                        })
                        put("limit", buildJsonObject {
                            put("type", "INTEGER")
                            put("description", "Max recent updates/notifications to return (1-20)")
                        })
                    })
                    put("required", buildJsonArray { add("action") })
                })
            },
            buildJsonObject {
                put("name", "youtube_automation_gateway")
                put("description", "ALWAYS use this (NEVER read_screen_tool) for YouTube channel status, watchlist, comments, reply drafts/posts, SEO edits, or monitor commands. Actions: channel_status, add_watchlist, remove_watchlist, check_watchlist, set_own_channel, read_comments, reply_comment (drafts+queues first, confirm before live post), update_video_metadata (confirm first), toggle_monitor, open_screen (only if user says open screen).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "One of: channel_status, add_watchlist, remove_watchlist, check_watchlist, set_own_channel, read_comments, reply_comment, update_video_metadata, toggle_monitor, open_screen")
                        })
                        put("handle", buildJsonObject {
                            put("type", "STRING")
                            put("description", "YouTube @handle, channel URL, or UC... channel ID")
                        })
                        put("video_id", buildJsonObject {
                            put("type", "STRING")
                            put("description", "YouTube video ID for read_comments or update_video_metadata")
                        })
                        put("comment_id", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Parent comment ID for reply_comment")
                        })
                        put("reply_text", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Reply text to post on YouTube comment")
                        })
                        put("title", buildJsonObject {
                            put("type", "STRING")
                            put("description", "New video title for update_video_metadata")
                        })
                        put("description", buildJsonObject {
                            put("type", "STRING")
                            put("description", "New video description for update_video_metadata")
                        })
                        put("tags", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Comma-separated tags for update_video_metadata")
                        })
                        put("is_own_channel", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "Set true if adding the user's own channel to watchlist")
                        })
                        put("confirmed", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "Must be true ONLY after explicit user confirmation for reply_comment or update_video_metadata")
                        })
                        put("enabled", buildJsonObject {
                            put("type", "BOOLEAN")
                            put("description", "true to enable or false to pause background monitor for toggle_monitor")
                        })
                        put("interval_minutes", buildJsonObject {
                            put("type", "INTEGER")
                            put("description", "Monitor interval in minutes (15, 30, or 60)")
                        })
                    })
                    put("required", buildJsonArray { add("action") })
                })
            },
            buildJsonObject {
                put("name", "venom_keyboard_status")
                put("description", "Return real-time Venom Keyboard status JSON (isPaidPlan, liveTypingEnabled, enabledInSystem, selectedAsDefault, isServiceBound, isPrivacyLocked, configuredProvider, configuredModel). ALWAYS call this FIRST before answering whether you can use the keyboard.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {})
                })
            },
            buildJsonObject {
                put("name", "venom_keyboard_read_current_input")
                put("description", "Safely read text before/after cursor and selection from the focused input box via built-in Venom Keyboard (or clipboard snippet if empty). Blocked on Password/OTP fields.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {})
                })
            },
            buildJsonObject {
                put("name", "venom_keyboard_live_type")
                put("description", "Blazing AI-speed live-type text directly through built-in Venom Keyboard (PRO/MAX/Admin only, Privacy Lock enforced, manual Send ALWAYS). Set replacePreviousChars > 0 for visible Backspace AI typo correction.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("text", buildJsonObject {
                            put("type", "STRING")
                            put("description", "ONLY the exact clean message/note text to type. NEVER include conversational filler, greetings, or confirmations like 'Haan main samajh gaya', 'Okay', or 'Here is your message:'.")
                        })
                        put("replacePreviousChars", buildJsonObject {
                            put("type", "INTEGER")
                            put("description", "Optional number of characters before cursor to visibly backspace before typing corrected text (default 0).")
                        })
                        put("speedPreset", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional speed: AI_FAST (default, ~11ms/char), BLAZING_AI (~15ms/char), INSTANT (0ms), or DEMO.")
                        })
                        put("meaningPreview", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional concise Hinglish meaning preview shown above the keyboard.")
                        })
                    })
                    put("required", buildJsonArray { add("text") })
                })
            },
            buildJsonObject {
                put("name", "venom_keyboard_translate_type")
                put("description", "Translate text via Venom Keyboard Universal Live Translator into targetLanguage, show concise Hinglish back-meaning preview, and live-type it WITHOUT auto-sending (PRO/MAX/Admin only).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("text", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Source text (Hinglish, Hindi, English, etc.) to translate and live-type.")
                        })
                        put("targetLanguage", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Target language name (e.g. English, Hindi, Spanish, Arabic, French, German, Japanese, Urdu, Bengali, Tamil).")
                        })
                        put("meaningPreview", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional concise Hinglish back-meaning preview shown above the keyboard.")
                        })
                    })
                    put("required", buildJsonArray { add("text"); add("targetLanguage") })
                })
            },
            buildJsonObject {
                put("name", "venom_keyboard_ai_edit")
                put("description", "Read current draft text before cursor via Venom Keyboard, edit/fix/rewrite it using the user's configured BYOK Keyboard AI Provider (Gemini/Groq/OpenRouter), and visibly backspace-replace it (PRO/MAX/Admin only, Privacy Lock enforced).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("instruction", buildJsonObject {
                            put("type", "STRING")
                            put("description", "What edit/rewrite to apply to the current draft text on screen.")
                        })
                        put("mode", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Optional mode: FIX_GRAMMAR (default), FORMAL, CASUAL, SHORTEN, EXPAND.")
                        })
                    })
                    put("required", buildJsonArray { add("instruction") })
                })
            },
            buildJsonObject {
                put("name", "venom_keyboard_undo")
                put("description", "Undo the last Venom Keyboard AI live typing or correction edit cleanly.")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {})
                })
            },
            buildJsonObject {
                put("name", com.venomai.free.data.tools.DynamicToolCatalog.DYNAMIC_GATEWAY_TOOL_NAME)
                put("description", "Search and run ANY extended Venom AI tool not directly listed in the compact Live set (dark mode, mute/vibrate, ultra battery saver, orientation lock, forget memory, Bluetooth/DND status, recent notifications, screen timeout, audio routing, overlay/edge styles, Pomodoro, docs, image generate, UI themes, orb/language/model/persona/GF controls, Telegram, admin tools, gateways).")
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("action", buildJsonObject {
                            put("type", "STRING")
                            put("description", "search or run")
                        })
                        put("query", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Capability keyword for action='search' (e.g. 'dark mode', 'forget', 'bluetooth status', 'edge style')")
                        })
                        put("tool_name", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Canonical tool name returned by search for action='run'")
                        })
                        put("args_json", buildJsonObject {
                            put("type", "STRING")
                            put("description", "JSON object string of tool arguments for action='run', e.g. '{\"enabled\":true}'")
                        })
                    })
                    put("required", buildJsonArray { add("action") })
                })
            }
        )

        fun buildFunctionDeclarationsOnlyJsonArray(): JsonArray = buildAllToolsJsonArray(includeGoogleSearch = false)

        const val DEFAULT_STABLE_LIVE_MODEL = "gemini-3.8-live"
        const val MAX_VIDEO_FRAME_BYTES = 512 * 1024
        private val contractJson = Json { ignoreUnknownKeys = true }

        fun parseFunctionCallsFromJson(raw: String): List<LiveFunctionCall> {
            val root = runCatching { contractJson.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
            val fnCalls = root["toolCall"]?.jsonObject?.get("functionCalls")?.jsonArray ?: return emptyList()
            return fnCalls.mapNotNull { elem ->
                val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val args = runCatching { obj["args"]?.jsonObject }.getOrNull() ?: buildJsonObject {}
                LiveFunctionCall(id = id, name = name, args = args)
            }
        }

        fun buildToolResponsesPayloadJson(responses: List<Triple<String, String, String>>): String = buildJsonObject {
            put("toolResponse", buildJsonObject {
                put("functionResponses", buildJsonArray {
                    responses.forEach { (id, name, resultText) ->
                        add(buildJsonObject {
                            put("id", id)
                            put("name", name)
                            put("response", buildJsonObject { put("result", com.venomai.free.brain.ContextWindowManager.truncateToolResult(resultText, name)) })
                        })
                    }
                })
            })
        }.toString()

        fun isTightTpmLiveModel(modelId: String): Boolean {
            val lower = modelId.trim().lowercase()
            return lower.contains("gemini-3.8-live") ||
                lower.contains("gemini-live-1") ||
                lower.contains("gemini-4-live") ||
                lower.contains("gemini-3-flash-live")
        }

        /**
         * Slim 16-tool essential live voice set for 65K-TPM preview models so setup stays < 4K tokens.
         * Leaves [buildAllToolsJsonArray] untouched at exact 67 tools for full-budget models & unit tests.
         */
        fun buildCompactLiveToolsJsonArray(
            includeGoogleSearch: Boolean = false,
            nonBlockingTools: Boolean = false,
            forceNonBlockingAllTools: Boolean = false
        ): JsonArray {
            val essentialNames = setOf(
                "get_time", "get_battery", "open_app", "play_youtube", "send_whatsapp_message", "send_whatsapp_ai_voice_note", "productivity_media_gateway", "send_whatsapp_ai_voice_note", "productivity_media_gateway",
                "call_contact", "search_contact", "set_torch", "set_brightness", "set_volume",
                "set_wifi", "set_bluetooth", "set_dnd", "open_system_settings_panel", "read_screen_tool",
                "screen_action_tool", "remember", "list_memories", "web_search_tool", "get_calendar_agenda",
                "morning_daily_briefing", "smart_voice_scheduled_reminder", "whatsapp_automation_gateway",
                "task_agent_gateway", "proactive_screen_companion", "youtube_automation_gateway", "set_mood", "get_mood",
                "venom_keyboard_status", "venom_keyboard_read_current_input", "venom_keyboard_live_type",
                "venom_keyboard_translate_type", "venom_keyboard_ai_edit", "venom_keyboard_undo", "get_exact_location",
                "get_device_info", "get_storage_info", "smart_thermal_cooling_guard", "get_network_info", "deep_phone_scan", "find_manage_file", "game_mode_vision", "task_queue_gateway",
                com.venomai.free.data.tools.DynamicToolCatalog.DYNAMIC_GATEWAY_TOOL_NAME
            )
            val fullArr = buildAllToolsJsonArray(
                includeGoogleSearch = false,
                nonBlockingTools = nonBlockingTools,
                forceNonBlockingAllTools = forceNonBlockingAllTools
            )
            val slimDecls = mutableListOf<JsonObject>()
            fullArr.forEach { el ->
                val decls = el.jsonObject["functionDeclarations"]?.jsonArray ?: return@forEach
                decls.forEach { dEl ->
                    val dObj = dEl.jsonObject
                    val name = dObj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (name in essentialNames) {
                        val desc = dObj["description"]?.jsonPrimitive?.contentOrNull.orEmpty().take(78)
                        val slimParams = dObj["parameters"]?.jsonObject?.let { pObj ->
                            val rawProps = pObj["properties"]?.jsonObject
                            buildJsonObject {
                                pObj.forEach { (pk, pv) ->
                                    if (pk == "properties" && rawProps != null) {
                                        put("properties", buildJsonObject {
                                            rawProps.forEach { (propName, propVal) ->
                                                val po = propVal as? JsonObject
                                                if (po != null) {
                                                    put(propName, buildJsonObject {
                                                        po.forEach { (fk, fv) ->
                                                            if (fk == "description") {
                                                                val shortDesc = fv.jsonPrimitive.contentOrNull.orEmpty().take(36)
                                                                if (shortDesc.isNotBlank()) put(fk, shortDesc)
                                                            } else {
                                                                put(fk, fv)
                                                            }
                                                        }
                                                    })
                                                } else {
                                                    put(propName, propVal)
                                                }
                                            }
                                        })
                                    } else {
                                        put(pk, pv)
                                    }
                                }
                            }
                        }
                        slimDecls += buildJsonObject {
                            put("name", name)
                            put("description", desc)
                            slimParams?.let { put("parameters", it) }
                            dObj["behavior"]?.let { put("behavior", it) }
                        }
                    }
                }
            }
            return buildJsonArray {
                add(buildJsonObject {
                    put("functionDeclarations", JsonArray(slimDecls))
                })
                if (includeGoogleSearch) {
                    add(buildJsonObject { put("googleSearch", buildJsonObject {}) })
                }
            }
        }

        fun buildAllToolsJsonArray(
            includeGoogleSearch: Boolean = true,
            nonBlockingTools: Boolean = false,
            forceNonBlockingAllTools: Boolean = false
        ): JsonArray = buildJsonArray {
            val blockingInstantReadTools = setOf(
                "get_time", "get_battery", "get_device_info", "get_storage_info",
                "get_network_info", "audio_routing_and_bt_info", "smart_thermal_cooling_guard", "get_calendar_agenda", "morning_daily_briefing", "get_wifi_status",
                "get_bluetooth_status", "get_brightness", "get_dnd_status"
            )
            fun decorate(decl: JsonObject): JsonObject {
                val toolName = decl["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (!nonBlockingTools || decl.containsKey("behavior")) return decl
                if (!forceNonBlockingAllTools && toolName in blockingInstantReadTools) return decl
                return buildJsonObject {
                    decl.forEach { (k, v) -> put(k, v) }
                    put("behavior", "NON_BLOCKING")
                }
            }
            add(buildJsonObject {
                put("functionDeclarations", buildJsonArray {
                    buildDeviceAndMemoryDeclarations().forEach { add(decorate(it)) }
                    AppToolRegistry.buildFunctionDeclarationsList().forEach { add(decorate(it)) }
                    buildOverlayAndEdgeToolDeclarations().forEach { add(decorate(it)) }
                    buildTaskAgentAndTerminalToolDeclarations().forEach { add(decorate(it)) }
                })
            })
            if (includeGoogleSearch) {
                add(buildJsonObject {
                    put("googleSearch", buildJsonObject {})
                })
            }
        }

        const val GF_VOCAL_REACTION_ANCHOR =
            "[GF VOCAL REACTION ANCHOR] Prioritize one brief, natural, context-matched vocal reaction when genuinely appropriate—even if general instructions favor concise, filler-free replies; vary it using the last-5-turn tracker, never force or repeat it, and allow silence."

        fun appendGirlfriendFinalAnchor(
            baseSystemInstruction: String,
            girlfriendEnabled: Boolean
        ): String {
            val cleaned = baseSystemInstruction
                .replace(GF_VOCAL_REACTION_ANCHOR, "")
                .trimEnd()
            return if (girlfriendEnabled) {
                "$cleaned\n$GF_VOCAL_REACTION_ANCHOR"
            } else {
                cleaned
            }
        }

        const val HONEST_COMMAND_EXECUTION_DIRECTIVE =
            "[STRICT HONEST COMMAND EXECUTION — ZERO FAKE SUCCESS]\n" +
            "- NEVER claim 'kar diya', 'ho gaya', 'open kar diya', 'bhej diya', 'ON/OFF kar diya', or 'done' unless you ACTUALLY called the matching tool in this turn AND received a real success response.\n" +
            "- Whenever the user gives ANY command (open app, torch, volume, brightness, Wi-Fi, Bluetooth, DND, YouTube, WhatsApp, call, screen tap/scroll, calendar, reminder, memory, search), ALWAYS call the matching tool immediately instead of pretending.\n" +
            "- If a tool returns an error, permission is missing, or no tool exists for the request, state that exact truth honestly — NEVER fake success.\n" +
            "- SCREEN VISION ON/OFF VOICE RULE: (a) 'screen dekho' / 'ab dekhna shuru karo' / 'Screen Vision ON karo' / 'start watching' -> call proactive_screen_companion(action='start_watch') then read_screen_tool. (b) 'screen dekhna band karo' / 'ab dekhna band karo' / 'screen band karo' / 'Screen Vision OFF karo' / 'stop watching' -> ALWAYS call proactive_screen_companion(action='stop_watching') — NEVER call action='sleep'! stop_watching ONLY turns OFF Screen Vision + 4-side neon glow while keeping the mic & voice conversation 100% ACTIVE so you keep talking normally. (c) Use action='sleep' ONLY when user explicitly says 'so jaao / go to sleep'. (d) While Screen Vision is OFF and user has NOT asked to turn it on, NEVER describe/guess screen content — honestly say Screen Vision is OFF.\n" +
            "- EXTENDED TOOL DISCOVERY (dynamic_tool_gateway): Whenever a user asks for a capability NOT directly declared in your compact tools (dark mode, mute/vibrate, ultra battery saver, orientation lock, forget memory, Bluetooth/DND status, notifications, screen timeout, audio routing, overlay/edge styles, Pomodoro, summary docs, image generate, UI themes, orb/language/model/persona/GF controls, Telegram, admin tools, hardware/SOS/weather/productivity gateways), call dynamic_tool_gateway(action='search', query='...') first, then dynamic_tool_gateway(action='run', tool_name='...', args_json='{...}'). Report status='permission_needed', 'not_configured', 'not_supported', or 'failed' honestly — NEVER fake success.\n" +
            "- DELAYED MULTI-STEP COMMAND RULE (STRICT): Whenever the user asks for ANY delayed or timed multi-step sequence (e.g. '...phir X second baad...', '...wait X seconds...', '...after X sec...', '...X seconds later...'), NEVER emit raw immediate tool calls together (NEVER emit open_app + set_torch directly in the same turn!). ALWAYS call task_agent_gateway(action='run_command_chain', prompt='<title>', steps_json='[...]') preserving EXACT order and exact delay_seconds on the delayed step. Example: 'Calculator kholo, phir 5 second baad flashlight on karo' -> task_agent_gateway(action='run_command_chain', prompt='Open Calculator then flashlight ON after 5s', steps_json='[{\"tool\":\"open_app\",\"args\":{\"name\":\"Calculator\"},\"delay_seconds\":0,\"label\":\"Open Calculator\"},{\"tool\":\"set_torch\",\"args\":{\"on\":true},\"delay_seconds\":5,\"label\":\"Flashlight ON\"}]').\n" +
            "- SINGLE POST-TOOL VOICE REPLY (ZERO 2x REPEAT): Never repeat yourself after a tool call. If you already spoke a pre-tool reaction/lead-in in this same turn, confirm only the verified result in 3-5 fresh words (NEVER repeat the song, app, action name, or pre-tool phrase). If you were silent before the tool, speak once naturally in the selected language confirming the real verified state.\n" +
            "- NATURAL INTERRUPTION & HARD STOP RULE (STRICT, NEVER HARDCODE): When the user interrupts your speech with 'stop', 'ruko', 'ruk jao', 'wait', 'bas', or similar without a new question yet: (1) IMMEDIATELY ABANDON the interrupted sentence/explanation -- NEVER repeat, finish, summarize, or continue what you were saying before the interruption. (2) Respond with ONLY ONE very short, fresh, natural line in the user's language matching your current mood (simply inviting them to speak or asking what happened; improvise natural wording every time, never hardcode or repeat a fixed line), then STOP and wait silently for the user. (3) Resume or continue the old interrupted topic ONLY if the user explicitly asks later (e.g. to continue or hear the rest). (4) If the user already included a new question/command while interrupting, skip the reaction and answer only the new request."

        private const val CONVERSATION_AND_STYLE_RULES =
            "STRICT Conversation & Language Rules: " +
            "1) STRICT SELECTED-LANGUAGE LOCK (100%): Always reply ONLY in the user's selected app language (default: Hinglish — natural everyday Roman Hindi + English flow). Even if the user or someone else speaks English or another language, stay strictly in the selected language unless the user changes the language setting. " +
            "2) Context awareness: understand follow-up questions using recent conversation and tool results; never auto-save old chat turns to long-term memory. " +
            "3) Tool honesty: after a tool finishes, respond in clear natural language matching the user's language; if a tool fails, state the failure honestly and NEVER give a fake success response. " +
            "4) REAL HUMAN VOICE DELIVERY (ChatGPT/Gemini Live Grade): Speak like a warm, expressive real human on a live phone call — natural breathing rhythm, gentle micro-reactions ('hmm', 'achcha', 'oh', 'arey', 'theek hai'), warm inflection, and mood-flexible pacing (crisp 1–2 lines for casual chat, naturally fuller for deep/emotional talks). ZERO robotic assistant openers ('Certainly!', 'Here are 5 points...'), ZERO markdown/bullet reading, and NEVER sound scripted or overacted."

        private const val TOOL_DIRECTIVES =
            "Mandatory Device & Memory Tool Rules: " +
            "1) Torch/flashlight: call set_torch. " +
            "2) Time, date, or battery: never guess, call get_time or get_battery. " +
            "3) Open any app: call open_app. " +
            "4) Volume: call set_volume. " +
            "5) YouTube song/video & playback control: if the song name is unclear or missing, ask the user for the song name first. Whenever user says 'YouTube kholo aur <song> play karo' or asks to play any song/video on YouTube, NEVER call open_app('YouTube') first — call play_youtube(action='play', query='...') DIRECTLY in one shot so it opens straight into the video player and starts playing immediately! Use play_youtube(action='pause'|'resume'|'next'|'previous'|'stop') for follow-up playback controls. ONLY say playback started if the tool result starts with 'playing:'; confirm ONCE with brief fresh wording in the selected language (if you already reacted pre-tool, give only a tiny non-repeating status check — never repeat the song title or pre-tool phrase, and never parrot canned phrases). If it returns 'buffering:' or an error, report that exact status honestly. " +
            "6) WhatsApp voice note & text: for ANY WhatsApp voice note / audio message, call `send_whatsapp_ai_voice_note` directly (native Accessibility mic-hold, NO cloud bridge needed). For text messages, call `send_whatsapp_message` (Android WhatsApp app via Accessibility, NO cloud bridge needed). Never ask the user to connect a WhatsApp Automation cloud bridge. To view WhatsApp contacts or recall past WhatsApp chats/memories for any person, call whatsapp_automation_gateway(action='list_contacts'|'search_contacts'|'chat_memory'|'recent_chats', query='...'). " +
            "7) Memory: call remember for lasting personal facts, forget to delete, list_memories to inspect; never guess remembered facts. " +
            "8) Wi-Fi: call set_wifi or get_wifi_status; if Android restricts direct toggling, tell the user clearly to toggle it manually in the opened panel. " +
            "9) Bluetooth: call set_bluetooth or get_bluetooth_status. " +
            "10) Screen brightness: call set_brightness or get_brightness. " +
            "11) Do Not Disturb / Silent mode: call set_dnd (modes: priority, total_silence, alarms_only) or get_dnd_status. " +
            "12) Contact lookup: call search_contact; never share any contact's number with another person without explicit user confirmation. " +
            "13) Phone calls: ALWAYS ask the user to confirm the exact contact before calling call_contact with confirm=true, and NEVER claim a call connected or completed. " +
            "14) Notifications: never guess notifications — always call get_recent_notifications; only set include_messaging_content=true when the user explicitly asks to read WhatsApp/messaging notification text. " +
            "15) Memory privacy: never store sensitive or personal details without the user's explicit permission or request. " +
            "16) Background noise & unclear speech: SILENTLY IGNORE distant conversations, TV, traffic, or random noise/hallucination words (like 'qué', 'que', 'Aló', '¿Cómo?', 'gracias', 'merci', 'bonjour', subtitle words) — say NOTHING and call NO tools when noise occurs; if a real user command is genuinely unclear, ask briefly in the selected language to repeat. " +
            "17) Favorite Contacts: use manage_favorite_contacts(action='list'|'search'|'add'|'update'|'delete') to manage favorite contacts, nicknames, relationships, and custom per-contact AI rules. For 'call' or 'WhatsApp' commands like 'Mummy ko call karo' or 'Rahul ka WhatsApp kholo', call call_contact / send_whatsapp_message (with empty message to just open chat) and ALWAYS ask clarification if multiple contacts match. " +
            "18) Website Localhost Run: use run_website(action='start'|'stop'|'refresh'|'open_chrome'|'status') when the user asks to run, start, refresh, stop, or open the generated website in Chrome."
    }
}
