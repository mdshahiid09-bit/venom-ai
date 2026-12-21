package com.venomai.free.keyboard.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.heightIn
import com.venomai.free.keyboard.ClipboardClipItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.venomai.free.R
import com.venomai.free.keyboard.KeyboardLayer
import com.venomai.free.keyboard.KeyboardTransformMode
import com.venomai.free.keyboard.VenomKeyboardLiveState
import com.venomai.free.keyboard.VenomKeyboardSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val NUM_ROW = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
private val ALPHA_R1 = listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P")
private val ALPHA_R1_HINTS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
private val ALPHA_R2 = listOf("A", "S", "D", "F", "G", "H", "J", "K", "L")
private val ALPHA_R3 = listOf("Z", "X", "C", "V", "B", "N", "M")

private val SYM_R1 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
private val SYM_R2 = listOf("@", "#", "₹", "_", "&", "-", "+", "(", ")", "/")
private val SYM_R3 = listOf("*", "\"", "'", ":", ";", "!", "?")

private val SYM2_R1 = listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "△")
private val SYM2_R2 = listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\")
private val SYM2_R3 = listOf("%", "©", "®", "™", "✓", "[", "]")

private data class EmojiCategory(val label: String, val rows: List<List<String>>)

private val EMOJI_CATEGORIES = listOf(
    EmojiCategory(
        "Smileys",
        listOf(
            listOf("😀", "😂", "🥰", "😍", "😎", "🤩", "😊", "😇"),
            listOf("🤔", "😅", "😭", "😴", "🤗", "🥳", "😉", "😌"),
            listOf("😜", "🙃", "😤", "😳", "🥺", "😬", "🤣", "😋")
        )
    ),
    EmojiCategory(
        "Hands",
        listOf(
            listOf("👍", "👎", "👌", "✌️", "🤞", "🙏", "🤝", "👏"),
            listOf("🙌", "💪", "🫡", "👋", "🫶", "☝️", "✍️", "🤜"),
            listOf("🤙", "👊", "🤚", "🖐️", "🤏", "👏", "🫂", "🙋")
        )
    ),
    EmojiCategory(
        "Hearts",
        listOf(
            listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🤍", "🖤"),
            listOf("💖", "💗", "💘", "💞", "💕", "❣️", "💔", "❤️‍🔥"),
            listOf("💯", "✨", "🌟", "⭐", "🔥", "⚡", "💫", "🎉")
        )
    ),
    EmojiCategory(
        "Vibes",
        listOf(
            listOf("🚀", "🎯", "👑", "💎", "🏆", "🎧", "💻", "📱"),
            listOf("☕", "🍕", "🌸", "🌙", "☀️", "🌈", "🎬", "🎵"),
            listOf("✅", "❌", "⚠️", "💡", "🔒", "🔔", "📌", "🤖")
        )
    )
)

// Real suggestions served by VenomKeyboardSuggester — zero fake placeholders!

// Real Gboard Dark Obsidian palette
private val BG_GBOARD_DARK = Color(0xFF0E1013)
private val KEY_ALPHA_FILL = Color(0xFF1C2026)
private val KEY_ALPHA_PRESSED = Color(0xFF4F4F58)
private val KEY_FUNC_FILL = Color(0xFF262C34)
private val KEY_FUNC_PRESSED = Color(0xFF3A3A43)
private val KEY_TOP_RIM = Color(0x1CFFFFFF)
private val KEY_SHADOW = Color(0x66000000)
private val STRIP_DIVIDER = Color(0xFF2A3038)
private val KEY_TEXT = Color(0xFFF2F5F8)
private val KEY_MUTED = Color(0xFFA0A4AE)
private val POPUP_BG = Color(0xFF45454E)
private val ACTION_ICON_DARK = Color(0xFF0B1016)
private val DELETE_GLOW = Color(0xFFFF5252)
private val PRIVACY_GREEN = Color(0xFF34D399)

private val KEY_CORNER = 12.dp
private val KEY_GAP_H = 5.dp
private val KEY_GAP_V = 7.dp
private val BACKSPACE_INITIAL_DELAY_MS = 350L
private val BACKSPACE_REPEAT_MS = 50L
private const val CURSOR_DRAG_STEP_PX = 24f

