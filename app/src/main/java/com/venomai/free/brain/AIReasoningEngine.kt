package com.venomai.free.brain

import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.VenomSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.TimeUnit

class AIReasoningEngine {

    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    /**
     * Classifies user intent with confidence, entities, requiredContext, and strategy.
     * Uses fast deterministic classification for instant voice turns, and structured
     * Gemini API JSON classification for complex/ambiguous text turns when API key is configured.
     */
    suspend fun classifyIntent(request: AIRequest): AIIntent {
        val local = classifyFastLocal(request)

        // For non-voice text inputs where local confidence is moderate/low and API key exists,
        // refine with structured JSON classification from Gemini API (existing provider).
        if (!request.isVoiceTurn && local.confidence < 0.80f && request.settings.hasApiKey) {
            val remote = classifyWithGeminiStructured(request)
            if (remote != null && remote.confidence >= local.confidence) {
                return remote
            }
        }
        return local
    }

    /**
     * Performs internal reasoning decomposition, contradiction detection, and evidence checks.
     * Results stay strictly internal to the AI Brain (never exposed as hidden chain-of-thought).
     */
    fun analyzeReasoning(
        request: AIRequest,
        intent: AIIntent,
        relevantMemories: List<MemoryEntry>
    ): ReasoningAnalysis {
        val text = request.rawInput.trim()
        val lower = text.lowercase(Locale.ENGLISH)

        // 1. Decompose complex / multi-step problems into manageable subtasks
        val subtasks = when {
            intent.type == IntentType.MULTI_STEP_TASK -> {
                text.split(Regex("\\b(and|aur|then|phir|uske baad)\\b", RegexOption.IGNORE_CASE))
                    .map { it.trim() }
                    .filter { it.length >= 3 }
                    .take(5)
            }
            intent.type == IntentType.REASONING_TASK || intent.type == IntentType.TECHNICAL_QUERY -> {
                listOf(
                    "Understand core problem and constraints",
                    "Evaluate viable options and trade-offs",
                    "Synthesize clearest supported conclusion and next steps"
                )
            }
            else -> emptyList()
        }

        // 2. Detect contradictory instructions or logical clashes
        val contradictions = mutableListOf<String>()
        if ((lower.contains("turn on") || lower.contains("chalu")) &&
            (lower.contains("turn off") || lower.contains("band")) &&
            subtasks.size <= 1
        ) {
            contradictions.add("Conflicting ON and OFF directive in a single command")
        }
        if ((lower.contains("mute") || lower.contains("silent")) && lower.contains("100")) {
            contradictions.add("Conflicting mute/silent and 100% volume request")
        }

        val needsEvidence = intent.type == IntentType.TOOL_REQUEST ||
            intent.type == IntentType.MEMORY_RECALL ||
            intent.type == IntentType.PERSONAL_QUERY ||
            intent.type == IntentType.TECHNICAL_QUERY

        return ReasoningAnalysis(
            subtasks = subtasks,
            contradictionsDetected = contradictions,
            needsEvidenceCheck = needsEvidence
        )
    }

