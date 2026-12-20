package com.venomai.free.keyboard

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import kotlin.random.Random
import android.os.TransactionTooLargeException
import android.content.ClipDescription
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.KeyEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import androidx.core.content.ContextCompat
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.venomai.free.MainActivity
import com.venomai.free.keyboard.ui.VenomKeyboardView
import com.venomai.free.overlay.OverlayLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 100% Real Gboard-style Venom Keyboard InputMethodService.
 * Uses direct InputConnection.commitText() / deleteSurroundingText() synced 1:1 with
 * neon key-press highlights, floating preview bubbles, fading light trails, and
 * Multi-Provider BYOK AI (Gemini / Groq / OpenRouter) right inside any app.
 */
class VenomKeyboardService : InputMethodService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var composeView: ComposeView? = null
    private var typingJob: Job? = null
    private var aiJob: Job? = null
    private var trailClearJob: Job? = null
    private var bannerClearJob: Job? = null
    private var lastLearnedWord: String = ""
    private var lastAutocorrectOriginal: String? = null
    private var lastAutocorrectCommitted: String? = null
    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        val settings = VenomKeyboardRepository.settingsFlow.value
        val state = VenomKeyboardBridge.liveState.value
        if (!settings.clipboardEnabled || state.isPrivacyLocked) return@OnPrimaryClipChangedListener
        capturePrimaryClipboardToStore(showFeedback = false)
    }

    private var lastUndoReplacedText: String = ""
    private var lastUndoInsertedCount: Int = 0
    private var activeKeySeq: Long = 0L
    private var speechRecognizer: SpeechRecognizer? = null

    private fun attachOwnersToWindowAndView(targetView: View?) {
        val owner = lifecycleOwner ?: return
        runCatching {
            window?.window?.decorView?.let { decor ->
                decor.setViewTreeLifecycleOwner(owner)
                decor.setViewTreeSavedStateRegistryOwner(owner)
                decor.setViewTreeViewModelStoreOwner(owner)
            }
        }
        targetView?.let { v ->
            v.setViewTreeLifecycleOwner(owner)
            v.setViewTreeSavedStateRegistryOwner(owner)
            v.setViewTreeViewModelStoreOwner(owner)
        }
    }

    override fun onCreate() {
        super.onCreate()
        VenomKeyboardRepository.init(applicationContext)
        VenomKeyboardSuggester.init(applicationContext)
        VenomKeyboardClipboardStore.init(applicationContext)
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.addPrimaryClipChangedListener(clipChangedListener)
        }
        lifecycleOwner = OverlayLifecycleOwner().apply { onCreate() }
        attachOwnersToWindowAndView(null)
        VenomKeyboardBridge.setServiceBound(true)
        VenomKeyboardBridge.readTextBeforeCursorProvider = { maxChars ->
            if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) ""
            else runCatching {
                currentInputConnection?.getTextBeforeCursor(maxChars, 0)?.toString().orEmpty()
            }.getOrDefault("")
        }
        VenomKeyboardBridge.readInputSnapshotProvider = {
            if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) {
                KeyboardInputSnapshot(isPrivacyLocked = true)
            } else {
                val ic = currentInputConnection
                KeyboardInputSnapshot(
                    beforeCursor = runCatching { ic?.getTextBeforeCursor(500, 0)?.toString().orEmpty() }.getOrDefault(""),
                    afterCursor = runCatching { ic?.getTextAfterCursor(300, 0)?.toString().orEmpty() }.getOrDefault(""),
                    selectedText = runCatching { ic?.getSelectedText(0)?.toString().orEmpty() }.getOrDefault(""),
                    clipboardSnippet = readClipboardSnippet().orEmpty(),
                    isPrivacyLocked = false
                )
            }
        }

        serviceScope.launch {
            VenomKeyboardBridge.commands.collect { cmd ->
                runLiveTypeCommand(cmd)
            }
        }
        serviceScope.launch {
            VenomKeyboardBridge.stopRequests.drop(1).collect {
                cancelActiveTyping()
            }
        }
        serviceScope.launch {
            VenomKeyboardBridge.undoRequests.drop(1).collect {
                performUndoLastAiEdit()
            }
        }
        serviceScope.launch {
            VenomKeyboardBridge.isAssistantSpeaking.collect { speaking ->
                if (speaking && VenomKeyboardBridge.liveState.value.isListeningVoice) {
                    stopVoiceDictation()
                    showTemporaryStatus("Paused mic while Venom is speaking", durationMs = 1400L)
                }
            }
        }
    }

    override fun onCreateInputView(): View {
        if (lifecycleOwner == null) {
            lifecycleOwner = OverlayLifecycleOwner().apply { onCreate() }
        }
        val owner = lifecycleOwner!!
        attachOwnersToWindowAndView(null)

        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(owner))
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setContent {
                val settings by VenomKeyboardRepository.settingsFlow.collectAsState()
                val liveState by VenomKeyboardBridge.liveState.collectAsState()
                VenomKeyboardView(
                    settings = settings,
                    liveState = liveState,
                    onCommitText = { text, keyId -> handleManualCommit(text, keyId) },
                    onBackspace = { handleManualBackspace() },
                    onEnterAction = { handleEnterAction() },
                    onSwitchKeyboard = { VenomKeyboardBridge.showKeyboardPicker(this@VenomKeyboardService) },
                    onStopTyping = { cancelActiveTyping() },
                    onUndo = { performUndoLastAiEdit() },
                    onPasteClipboard = { pasteClipboard() },
                    onPasteClipboardText = { snippet -> pasteClipboardText(snippet) },
                    onTranslateText = { snippet -> handleTranslate(explicitText = snippet) },
                    onCommitSuggestion = { word -> handleCommitSuggestion(word) },
                    onRemoveSuggestion = { word -> handleRemoveSuggestion(word) },
                    onTogglePinClipboard = { id -> togglePinClipboard(id) },
                    onDeleteClipboardItem = { id -> deleteClipboardItem(id) },
                    onClearUnpinnedClipboard = { clearUnpinnedClipboard() },
                    onCopyAgainClipboard = { txt -> copyTextToSystemClipboard(txt) },
                    onToggleClipboardEnabled = { enabled ->
                        VenomKeyboardRepository.update(applicationContext) { it.copy(clipboardEnabled = enabled) }
                    },
                    onToggleToolbar = {
                        VenomKeyboardBridge.updateLiveState { it.copy(toolbarExpanded = !it.toolbarExpanded) }
                    },
                    onToggleLanguage = { toggleLanguageLayout() },
                    onToggleOneHanded = { cycleOneHandedMode() },
                    onClearClipboard = { clearClipboard() },
                    onRefreshClipboard = { refreshClipboardSnapshot() },
                    onTranslateClipboard = { handleTranslate(explicitText = null) },
                    onTransformDraft = { mode -> handleTransformDraft(mode) },
                    onToggleQuickAiBar = {
                        VenomKeyboardBridge.updateLiveState {
                            it.copy(quickAiBarOpen = !it.quickAiBarOpen, errorText = null)
                        }
                    },
                    onCycleTheme = { cycleGlowTheme() },
                    onOpenSettings = { openKeyboardSettings() },
                    onMoveCursor = { delta -> handleMoveCursor(delta) },
                    onMicClick = { handleMicRequest() },
                    onMicLongPress = { handleMicLongPressVenomLive() },
                    onClearMeaning = {
                        VenomKeyboardBridge.updateLiveState {
                            it.copy(meaningPreview = null, translatorModeActive = false)
                        }
                    },
                    onDismissError = {
                        VenomKeyboardBridge.updateLiveState { it.copy(errorText = null) }
                    }
                )
            }
        }
        composeView = view
        return view
    }

    override fun onWindowShown() {
        super.onWindowShown()
        attachOwnersToWindowAndView(composeView)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        attachOwnersToWindowAndView(composeView)
        val privacyLocked = isSensitiveInput(info)
        val actionInfo = resolveImeAction(info)
        val customLabel = info?.actionLabel?.toString()?.takeIf { it.isNotBlank() }
        val isMultiline = ((info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val clipEnabled = VenomKeyboardRepository.settingsFlow.value.clipboardEnabled
        if (!privacyLocked && clipEnabled) {
            capturePrimaryClipboardToStore(showFeedback = false)
        }
        val entries = if (privacyLocked || !clipEnabled) emptyList() else VenomKeyboardClipboardStore.entries()
        VenomKeyboardBridge.updateLiveState { st ->
            st.copy(
                isPrivacyLocked = privacyLocked,
                imeActionLabel = customLabel ?: actionInfo.first,
                imeActionCode = actionInfo.second,
                imeCustomActionLabel = customLabel,
                isMultilineField = isMultiline,
                clipboardPreview = entries.firstOrNull()?.text,
                clipboardEntries = entries,
                clipboardHistory = entries.map { it.text }.take(40),
                activeKeyId = null,
                activeKeyLabel = null,
                errorText = null,
                trailPoints = emptyList(),
                lastAutocorrectOriginal = null,
                lastAutocorrectCommitted = null
            )
        }
        lastAutocorrectOriginal = null
        lastAutocorrectCommitted = null
        refreshSuggestions()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int,
        newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        refreshSuggestions()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        stopVoiceDictation()
        cancelActiveTyping()
    }

    override fun onDestroy() {
        stopVoiceDictation()
        destroySpeechRecognizer()
        cancelActiveTyping()
        aiJob?.cancel()
        bannerClearJob?.cancel()
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.removePrimaryClipChangedListener(clipChangedListener)
        }
        VenomKeyboardBridge.setServiceBound(false)
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
        composeView = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun isSensitiveInput(info: EditorInfo?): Boolean {
        val type = info?.inputType ?: return false
        val cls = type and InputType.TYPE_MASK_CLASS
        val variation = type and InputType.TYPE_MASK_VARIATION
        val incognito = (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        if (incognito) return true
        return when (cls) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    private fun resolveImeAction(info: EditorInfo?): Pair<String, Int> {
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        return when (action) {
            EditorInfo.IME_ACTION_SEND -> "Send" to action
            EditorInfo.IME_ACTION_SEARCH -> "Search" to action
            EditorInfo.IME_ACTION_NEXT -> "Next" to action
            EditorInfo.IME_ACTION_PREVIOUS -> "Prev" to action
            EditorInfo.IME_ACTION_DONE -> "Done" to action
            EditorInfo.IME_ACTION_GO -> "Go" to action
            else -> "Enter" to EditorInfo.IME_ACTION_NONE
        }
    }

    private fun isSensitiveClip(cm: ClipboardManager): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            cm.primaryClipDescription?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            false
        }
    }

    private fun readClipboardSnippet(): String? {
        return runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
            if (isSensitiveClip(cm)) return null
            val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
            if (text.isNullOrBlank()) null else text
        }.getOrNull()
    }

    private fun capturePrimaryClipboardToStore(showFeedback: Boolean) {
        val raw = readClipboardSnippet() ?: return
        when (val res = VenomKeyboardClipboardStore.addClip(raw)) {
            is ClipboardAddResult.Saved -> {
                VenomKeyboardBridge.updateLiveState { st ->
                    st.copy(
                        clipboardPreview = raw,
                        clipboardEntries = res.entries,
                        clipboardHistory = res.entries.map { it.text }.take(40)
                    )
                }
            }
            is ClipboardAddResult.TooLarge -> {
                showInlineError("Clip is ${res.length} chars (max ${res.maxChars} chars saved).")
            }
            ClipboardAddResult.Skipped -> Unit
        }
    }

    private fun copyTextToSystemClipboard(text: String) {
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("Venom Clip", text))
            showTemporaryStatus("Copied (${text.length} chars)")
        }.onFailure { err ->
            if (err is TransactionTooLargeException) {
                showInlineError("Too large for system clipboard — kept safe in Venom history.")
            } else {
                showInlineError("Could not copy to system clipboard.")
            }
        }
    }

    private fun pasteClipboard() {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) return
        val text = readClipboardSnippet() ?: return
        pasteClipboardText(text)
    }

    private fun pasteClipboardText(text: String) {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked || text.isEmpty()) return
        val ic = currentInputConnection ?: return
        if (text.length <= 1000) {
            ic.commitText(text, 1)
            triggerKeyFeedback()
            refreshSuggestions()
        } else {
            serviceScope.launch {
                val chunkSize = 800
                var idx = 0
                while (idx < text.length) {
                    val end = (idx + chunkSize).coerceAtMost(text.length)
                    currentInputConnection?.commitText(text.substring(idx, end), 1)
                    idx = end
                    delay(12L)
                }
                showTemporaryStatus("Pasted ${text.length} chars")
                refreshSuggestions()
            }
        }
    }

    private fun clearClipboard() {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) return
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cm?.clearPrimaryClip()
            } else {
                cm?.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        }
        VenomKeyboardClipboardStore.clearAll()
        VenomKeyboardBridge.updateLiveState {
            it.copy(clipboardPreview = null, clipboardEntries = emptyList(), clipboardHistory = emptyList())
        }
        showTemporaryStatus("Clipboard cleared")
        triggerKeyFeedback()
    }

    private fun refreshClipboardSnapshot() {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) {
            showInlineError("Privacy Lock ON — clipboard disabled on password/OTP field.")
            return
        }
        capturePrimaryClipboardToStore(showFeedback = false)
        val entries = VenomKeyboardClipboardStore.entries()
        VenomKeyboardBridge.updateLiveState { st ->
            st.copy(
                clipboardPreview = entries.firstOrNull()?.text,
                clipboardEntries = entries,
                clipboardHistory = entries.map { it.text }.take(40),
                errorText = null
            )
        }
    }

    private fun cycleGlowTheme() {
        val allThemes = KeyboardGlowTheme.entries
        var nextLabel = ""
        VenomKeyboardRepository.update(applicationContext) { cfg ->
            val nextIdx = (allThemes.indexOf(cfg.glowTheme) + 1) % allThemes.size
            val nextTheme = allThemes[nextIdx]
            nextLabel = nextTheme.label
            cfg.copy(glowTheme = nextTheme)
        }
        showTemporaryStatus("Theme: $nextLabel", durationMs = 1500L)
        triggerKeyFeedback()
    }

    private fun showTemporaryStatus(message: String, durationMs: Long = 1500L) {
        bannerClearJob?.cancel()
        VenomKeyboardBridge.updateLiveState { it.copy(statusBanner = message, errorText = null) }
        bannerClearJob = serviceScope.launch {
            delay(durationMs)
            VenomKeyboardBridge.updateLiveState {
                if (it.statusBanner == message) it.copy(statusBanner = null) else it
            }
        }
    }

    private fun showInlineError(message: String) {
        VenomKeyboardBridge.updateLiveState {
            it.copy(isAiBusy = false, statusBanner = null, errorText = message)
        }
    }

    private fun openKeyboardSettings() {
        triggerKeyFeedback()
        val launched = try {
            val intent = Intent(this@VenomKeyboardService, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
                putExtra(VenomKeyboardBridge.EXTRA_OPEN_KEYBOARD_STUDIO, true)
            }
            requestHideSelf(0)
            startActivity(intent)
            true
        } catch (e: Throwable) {
            showInlineError("Unable to open Settings: ${e.localizedMessage ?: "system blocked launch"}")
            false
        }
        if (launched) {
            VenomKeyboardBridge.onOpenSettingsRequested?.invoke()
        }
    }

    private fun handleMicRequest() {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) {
            showInlineError("Privacy Lock ON — voice input blocked on password/OTP field.")
            return
        }
        triggerKeyFeedback()
        if (VenomKeyboardBridge.liveState.value.isListeningVoice) {
            stopVoiceDictation()
            return
        }
        if (VenomKeyboardBridge.isSpeakerEchoWindowActive()) {
            showTemporaryStatus("Venom is speaking — wait a moment", durationMs = 1400L)
            return
        }
        val hasMicPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMicPerm && SpeechRecognizer.isRecognitionAvailable(this)) {
            startInlineVoiceDictation()
        } else {
            showInlineError("Mic permission needed in Venom AI — opening Voice mode...")
            handleMicLongPressVenomLive()
        }
    }

    private fun handleMicLongPressVenomLive() {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) {
            showInlineError("Privacy Lock ON — voice input blocked on password/OTP field.")
            return
        }
        stopVoiceDictation()
        triggerKeyFeedback()
        val hook = VenomKeyboardBridge.onMicRequested
        if (hook != null) {
            hook.invoke()
            showTemporaryStatus("Venom Live Mic toggled", durationMs = 1500L)
        }
        try {
            val intent = Intent(this@VenomKeyboardService, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
                putExtra(VenomKeyboardBridge.EXTRA_START_VOICE_TYPING, true)
            }
            requestHideSelf(0)
            startActivity(intent)
            showTemporaryStatus("Opening Venom Live Voice...", durationMs = 1800L)
        } catch (e: Throwable) {
            showInlineError("Could not launch Venom Live: ${e.localizedMessage ?: "blocked"}")
        }
    }

    private fun startInlineVoiceDictation() {
        destroySpeechRecognizer()
        val recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(this)
        } catch (e: Throwable) {
            showInlineError("Voice recognizer unavailable: ${e.localizedMessage ?: "error"}")
            return
        }
        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                VenomKeyboardBridge.updateLiveState {
                    it.copy(isListeningVoice = true, statusBanner = "Listening… (tap Mic to stop)", errorText = null)
                }
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                VenomKeyboardBridge.updateLiveState {
                    if (it.isListeningVoice) it.copy(statusBanner = "Transcribing…") else it
                }
            }

            override fun onError(error: Int) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech heard — try again"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Voice timed out"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during voice input"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Grant Microphone permission in Venom AI"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Mic busy — try again"
                    else -> "Voice input error ($error)"
                }
                VenomKeyboardBridge.updateLiveState {
                    it.copy(isListeningVoice = false, statusBanner = null, errorText = msg)
                }
                destroySpeechRecognizer()
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()?.trim().orEmpty()
                VenomKeyboardBridge.updateLiveState {
                    it.copy(isListeningVoice = false, statusBanner = null, errorText = null)
                }
                if (VenomKeyboardBridge.isSpeakerEchoWindowActive()) {
                    showTemporaryStatus("Ignored speaker echo", durationMs = 1200L)
                    destroySpeechRecognizer()
                    return
                }
                if (spoken.isNotEmpty() && !VenomKeyboardBridge.liveState.value.isPrivacyLocked) {
                    currentInputConnection?.commitText("$spoken ", 1)
                    triggerKeyFeedback()
                } else if (spoken.isEmpty()) {
                    showInlineError("No speech detected.")
                }
                destroySpeechRecognizer()
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val recIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        try {
            VenomKeyboardBridge.updateLiveState {
                it.copy(isListeningVoice = true, statusBanner = "Listening… (tap Mic to stop)", errorText = null)
            }
            recognizer.startListening(recIntent)
        } catch (e: Throwable) {
            destroySpeechRecognizer()
            VenomKeyboardBridge.updateLiveState { it.copy(isListeningVoice = false, statusBanner = null) }
            showInlineError("Could not start mic: ${e.localizedMessage ?: "error"}")
        }
    }

    private fun stopVoiceDictation() {
        runCatching { speechRecognizer?.stopListening() }
        runCatching { speechRecognizer?.cancel() }
        destroySpeechRecognizer()
        if (VenomKeyboardBridge.liveState.value.isListeningVoice) {
            VenomKeyboardBridge.updateLiveState {
                it.copy(isListeningVoice = false, statusBanner = null)
            }
        }
    }

    private fun destroySpeechRecognizer() {
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    private fun resolveDraftAndReplaceCount(explicitText: String?): Pair<String, Int> {
        if (!explicitText.isNullOrBlank()) return explicitText.trim() to 0
        val ic = currentInputConnection
        val selected = ic?.getSelectedText(0)?.toString().orEmpty()
        if (selected.isNotBlank()) return selected.trim() to 0
        val before = ic?.getTextBeforeCursor(500, 0)?.toString().orEmpty()
        if (before.isNotBlank()) return before.trim() to before.length
        val clip = readClipboardSnippet().orEmpty()
        return clip.trim() to 0
    }

    private fun handleTranslate(explicitText: String?) {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) {
            showInlineError("Privacy Lock ON — translate disabled on password/OTP field.")
            return
        }
        triggerKeyFeedback()
        val settings = VenomKeyboardRepository.settingsFlow.value
        val (sourceText, replaceCount) = resolveDraftAndReplaceCount(explicitText)
        if (sourceText.isBlank()) {
            showInlineError("Type or copy text first, then tap Translate.")
            return
        }

        val targetLang = settings.translatorTargetLanguage.displayName
        aiJob?.cancel()
        VenomKeyboardBridge.updateLiveState {
            it.copy(
                translatorModeActive = true,
                quickAiBarOpen = false,
                isAiBusy = true,
                errorText = null,
                meaningPreview = "Translating → $targetLang (${settings.selectedProvider.displayName})..."
            )
        }
        aiJob = serviceScope.launch {
            val res = VenomKeyboardAiEngine.translateWithPreview(
                context = applicationContext,
                text = sourceText,
                targetLanguage = targetLang
            )
            if (!res.isSuccess) {
                VenomKeyboardBridge.updateLiveState {
                    it.copy(isAiBusy = false, translatorModeActive = false, meaningPreview = null)
                }
                showInlineError(res.errorMessage ?: "Translation failed.")
                return@launch
            }
            VenomKeyboardBridge.updateLiveState {
                it.copy(isAiBusy = false, meaningPreview = res.meaningPreview)
            }
            val translated = res.translatedText.orEmpty()
            if (VenomKeyboardRepository.settingsFlow.value.liveTypingEnabled) {
                runLiveTypeCommand(
                    LiveTypeCommand(
                        text = translated,
                        replacePreviousChars = replaceCount,
                        meaningPreview = res.meaningPreview,
                        autoSendAfter = false
                    )
                )
            } else {
                applyDirectToolbarReplacement(translated, replaceCount, res.meaningPreview)
            }
        }
    }

    private fun handleTransformDraft(mode: KeyboardTransformMode) {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) {
            showInlineError("Privacy Lock ON — AI edit disabled on password/OTP field.")
            return
        }
        triggerKeyFeedback()
        val settings = VenomKeyboardRepository.settingsFlow.value
        val (sourceText, replaceCount) = resolveDraftAndReplaceCount(null)
        if (sourceText.isBlank()) {
            showInlineError("Type or copy text first, then tap ${mode.label}.")
            return
        }
        aiJob?.cancel()
        VenomKeyboardBridge.updateLiveState {
            it.copy(
                isAiBusy = true,
                quickAiBarOpen = false,
                errorText = null,
                statusBanner = "${mode.label} (${settings.selectedProvider.displayName})..."
            )
        }
        aiJob = serviceScope.launch {
            val res = VenomKeyboardAiEngine.transformDraft(
                context = applicationContext,
                text = sourceText,
                mode = mode
            )
            if (!res.isSuccess) {
                showInlineError(res.errorMessage ?: "${mode.label} failed.")
                return@launch
            }
            VenomKeyboardBridge.updateLiveState { it.copy(isAiBusy = false, statusBanner = null) }
            val rewritten = res.correctedText.orEmpty()
            if (VenomKeyboardRepository.settingsFlow.value.liveTypingEnabled) {
                runLiveTypeCommand(
                    LiveTypeCommand(
                        text = rewritten,
                        replacePreviousChars = replaceCount,
                        meaningPreview = res.summary,
                        autoSendAfter = false
                    )
                )
            } else {
                applyDirectToolbarReplacement(rewritten, replaceCount, res.summary)
            }
        }
    }

    private fun applyDirectToolbarReplacement(
        text: String,
        replacePreviousChars: Int,
        meaningPreview: String?
    ) {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked || text.isEmpty()) return
        val ic = currentInputConnection ?: return
        lastUndoReplacedText = if (replacePreviousChars > 0) {
            ic.getTextBeforeCursor(replacePreviousChars, 0)?.toString().orEmpty()
        } else ""
        if (replacePreviousChars > 0) {
            ic.deleteSurroundingText(replacePreviousChars, 0)
        }
        ic.commitText(text, 1)
        lastUndoInsertedCount = text.length
        VenomKeyboardBridge.updateLiveState {
            it.copy(
                canUndo = true,
                meaningPreview = meaningPreview ?: it.meaningPreview,
                errorText = null
            )
        }
        triggerKeyFeedback()
    }

    private fun handleMoveCursor(delta: Int) {
        if (delta == 0) return
        val ic = currentInputConnection ?: return
        val movedViaSelection = runCatching {
            val extracted = ic.getExtractedText(ExtractedTextRequest(), 0) ?: return@runCatching false
            val textLen = extracted.text?.length ?: return@runCatching false
            val cur = extracted.selectionEnd.coerceIn(0, textLen)
            val next = (cur + delta).coerceIn(0, textLen)
            if (next != cur) {
                ic.setSelection(next, next)
                triggerKeyFeedback()
            }
            true
        }.getOrDefault(false)
        if (!movedViaSelection) {
            val keyCode = if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            repeat(abs(delta).coerceAtMost(6)) {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
        }
    }

    private fun handleManualCommit(text: String, keyId: String) {
        val ic = currentInputConnection
        val settings = VenomKeyboardRepository.settingsFlow.value
        val state = VenomKeyboardBridge.liveState.value

        val isBoundary = text == " " || text == "." || text == "," || text == "?" || text == "!"
        if (isBoundary && !state.isPrivacyLocked && ic != null) {
            val before = runCatching { ic.getTextBeforeCursor(80, 0)?.toString().orEmpty() }.getOrDefault("")
            val (active, prev) = VenomKeyboardSuggester.extractContext(before)
            if (text == " " && settings.autoCorrectEnabled && active.isNotEmpty()) {
                val res = VenomKeyboardSuggester.suggest(before, nextWordEnabled = false)
                val fix = res.bestCorrection
                if (fix != null && !fix.equals(active, ignoreCase = false)) {
                    ic.deleteSurroundingText(active.length, 0)
                    ic.commitText("$fix ", 1)
                    lastAutocorrectOriginal = active
                    lastAutocorrectCommitted = "$fix "
                    VenomKeyboardSuggester.learnWord(fix, prev.ifBlank { lastLearnedWord })
                    lastLearnedWord = fix
                    triggerKeyFeedback()
                    refreshSuggestions()
                    return
                }
            }
            if (active.length >= 2) {
                VenomKeyboardSuggester.learnWord(active, prev.ifBlank { lastLearnedWord })
                lastLearnedWord = active
            }
        }
        lastAutocorrectOriginal = null
        lastAutocorrectCommitted = null
        ic?.commitText(text, 1)
        triggerKeyFeedback()
        refreshSuggestions()
    }

    private fun handleCommitSuggestion(word: String) {
        val ic = currentInputConnection ?: return
        val state = VenomKeyboardBridge.liveState.value
        val active = state.activeWordPrefix
        if (active.isNotEmpty()) {
            ic.deleteSurroundingText(active.length, 0)
        }
        ic.commitText("$word ", 1)
        lastAutocorrectOriginal = if (active.isNotEmpty()) active else null
        lastAutocorrectCommitted = if (active.isNotEmpty()) "$word " else null
        if (!state.isPrivacyLocked) {
            VenomKeyboardSuggester.learnWord(word, lastLearnedWord)
            lastLearnedWord = word
        }
        triggerKeyFeedback()
        refreshSuggestions()
    }

    private fun handleRemoveSuggestion(word: String) {
        VenomKeyboardSuggester.removeSuggestion(word)
        showTemporaryStatus("Removed '$word'")
        refreshSuggestions()
    }

    private fun refreshSuggestions() {
        val settings = VenomKeyboardRepository.settingsFlow.value
        val state = VenomKeyboardBridge.liveState.value
        if (state.isPrivacyLocked || !settings.suggestionsEnabled) {
            VenomKeyboardBridge.updateLiveState {
                if (it.suggestions.isEmpty() && it.activeWordPrefix.isEmpty()) it
                else it.copy(suggestions = emptyList(), activeWordPrefix = "", bestCorrection = null)
            }
            return
        }
        val before = runCatching {
            currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        }.getOrDefault("")
        val res = VenomKeyboardSuggester.suggest(before, nextWordEnabled = settings.nextWordSuggestionsEnabled)
        VenomKeyboardBridge.updateLiveState { st ->
            if (st.suggestions == res.suggestions && st.activeWordPrefix == res.activeWord && st.bestCorrection == res.bestCorrection) st
            else st.copy(
                suggestions = res.suggestions,
                activeWordPrefix = res.activeWord,
                bestCorrection = res.bestCorrection
            )
        }
    }

    private fun togglePinClipboard(id: String) {
        val entries = VenomKeyboardClipboardStore.togglePin(id)
        VenomKeyboardBridge.updateLiveState {
            it.copy(clipboardEntries = entries, clipboardHistory = entries.map { c -> c.text }.take(40))
        }
        triggerKeyFeedback()
    }

    private fun deleteClipboardItem(id: String) {
        val entries = VenomKeyboardClipboardStore.removeClip(id)
        VenomKeyboardBridge.updateLiveState {
            it.copy(
                clipboardPreview = entries.firstOrNull()?.text,
                clipboardEntries = entries,
                clipboardHistory = entries.map { c -> c.text }.take(40)
            )
        }
        triggerKeyFeedback()
    }

    private fun clearUnpinnedClipboard() {
        val entries = VenomKeyboardClipboardStore.clearUnpinned()
        VenomKeyboardBridge.updateLiveState {
            it.copy(
                clipboardPreview = entries.firstOrNull()?.text,
                clipboardEntries = entries,
                clipboardHistory = entries.map { c -> c.text }.take(40)
            )
        }
        showTemporaryStatus("Unpinned clips cleared")
        triggerKeyFeedback()
    }

    private fun toggleLanguageLayout() {
        VenomKeyboardRepository.update(applicationContext) { cfg ->
            cfg.copy(activeLanguage = if (cfg.activeLanguage == "HI") "EN" else "HI")
        }
        triggerKeyFeedback()
    }

    private fun cycleOneHandedMode() {
        VenomKeyboardRepository.update(applicationContext) { cfg ->
            val next = when (cfg.oneHandedMode) {
                "OFF" -> "RIGHT"
                "RIGHT" -> "LEFT"
                else -> "OFF"
            }
            cfg.copy(oneHandedMode = next)
        }
        triggerKeyFeedback()
    }

    private fun handleManualBackspace() {
        val ic = currentInputConnection ?: return
        // Gboard-style immediate backspace revert after autocorrect/suggestion replace
        val orig = lastAutocorrectOriginal
        val committed = lastAutocorrectCommitted
        if (!orig.isNullOrEmpty() && !committed.isNullOrEmpty()) {
            val before = runCatching { ic.getTextBeforeCursor(committed.length, 0)?.toString().orEmpty() }.getOrDefault("")
            if (before == committed) {
                ic.deleteSurroundingText(committed.length, 0)
                ic.commitText(orig, 1)
                lastAutocorrectOriginal = null
                lastAutocorrectCommitted = null
                triggerKeyFeedback()
                refreshSuggestions()
                return
            }
        }
        lastAutocorrectOriginal = null
        lastAutocorrectCommitted = null
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
        triggerKeyFeedback()
        refreshSuggestions()
    }

    private fun handleEnterAction() {
        val ic = currentInputConnection ?: return
        val code = VenomKeyboardBridge.liveState.value.imeActionCode
        if (code != EditorInfo.IME_ACTION_NONE && code != EditorInfo.IME_ACTION_UNSPECIFIED) {
            val handled = ic.performEditorAction(code)
            if (!handled) {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            }
        } else {
            ic.commitText("\n", 1)
        }
        triggerKeyFeedback()
    }

    private fun triggerKeyFeedback() {
        val cfg = VenomKeyboardRepository.settingsFlow.value
        if (cfg.hapticsEnabled) {
            val ms = cfg.hapticStrengthMs.coerceIn(6, 35).toLong()
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator?.vibrate(
                        VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        v?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        v?.vibrate(ms)
                    }
                }
            }
        }
        if (cfg.keySoundEnabled) {
            runCatching { composeView?.playSoundEffect(SoundEffectConstants.CLICK) }
        }
    }

    private fun recordKeyFlash(keyId: String, label: String?, isDelete: Boolean) {
        val now = System.currentTimeMillis()
        activeKeySeq++
        val seq = activeKeySeq
        VenomKeyboardBridge.updateLiveState { st ->
            val freshTrail = (st.trailPoints + PressedTrailPoint(keyId, now))
                .filter { now - it.timestampMs <= 260L }
                .takeLast(6)
            st.copy(
                activeKeyId = keyId,
                activeKeyLabel = label,
                activeKeyIsDelete = isDelete,
                activeKeySeq = seq,
                trailPoints = freshTrail
            )
        }
        trailClearJob?.cancel()
        trailClearJob = serviceScope.launch {
            delay(280L)
            VenomKeyboardBridge.updateLiveState { st ->
                if (st.activeKeySeq == seq && !st.isTyping) {
                    st.copy(activeKeyId = null, activeKeyLabel = null, trailPoints = emptyList())
                } else {
                    val cutoff = System.currentTimeMillis() - 260L
                    st.copy(trailPoints = st.trailPoints.filter { it.timestampMs >= cutoff })
                }
            }
        }
    }

    private fun runLiveTypeCommand(cmd: LiveTypeCommand) {
        val settings = VenomKeyboardRepository.settingsFlow.value
        if (!settings.liveTypingEnabled || VenomKeyboardBridge.liveState.value.isPrivacyLocked) return

        cancelActiveTyping()
        val preset = cmd.speedPreset ?: settings.speedPreset
        val delayMs = preset.charDelayMs

        typingJob = serviceScope.launch {
            try {
                // Wait briefly (up to 1500ms) if Android is still attaching InputConnection after app switch
                var ic = currentInputConnection
                if (ic == null && VenomKeyboardBridge.isServiceBound.value) {
                    val deadline = System.currentTimeMillis() + 1500L
                    while (ic == null && System.currentTimeMillis() < deadline) {
                        delay(50L)
                        ic = currentInputConnection
                    }
                }
                if (ic == null) {
                    showInlineError("No active text box focused — tap inside a chat or note first.")
                    return@launch
                }

                lastUndoReplacedText = if (cmd.replacePreviousChars > 0) {
                    ic.getTextBeforeCursor(cmd.replacePreviousChars, 0)?.toString().orEmpty()
                } else ""
                lastUndoInsertedCount = 0

                VenomKeyboardBridge.updateLiveState {
                    it.copy(
                        isTyping = true,
                        statusText = if (cmd.replacePreviousChars > 0) "AI Correcting..." else "VENOM LIVE",
                        meaningPreview = cmd.meaningPreview ?: it.meaningPreview,
                        canUndo = false,
                        errorText = null,
                        currentWpm = 0
                    )
                }

                // Rapid Backspace AI Correction phase
                if (cmd.replacePreviousChars > 0) {
                    val delDelay = (delayMs * 0.65f).toLong().coerceIn(0L, 28L)
                    repeat(cmd.replacePreviousChars) {
                        ic.deleteSurroundingText(1, 0)
                        recordKeyFlash("BACKSPACE", "⌫", isDelete = true)
                        if (delDelay > 0L) delay(delDelay)
                    }
                }

                if (delayMs == 0L) {
                    ic.commitText(cmd.text, 1)
                    lastUndoInsertedCount = cmd.text.length
                    recordKeyFlash("SPACE", "✓", isDelete = false)
                } else {
                    val startMs = System.currentTimeMillis()
                    var charsDone = 0
                    val hapticStride = if (delayMs <= 18L) 3 else 1
                    for (ch in cmd.text) {
                        ic.commitText(ch.toString(), 1)
                        charsDone++
                        lastUndoInsertedCount = charsDone

                        val keyId = mapCharToKeyId(ch)
                        val bubble = when (ch) {
                            ' ' -> "␣"
                            '\n' -> "↵"
                            else -> ch.toString()
                        }
                        recordKeyFlash(keyId, bubble, isDelete = false)
                        if (charsDone % hapticStride == 0) {
                            triggerKeyFeedback()
                        }

                        val elapsedMin = ((System.currentTimeMillis() - startMs).coerceAtLeast(80L)) / 60000f
                        val wpm = ((charsDone / 5f) / elapsedMin).roundToInt().coerceIn(10, 999)
                        VenomKeyboardBridge.updateLiveState { it.copy(currentWpm = wpm) }
                        val isHumanMode = preset == KeyboardSpeedPreset.HUMAN_NATURAL || settings.humanTypingEnabled
                        val stepDelay = if (isHumanMode) {
                            val base = Random.nextLong(55L, 155L)
                            when (ch) {
                                ' ' -> base + Random.nextLong(45L, 140L)
                                ',' -> base + Random.nextLong(180L, 280L)
                                '.', '?', '!' -> base + Random.nextLong(320L, 520L)
                                '\n' -> base + Random.nextLong(290L, 460L)
                                else -> base
                            }
                        } else {
                            delayMs
                        }
                        if (isHumanMode && settings.humanTypingTypos && ch.isLetter() && Random.nextInt(100) < 3) {
                            val typoChar = if (ch.lowercaseChar() == 'e') 'r' else 's'
                            ic.commitText(typoChar.toString(), 1)
                            delay(Random.nextLong(120L, 240L))
                            ic.deleteSurroundingText(1, 0)
                            delay(Random.nextLong(70L, 130L))
                        }
                        delay(stepDelay)
                    }
                }

                if (cmd.autoSendAfter && settings.autoSend) {
                    handleEnterAction()
                }
            } catch (_: CancellationException) {
                // Clean user STOP cancellation
            } finally {
                VenomKeyboardBridge.updateLiveState {
                    it.copy(
                        isTyping = false,
                        statusText = "",
                        activeKeyId = null,
                        activeKeyLabel = null,
                        canUndo = lastUndoInsertedCount > 0 || lastUndoReplacedText.isNotEmpty()
                    )
                }
            }
        }
    }

    private fun performUndoLastAiEdit() {
        val ic = currentInputConnection ?: return
        if (lastUndoInsertedCount <= 0 && lastUndoReplacedText.isEmpty()) return
        cancelActiveTyping()
        if (lastUndoInsertedCount > 0) {
            ic.deleteSurroundingText(lastUndoInsertedCount, 0)
        }
        if (lastUndoReplacedText.isNotEmpty()) {
            ic.commitText(lastUndoReplacedText, 1)
        }
        lastUndoInsertedCount = 0
        lastUndoReplacedText = ""
        VenomKeyboardBridge.updateLiveState {
            it.copy(canUndo = false, statusText = "", meaningPreview = null)
        }
        showTemporaryStatus("Undone", durationMs = 1200L)
    }

    private fun cancelActiveTyping() {
        typingJob?.cancel()
        typingJob = null
        VenomKeyboardBridge.updateLiveState {
            it.copy(isTyping = false, statusText = "", activeKeyId = null, activeKeyLabel = null)
        }
    }

    private fun mapCharToKeyId(ch: Char): String = when {
        ch == ' ' -> "SPACE"
        ch == '\n' -> "ENTER"
        ch == ',' -> "COMMA"
        ch == '.' -> "PERIOD"
        ch.isLetter() -> ch.uppercaseChar().toString()
        ch.isDigit() -> ch.toString()
        else -> "SYMBOLS"
    }
}