@Composable
fun VenomKeyboardView(
    settings: VenomKeyboardSettings,
    liveState: VenomKeyboardLiveState,
    onCommitText: (String, String) -> Unit,
    onBackspace: () -> Unit,
    onEnterAction: () -> Unit,
    onSwitchKeyboard: () -> Unit,
    onStopTyping: () -> Unit,
    onUndo: () -> Unit,
    onPasteClipboard: () -> Unit,
    onPasteClipboardText: (String) -> Unit = { _ -> onPasteClipboard() },
    onTranslateText: (String) -> Unit = { _ -> },
    onCommitSuggestion: (String) -> Unit = { word -> onCommitText("$word ", "SUGGEST") },
    onRemoveSuggestion: (String) -> Unit = {},
    onTogglePinClipboard: (String) -> Unit = {},
    onDeleteClipboardItem: (String) -> Unit = {},
    onClearUnpinnedClipboard: () -> Unit = {},
    onCopyAgainClipboard: (String) -> Unit = {},
    onToggleClipboardEnabled: (Boolean) -> Unit = {},
    onToggleToolbar: () -> Unit = {},
    onToggleLanguage: () -> Unit = {},
    onToggleOneHanded: () -> Unit = {},
    onClearClipboard: () -> Unit = {},
    onRefreshClipboard: () -> Unit = {},
    onTranslateClipboard: () -> Unit,
    onTransformDraft: (KeyboardTransformMode) -> Unit = {},
    onToggleQuickAiBar: () -> Unit = {},
    onCycleTheme: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onMoveCursor: (Int) -> Unit = {},
    onMicClick: () -> Unit,
    onMicLongPress: () -> Unit = {},
    onClearMeaning: () -> Unit,
    onDismissError: () -> Unit = {}
) {
    var layer by remember { mutableStateOf(KeyboardLayer.ALPHA) }
    var shiftOnce by remember { mutableStateOf(false) }
    var capsLock by remember { mutableStateOf(false) }
    var lastShiftTapMs by remember { mutableLongStateOf(0L) }
    var showClipboardDrawer by remember { mutableStateOf(false) }
    var showGifDrawer by remember { mutableStateOf(false) }
    var selectedEmojiCatIdx by remember { mutableIntStateOf(0) }
    val keyboardContext = androidx.compose.ui.platform.LocalContext.current

    // User touch popup preview state
    var touchPopupKeyId by remember { mutableStateOf<String?>(null) }
    var touchPopupLabel by remember { mutableStateOf<String?>(null) }

    var gridOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var gridWidthPx by remember { mutableIntStateOf(0) }
    val keyCenters = remember { mutableStateMapOf<String, Offset>() }

    val glowTheme = settings.glowTheme
    val keyHeight = settings.heightPreset.keyHeightDp.dp
    val upperCase = capsLock || shiftOnce
    val longPressDelayMs = settings.longPressDelayMs.coerceIn(360, 700).toLong()
    val density = LocalDensity.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BG_GBOARD_DARK)
            .navigationBarsPadding()
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 10.dp)
    ) {
        // Row 1 — Top Gboard Icon Toolbar (42dp, 8 evenly spaced working icons, zero clipping)
        GboardIconToolbar(
            glowPrimary = glowTheme.primary,
            isTyping = liveState.isTyping,
            isQuickAiOpen = liveState.quickAiBarOpen,
            isEmojiOpen = layer == KeyboardLayer.EMOJI,
            isGifOpen = showGifDrawer,
            isTranslatorActive = liveState.translatorModeActive,
            isClipboardOpen = showClipboardDrawer,
            isPrivacyLocked = liveState.isPrivacyLocked,
            isListeningVoice = liveState.isListeningVoice,
            onSparkOrStopClick = {
                if (liveState.isTyping) {
                    onStopTyping()
                } else {
                    showClipboardDrawer = false
                    showGifDrawer = false
                    onToggleQuickAiBar()
                }
            },
            onEmojiClick = {
                showClipboardDrawer = false
                showGifDrawer = false
                layer = if (layer == KeyboardLayer.EMOJI) KeyboardLayer.ALPHA else KeyboardLayer.EMOJI
            },
            onGifClick = {
                showClipboardDrawer = false
                if (layer == KeyboardLayer.EMOJI) layer = KeyboardLayer.ALPHA
                showGifDrawer = !showGifDrawer
            },
            onTranslateClick = {
                showClipboardDrawer = false
                showGifDrawer = false
                onTranslateClipboard()
            },
            onClipboardClick = {
                showGifDrawer = false
                onRefreshClipboard()
                if (!liveState.isPrivacyLocked) {
                    showClipboardDrawer = !showClipboardDrawer
                }
            },
            onSettingsClick = onOpenSettings,
            onCycleThemeClick = onCycleTheme,
            onMicClick = onMicClick,
            onMicLongPress = onMicLongPress
        )

        // Inline Gboard-style GIF Search & Kaomoji Reactions Panel
        AnimatedVisibility(
            visible = showGifDrawer && !liveState.isPrivacyLocked,
            enter = fadeIn(tween(130)),
            exit = fadeOut(tween(130))
        ) {
            GboardGifDrawerPanel(
                accentColor = glowTheme.primary,
                onSearchGifsOnline = {
                    runCatching {
                        val intent = android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://tenor.com/search/trending-gifs")
                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        keyboardContext.startActivity(intent)
                    }
                    showGifDrawer = false
                },
                onInsertReaction = { kaomoji ->
                    onCommitText(kaomoji, "GIF_REACTION")
                    showGifDrawer = false
                },
                onClose = { showGifDrawer = false }
            )
        }

        // Row 2 — 3-Column Gboard Suggestion / Quick AI / Context Strip (38dp)
        GboardSuggestionStrip(
            liveState = liveState,
            glowPrimary = glowTheme.primary,
            targetLangLabel = settings.translatorTargetLanguage.displayName,
            onPasteClipboard = onPasteClipboard,
            onCommitSuggestion = onCommitSuggestion,
            onTransform = onTransformDraft,
            onTranslate = onTranslateClipboard,
            onUndo = onUndo,
            onStopTyping = onStopTyping,
            onClearMeaning = onClearMeaning,
            onDismissError = onDismissError
        )

        // Inline Multi-Clipboard Drawer Panel (last 5 copied snippets, blocked on OTP/Password)
        AnimatedVisibility(
            visible = showClipboardDrawer && !liveState.isPrivacyLocked,
            enter = fadeIn(tween(130)),
            exit = fadeOut(tween(130))
        ) {
            val resolvedEntries = liveState.clipboardEntries.ifEmpty {
                liveState.clipboardHistory.ifEmpty {
                    liveState.clipboardPreview?.let { listOf(it) }.orEmpty()
                }.map { ClipboardClipItem(text = it) }
            }
            ClipboardDrawerPanel(
                entries = resolvedEntries,
                clipboardEnabled = settings.clipboardEnabled,
                accentColor = Color(0xFF3D8BFF),
                onToggleEnabled = onToggleClipboardEnabled,
                onPasteItem = { snippet ->
                    onPasteClipboardText(snippet)
                    showClipboardDrawer = false
                },
                onCopyAgain = onCopyAgainClipboard,
                onTogglePin = onTogglePinClipboard,
                onDeleteItem = onDeleteClipboardItem,
                onTranslateItem = { snippet ->
                    onTranslateText(snippet)
                    showClipboardDrawer = false
                },
                onClearUnpinned = onClearUnpinnedClipboard,
                onClearAll = {
                    onClearClipboard()
                    showClipboardDrawer = false
                },
                onClose = { showClipboardDrawer = false }
            )
        }

        Spacer(modifier = Modifier.height(5.dp))

        // Main Keyboard Grid + Live Neon Ribbon Trail + Floating Preview Popup
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    gridOriginInRoot = coords.positionInRoot()
                    gridWidthPx = coords.size.width
                }
        ) {
            // Neon fading light trail for Venom Live AI typing
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .zIndex(2f)
            ) {
                val pts = liveState.trailPoints.mapNotNull { keyCenters[it.keyId] }
                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 1 until pts.size) {
                            val prev = pts[i - 1]
                            val cur = pts[i]
                            val midX = (prev.x + cur.x) / 2f
                            val midY = (prev.y + cur.y) / 2f
                            quadraticBezierTo(prev.x, prev.y, midX, midY)
                        }
                        lineTo(pts.last().x, pts.last().y)
                    }
                    val trailBrush = Brush.linearGradient(
                        colors = listOf(glowTheme.primary, glowTheme.secondary, glowTheme.trail),
                        start = pts.first(),
                        end = pts.last()
                    )
                    drawPath(
                        path = path,
                        brush = trailBrush,
                        alpha = 0.34f,
                        style = Stroke(width = 16f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        brush = trailBrush,
                        alpha = 0.85f,
                        style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }

            val updateKeyCenter: (String, Offset) -> Unit = { id, centerInRoot ->
                keyCenters[id] = centerInRoot - gridOriginInRoot
            }

            val onUserPressChange: (String, String?) -> Unit = { id, label ->
                if (label != null) {
                    touchPopupKeyId = id
                    touchPopupLabel = label
                } else if (touchPopupKeyId == id) {
                    touchPopupKeyId = null
                    touchPopupLabel = null
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(KEY_GAP_V)
            ) {
                when (layer) {
                    KeyboardLayer.ALPHA -> {
                        if (settings.showNumberRow) {
                            KeyRow(
                                keys = NUM_ROW,
                                keyIds = NUM_ROW,
                                height = keyHeight * 0.78f,
                                fontSizeSp = 17f,
                                longPressDelayMs = longPressDelayMs,
                                liveState = liveState,
                                glowPrimary = glowTheme.primary,
                                glowSecondary = glowTheme.secondary,
                                onKeyPositioned = updateKeyCenter,
                                onPressPopup = onUserPressChange
                            ) { k, _ -> onCommitText(k, k) }
                        }

                        // Row 1: Q-P with subtle 1-0 digit hints & long-press when Number Row is OFF
                        KeyRow(
                            keys = ALPHA_R1.map { if (upperCase) it else it.lowercase() },
                            keyIds = ALPHA_R1,
                            height = keyHeight,
                            fontSizeSp = 22f,
                            hints = if (!settings.showNumberRow) ALPHA_R1_HINTS else null,
                            longPressDelayMs = longPressDelayMs,
                            liveState = liveState,
                            glowPrimary = glowTheme.primary,
                            glowSecondary = glowTheme.secondary,
                            onKeyPositioned = updateKeyCenter,
                            onPressPopup = onUserPressChange,
                            onLongPressKey = if (!settings.showNumberRow) {
                                { _, _, hint ->
                                    if (!hint.isNullOrEmpty()) onCommitText(hint, hint)
                                }
                            } else {
                                null
                            }
                        ) { k, id ->
                            onCommitText(k, id)
                            if (shiftOnce && !capsLock) shiftOnce = false
                        }

                        // Row 2: A-L with authentic Gboard 18dp half-key inset
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H)
                        ) {
                            ALPHA_R2.forEach { id ->
                                val label = if (upperCase) id else id.lowercase()
                                KeyButton(
                                    label = label,
                                    keyId = id,
                                    height = keyHeight,
                                    fontSizeSp = 22f,
                                    longPressDelayMs = longPressDelayMs,
                                    modifier = Modifier.weight(1f),
                                    liveState = liveState,
                                    glowPrimary = glowTheme.primary,
                                    glowSecondary = glowTheme.secondary,
                                    onPositioned = { updateKeyCenter(id, it) },
                                    onPressPopup = { lbl -> onUserPressChange(id, lbl) }
                                ) {
                                    onCommitText(label, id)
                                    if (shiftOnce && !capsLock) shiftOnce = false
                                }
                            }
                        }

                        // Row 3: Shift | Z-M | Backspace
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H)
                        ) {
                            val shiftActive = capsLock || shiftOnce
                            SpecialKeyButton(
                                keyId = "SHIFT",
                                height = keyHeight,
                                modifier = Modifier.weight(1.48f),
                                active = shiftActive,
                                accentColor = glowTheme.primary,
                                isGlowActive = false,
                                onPositioned = { updateKeyCenter("SHIFT", it) },
                                onClick = {
                                    val now = System.currentTimeMillis()
                                    if (now - lastShiftTapMs < 320L) {
                                        capsLock = !capsLock
                                        shiftOnce = false
                                    } else {
                                        if (capsLock) capsLock = false else shiftOnce = !shiftOnce
                                    }
                                    lastShiftTapMs = now
                                }
                            ) { tint ->
                                ShiftVectorIcon(
                                    capsLock = capsLock,
                                    shifted = shiftActive,
                                    tint = tint,
                                    modifier = Modifier.size(21.dp)
                                )
                            }

                            ALPHA_R3.forEach { id ->
                                val label = if (upperCase) id else id.lowercase()
                                KeyButton(
                                    label = label,
                                    keyId = id,
                                    height = keyHeight,
                                    fontSizeSp = 22f,
                                    longPressDelayMs = longPressDelayMs,
                                    modifier = Modifier.weight(1f),
                                    liveState = liveState,
                                    glowPrimary = glowTheme.primary,
                                    glowSecondary = glowTheme.secondary,
                                    onPositioned = { updateKeyCenter(id, it) },
                                    onPressPopup = { lbl -> onUserPressChange(id, lbl) }
                                ) {
                                    onCommitText(label, id)
                                    if (shiftOnce && !capsLock) shiftOnce = false
                                }
                            }

                            BackspaceKeyButton(
                                height = keyHeight,
                                modifier = Modifier.weight(1.48f),
                                isGlowActive = liveState.activeKeyId == "BACKSPACE",
                                onPositioned = { updateKeyCenter("BACKSPACE", it) },
                                onBackspace = onBackspace
                            )
                        }
                    }

                    KeyboardLayer.SYMBOLS -> {
                        KeyRow(
                            keys = SYM_R1,
                            keyIds = SYM_R1,
                            height = keyHeight,
                            fontSizeSp = 20f,
                            longPressDelayMs = longPressDelayMs,
                            liveState = liveState,
                            glowPrimary = glowTheme.primary,
                            glowSecondary = glowTheme.secondary,
                            onKeyPositioned = updateKeyCenter,
                            onPressPopup = onUserPressChange
                        ) { k, _ -> onCommitText(k, k) }

                        KeyRow(
                            keys = SYM_R2,
                            keyIds = SYM_R2.mapIndexed { i, _ -> "SYM_R2_$i" },
                            height = keyHeight,
                            fontSizeSp = 20f,
                            longPressDelayMs = longPressDelayMs,
                            liveState = liveState,
                            glowPrimary = glowTheme.primary,
                            glowSecondary = glowTheme.secondary,
                            onKeyPositioned = updateKeyCenter,
                            onPressPopup = onUserPressChange
                        ) { k, _ -> onCommitText(k, "SYMBOLS") }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H)
                        ) {
                            SpecialTextKeyButton(
                                label = "=\\<",
                                keyId = "SYM2",
                                height = keyHeight,
                                modifier = Modifier.weight(1.48f),
                                active = false,
                                accentColor = glowTheme.primary,
                                isGlowActive = false
                            ) { layer = KeyboardLayer.SYMBOLS_EXTRA }

                            SYM_R3.forEachIndexed { idx, sym ->
                                val symId = "SYM_R3_$idx"
                                KeyButton(
                                    label = sym,
                                    keyId = symId,
                                    height = keyHeight,
                                    fontSizeSp = 20f,
                                    longPressDelayMs = longPressDelayMs,
                                    modifier = Modifier.weight(1f),
                                    liveState = liveState,
                                    glowPrimary = glowTheme.primary,
                                    glowSecondary = glowTheme.secondary,
                                    onPositioned = { updateKeyCenter(symId, it) },
                                    onPressPopup = { lbl -> onUserPressChange(symId, lbl) }
                                ) { onCommitText(sym, "SYMBOLS") }
                            }

                            BackspaceKeyButton(
                                height = keyHeight,
                                modifier = Modifier.weight(1.48f),
                                isGlowActive = liveState.activeKeyId == "BACKSPACE",
                                onPositioned = { updateKeyCenter("BACKSPACE", it) },
                                onBackspace = onBackspace
                            )
                        }
                    }

                    KeyboardLayer.SYMBOLS_EXTRA -> {
                        KeyRow(
                            keys = SYM2_R1,
                            keyIds = SYM2_R1.mapIndexed { i, _ -> "SYM2_R1_$i" },
                            height = keyHeight,
                            fontSizeSp = 19f,
                            longPressDelayMs = longPressDelayMs,
                            liveState = liveState,
                            glowPrimary = glowTheme.primary,
                            glowSecondary = glowTheme.secondary,
                            onKeyPositioned = updateKeyCenter,
                            onPressPopup = onUserPressChange
                        ) { k, _ -> onCommitText(k, "SYMBOLS") }

                        KeyRow(
                            keys = SYM2_R2,
                            keyIds = SYM2_R2.mapIndexed { i, _ -> "SYM2_R2_$i" },
                            height = keyHeight,
                            fontSizeSp = 19f,
                            longPressDelayMs = longPressDelayMs,
                            liveState = liveState,
                            glowPrimary = glowTheme.primary,
                            glowSecondary = glowTheme.secondary,
                            onKeyPositioned = updateKeyCenter,
                            onPressPopup = onUserPressChange
                        ) { k, _ -> onCommitText(k, "SYMBOLS") }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H)
                        ) {
                            SpecialTextKeyButton(
                                label = "?123",
                                keyId = "SYM1",
                                height = keyHeight,
                                modifier = Modifier.weight(1.48f),
                                active = false,
                                accentColor = glowTheme.primary,
                                isGlowActive = false
                            ) { layer = KeyboardLayer.SYMBOLS }

                            SYM2_R3.forEachIndexed { idx, sym ->
                                val symId = "SYM2_R3_$idx"
                                KeyButton(
                                    label = sym,
                                    keyId = symId,
                                    height = keyHeight,
                                    fontSizeSp = 19f,
                                    longPressDelayMs = longPressDelayMs,
                                    modifier = Modifier.weight(1f),
                                    liveState = liveState,
                                    glowPrimary = glowTheme.primary,
                                    glowSecondary = glowTheme.secondary,
                                    onPositioned = { updateKeyCenter(symId, it) },
                                    onPressPopup = { lbl -> onUserPressChange(symId, lbl) }
                                ) { onCommitText(sym, "SYMBOLS") }
                            }

                            BackspaceKeyButton(
                                height = keyHeight,
                                modifier = Modifier.weight(1.48f),
                                isGlowActive = liveState.activeKeyId == "BACKSPACE",
                                onPositioned = { updateKeyCenter("BACKSPACE", it) },
                                onBackspace = onBackspace
                            )
                        }
                    }

                    KeyboardLayer.EMOJI -> {
                        val activeCat = EMOJI_CATEGORIES.getOrElse(selectedEmojiCatIdx) { EMOJI_CATEGORIES.first() }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            // Dedicated Category Strip + Backspace
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                EMOJI_CATEGORIES.forEachIndexed { idx, cat ->
                                    val sel = idx == selectedEmojiCatIdx
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (sel) glowTheme.primary.copy(alpha = 0.22f) else KEY_FUNC_FILL)
                                            .clickable { selectedEmojiCatIdx = idx },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = cat.label,
                                            color = if (sel) glowTheme.primary else KEY_MUTED,
                                            fontSize = 10.5.sp,
                                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                BackspaceKeyButton(
                                    height = 28.dp,
                                    modifier = Modifier.width(46.dp),
                                    isGlowActive = liveState.activeKeyId == "BACKSPACE",
                                    onPositioned = { updateKeyCenter("BACKSPACE", it) },
                                    onBackspace = onBackspace
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(keyHeight * 3 + KEY_GAP_V * 2 - 28.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(KEY_GAP_V)
                            ) {
                                activeCat.rows.forEachIndexed { rIdx, row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H)
                                    ) {
                                        row.forEachIndexed { cIdx, em ->
                                            val emId = "EM_${selectedEmojiCatIdx}_${rIdx}_$cIdx"
                                            KeyButton(
                                                label = em,
                                                keyId = emId,
                                                height = keyHeight * 0.94f,
                                                fontSizeSp = 22f,
                                                longPressDelayMs = longPressDelayMs,
                                                modifier = Modifier.weight(1f),
                                                liveState = liveState,
                                                glowPrimary = glowTheme.primary,
                                                glowSecondary = glowTheme.secondary,
                                                onPositioned = { updateKeyCenter(emId, it) },
                                                onPressPopup = { lbl -> onUserPressChange(emId, lbl) }
                                            ) { onCommitText(em, "EMOJI") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Row: Pill ?123 | , | Emoji | Wide Spacebar (swipe cursor!) | . | Solid Accent Enter Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpecialTextKeyButton(
                        label = if (layer == KeyboardLayer.ALPHA) "?123" else "ABC",
                        keyId = "MODE",
                        height = keyHeight,
                        modifier = Modifier.weight(1.48f),
                        active = layer != KeyboardLayer.ALPHA,
                        accentColor = glowTheme.primary,
                        isGlowActive = false
                    ) {
                        layer = if (layer == KeyboardLayer.ALPHA) KeyboardLayer.SYMBOLS else KeyboardLayer.ALPHA
                    }

                    KeyButton(
                        label = ",",
                        keyId = "COMMA",
                        height = keyHeight,
                        fontSizeSp = 20f,
                        longPressDelayMs = longPressDelayMs,
                        modifier = Modifier.weight(0.92f),
                        liveState = liveState,
                        glowPrimary = glowTheme.primary,
                        glowSecondary = glowTheme.secondary,
                        useSpecialFill = true,
                        onPositioned = { updateKeyCenter("COMMA", it) },
                        onPressPopup = { lbl -> onUserPressChange("COMMA", lbl) }
                    ) { onCommitText(",", "COMMA") }

                    SpecialKeyButton(
                        keyId = "EMOJI_TOGGLE",
                        height = keyHeight,
                        modifier = Modifier.weight(0.95f),
                        active = layer == KeyboardLayer.EMOJI,
                        accentColor = glowTheme.primary,
                        isGlowActive = false,
                        onClick = {
                            layer = if (layer == KeyboardLayer.EMOJI) KeyboardLayer.ALPHA else KeyboardLayer.EMOJI
                        }
                    ) { tint ->
                        EmojiVectorIcon(tint = tint, modifier = Modifier.size(20.dp))
                    }

                    SpacebarKey(
                        height = keyHeight,
                        modifier = Modifier.weight(5.4f),
                        isAiActive = liveState.activeKeyId == "SPACE",
                        isAiTyping = liveState.isTyping,
                        glowPrimary = glowTheme.primary,
                        onPositioned = { updateKeyCenter("SPACE", it) },
                        onTap = { onCommitText(" ", "SPACE") },
                        onLongPress = onSwitchKeyboard,
                        onHorizontalMoveCursor = onMoveCursor
                    )

                    KeyButton(
                        label = ".",
                        keyId = "PERIOD",
                        height = keyHeight,
                        fontSizeSp = 20f,
                        longPressDelayMs = longPressDelayMs,
                        modifier = Modifier.weight(0.92f),
                        liveState = liveState,
                        glowPrimary = glowTheme.primary,
                        glowSecondary = glowTheme.secondary,
                        useSpecialFill = true,
                        onPositioned = { updateKeyCenter("PERIOD", it) },
                        onPressPopup = { lbl -> onUserPressChange("PERIOD", lbl) }
                    ) { onCommitText(".", "PERIOD") }

                    ActionEnterKeyButton(
                        height = keyHeight,
                        modifier = Modifier.weight(1.48f),
                        imeActionLabel = liveState.imeActionLabel,
                        accentColor = glowTheme.primary,
                        onClick = onEnterAction
                    )
                }
            }

            // Floating Key-Press Preview Popup Bubble (non-interactive visual overlay only)
            val isAiPopup = liveState.isTyping &&
                !liveState.activeKeyId.isNullOrEmpty() &&
                !liveState.activeKeyLabel.isNullOrEmpty() &&
                liveState.activeKeyId != "SPACE"
            val popupKeyId = if (isAiPopup) liveState.activeKeyId else touchPopupKeyId
            val popupLabel = if (isAiPopup) liveState.activeKeyLabel else touchPopupLabel
            val popupCenter = popupKeyId?.let { keyCenters[it] }

            if (popupCenter != null && !popupLabel.isNullOrEmpty() && popupKeyId != "SPACE" && popupKeyId != "BACKSPACE") {
                val popupWidthDp = 48.dp
                val popupHeightDp = 54.dp
                val halfW = with(density) { popupWidthDp.toPx() / 2f }
                val popupWidthPx = with(density) { popupWidthDp.toPx() }
                val maxPopupX = (gridWidthPx - popupWidthPx).roundToInt().coerceAtLeast(0)
                val liftPx = with(density) { (keyHeight / 2f + popupHeightDp + 6.dp).toPx() }
                val isDeleteAccent = isAiPopup && liveState.activeKeyIsDelete
                val rimColor = when {
                    isDeleteAccent -> DELETE_GLOW
                    isAiPopup -> glowTheme.primary
                    else -> Color(0x36FFFFFF)
                }

                Box(
                    modifier = Modifier
                        .zIndex(8f)
                        .offset {
                            IntOffset(
                                x = (popupCenter.x - halfW).roundToInt().coerceIn(0, maxPopupX),
                                y = (popupCenter.y - liftPx).roundToInt()
                            )
                        }
                        .size(width = popupWidthDp, height = popupHeightDp)
                        .shadow(elevation = 8.dp, shape = RoundedCornerShape(12.dp), clip = false)
                        .clip(RoundedCornerShape(12.dp))
                        .background(POPUP_BG)
                        .border(
                            width = if (isAiPopup) 1.5.dp else 0.75.dp,
                            color = rimColor,
                            shape = RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = popupLabel,
                        color = KEY_TEXT,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Row 1 — Top Gboard Icon Toolbar (42dp, 7 evenly spaced icons)
// ---------------------------------------------------------------------------

@Composable
private fun GboardIconToolbar(
    glowPrimary: Color,
    isTyping: Boolean,
    isQuickAiOpen: Boolean,
    isEmojiOpen: Boolean,
    isGifOpen: Boolean,
    isTranslatorActive: Boolean,
    isClipboardOpen: Boolean,
    isPrivacyLocked: Boolean,
    isListeningVoice: Boolean,
    onSparkOrStopClick: () -> Unit,
    onEmojiClick: () -> Unit,
    onGifClick: () -> Unit,
    onTranslateClick: () -> Unit,
    onClipboardClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onCycleThemeClick: () -> Unit,
    onMicClick: () -> Unit,
    onMicLongPress: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        // 1. Venom Spark (toggles Quick AI bar) / STOP during live typing
        ToolbarIconButton(
            active = isTyping || isQuickAiOpen,
            activeBg = if (isTyping) DELETE_GLOW.copy(alpha = 0.24f) else glowPrimary.copy(alpha = 0.20f),
            onClick = onSparkOrStopClick
        ) {
            Icon(
                painter = painterResource(
                    id = if (isTyping) R.drawable.ic_close else R.drawable.ic_spark
                ),
                contentDescription = if (isTyping) "Stop AI typing" else "Quick AI tools",
                tint = if (isTyping) DELETE_GLOW else glowPrimary,
                modifier = Modifier.size(19.dp)
            )
        }

        // 2. Emoji toggle
        ToolbarIconButton(
            active = isEmojiOpen,
            activeBg = glowPrimary.copy(alpha = 0.18f),
            onClick = onEmojiClick
        ) {
            EmojiVectorIcon(
                tint = if (isEmojiOpen) glowPrimary else KEY_TEXT.copy(alpha = 0.85f),
                modifier = Modifier.size(19.dp)
            )
        }

        // 3. GIF & reactions drawer toggle
        ToolbarIconButton(
            active = isGifOpen,
            activeBg = glowPrimary.copy(alpha = 0.18f),
            onClick = onGifClick
        ) {
            Text(
                text = "GIF",
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false,
                color = if (isGifOpen) glowPrimary else KEY_TEXT.copy(alpha = 0.88f),
                modifier = Modifier
                    .border(
                        width = 1.dp,
                        color = if (isGifOpen) glowPrimary else KEY_TEXT.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(4.dp)
                    )
                    .padding(horizontal = 3.dp, vertical = 1.dp)
            )
        }

        // 3. Translate quick-toggle
        ToolbarIconButton(
            active = isTranslatorActive,
            activeBg = glowPrimary.copy(alpha = 0.18f),
            onClick = onTranslateClick
        ) {
            TranslateVectorIcon(
                tint = if (isTranslatorActive) glowPrimary else KEY_TEXT.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )
        }

        // 4. Clipboard drawer toggle
        ToolbarIconButton(
            active = isClipboardOpen,
            activeBg = glowPrimary.copy(alpha = 0.18f),
            onClick = onClipboardClick
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_copy),
                contentDescription = "Clipboard",
                tint = when {
                    isPrivacyLocked -> KEY_MUTED.copy(alpha = 0.4f)
                    isClipboardOpen -> glowPrimary
                    else -> KEY_TEXT.copy(alpha = 0.85f)
                },
                modifier = Modifier.size(18.dp)
            )
        }

        // 5. Settings gear (opens VenomKeyboardStudioScreen directly from any app)
        ToolbarIconButton(
            active = false,
            activeBg = Color.Transparent,
            onClick = onSettingsClick
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_settings),
                contentDescription = "Keyboard Settings",
                tint = KEY_TEXT.copy(alpha = 0.85f),
                modifier = Modifier.size(19.dp)
            )
        }

        // 6. Theme / Palette quick-cycle
        ToolbarIconButton(
            active = false,
            activeBg = Color.Transparent,
            onClick = onCycleThemeClick
        ) {
            PaletteVectorIcon(
                tint = glowPrimary,
                modifier = Modifier.size(19.dp)
            )
        }

        // 7. Dual-mode Mic (tap = inline voice dictation / stop, long-press = Venom Live AI Voice)
        ToolbarDualMicButton(
            active = isListeningVoice,
            accentColor = glowPrimary,
            isPrivacyLocked = isPrivacyLocked,
            onTap = onMicClick,
            onLongPress = onMicLongPress
        )
    }
}

@Composable
private fun GboardGifDrawerPanel(
    accentColor: Color,
    onSearchGifsOnline: () -> Unit,
    onInsertReaction: (String) -> Unit,
    onClose: () -> Unit
) {
    val reactions = remember {
        listOf(
            "(＾▽＾)",
            "¯\\_(ツ)_/¯",
            "(•̀ᴗ•́)و",
            "(つ≧▽≦)つ",
            "ಠ_ಠ",
            "(¬‿¬)",
            "(╥﹏╥)",
            "(づ｡◕‿‿◕｡)づ"
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF1F222A))
            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "GIFs & Reactions",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = KEY_TEXT
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentColor.copy(alpha = 0.22f))
                        .clickable { onSearchGifsOnline() }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Browse Tenor GIFs",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "Close GIF panel",
                    tint = KEY_MUTED,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { onClose() }
                )
            }
        }
        reactions.chunked(4).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowItems.forEach { reaction ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF2B2F3A))
                            .clickable { onInsertReaction(reaction) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = reaction,
                            fontSize = 11.sp,
                            color = KEY_TEXT,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolbarDualMicButton(
    active: Boolean,
    accentColor: Color,
    isPrivacyLocked: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    var isPressed by remember { mutableStateOf(false) }
    val latestTap by rememberUpdatedState(onTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(
                when {
                    active -> accentColor.copy(alpha = 0.28f)
                    isPressed -> KEY_FUNC_PRESSED
                    else -> Color.Transparent
                }
            )
            .then(
                if (active) Modifier.border(1.dp, accentColor, CircleShape) else Modifier
            )
            .pointerInput("TOOLBAR_MIC") {
                val slopX = 10.dp.toPx()
                val slopY = 10.dp.toPx()
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent()
                        val down = downEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
                        val pointerId = down.id
                        isPressed = true
                        var fired = false
                        var cancelled = false
                        val lpJob = scope.launch {
                            delay(460L)
                            if (!cancelled) {
                                fired = true
                                latestLongPress()
                            }
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId }
                            if (change == null) {
                                lpJob.cancel()
                                isPressed = false
                                break
                            }
                            val inBounds = change.position.x in -slopX..(size.width + slopX) &&
                                change.position.y in -slopY..(size.height + slopY)
                            if (!inBounds) {
                                cancelled = true
                                lpJob.cancel()
                                isPressed = false
                            }
                            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                lpJob.cancel()
                                isPressed = false
                                if (!fired && !cancelled && inBounds) {
                                    latestTap()
                                }
                                break
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_mic),
            contentDescription = if (active) "Stop voice dictation" else "Voice input (hold for Venom Live)",
            tint = when {
                isPrivacyLocked -> KEY_MUTED.copy(alpha = 0.4f)
                active -> accentColor
                else -> KEY_TEXT.copy(alpha = 0.9f)
            },
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun ToolbarIconButton(
    active: Boolean,
    activeBg: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (active) activeBg else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

// ---------------------------------------------------------------------------
// Row 2 — 3-Column Gboard Suggestion / Quick AI / Context Strip (38dp)
// ---------------------------------------------------------------------------

@Composable
private fun GboardSuggestionStrip(
    liveState: VenomKeyboardLiveState,
    glowPrimary: Color,
    targetLangLabel: String,
    onPasteClipboard: () -> Unit,
    onCommitSuggestion: (String) -> Unit,
    onTransform: (KeyboardTransformMode) -> Unit,
    onTranslate: () -> Unit,
    onUndo: () -> Unit,
    onStopTyping: () -> Unit,
    onClearMeaning: () -> Unit,
    onDismissError: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when {
            liveState.isPrivacyLocked -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = "Privacy Lock",
                        tint = PRIVACY_GREEN,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Privacy Lock ON • Password / OTP Safe",
                        color = PRIVACY_GREEN,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            !liveState.errorText.isNullOrBlank() -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(DELETE_GLOW.copy(alpha = 0.16f))
                        .border(0.5.dp, DELETE_GLOW.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = liveState.errorText,
                        color = Color(0xFFFFB4B4),
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismissError),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = "Dismiss error",
                            tint = Color(0xFFFFB4B4),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            liveState.isTyping -> {
                Row(
                    modifier = Modifier
                        .weight(1.8f)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(glowPrimary)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${liveState.statusText.ifBlank { "VENOM LIVE" }} • ${liveState.currentWpm} WPM",
                        color = glowPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StripDivider()
                StripCell("Undo", KEY_TEXT, modifier = Modifier.weight(0.7f), onClick = onUndo)
                StripDivider()
                StripCell("STOP", DELETE_GLOW, bold = true, modifier = Modifier.weight(0.7f), onClick = onStopTyping)
            }

            !liveState.statusBanner.isNullOrBlank() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(glowPrimary.copy(alpha = 0.16f))
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = liveState.statusBanner,
                        color = glowPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            liveState.quickAiBarOpen -> {
                StripCell("Fix", glowPrimary, bold = true, modifier = Modifier.weight(1f)) {
                    onTransform(KeyboardTransformMode.FIX_GRAMMAR)
                }
                StripDivider()
                StripCell("Formal", KEY_TEXT, modifier = Modifier.weight(1f)) {
                    onTransform(KeyboardTransformMode.FORMAL)
                }
                StripDivider()
                StripCell("Casual", KEY_TEXT, modifier = Modifier.weight(1f)) {
                    onTransform(KeyboardTransformMode.CASUAL)
                }
                StripDivider()
                StripCell("Translate", glowPrimary, bold = true, modifier = Modifier.weight(1.2f), onClick = onTranslate)
            }

            !liveState.meaningPreview.isNullOrBlank() -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(glowPrimary.copy(alpha = 0.12f))
                        .border(0.5.dp, glowPrimary.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = liveState.meaningPreview,
                        color = KEY_TEXT.copy(alpha = 0.94f),
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClearMeaning),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = "Clear meaning",
                            tint = KEY_MUTED,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            liveState.suggestions.isNotEmpty() -> {
                val s = liveState.suggestions
                if (s.size >= 2) {
                    StripCell(s[1], KEY_TEXT.copy(alpha = 0.88f), modifier = Modifier.weight(1f)) {
                        onCommitSuggestion(s[1])
                    }
                    StripDivider()
                }
                StripCell(
                    text = s[0],
                    color = KEY_TEXT,
                    bold = true,
                    modifier = Modifier.weight(1.2f)
                ) {
                    onCommitSuggestion(s[0])
                }
                if (s.size >= 3) {
                    StripDivider()
                    StripCell(s[2], KEY_TEXT.copy(alpha = 0.88f), modifier = Modifier.weight(1f)) {
                        onCommitSuggestion(s[2])
                    }
                }
            }

            else -> {
                val clip = liveState.clipboardPreview
                if (!clip.isNullOrBlank()) {
                    StripCell("Paste: ${clip.take(26)}", Color(0xFF3D8BFF), modifier = Modifier.weight(1.5f), onClick = onPasteClipboard)
                } else {
                    StripCell("", KEY_MUTED, modifier = Modifier.weight(1.2f)) {}
                }
                if (liveState.canUndo) {
                    StripDivider()
                    StripCell("Undo", Color(0xFF3D8BFF), bold = true, modifier = Modifier.weight(0.75f), onClick = onUndo)
                }
                if (!clip.isNullOrBlank()) {
                    StripDivider()
                    StripCell("Translate → $targetLangLabel", Color(0xFF3D8BFF), modifier = Modifier.weight(1.1f), onClick = onTranslate)
                }
            }
        }
    }
}

@Composable
private fun StripDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(18.dp)
            .background(STRIP_DIVIDER)
    )
}

@Composable
private fun StripCell(
    text: String,
    color: Color,
    bold: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.5.sp,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

// ---------------------------------------------------------------------------
// Inline Multi-Clipboard Drawer Panel (last 5 copied snippets)
// ---------------------------------------------------------------------------

@Composable
private fun ClipboardDrawerPanel(
    entries: List<ClipboardClipItem>,
    clipboardEnabled: Boolean,
    accentColor: Color,
    onToggleEnabled: (Boolean) -> Unit,
    onPasteItem: (String) -> Unit,
    onCopyAgain: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onDeleteItem: (String) -> Unit,
    onTranslateItem: (String) -> Unit,
    onClearUnpinned: () -> Unit,
    onClearAll: () -> Unit,
    onClose: () -> Unit
) {
    var expandedItem by remember { mutableStateOf<ClipboardClipItem?>(null) }
    val pinnedCount = entries.count { it.pinned }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF14181F))
            .border(1.dp, Color(0xFF2A3038), RoundedCornerShape(16.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header: back arrow, Clipboard title, on/off toggle, Clear all
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_arrow_back),
                    contentDescription = "Close clipboard",
                    tint = KEY_TEXT,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable(onClick = {
                            if (expandedItem != null) expandedItem = null else onClose()
                        })
                )
                Text(
                    text = if (expandedItem != null) "Clip Preview" else "Clipboard",
                    color = KEY_TEXT,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (expandedItem == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (clipboardEnabled) "ON" else "OFF",
                        color = if (clipboardEnabled) accentColor else KEY_MUTED,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (clipboardEnabled) accentColor.copy(alpha = 0.18f) else KEY_FUNC_FILL)
                            .clickable { onToggleEnabled(!clipboardEnabled) }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                    if (entries.any { !it.pinned }) {
                        Text(
                            text = if (pinnedCount > 0) "Clear unpinned" else "Clear all",
                            color = DELETE_GLOW,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable(onClick = if (pinnedCount > 0) onClearUnpinned else onClearAll)
                        )
                    }
                }
            }
        }

        val currentExpanded = expandedItem
        if (currentExpanded != null) {
            // Full scrollable preview for up to 10,000 characters
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(KEY_ALPHA_FILL)
                    .border(1.dp, Color(0xFF2A3038), RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = currentExpanded.text,
                    color = KEY_TEXT,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 150.dp)
                        .verticalScroll(rememberScrollState())
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${currentExpanded.text.length} / 10,000 chars",
                        color = KEY_MUTED,
                        fontSize = 10.5.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Copy again",
                            color = accentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .border(1.dp, accentColor, RoundedCornerShape(50))
                                .clickable { onCopyAgain(currentExpanded.text) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                        Text(
                            text = "Paste",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(accentColor)
                                .clickable {
                                    onPasteItem(currentExpanded.text)
                                    expandedItem = null
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        } else if (!clipboardEnabled) {
            Text("Clipboard saving is OFF.", color = KEY_MUTED, fontSize = 12.sp, modifier = Modifier.padding(vertical = 10.dp))
        } else if (entries.isEmpty()) {
            Text("Copy any text (up to 10,000 chars) to keep it here.", color = KEY_MUTED, fontSize = 11.5.sp, modifier = Modifier.padding(vertical = 10.dp))
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 195.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                entries.forEach { entry ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(KEY_ALPHA_FILL)
                            .border(
                                width = 1.dp,
                                color = if (entry.pinned) accentColor.copy(alpha = 0.6f) else Color(0xFF2A3038),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { onPasteItem(entry.text) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = entry.text,
                            color = KEY_TEXT,
                            fontSize = 12.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = (if (entry.pinned) "Pinned • " else "") + "${entry.text.length} chars",
                                color = if (entry.pinned) accentColor else KEY_MUTED,
                                fontSize = 10.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (entry.text.length > 100) {
                                    Text(
                                        text = "Expand",
                                        color = accentColor,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clickable { expandedItem = entry }
                                    )
                                }
                                Text(
                                    text = if (entry.pinned) "Unpin" else "Pin",
                                    color = if (entry.pinned) accentColor else KEY_TEXT.copy(alpha = 0.85f),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { onTogglePin(entry.id) }
                                )
                                Text(
                                    text = "Translate",
                                    color = accentColor,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { onTranslateItem(entry.text) }
                                )
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_trash),
                                    contentDescription = "Delete clip",
                                    tint = DELETE_GLOW.copy(alpha = 0.88f),
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onDeleteItem(entry.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyRow(
    keys: List<String>,
    keyIds: List<String>,
    height: Dp,
    fontSizeSp: Float,
    hints: List<String>? = null,
    longPressDelayMs: Long,
    liveState: VenomKeyboardLiveState,
    glowPrimary: Color,
    glowSecondary: Color,
    onKeyPositioned: (String, Offset) -> Unit,
    onPressPopup: (String, String?) -> Unit,
    onLongPressKey: ((String, String, String?) -> Unit)? = null,
    onPress: (String, String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H)
    ) {
        keys.forEachIndexed { idx, label ->
            val id = keyIds.getOrElse(idx) { label }
            val hint = hints?.getOrNull(idx)
            KeyButton(
                label = label,
                keyId = id,
                height = height,
                fontSizeSp = fontSizeSp,
                hint = hint,
                longPressDelayMs = longPressDelayMs,
                modifier = Modifier.weight(1f),
                liveState = liveState,
                glowPrimary = glowPrimary,
                glowSecondary = glowSecondary,
                onPositioned = { onKeyPositioned(id, it) },
                onPressPopup = { lbl -> onPressPopup(id, lbl) },
                onLongPress = if (onLongPressKey != null && !hint.isNullOrEmpty()) {
                    { onLongPressKey(label, id, hint) }
                } else {
                    null
                }
            ) { onPress(label, id) }
        }
    }
}

@Composable
private fun KeyButton(
    label: String,
    keyId: String,
    height: Dp,
    fontSizeSp: Float = 22f,
    hint: String? = null,
    longPressDelayMs: Long = 340L,
    modifier: Modifier = Modifier,
    liveState: VenomKeyboardLiveState,
    glowPrimary: Color,
    glowSecondary: Color,
    useSpecialFill: Boolean = false,
    onPositioned: ((Offset) -> Unit)? = null,
    onPressPopup: ((String?) -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val isAiActive = liveState.activeKeyId == keyId
    val isTrailing = !isAiActive && liveState.trailPoints.any { it.keyId == keyId }
    var isPressed by remember { mutableStateOf(false) }

    val latestLabel by rememberUpdatedState(label)
    val latestHint by rememberUpdatedState(hint)
    val latestClick by rememberUpdatedState(onClick)
    val latestLongPress by rememberUpdatedState(onLongPress)
    val latestPopup by rememberUpdatedState(onPressPopup)
    val latestDelay by rememberUpdatedState(longPressDelayMs)
    val scope = rememberCoroutineScope()

    val scale by animateFloatAsState(
        targetValue = if (isAiActive) 0.92f else 1f,
        animationSpec = tween(durationMillis = 55),
        label = "keyScale_$keyId"
    )
    val keyShape = RoundedCornerShape(KEY_CORNER)
    val baseFill = when {
        useSpecialFill -> if (isPressed) KEY_FUNC_PRESSED else KEY_FUNC_FILL
        isPressed -> KEY_ALPHA_PRESSED
        else -> KEY_ALPHA_FILL
    }

    Box(
        modifier = modifier
            .height(height)
            .scale(scale)
            .keyElevationShadow(KEY_CORNER)
            .clip(keyShape)
            .background(
                when {
                    isAiActive -> Brush.linearGradient(
                        listOf(glowPrimary.copy(alpha = 0.55f), glowSecondary.copy(alpha = 0.45f))
                    )
                    isTrailing -> Brush.linearGradient(
                        listOf(glowPrimary.copy(alpha = 0.22f), glowSecondary.copy(alpha = 0.16f))
                    )
                    else -> Brush.linearGradient(listOf(baseFill, baseFill))
                }
            )
            .keyTopRim(
                color = when {
                    isAiActive -> glowPrimary
                    isTrailing -> glowPrimary.copy(alpha = 0.45f)
                    else -> KEY_TOP_RIM
                },
                borderWidth = if (isAiActive) 1.4.dp else if (isTrailing) 1.dp else 0.5.dp,
                fullBorder = isAiActive || isTrailing,
                cornerRadius = KEY_CORNER
            )
            .onGloballyPositioned { coords ->
                if (onPositioned != null) {
                    val p = coords.positionInRoot()
                    onPositioned(Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f))
                }
            }
            .pointerInput(keyId) {
                val slopX = 12.dp.toPx()
                val slopY = 16.dp.toPx()
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent()
                        val down = downEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
                        val pointerId = down.id
                        isPressed = true
                        latestPopup?.invoke(latestLabel)

                        var longPressTriggered = false
                        var movedOut = false
                        val lpJob: Job? = latestLongPress?.let { lpAction ->
                            scope.launch {
                                delay(latestDelay.coerceAtLeast(360L))
                                if (!movedOut) {
                                    longPressTriggered = true
                                    latestPopup?.invoke(latestHint ?: latestLabel)
                                    lpAction()
                                }
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId }
                            if (change == null) {
                                lpJob?.cancel()
                                isPressed = false
                                latestPopup?.invoke(null)
                                break
                            }
                            val inBounds = change.position.x in -slopX..(size.width + slopX) &&
                                change.position.y in -slopY..(size.height + slopY)
                            if (!inBounds && !movedOut) {
                                movedOut = true
                                lpJob?.cancel()
                                isPressed = false
                                latestPopup?.invoke(null)
                            }
                            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                lpJob?.cancel()
                                isPressed = false
                                latestPopup?.invoke(null)
                                if (!movedOut && !longPressTriggered && inBounds) {
                                    latestClick()
                                }
                                break
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (!hint.isNullOrEmpty()) {
            Text(
                text = hint,
                color = KEY_MUTED.copy(alpha = 0.8f),
                fontSize = 9.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 4.dp)
            )
        }
        Text(
            text = label,
            color = if (isAiActive) Color.White else KEY_TEXT,
            fontSize = fontSizeSp.sp,
            fontWeight = if (isAiActive) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun SpacebarKey(
    height: Dp,
    modifier: Modifier = Modifier,
    isAiActive: Boolean,
    isAiTyping: Boolean,
    glowPrimary: Color,
    onPositioned: (Offset) -> Unit,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onHorizontalMoveCursor: (Int) -> Unit
) {
    var isPressed by remember { mutableStateOf(false) }
    var dragAccum by remember { mutableFloatStateOf(0f) }
    var draggedCursor by remember { mutableStateOf(false) }
    val latestTap by rememberUpdatedState(onTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
    val latestMoveCursor by rememberUpdatedState(onHorizontalMoveCursor)
    val scope = rememberCoroutineScope()
    val keyShape = RoundedCornerShape(KEY_CORNER)

    Box(
        modifier = modifier
            .height(height)
            .keyElevationShadow(KEY_CORNER)
            .clip(keyShape)
            .background(
                when {
                    isAiActive -> glowPrimary.copy(alpha = 0.28f)
                    isPressed -> KEY_ALPHA_PRESSED
                    else -> KEY_ALPHA_FILL
                }
            )
            .keyTopRim(
                color = if (isAiActive) glowPrimary else KEY_TOP_RIM,
                borderWidth = if (isAiActive) 1.4.dp else 0.5.dp,
                fullBorder = isAiActive,
                cornerRadius = KEY_CORNER
            )
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                onPositioned(Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f))
            }
            .pointerInput("SPACE_UNIFIED") {
                val dragThresholdPx = 18.dp.toPx()
                val slopX = 12.dp.toPx()
                val slopY = 16.dp.toPx()
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent()
                        val down = downEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
                        val pointerId = down.id
                        var lastX = down.position.x
                        val startX = down.position.x
                        isPressed = true
                        dragAccum = 0f
                        draggedCursor = false
                        var lpFired = false
                        var cancelled = false

                        val lpJob = scope.launch {
                            delay(500L)
                            if (!draggedCursor && !cancelled) {
                                lpFired = true
                                latestLongPress()
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId }
                            if (change == null) {
                                lpJob.cancel()
                                isPressed = false
                                draggedCursor = false
                                break
                            }
                            val dxTotal = abs(change.position.x - startX)
                            val dxStep = change.position.x - lastX
                            lastX = change.position.x
                            val inBounds = change.position.x in -slopX..(size.width + slopX) &&
                                change.position.y in -slopY..(size.height + slopY)

                            if (!lpFired && (draggedCursor || dxTotal >= dragThresholdPx)) {
                                if (!draggedCursor) {
                                    draggedCursor = true
                                    lpJob.cancel()
                                }
                                dragAccum += dxStep
                                val steps = (dragAccum / CURSOR_DRAG_STEP_PX).toInt()
                                if (steps != 0) {
                                    dragAccum -= steps * CURSOR_DRAG_STEP_PX
                                    latestMoveCursor(steps)
                                }
                            } else if (!inBounds && !draggedCursor) {
                                cancelled = true
                                lpJob.cancel()
                                isPressed = false
                            }

                            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                lpJob.cancel()
                                isPressed = false
                                if (!lpFired && !draggedCursor && !cancelled && inBounds) {
                                    latestTap()
                                }
                                draggedCursor = false
                                break
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (isAiTyping) "Venom typing…" else "Venom Keyboard",
            color = if (isAiActive || isAiTyping) glowPrimary else KEY_MUTED,
            fontSize = if (isAiTyping) 10.5.sp else 11.5.sp,
            fontWeight = if (isAiTyping) FontWeight.SemiBold else FontWeight.Normal,
            letterSpacing = if (isAiTyping) 0.6.sp else 0.sp,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun BackspaceKeyButton(
    height: Dp,
    modifier: Modifier = Modifier,
    isGlowActive: Boolean,
    onPositioned: (Offset) -> Unit,
    onBackspace: () -> Unit
) {
    var isPressed by remember { mutableStateOf(false) }
    val latestBackspace by rememberUpdatedState(onBackspace)
    val scope = rememberCoroutineScope()
    val keyShape = RoundedCornerShape(KEY_CORNER)

    val scale by animateFloatAsState(
        targetValue = if (isGlowActive) 0.92f else 1f,
        animationSpec = tween(durationMillis = 55),
        label = "bsScale"
    )

    val tint = when {
        isGlowActive -> Color.White
        isPressed -> KEY_TEXT
        else -> KEY_TEXT.copy(alpha = 0.88f)
    }

    Box(
        modifier = modifier
            .height(height)
            .scale(scale)
            .keyElevationShadow(KEY_CORNER)
            .clip(keyShape)
            .background(
                when {
                    isGlowActive -> DELETE_GLOW.copy(alpha = 0.34f)
                    isPressed -> KEY_FUNC_PRESSED
                    else -> KEY_FUNC_FILL
                }
            )
            .keyTopRim(
                color = if (isGlowActive) DELETE_GLOW else KEY_TOP_RIM,
                borderWidth = if (isGlowActive) 1.4.dp else 0.5.dp,
                fullBorder = isGlowActive,
                cornerRadius = KEY_CORNER
            )
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                onPositioned(Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f))
            }
            .pointerInput("BACKSPACE") {
                val slopX = 12.dp.toPx()
                val slopY = 16.dp.toPx()
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent()
                        val down = downEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
                        val pointerId = down.id
                        isPressed = true
                        latestBackspace()
                        var movedOut = false
                        val repeatJob = scope.launch {
                            delay(BACKSPACE_INITIAL_DELAY_MS)
                            while (isActive && !movedOut) {
                                latestBackspace()
                                delay(BACKSPACE_REPEAT_MS)
                            }
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId }
                            if (change == null) {
                                repeatJob.cancel()
                                isPressed = false
                                break
                            }
                            val inBounds = change.position.x in -slopX..(size.width + slopX) &&
                                change.position.y in -slopY..(size.height + slopY)
                            if (!inBounds) {
                                movedOut = true
                                repeatJob.cancel()
                                isPressed = false
                            }
                            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                repeatJob.cancel()
                                isPressed = false
                                break
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        BackspaceVectorIcon(tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun SpecialTextKeyButton(
    label: String,
    keyId: String,
    height: Dp,
    modifier: Modifier = Modifier,
    active: Boolean,
    accentColor: Color,
    isGlowActive: Boolean,
    onClick: () -> Unit
) {
    SpecialKeyButton(
        keyId = keyId,
        height = height,
        modifier = modifier,
        active = active,
        accentColor = accentColor,
        isGlowActive = isGlowActive,
        onClick = onClick
    ) { tint ->
        Text(
            text = label,
            color = tint,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun SpecialKeyButton(
    keyId: String,
    height: Dp,
    modifier: Modifier = Modifier,
    active: Boolean,
    accentColor: Color,
    isGlowActive: Boolean,
    onPositioned: ((Offset) -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable (Color) -> Unit
) {
    var isPressed by remember { mutableStateOf(false) }
    val latestClick by rememberUpdatedState(onClick)
    val keyShape = RoundedCornerShape(KEY_CORNER)

    val scale by animateFloatAsState(
        targetValue = if (isGlowActive) 0.92f else 1f,
        animationSpec = tween(durationMillis = 55),
        label = "spScale_$keyId"
    )
    val tint = if (active || isGlowActive) Color.White else KEY_TEXT.copy(alpha = 0.88f)

    Box(
        modifier = modifier
            .height(height)
            .scale(scale)
            .keyElevationShadow(KEY_CORNER)
            .clip(keyShape)
            .background(
                when {
                    isGlowActive -> accentColor.copy(alpha = 0.34f)
                    active -> accentColor.copy(alpha = 0.22f)
                    isPressed -> KEY_FUNC_PRESSED
                    else -> KEY_FUNC_FILL
                }
            )
            .keyTopRim(
                color = if (isGlowActive || active) accentColor else KEY_TOP_RIM,
                borderWidth = if (isGlowActive) 1.4.dp else if (active) 1.dp else 0.5.dp,
                fullBorder = isGlowActive || active,
                cornerRadius = KEY_CORNER
            )
            .onGloballyPositioned { coords ->
                if (onPositioned != null) {
                    val p = coords.positionInRoot()
                    onPositioned(Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f))
                }
            }
            .pointerInput(keyId) {
                val slopX = 12.dp.toPx()
                val slopY = 16.dp.toPx()
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent()
                        val down = downEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
                        val pointerId = down.id
                        isPressed = true
                        var movedOut = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId }
                            if (change == null) {
                                isPressed = false
                                break
                            }
                            val inBounds = change.position.x in -slopX..(size.width + slopX) &&
                                change.position.y in -slopY..(size.height + slopY)
                            if (!inBounds) {
                                movedOut = true
                                isPressed = false
                            }
                            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                isPressed = false
                                if (!movedOut && inBounds) latestClick()
                                break
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        content(tint)
    }
}

@Composable
private fun ActionEnterKeyButton(
    height: Dp,
    modifier: Modifier = Modifier,
    imeActionLabel: String,
    accentColor: Color,
    onClick: () -> Unit
) {
    var isPressed by remember { mutableStateOf(false) }
    val latestClick by rememberUpdatedState(onClick)
    val actionLower = imeActionLabel.trim().lowercase()
    val pillShape = RoundedCornerShape(height / 2f)

    Box(
        modifier = modifier
            .height(height)
            .keyElevationShadow(height / 2f)
            .clip(pillShape)
            .background(if (isPressed) accentColor.copy(alpha = 0.82f) else accentColor)
            .pointerInput("ACTION_ENTER") {
                val slopX = 12.dp.toPx()
                val slopY = 16.dp.toPx()
                awaitPointerEventScope {
                    while (true) {
                        val downEvent = awaitPointerEvent()
                        val down = downEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
                        val pointerId = down.id
                        isPressed = true
                        var movedOut = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId }
                            if (change == null) {
                                isPressed = false
                                break
                            }
                            val inBounds = change.position.x in -slopX..(size.width + slopX) &&
                                change.position.y in -slopY..(size.height + slopY)
                            if (!inBounds) {
                                movedOut = true
                                isPressed = false
                            }
                            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                isPressed = false
                                if (!movedOut && inBounds) latestClick()
                                break
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        when (actionLower) {
            "send" -> Icon(
                painter = painterResource(id = R.drawable.ic_send),
                contentDescription = "Send",
                tint = ACTION_ICON_DARK,
                modifier = Modifier.size(19.dp)
            )
            "done" -> Icon(
                painter = painterResource(id = R.drawable.ic_check),
                contentDescription = "Done",
                tint = ACTION_ICON_DARK,
                modifier = Modifier.size(20.dp)
            )
            "search" -> SearchVectorIcon(tint = ACTION_ICON_DARK, modifier = Modifier.size(19.dp))
            "next", "go" -> ForwardArrowVectorIcon(tint = ACTION_ICON_DARK, modifier = Modifier.size(20.dp))
            else -> EnterVectorIcon(tint = ACTION_ICON_DARK, modifier = Modifier.size(20.dp))
        }
    }
}

private fun Modifier.keyElevationShadow(cornerRadius: Dp): Modifier = drawBehind {
    val r = cornerRadius.toPx()
    drawRoundRect(
        color = KEY_SHADOW,
        topLeft = Offset(0f, 1.dp.toPx()),
        size = Size(size.width, size.height),
        cornerRadius = CornerRadius(r, r)
    )
}

private fun Modifier.keyTopRim(
    color: Color,
    borderWidth: Dp,
    fullBorder: Boolean,
    cornerRadius: Dp
): Modifier = if (fullBorder) {
    border(borderWidth, color, RoundedCornerShape(cornerRadius))
} else {
    drawBehind {
        val strokePx = borderWidth.toPx()
        val inset = cornerRadius.toPx() * 0.7f
        drawLine(
            color = color,
            start = Offset(inset, strokePx / 2f),
            end = Offset(size.width - inset, strokePx / 2f),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
    }
}

// ---------------------------------------------------------------------------
// Razor-sharp monochrome Canvas vector icons (1.8dp Round stroke)
// ---------------------------------------------------------------------------

@Composable
private fun ShiftVectorIcon(capsLock: Boolean, shifted: Boolean, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        val bodyBottom = if (capsLock) h * 0.74f else h * 0.82f
        val neckY = h * 0.50f
        val topY = h * 0.14f
        val arrow = Path().apply {
            moveTo(w * 0.50f, topY)
            lineTo(w * 0.84f, neckY)
            lineTo(w * 0.66f, neckY)
            lineTo(w * 0.66f, bodyBottom)
            lineTo(w * 0.34f, bodyBottom)
            lineTo(w * 0.34f, neckY)
            lineTo(w * 0.16f, neckY)
            close()
        }
        if (shifted) {
            drawPath(path = arrow, color = tint)
        } else {
            drawPath(path = arrow, color = tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (capsLock) {
            drawLine(tint, Offset(w * 0.28f, h * 0.88f), Offset(w * 0.72f, h * 0.88f), stroke, StrokeCap.Round)
        }
    }
}

@Composable
private fun BackspaceVectorIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        val tag = Path().apply {
            moveTo(w * 0.34f, h * 0.22f)
            lineTo(w * 0.86f, h * 0.22f)
            lineTo(w * 0.86f, h * 0.78f)
            lineTo(w * 0.34f, h * 0.78f)
            lineTo(w * 0.12f, h * 0.50f)
            close()
        }
        drawPath(tag, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(tint, Offset(w * 0.46f, h * 0.38f), Offset(w * 0.69f, h * 0.62f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.69f, h * 0.38f), Offset(w * 0.46f, h * 0.62f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun EmojiVectorIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.75.dp.toPx()
        val r = minOf(w, h) * 0.40f
        val cx = w / 2f
        val cy = h / 2f
        drawCircle(tint, r, Offset(cx, cy), style = Stroke(stroke))
        val eyeR = stroke * 0.55f
        drawCircle(tint, eyeR, Offset(cx - r * 0.34f, cy - r * 0.20f))
        drawCircle(tint, eyeR, Offset(cx + r * 0.34f, cy - r * 0.20f))
        val smile = Path().apply {
            moveTo(cx - r * 0.42f, cy + r * 0.16f)
            quadraticBezierTo(cx, cy + r * 0.62f, cx + r * 0.42f, cy + r * 0.16f)
        }
        drawPath(smile, tint, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

@Composable
private fun TranslateVectorIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.65.dp.toPx()
        drawLine(tint, Offset(w * 0.14f, h * 0.24f), Offset(w * 0.54f, h * 0.24f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.34f, h * 0.12f), Offset(w * 0.34f, h * 0.24f), stroke, StrokeCap.Round)
        val arc = Path().apply {
            moveTo(w * 0.46f, h * 0.24f)
            quadraticBezierTo(w * 0.36f, h * 0.56f, w * 0.14f, h * 0.68f)
        }
        drawPath(arc, tint, style = Stroke(stroke, cap = StrokeCap.Round))
        val revArc = Path().apply {
            moveTo(w * 0.22f, h * 0.36f)
            quadraticBezierTo(w * 0.32f, h * 0.54f, w * 0.46f, h * 0.62f)
        }
        drawPath(revArc, tint, style = Stroke(stroke, cap = StrokeCap.Round))
        val letterA = Path().apply {
            moveTo(w * 0.54f, h * 0.86f)
            lineTo(w * 0.72f, h * 0.36f)
            lineTo(w * 0.90f, h * 0.86f)
        }
        drawPath(letterA, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(tint, Offset(w * 0.60f, h * 0.70f), Offset(w * 0.84f, h * 0.70f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun PaletteVectorIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.65.dp.toPx()
        val r = minOf(w, h) * 0.40f
        val cx = w / 2f
        val cy = h / 2f
        drawCircle(tint, r, Offset(cx, cy), style = Stroke(stroke))
        val dotR = stroke * 0.65f
        drawCircle(tint, dotR, Offset(cx - r * 0.36f, cy - r * 0.18f))
        drawCircle(tint, dotR, Offset(cx, cy - r * 0.42f))
        drawCircle(tint, dotR, Offset(cx + r * 0.36f, cy - r * 0.18f))
        drawCircle(tint, dotR, Offset(cx + r * 0.26f, cy + r * 0.30f))
    }
}

@Composable
private fun SearchVectorIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.9.dp.toPx()
        val r = minOf(w, h) * 0.28f
        val center = Offset(w * 0.43f, h * 0.43f)
        drawCircle(tint, r, center, style = Stroke(stroke))
        drawLine(tint, Offset(center.x + r * 0.72f, center.y + r * 0.72f), Offset(w * 0.84f, h * 0.84f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun ForwardArrowVectorIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.9.dp.toPx()
        drawLine(tint, Offset(w * 0.18f, h * 0.50f), Offset(w * 0.80f, h * 0.50f), stroke, StrokeCap.Round)
        val head = Path().apply {
            moveTo(w * 0.58f, h * 0.26f)
            lineTo(w * 0.82f, h * 0.50f)
            lineTo(w * 0.58f, h * 0.74f)
        }
        drawPath(head, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun EnterVectorIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.9.dp.toPx()
        val linePath = Path().apply {
            moveTo(w * 0.82f, h * 0.24f)
            lineTo(w * 0.82f, h * 0.60f)
            lineTo(w * 0.20f, h * 0.60f)
        }
        drawPath(linePath, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val arrowHead = Path().apply {
            moveTo(w * 0.36f, h * 0.42f)
            lineTo(w * 0.18f, h * 0.60f)
            lineTo(w * 0.36f, h * 0.78f)
        }
        drawPath(arrowHead, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