    /**
     * Infers desired response length and natural language (Hinglish default vs English).
     */
    fun buildResponseBlueprint(
        request: AIRequest,
        intent: AIIntent,
        relevantMemories: List<MemoryEntry>
    ): ResponseBlueprint {
        val lower = request.rawInput.lowercase(Locale.ENGLISH)

        val depth = when {
            lower.contains("short") || lower.contains("brief") || lower.contains("quick") ||
                lower.contains("ek line") || lower.contains("chhota") -> ResponseDepth.SHORT
            lower.contains("detail") || lower.contains("explain") || lower.contains("step by step") ||
                lower.contains("compare") || lower.contains("plan") || lower.contains("kaise") ||
                intent.type == IntentType.REASONING_TASK || intent.type == IntentType.TECHNICAL_QUERY -> ResponseDepth.DETAILED
            intent.type == IntentType.TOOL_REQUEST || intent.type == IntentType.CONVERSATION -> ResponseDepth.SHORT
            else -> ResponseDepth.BALANCED
        }

        val hasDevanagari = request.rawInput.any { it in '\u0900'..'\u097F' }
        val hinglishTokens = listOf("kya", "hai", "hain", "bhai", "karo", "batao", "mera", "meri", "tum", "aap", "kaise", "kyun", "nahi", "haan", "theek", "karna", "chahiye", "aur", "mein", "pe")
        val words = lower.split(Regex("\\s+")).toSet()
        val isHinglish = hasDevanagari || hinglishTokens.any { it in words }

        val lang = if (isHinglish) PreferredLanguage.HINGLISH else PreferredLanguage.ENGLISH

        return ResponseBlueprint(
            depth = depth,
            preferredLanguage = lang,
            isFollowUp = intent.type == IntentType.FOLLOW_UP_QUESTION,
            hasRelevantMemory = relevantMemories.isNotEmpty(),
            requiresTool = intent.type == IntentType.TOOL_REQUEST ||
                intent.type == IntentType.MEMORY_SAVE ||
                intent.type == IntentType.MULTI_STEP_TASK
        )
    }

    fun buildReasoningPlan(intent: AIIntent, rawInput: String): List<String> {
        return when (intent.type) {
            IntentType.MULTI_STEP_TASK -> listOf(
                "Decompose request into ordered sub-actions",
                "Verify prerequisites & permissions for each step",
                "Execute tools sequentially and report truthful outcomes"
            )
            IntentType.REASONING_TASK -> listOf(
                "Identify core variables and constraints",
                "Evaluate logical trade-offs step-by-step",
                "Deliver concise conclusion in user's language"
            )
            IntentType.TOOL_REQUEST -> listOf(
                "Validate target tool (${intent.suggestedTool ?: "auto"}) and parameters",
                "Check confirmation/permission guardrails",
                "Execute tool and narrate real result naturally"
            )
            IntentType.MEMORY_RECALL, IntentType.PERSONAL_QUERY -> listOf(
                "Query categorized MemoryStore for relevant facts",
                "Answer strictly from verified memories without guessing"
            )
            IntentType.FOLLOW_UP_QUESTION -> listOf(
                "Bind pronouns/references to recent 20-message context",
                "Answer directly without repeating prior boilerplate"
            )
            else -> emptyList()
        }
    }

