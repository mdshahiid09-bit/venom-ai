package com.venomai.free.keyboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Single authoritative bridge between Venom AI voice/tools and the built-in VenomKeyboardService.
 * Strictly enforces: Paid Plan -> Master Toggle ON -> Built-in IME Active -> Privacy Lock.
 * ZERO silent fallback to Accessibility ACTION_SET_TEXT or clipboard paste.
 */
object VenomKeyboardBridge {

    const val EXTRA_OPEN_KEYBOARD_STUDIO = "venom_open_keyboard_studio"
    const val EXTRA_START_VOICE_TYPING = "venom_auto_start_live"

    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    private val _isServiceBound = MutableStateFlow(false)
    val isServiceBound: StateFlow<Boolean> = _isServiceBound.asStateFlow()

    private val _isAssistantSpeaking = MutableStateFlow(false)
    val isAssistantSpeaking: StateFlow<Boolean> = _isAssistantSpeaking.asStateFlow()

    @Volatile
    private var lastAssistantAudioAtMs: Long = 0L

    private const val SPEAKER_ECHO_TAIL_MS = 750L

    private val LEADING_META_PREFIX_REGEX = Regex(
        """^(?i)(?:here(?:'s| is)\s+(?:your|the)\s+(?:message|reply|translated\s+text|translation|draft|note|text)\s*:\s*|(?:message|reply|translated(?:\s+text)?|translation|draft|note|text|output)\s*:\s*)"""
    )

    fun setAssistantSpeaking(speaking: Boolean, nowMs: Long = System.currentTimeMillis()) {
        if (speaking || _isAssistantSpeaking.value) {
            lastAssistantAudioAtMs = nowMs
        }
        _isAssistantSpeaking.value = speaking
    }

    fun isSpeakerEchoWindowActive(
        nowMs: Long = System.currentTimeMillis(),
        echoTailMs: Long = SPEAKER_ECHO_TAIL_MS
    ): Boolean {
        if (_isAssistantSpeaking.value) return true
        val last = lastAssistantAudioAtMs
        return last > 0L && (nowMs - last) in 0L until echoTailMs
    }

    /**
     * Strips accidental leading meta labels (e.g. "Here is your message:", "Reply:", "Translated:")
     * and balanced outer quotes without altering legitimate message words or contractions.
     */
    fun sanitizeKeyboardPayload(rawText: String): String {
        var cleaned = rawText.trim()
        if (cleaned.isEmpty()) return ""
        repeat(2) {
            val stripped = LEADING_META_PREFIX_REGEX.replaceFirst(cleaned, "").trim()
            if (stripped == cleaned) return@repeat
            cleaned = stripped
        }
        if (cleaned.length >= 2) {
            val first = cleaned.first()
            val last = cleaned.last()
            val isBalancedOuterQuotes =
                (first == '"' && last == '"') ||
                    (first == '\'' && last == '\'') ||
                    (first == '“' && last == '”')
            if (isBalancedOuterQuotes) {
                val inner = cleaned.substring(1, cleaned.length - 1).trim()
                if (inner.isNotEmpty() || first == '"' || first == '“' || first == '\'') {
                    cleaned = inner
                }
            }
        }
        return cleaned.trim()
    }

    private val _liveState = MutableStateFlow(VenomKeyboardLiveState())
    val liveState: StateFlow<VenomKeyboardLiveState> = _liveState.asStateFlow()

    private val commandChannel = Channel<LiveTypeCommand>(capacity = Channel.BUFFERED)
    val commands: Flow<LiveTypeCommand> = commandChannel.receiveAsFlow()

    private val stopSignal = MutableStateFlow(0L)
    val stopRequests: StateFlow<Long> = stopSignal.asStateFlow()

    private val undoSignal = MutableStateFlow(0L)
    val undoRequests: StateFlow<Long> = undoSignal.asStateFlow()

    // Phase-2 hook: wired by Venom AI voice/translator engine when active
    @Volatile
    var onTranslateRequested: ((text: String) -> Unit)? = null

    @Volatile
    var onMicRequested: (() -> Unit)? = null

    @Volatile
    var onOpenSettingsRequested: (() -> Unit)? = null

    @Volatile
    var readTextBeforeCursorProvider: ((maxChars: Int) -> String)? = null

    @Volatile
    var readInputSnapshotProvider: (() -> KeyboardInputSnapshot)? = null

    internal fun getCurrentDraftBeforeCursor(maxChars: Int = 500): String {
        if (_liveState.value.isPrivacyLocked) return ""
        return runCatching { readTextBeforeCursorProvider?.invoke(maxChars).orEmpty() }.getOrDefault("")
    }

    internal fun getCurrentInputSnapshot(): KeyboardInputSnapshot {
        if (_liveState.value.isPrivacyLocked) {
            return KeyboardInputSnapshot(isPrivacyLocked = true)
        }
        return runCatching {
            readInputSnapshotProvider?.invoke() ?: KeyboardInputSnapshot()
        }.getOrDefault(KeyboardInputSnapshot())
    }

