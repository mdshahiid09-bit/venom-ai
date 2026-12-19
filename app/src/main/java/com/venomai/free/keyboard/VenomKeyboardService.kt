package com.venomai.free.keyboard

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.InputType
import android.view.KeyEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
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
import kotlin.math.roundToInt

/**
 * 100% Real Gboard-style Venom Keyboard InputMethodService.
 * Uses direct InputConnection.commitText() / deleteSurroundingText() synced 1:1 with
 * neon key-press highlights, floating letter bubbles, and fading light trails.
 */
class VenomKeyboardService : InputMethodService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var composeView: ComposeView? = null
    private var typingJob: Job? = null
    private var trailClearJob: Job? = null

    private var lastUndoReplacedText: String = ""
    private var lastUndoInsertedCount: Int = 0
    private var activeKeySeq: Long = 0L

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
        lifecycleOwner = OverlayLifecycleOwner().apply { onCreate() }
        attachOwnersToWindowAndView(null)
        VenomKeyboardBridge.setServiceBound(true)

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
                    onClearClipboard = { clearClipboard() },
                    onTranslateClipboard = { handleTranslateRequest() },
                    onCycleTheme = { cycleGlowTheme() },
                    onOpenSettings = { openKeyboardSettings() },
                    onMoveCursor = { delta -> handleMoveCursor(delta) },
                    onMicClick = { handleMicRequest() },
                    onClearMeaning = {
                        VenomKeyboardBridge.updateLiveState {
                            it.copy(meaningPreview = null, translatorModeActive = false)
                        }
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
        val clip = if (privacyLocked) null else readClipboardSnippet()
        VenomKeyboardBridge.updateLiveState { st ->
            val updatedHistory = if (privacyLocked || clip.isNullOrBlank()) {
                if (privacyLocked) emptyList() else st.clipboardHistory
            } else {
                (listOf(clip) + st.clipboardHistory.filterNot { it == clip }).take(6)
            }
            st.copy(
                isPrivacyLocked = privacyLocked,
                imeActionLabel = actionInfo.first,
                imeActionCode = actionInfo.second,
                clipboardPreview = clip,
                clipboardHistory = updatedHistory,
                activeKeyId = null,
                activeKeyLabel = null,
                trailPoints = emptyList()
            )
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        cancelActiveTyping()
    }

    override fun onDestroy() {
        cancelActiveTyping()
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
            EditorInfo.IME_ACTION_DONE -> "Done" to action
            EditorInfo.IME_ACTION_GO -> "Go" to action
            else -> "Enter" to EditorInfo.IME_ACTION_NONE
        }
    }

    private fun readClipboardSnippet(): String? {
        return runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
            val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
            if (text.isNullOrEmpty()) null else text.take(160)
        }.getOrNull()
    }

    private fun pasteClipboard() {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) return
        val text = readClipboardSnippet() ?: return
        pasteClipboardText(text)
    }

    private fun pasteClipboardText(text: String) {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) return
        if (text.isEmpty()) return
        currentInputConnection?.commitText(text, 1)
        triggerKeyFeedback()
    }

    private fun clearClipboard() {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) return
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cm?.clearPrimaryClip()
            } else {
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("", ""))
            }
        }
        VenomKeyboardBridge.updateLiveState {
            it.copy(clipboardPreview = null, clipboardHistory = emptyList())
        }
        triggerKeyFeedback()
    }

    private fun cycleGlowTheme() {
        val allThemes = KeyboardGlowTheme.entries
        VenomKeyboardRepository.update(applicationContext) { cfg ->
            val nextIdx = (allThemes.indexOf(cfg.glowTheme) + 1) % allThemes.size
            cfg.copy(glowTheme = allThemes[nextIdx])
        }
        triggerKeyFeedback()
    }

    private fun openKeyboardSettings() {
        triggerKeyFeedback()
        val hook = VenomKeyboardBridge.onOpenSettingsRequested
        if (hook != null) {
            hook.invoke()
        }
        runCatching {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("open_screen", "VenomKeyboardStudioSection")
            }
            startActivity(intent)
        }
    }

    private fun handleTranslateRequest() {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) return
        triggerKeyFeedback()
        val ic = currentInputConnection
        val selected = ic?.getSelectedText(0)?.toString()?.trim()
        val clip = readClipboardSnippet()
        val beforeCursor = ic?.getTextBeforeCursor(220, 0)?.toString()?.trim()
        val sourceText = when {
            !selected.isNullOrBlank() -> selected
            !clip.isNullOrBlank() -> clip
            !beforeCursor.isNullOrBlank() -> beforeCursor
            else -> ""
        }
        VenomKeyboardBridge.updateLiveState { it.copy(translatorModeActive = true) }
        val hook = VenomKeyboardBridge.onTranslateRequested
        if (hook == null) {
            VenomKeyboardBridge.updateLiveState {
                it.copy(meaningPreview = "Open Venom AI once to connect Live Translator.")
            }
            return
        }
        if (sourceText.isBlank()) {
            VenomKeyboardBridge.updateLiveState {
                it.copy(meaningPreview = "Copy text or type a sentence, then tap Translate.")
            }
            return
        }
        VenomKeyboardBridge.updateLiveState {
            it.copy(meaningPreview = "Translating to ${VenomKeyboardRepository.settingsFlow.value.translatorTargetLanguage.displayName}...")
        }
        hook.invoke(sourceText)
    }

    private fun handleMicRequest() {
        if (VenomKeyboardBridge.liveState.value.isPrivacyLocked) return
        triggerKeyFeedback()
        VenomKeyboardBridge.onMicRequested?.invoke()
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
            repeat(kotlin.math.abs(delta).coerceAtMost(6)) {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
        }
    }

    private fun handleManualCommit(text: String, keyId: String) {
        currentInputConnection?.commitText(text, 1)
        triggerKeyFeedback()
        recordKeyFlash(keyId = keyId, label = text, isDelete = false)
    }

    private fun handleManualBackspace() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
        triggerKeyFeedback()
        recordKeyFlash(keyId = "BACKSPACE", label = "⌫", isDelete = true)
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
        recordKeyFlash(keyId = "ENTER", label = "↵", isDelete = false)
    }

    private fun triggerKeyFeedback() {
        val cfg = VenomKeyboardRepository.settingsFlow.value
        if (cfg.hapticsEnabled) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator?.vibrate(
                        VibrationEffect.createOneShot(12L, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        v?.vibrate(VibrationEffect.createOneShot(12L, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        v?.vibrate(12L)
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
        val ic = currentInputConnection ?: return
        val settings = VenomKeyboardRepository.settingsFlow.value
        if (!settings.liveTypingEnabled || VenomKeyboardBridge.liveState.value.isPrivacyLocked) return

        cancelActiveTyping()
        val preset = cmd.speedPreset ?: settings.speedPreset
        val delayMs = preset.charDelayMs

        typingJob = serviceScope.launch {
            try {
                // Save undo snapshot before deleting/replacing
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
                        currentWpm = 0
                    )
                }

                // Visible Backspace AI Correction phase
                if (cmd.replacePreviousChars > 0) {
                    val delDelay = (delayMs * 0.7f).toLong().coerceIn(0L, 45L)
                    repeat(cmd.replacePreviousChars) {
                        ic.deleteSurroundingText(1, 0)
                        recordKeyFlash("BACKSPACE", "⌫", isDelete = true)
                        if (delDelay > 0L) delay(delDelay)
                    }
                }

                // Live character-by-character typing synced 1:1 with neon key glow
                if (delayMs == 0L) {
                    ic.commitText(cmd.text, 1)
                    lastUndoInsertedCount = cmd.text.length
                    recordKeyFlash("SPACE", "✓", isDelete = false)
                } else {
                    val startMs = System.currentTimeMillis()
                    var charsDone = 0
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
                        triggerKeyFeedback()

                        val elapsedMin = ((System.currentTimeMillis() - startMs).coerceAtLeast(80L)) / 60000f
                        val wpm = ((charsDone / 5f) / elapsedMin).roundToInt().coerceIn(10, 999)
                        VenomKeyboardBridge.updateLiveState { it.copy(currentWpm = wpm) }
                        delay(delayMs)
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
            it.copy(canUndo = false, statusText = "Undone", meaningPreview = null)
        }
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