    private fun classifyFastLocal(request: AIRequest): AIIntent {
        val text = request.rawInput.trim()
        val lower = text.lowercase(Locale.ENGLISH)

        if (text.isBlank()) {
            return AIIntent(
                type = IntentType.UNKNOWN,
                confidence = 0.0f,
                strategy = ProcessingStrategy.CLARIFY_BEFORE_ACTING,
                needsClarification = true
            )
        }

        // 1. Multi-step detection (multiple actions chained with "and", "aur", "then", "phir")
        val connectors = listOf(" and ", " aur ", " then ", " phir ", " uske baad ")
        val actionVerbs = listOf("open", "khol", "call", "torch", "flash", "volume", "brightness", "wifi", "bluetooth", "dnd", "whatsapp", "play", "baja", "remember", "yaad")
        val matchedActions = actionVerbs.count { lower.contains(it) }
        if (matchedActions >= 2 && connectors.any { lower.contains(it) }) {
            return AIIntent(
                type = IntentType.MULTI_STEP_TASK,
                confidence = 0.88f,
                entities = mapOf("sub_actions_detected" to matchedActions.toString()),
                requiredContext = listOf("recent_conversation", "device_tools"),
                strategy = ProcessingStrategy.MULTI_STEP_ORCHESTRATION
            )
        }

        // 2. Memory recall (check before MEMORY_SAVE so "what do you remember" is never misclassified as save)
        if (lower.contains("what do you remember") || lower.contains("do you remember") || lower.contains("kya yaad hai") || lower.contains("my memories") || lower.contains("mera naam kya")) {
            return AIIntent(
                type = IntentType.MEMORY_RECALL,
                confidence = 0.90f,
                requiredContext = listOf("memory_store"),
                strategy = ProcessingStrategy.MEMORY_AUGMENTED,
                suggestedTool = "list_memories"
            )
        }

        if (lower.contains("remember") || lower.contains("yaad rakh") || lower.contains("save this") || lower.contains("bhool ja") || lower.contains("forget")) {
            val isForget = lower.contains("forget") || lower.contains("bhool")
            return AIIntent(
                type = IntentType.MEMORY_SAVE,
                confidence = 0.91f,
                entities = mapOf("operation" to if (isForget) "forget" else "remember"),
                requiredContext = listOf("memory_store"),
                strategy = ProcessingStrategy.TOOL_EXECUTION,
                suggestedTool = if (isForget) "forget" else "remember"
            )
        }

        // 3. Tool requests
        val toolMatch = detectToolMatch(lower)
        if (toolMatch != null) {
            return AIIntent(
                type = IntentType.TOOL_REQUEST,
                confidence = 0.90f,
                entities = toolMatch.second,
                requiredContext = listOf("device_tools"),
                strategy = ProcessingStrategy.TOOL_EXECUTION,
                suggestedTool = toolMatch.first
            )
        }

        // 4. Follow-up question (short or starts with pronoun/connector when recent context exists)
        val followUpMarkers = listOf("aur ", "and ", "what about", "uska ", "uske ", "that ", "it ", "why?", "kaise?", "phir ", "then ", "is it", "should i")
        if (request.recentContext.isNotEmpty() &&
            (followUpMarkers.any { lower.startsWith(it) } || (lower.split(" ").size <= 5 && (lower.contains("it") || lower.contains("that") || lower.contains("ye") || lower.contains("wo"))))
        ) {
            return AIIntent(
                type = IntentType.FOLLOW_UP_QUESTION,
                confidence = 0.82f,
                requiredContext = listOf("recent_conversation"),
                strategy = ProcessingStrategy.CONTEXT_FOLLOW_UP
            )
        }

        // 5. Technical query (use word boundaries so substrings like "capital" never match "api")
        val techKeywords = listOf("kotlin", "android", "code", "bug", "error", "api", "gradle", "python", "json", "websocket", "server", "database", "algorithm", "function", "compile")
        if (techKeywords.any { kw -> Regex("\\b" + Regex.escape(kw) + "\\b").containsMatchIn(lower) }) {
            return AIIntent(
                type = IntentType.TECHNICAL_QUERY,
                confidence = 0.86f,
                requiredContext = listOf("recent_conversation"),
                strategy = ProcessingStrategy.STEP_BY_STEP_REASONING
            )
        }

        // 6. Reasoning / planning / comparison task (word boundaries prevent false substring matches)
        val reasoningKeywords = listOf("compare", "versus", "vs", "plan", "strategy", "decide", "pros and cons", "calculate", "why does", "explain how", "best way to")
        if (reasoningKeywords.any { kw -> Regex("\\b" + Regex.escape(kw) + "\\b").containsMatchIn(lower) }) {
            return AIIntent(
                type = IntentType.REASONING_TASK,
                confidence = 0.83f,
                requiredContext = listOf("recent_conversation"),
                strategy = ProcessingStrategy.STEP_BY_STEP_REASONING
            )
        }

        // 7. Personal query
        val personalKeywords = listOf("my ", "mera ", "meri ", "mere ", "about me", "mere baare")
        if (personalKeywords.any { lower.contains(it) }) {
            return AIIntent(
                type = IntentType.PERSONAL_QUERY,
                confidence = 0.78f,
                requiredContext = listOf("memory_store", "recent_conversation"),
                strategy = ProcessingStrategy.MEMORY_AUGMENTED
            )
        }

        // 8. General question vs casual conversation
        val questionMarkers = listOf("what", "who", "when", "where", "how", "why", "kya", "kaun", "kab", "kahan", "kaise", "kyun", "?")
        if (questionMarkers.any { lower.contains(it) }) {
            return AIIntent(
                type = IntentType.GENERAL_QUESTION,
                confidence = 0.76f,
                strategy = ProcessingStrategy.DIRECT_LIVE_ANSWER
            )
        }

        val casualMarkers = listOf("hello", "hi", "hey", "namaste", "kaise ho", "kya haal", "thanks", "thank you", "shukriya", "ok", "theek hai", "good morning", "good night")
        if (casualMarkers.any { lower.contains(it) }) {
            return AIIntent(
                type = IntentType.CONVERSATION,
                confidence = 0.84f,
                strategy = ProcessingStrategy.DIRECT_LIVE_ANSWER
            )
        }

        // Low-confidence fallback — do not blindly guess a tool or destructive action
        val wordCount = lower.split(Regex("\\s+")).filter { it.isNotBlank() }.size
        val conf = if (wordCount <= 2) 0.45f else 0.64f
        return AIIntent(
            type = if (conf < AIIntent.CONFIDENCE_THRESHOLD) IntentType.UNKNOWN else IntentType.CONVERSATION,
            confidence = conf,
            strategy = if (conf < AIIntent.CONFIDENCE_THRESHOLD) {
                ProcessingStrategy.CLARIFY_BEFORE_ACTING
            } else {
                ProcessingStrategy.DIRECT_LIVE_ANSWER
            },
            needsClarification = conf < AIIntent.CONFIDENCE_THRESHOLD
        )
    }