    fun buildLiveStatusPromptBlock(context: Context, isPaidPlan: Boolean): String {
        val enabled = isKeyboardEnabledInSystem(context)
        val selected = isKeyboardSelectedAsDefault(context)
        val bound = _isServiceBound.value
        val liveEnabled = VenomKeyboardRepository.settingsFlow.value.liveTypingEnabled
        val privacyLocked = _liveState.value.isPrivacyLocked
        val ready = isPaidPlan && liveEnabled && (selected || bound) && !privacyLocked
        return "[VENOM KEYBOARD LIVE STATUS]\n" +
            "- PaidUnlocked=$isPaidPlan | LiveTypingToggle=$liveEnabled | EnabledInSystem=$enabled | " +
            "SelectedAsDefault=$selected | ServiceBound=$bound | PrivacyLock=$privacyLocked | ReadyNow=$ready\n" +
            "- Tools available: venom_keyboard_status, venom_keyboard_read_current_input, " +
            "venom_keyboard_live_type, venom_keyboard_translate_type, venom_keyboard_ai_edit, venom_keyboard_undo.\n" +
            "- When asked if you can use the keyboard, ALWAYS call venom_keyboard_status() FIRST! " +
            "If ready, confirm confidently and offer to live-type replies/notes (user manually taps Send). " +
            "Only refuse with the exact reason if status shows Free plan, toggle OFF, keyboard not enabled/selected, or Privacy Lock ON.\n" +
            "- When asked to write/reply/translate/type on screen, call venom_keyboard_live_type or venom_keyboard_translate_type (NEVER auto-send)."
    }

    internal fun setServiceBound(bound: Boolean) {
        _isServiceBound.value = bound
        if (!bound) {
            readTextBeforeCursorProvider = null
            readInputSnapshotProvider = null
            _liveState.value = _liveState.value.copy(
                isTyping = false,
                isAiBusy = false,
                activeKeyId = null,
                activeKeyLabel = null,
                trailPoints = emptyList()
            )
        }
    }

    internal fun updateLiveState(transform: (VenomKeyboardLiveState) -> VenomKeyboardLiveState) {
        _liveState.value = transform(_liveState.value)
    }

    fun isKeyboardEnabledInSystem(context: Context): Boolean {
        val pkg = context.packageName
        return runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                ?: return@runCatching false
            imm.enabledInputMethodList.any { info ->
                info.packageName == pkg ||
                    info.serviceName.endsWith("VenomKeyboardService")
            }
        }.getOrDefault(false) || _isServiceBound.value
    }

    fun isKeyboardSelectedAsDefault(context: Context): Boolean {
        val pkg = context.packageName
        if (_isServiceBound.value) return true
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val matched = runCatching {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.currentInputMethodInfo?.packageName == pkg
            }.getOrDefault(false)
            if (matched) return true
        }
        return runCatching {
            val current = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            ).orEmpty()
            current.contains("$pkg/.keyboard.VenomKeyboardService") ||
                current.contains("$pkg/com.venomai.free.keyboard.VenomKeyboardService")
        }.getOrDefault(false)
    }

    fun openSystemInputMethodSettings(context: Context) {
        runCatching {
            val intent = android.content.Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun showKeyboardPicker(context: Context) {
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showInputMethodPicker()
        }
    }

    fun canLiveType(isPaidPlan: Boolean, ignoreServiceBound: Boolean = false): LiveTypeGateResult {
        if (!isPaidPlan) return LiveTypeGateResult.PLAN_REQUIRED
        val settings = VenomKeyboardRepository.settingsFlow.value
        if (!settings.liveTypingEnabled) return LiveTypeGateResult.TOGGLE_OFF
        if (_liveState.value.isPrivacyLocked) return LiveTypeGateResult.PRIVACY_LOCKED
        if (!ignoreServiceBound && !_isServiceBound.value) return LiveTypeGateResult.IME_NOT_ACTIVE
        return LiveTypeGateResult.ALLOWED
    }

    fun refusalMessage(result: LiveTypeGateResult, femalePersona: Boolean = false): String {
        val verb = if (femalePersona) "sakti" else "sakta"
        return when (result) {
            LiveTypeGateResult.PLAN_REQUIRED ->
                "Venom Keyboard live typing sirf PRO aur MAX plans ke liye hai."
            LiveTypeGateResult.TOGGLE_OFF ->
                "Main abhi live typing nahi kar $verb hoon — Venom Keyboard ka live typing toggle OFF hai."
            LiveTypeGateResult.IME_NOT_ACTIVE ->
                "Main abhi live typing nahi kar $verb hoon — pehle Venom Lab se Venom Keyboard enable aur select kar lo."
            LiveTypeGateResult.PRIVACY_LOCKED ->
                "Password ya OTP field par Privacy Lock ON hai, isliye main yahan read ya live type nahi kar $verb."
            LiveTypeGateResult.EMPTY_TEXT ->
                "Type karne ke liye koi text nahi mila."
            LiveTypeGateResult.ALLOWED -> "OK"
        }
    }

    fun enqueueLiveType(
        text: String,
        isPaidPlan: Boolean,
        speedPreset: KeyboardSpeedPreset? = null,
        replacePreviousChars: Int = 0,
        meaningPreview: String? = null,
        autoSendAfter: Boolean = false
    ): LiveTypeGateResult {
        val cleanText = if (text.isNotEmpty()) sanitizeKeyboardPayload(text) else ""
        if (cleanText.isEmpty() && replacePreviousChars <= 0) return LiveTypeGateResult.EMPTY_TEXT
        val gate = canLiveType(isPaidPlan = isPaidPlan)
        if (gate != LiveTypeGateResult.ALLOWED) return gate
        val cmd = LiveTypeCommand(
            text = cleanText,
            speedPreset = speedPreset,
            replacePreviousChars = replacePreviousChars,
            meaningPreview = meaningPreview,
            autoSendAfter = autoSendAfter
        )
        if (Looper.myLooper() == Looper.getMainLooper()) {
            commandChannel.trySend(cmd)
        } else {
            mainHandler.post { commandChannel.trySend(cmd) }
        }
        return LiveTypeGateResult.ALLOWED
    }

    fun stopTyping() {
        stopSignal.value = System.nanoTime()
    }

    fun undoLastAiEdit() {
        undoSignal.value = System.nanoTime()
    }
}