    private fun detectToolMatch(lower: String): Pair<String, Map<String, String>>? {
        return when {
            lower.contains("orb") ->
                "change_orb" to emptyMap()
            (lower.contains("custom instruction") || lower.contains("instructions")) &&
                (lower.contains("add") || lower.contains("show") || lower.contains("dikhao") ||
                    lower.contains("view") || lower.contains("edit") || lower.contains("remove") ||
                    lower.contains("delete") || lower.contains("enable") || lower.contains("disable") ||
                    lower.contains("band") || lower.contains("on") || lower.contains("off")) ->
                "manage_custom_instructions" to emptyMap()
            lower.contains("persona") ->
                "manage_persona_studio" to emptyMap()
            (lower.contains("girlfriend") || lower.contains("gf")) &&
                (lower.contains("name") || lower.contains("naam")) ->
                "manage_gf_name" to emptyMap()
            lower.contains("girlfriend") || lower.contains("gf mode") ||
                Regex("\\bgf\\b").containsMatchIn(lower) ||
                lower.contains("normal assistant mode") || lower.contains("normal mode") ->
                "toggle_girlfriend_mode" to emptyMap()
            lower.contains("live model") ||
                (lower.contains("model") && (lower.contains("switch") || lower.contains("change") || lower.contains("list") || lower.contains("dikhao") || lower.contains("gemini"))) ->
                "switch_live_model" to emptyMap()
            lower.contains("app update") || lower.contains("update check") ||
                lower.contains("download progress") || lower.contains("latest update") ||
                (lower.contains("update") && (lower.contains("download") || lower.contains("install") || lower.contains("check"))) ->
                "manage_app_update" to emptyMap()
            lower.contains("language") || lower.contains("bhasha") ||
                lower.contains("switch to hinglish") || lower.contains("switch to english") ||
                lower.contains("hindi mein baat") ->
                "change_language" to emptyMap()
            lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light") ->
                "set_torch" to mapOf("action" to if (lower.contains("off") || lower.contains("band") || lower.contains("bujha")) "off" else "on")
            lower.contains("battery") || lower.contains("charging") ->
                "get_battery" to emptyMap()
            lower.contains("time") || lower.contains("date") || lower.contains("tareekh") || lower.contains("samay") || lower.contains("kitne baje") ->
                "get_time" to emptyMap()
            lower.contains("volume") || lower.contains("awaaz") || lower.contains("sound") ->
                "set_volume" to emptyMap()
            lower.contains("brightness") || lower.contains("roshni") ->
                (if (lower.contains("set") || lower.contains("kar") || Regex("\\d+").containsMatchIn(lower)) "set_brightness" else "get_brightness") to emptyMap()
            lower.contains("wifi") || lower.contains("wi-fi") ->
                (if (lower.contains("status") || lower.contains("check") || lower.contains("connected")) "get_wifi_status" else "set_wifi") to emptyMap()
            lower.contains("bluetooth") ->
                (if (lower.contains("status") || lower.contains("check") || lower.contains("connected")) "get_bluetooth_status" else "set_bluetooth") to emptyMap()
            lower.contains("dnd") || lower.contains("do not disturb") || lower.contains("silent mode") ->
                (if (lower.contains("status") || lower.contains("check")) "get_dnd_status" else "set_dnd") to emptyMap()
            lower.contains("notification") ->
                "get_recent_notifications" to emptyMap()
            lower.contains("youtube") || lower.contains("gaana") || lower.contains("song") ->
                "play_youtube" to emptyMap()
            lower.contains("whatsapp") ->
                "send_whatsapp_message" to emptyMap()
            lower.contains("call ") || lower.contains("phone laga") || lower.contains("call karo") ->
                "call_contact" to emptyMap()
            lower.contains("search contact") || lower.contains("contact dhund") || lower.contains("number dhund") ->
                "search_contact" to emptyMap()
            lower.startsWith("open ") || lower.contains(" app khol") || lower.contains("khol do") ->
                "open_app" to emptyMap()
            else -> null
        }
    }

    private suspend fun classifyWithGeminiStructured(request: AIRequest): AIIntent? = withContext(Dispatchers.IO) {
        try {
            val apiKey = request.settings.apiKey.trim()
            if (apiKey.isEmpty()) return@withContext null

            val url =
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"

            val prompt = """
                Classify the user's intent into ONE of:
                GENERAL_QUESTION, FOLLOW_UP_QUESTION, PERSONAL_QUERY, TECHNICAL_QUERY,
                REASONING_TASK, MULTI_STEP_TASK, MEMORY_RECALL, MEMORY_SAVE, TOOL_REQUEST, CONVERSATION, UNKNOWN.
                Return strictly JSON: {"intent":"...", "confidence":0.0, "strategy":"...", "suggestedTool":""}
                User input: ${request.rawInput}
            """.trimIndent()

            val bodyJson = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", prompt) })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("responseMimeType", "application/json")
                    put("temperature", 0.0)
                })
            }.toString()

            val httpReq = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(httpReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val raw = resp.body?.string() ?: return@withContext null
                val root = json.parseToJsonElement(raw).jsonObject
                val textOut = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("content")?.jsonObject
                    ?.get("parts")?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("text")?.jsonPrimitive?.contentOrNull ?: return@withContext null

                val parsed: JsonObject = json.parseToJsonElement(textOut).jsonObject
                val intentName = parsed["intent"]?.jsonPrimitive?.contentOrNull ?: "UNKNOWN"
                val intentType = IntentType.entries.firstOrNull { it.name == intentName } ?: IntentType.UNKNOWN
                val confidence = (parsed["confidence"]?.jsonPrimitive?.floatOrNull ?: 0.5f).coerceIn(0f, 1f)
                val suggestedTool = parsed["suggestedTool"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

                val strategy = when {
                    confidence < AIIntent.CONFIDENCE_THRESHOLD -> ProcessingStrategy.CLARIFY_BEFORE_ACTING
                    intentType == IntentType.TOOL_REQUEST -> ProcessingStrategy.TOOL_EXECUTION
                    intentType == IntentType.MULTI_STEP_TASK -> ProcessingStrategy.MULTI_STEP_ORCHESTRATION
                    intentType == IntentType.REASONING_TASK || intentType == IntentType.TECHNICAL_QUERY -> ProcessingStrategy.STEP_BY_STEP_REASONING
                    intentType == IntentType.MEMORY_RECALL || intentType == IntentType.PERSONAL_QUERY -> ProcessingStrategy.MEMORY_AUGMENTED
                    intentType == IntentType.FOLLOW_UP_QUESTION -> ProcessingStrategy.CONTEXT_FOLLOW_UP
                    else -> ProcessingStrategy.DIRECT_LIVE_ANSWER
                }

                AIIntent(
                    type = intentType,
                    confidence = confidence,
                    strategy = strategy,
                    suggestedTool = suggestedTool,
                    needsClarification = confidence < AIIntent.CONFIDENCE_THRESHOLD
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}
