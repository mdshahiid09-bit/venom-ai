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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.venomai.free.R
import com.venomai.free.keyboard.KeyboardLayer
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

private val EMOJI_ROWS = listOf(
    listOf("😊", "😂", "🔥", "❤️", "👍", "🙏", "😍", "😎"),
    listOf("🤝", "🎉", "💯", "✨", "⚡", "🚀", "😭", "🥰"),
    listOf("🤔", "👌", "🙌", "💪", "🤩", "😅", "🫡", "🌟")
)

// Gboard Material You Dark Obsidian palette
private val BG_OBSIDIAN = Color(0xFF12151B)
private val KEY_FILL = Color(0xFF282C35)
private val KEY_PRESSED = Color(0xFF3A404D)
private val KEY_SPECIAL_FILL = Color(0xFF1D2129)
private val KEY_SPECIAL_PRESSED = Color(0xFF2C323E)
private val KEY_TOP_RIM = Color(0x18FFFFFF)
private val KEY_SHADOW = Color(0x66000000)
private val KEY_TEXT = Color(0xFFF1F3F7)
private val KEY_MUTED = Color(0xFF9AA3B2)
private val POPUP_BG = Color(0xFF353B48)
private val ACTION_ICON_DARK = Color(0xFF0B1016)
private val DELETE_GLOW = Color(0xFFFF5252)
private val PRIVACY_GREEN = Color(0xFF34D399)

private val KEY_CORNER = 7.dp
private val KEY_GAP_H = 5.dp
private val KEY_GAP_V = 7.dp
private val BACKSPACE_INITIAL_DELAY_MS = 360L
private val BACKSPACE_REPEAT_MS = 55L
private val LONG_PRESS_DIGIT_MS = 340L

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
    onTranslateClipboard: () -> Unit,
    onMicClick: () -> Unit,
    onClearMeaning: () -> Unit
) {
    var layer by remember { mutableStateOf(KeyboardLayer.ALPHA) }
    var shiftOnce by remember { mutableStateOf(false) }
    var capsLock by remember { mutableStateOf(false) }
    var lastShiftTapMs by remember { mutableLongStateOf(0L) }

    // User touch popup preview state
    var touchPopupKeyId by remember { mutableStateOf<String?>(null) }
    var touchPopupLabel by remember { mutableStateOf<String?>(null) }

    var gridOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var gridWidthPx by remember { mutableStateOf(0) }
    val keyCenters = remember { mutableStateMapOf<String, Offset>() }

    val glowTheme = settings.glowTheme
    val keyHeight = settings.heightPreset.keyHeightDp.dp
    val upperCase = capsLock || shiftOnce
    val density = LocalDensity.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BG_OBSIDIAN)
            .navigationBarsPadding()
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 10.dp)
    ) {
        // Sleek Minimal Top Toolbar (40dp)
        TopAiStrip(
            settings = settings,
            liveState = liveState,
            onStopTyping = onStopTyping,
            onUndo = onUndo,
            onPasteClipboard = onPasteClipboard,
            onTranslateClipboard = onTranslateClipboard,
            onMicClick = onMicClick
        )

        // Optional compact Hinglish meaning preview strip (Translator Mode)
        AnimatedVisibility(
            visible = !liveState.meaningPreview.isNullOrBlank() && !liveState.isPrivacyLocked,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 3.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(KEY_SPECIAL_FILL)
                    .border(0.75.dp, glowTheme.primary.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = liveState.meaningPreview.orEmpty(),
                    color = KEY_TEXT.copy(alpha = 0.92f),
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
                        .clickable { onClearMeaning() },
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

        Spacer(modifier = Modifier.height(6.dp))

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
                                liveState = liveState,
                                glowPrimary = glowTheme.primary,
                                glowSecondary = glowTheme.secondary,
                                onKeyPositioned = updateKeyCenter,
                                onPressPopup = onUserPressChange
                            ) { k, _ ->
                                onCommitText(k, k)
                            }
                        }

                        // Row 1: Q-P with subtle 1-0 digit hints & long-press when Number Row is OFF
                        KeyRow(
                            keys = ALPHA_R1.map { if (upperCase) it else it.lowercase() },
                            keyIds = ALPHA_R1,
                            height = keyHeight,
                            fontSizeSp = 22f,
                            hints = if (!settings.showNumberRow) ALPHA_R1_HINTS else null,
                            liveState = liveState,
                            glowPrimary = glowTheme.primary,
                            glowSecondary = glowTheme.secondary,
                            onKeyPositioned = updateKeyCenter,
                            onPressPopup = onUserPressChange,
                            onLongPressKey = if (!settings.showNumberRow) {
                                { _, _, hint ->
                                    if (!hint.isNullOrEmpty()) {
                                        onCommitText(hint, hint)
                                    }
                                }
                            } else {
                                null
                            }
                        ) { k, id ->
                            onCommitText(k, id)
                            if (shiftOnce && !capsLock) shiftOnce = false
                        }

                        // Row 2: A-L with authentic Gboard half-key side inset (19dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 19.dp),
                            horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H)
                        ) {
                            ALPHA_R2.forEach { id ->
                                val label = if (upperCase) id else id.lowercase()
                                KeyButton(
                                    label = label,
                                    keyId = id,
                                    height = keyHeight,
                                    fontSizeSp = 22f,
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
                                modifier = Modifier.weight(1.45f),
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
                                modifier = Modifier.weight(1.45f),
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
                                modifier = Modifier.weight(1.45f),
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
                                modifier = Modifier.weight(1.45f),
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
                                modifier = Modifier.weight(1.45f),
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
                                modifier = Modifier.weight(1.45f),
                                isGlowActive = liveState.activeKeyId == "BACKSPACE",
                                onPositioned = { updateKeyCenter("BACKSPACE", it) },
                                onBackspace = onBackspace
                            )
                        }
                    }

                    KeyboardLayer.EMOJI -> {
                        EMOJI_ROWS.forEachIndexed { rIdx, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H)
                            ) {
                                row.forEachIndexed { cIdx, em ->
                                    val emId = "EM_${rIdx}_$cIdx"
                                    KeyButton(
                                        label = em,
                                        keyId = emId,
                                        height = keyHeight,
                                        fontSizeSp = 22f,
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

                // Bottom Row: ?123 | , | Emoji | Globe | Spacebar | . | Accent Action Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KEY_GAP_H),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpecialTextKeyButton(
                        label = if (layer == KeyboardLayer.ALPHA) "?123" else "ABC",
                        keyId = "MODE",
                        height = keyHeight,
                        modifier = Modifier.weight(1.42f),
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
                        modifier = Modifier.weight(0.90f),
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
                        modifier = Modifier.weight(0.92f),
                        active = layer == KeyboardLayer.EMOJI,
                        accentColor = glowTheme.primary,
                        isGlowActive = false,
                        onClick = {
                            layer = if (layer == KeyboardLayer.EMOJI) KeyboardLayer.ALPHA else KeyboardLayer.EMOJI
                        }
                    ) { tint ->
                        EmojiVectorIcon(tint = tint, modifier = Modifier.size(20.dp))
                    }

                    SpecialKeyButton(
                        keyId = "GLOBE",
                        height = keyHeight,
                        modifier = Modifier.weight(0.92f),
                        active = false,
                        accentColor = glowTheme.primary,
                        isGlowActive = false,
                        onClick = onSwitchKeyboard
                    ) { tint ->
                        GlobeVectorIcon(tint = tint, modifier = Modifier.size(19.dp))
                    }

                    SpacebarKey(
                        height = keyHeight,
                        modifier = Modifier.weight(3.4f),
                        isAiActive = liveState.activeKeyId == "SPACE",
                        isAiTyping = liveState.isTyping,
                        glowPrimary = glowTheme.primary,
                        onPositioned = { updateKeyCenter("SPACE", it) },
                        onTap = { onCommitText(" ", "SPACE") },
                        onLongPress = onSwitchKeyboard
                    )

                    KeyButton(
                        label = ".",
                        keyId = "PERIOD",
                        height = keyHeight,
                        fontSizeSp = 20f,
                        modifier = Modifier.weight(0.90f),
                        liveState = liveState,
                        glowPrimary = glowTheme.primary,
                        glowSecondary = glowTheme.secondary,
                        useSpecialFill = true,
                        onPositioned = { updateKeyCenter("PERIOD", it) },
                        onPressPopup = { lbl -> onUserPressChange("PERIOD", lbl) }
                    ) { onCommitText(".", "PERIOD") }

                    ActionEnterKeyButton(
                        height = keyHeight,
                        modifier = Modifier.weight(1.45f),
                        imeActionLabel = liveState.imeActionLabel,
                        accentColor = glowTheme.primary,
                        onClick = onEnterAction
                    )
                }
            }

            // Floating Key-Press Preview Popup Bubble (user tap OR Venom Live AI typing)
            val isAiPopup = !liveState.activeKeyId.isNullOrEmpty() &&
                !liveState.activeKeyLabel.isNullOrEmpty() &&
                liveState.activeKeyId != "SPACE"
            val popupKeyId = if (isAiPopup) liveState.activeKeyId else touchPopupKeyId
            val popupLabel = if (isAiPopup) liveState.activeKeyLabel else touchPopupLabel
            val popupCenter = popupKeyId?.let { keyCenters[it] }

            if (popupCenter != null && !popupLabel.isNullOrEmpty() && popupKeyId != "SPACE" && popupKeyId != "BACKSPACE") {
                val popupWidthDp = 46.dp
                val popupHeightDp = 52.dp
                val halfW = with(density) { popupWidthDp.toPx() / 2f }
                val liftPx = with(density) { (keyHeight / 2f + popupHeightDp + 6.dp).toPx() }
                val isDeleteAccent = isAiPopup && liveState.activeKeyIsDelete
                val rimColor = when {
                    isDeleteAccent -> DELETE_GLOW
                    isAiPopup -> glowTheme.primary
                    else -> Color(0x30FFFFFF)
                }

                val popupWidthPx = with(density) { popupWidthDp.toPx() }
                val maxPopupX = (gridWidthPx - popupWidthPx).roundToInt().coerceAtLeast(0)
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

@Composable
private fun TopAiStrip(
    settings: VenomKeyboardSettings,
    liveState: VenomKeyboardLiveState,
    onStopTyping: () -> Unit,
    onUndo: () -> Unit,
    onPasteClipboard: () -> Unit,
    onTranslateClipboard: () -> Unit,
    onMicClick: () -> Unit
) {
    val glow = settings.glowTheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Left circular spark button (switches to STOP close button during AI typing)
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(if (liveState.isTyping) DELETE_GLOW.copy(alpha = 0.22f) else KEY_SPECIAL_FILL)
                .border(
                    width = 0.75.dp,
                    color = if (liveState.isTyping) DELETE_GLOW.copy(alpha = 0.65f) else KEY_TOP_RIM,
                    shape = CircleShape
                )
                .clickable {
                    if (liveState.isTyping) onStopTyping()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(
                    id = if (liveState.isTyping) R.drawable.ic_close else R.drawable.ic_spark
                ),
                contentDescription = if (liveState.isTyping) "Stop AI typing" else "Venom AI",
                tint = if (liveState.isTyping) DELETE_GLOW else glow.primary,
                modifier = Modifier.size(16.dp)
            )
        }

        // Center rounded status / clipboard pill
        val centerClickable = !liveState.isPrivacyLocked &&
            !liveState.isTyping &&
            !liveState.clipboardPreview.isNullOrBlank()
        Row(
            modifier = Modifier
                .weight(1f)
                .height(30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(KEY_SPECIAL_FILL)
                .border(
                    width = 0.5.dp,
                    color = when {
                        liveState.isPrivacyLocked -> PRIVACY_GREEN.copy(alpha = 0.35f)
                        liveState.isTyping -> glow.primary.copy(alpha = 0.45f)
                        else -> KEY_TOP_RIM
                    },
                    shape = RoundedCornerShape(15.dp)
                )
                .then(if (centerClickable) Modifier.clickable { onPasteClipboard() } else Modifier)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when {
                liveState.isPrivacyLocked -> {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = "Privacy Lock",
                        tint = PRIVACY_GREEN,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Privacy Lock • OTP Safe",
                        color = PRIVACY_GREEN,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                liveState.isTyping -> {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(glow.primary)
                    )
                    Text(
                        text = "${liveState.statusText.ifBlank { "VENOM LIVE" }} • ${liveState.currentWpm} WPM",
                        color = glow.primary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                !liveState.clipboardPreview.isNullOrBlank() -> {
                    Text(
                        text = liveState.clipboardPreview,
                        color = KEY_TEXT.copy(alpha = 0.82f),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                else -> {
                    Text(
                        text = "Venom AI",
                        color = KEY_MUTED,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Clean compact Undo & Translate pills
        if (!liveState.isPrivacyLocked && (liveState.canUndo || liveState.isTyping)) {
            ToolbarPill(label = "Undo", textColor = KEY_TEXT.copy(alpha = 0.9f), onClick = onUndo)
        }
        if (!liveState.isPrivacyLocked && !liveState.isTyping && !liveState.clipboardPreview.isNullOrBlank()) {
            ToolbarPill(
                label = "Translate",
                textColor = glow.primary,
                onClick = onTranslateClipboard
            )
        }

        // Right circular mic button
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(KEY_SPECIAL_FILL)
                .border(0.75.dp, KEY_TOP_RIM, CircleShape)
                .clickable { onMicClick() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_mic),
                contentDescription = "Voice input",
                tint = KEY_TEXT.copy(alpha = 0.9f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun ToolbarPill(
    label: String,
    textColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(KEY_SPECIAL_FILL)
            .border(0.5.dp, KEY_TOP_RIM, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun KeyRow(
    keys: List<String>,
    keyIds: List<String>,
    height: Dp,
    fontSizeSp: Float,
    hints: List<String>? = null,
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
    val scope = rememberCoroutineScope()

    val scale by animateFloatAsState(
        targetValue = if (isAiActive) 0.92f else 1f,
        animationSpec = tween(durationMillis = 55),
        label = "keyScale_$keyId"
    )
    val keyShape = RoundedCornerShape(KEY_CORNER)
    val baseFill = when {
        useSpecialFill -> if (isPressed) KEY_SPECIAL_PRESSED else KEY_SPECIAL_FILL
        isPressed -> KEY_PRESSED
        else -> KEY_FILL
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
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    latestPopup?.invoke(latestLabel)

                    var longPressTriggered = false
                    val lpJob: Job? = latestLongPress?.let { lpAction ->
                        scope.launch {
                            delay(LONG_PRESS_DIGIT_MS)
                            longPressTriggered = true
                            latestPopup?.invoke(latestHint ?: latestLabel)
                            lpAction()
                        }
                    }

                    val up = waitForUpOrCancellation()
                    lpJob?.cancel()
                    isPressed = false
                    latestPopup?.invoke(null)

                    if (up != null && !longPressTriggered) {
                        latestClick()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (!hint.isNullOrEmpty()) {
            Text(
                text = hint,
                color = KEY_MUTED.copy(alpha = 0.72f),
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
    onLongPress: () -> Unit
) {
    var isPressed by remember { mutableStateOf(false) }
    val latestTap by rememberUpdatedState(onTap)
    val latestLongPress by rememberUpdatedState(onLongPress)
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
                    isPressed -> KEY_PRESSED
                    else -> KEY_FILL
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
            .pointerInput("SPACE") {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    var lpFired = false
                    val lpJob = scope.launch {
                        delay(420L)
                        lpFired = true
                        latestLongPress()
                    }
                    val up = waitForUpOrCancellation()
                    lpJob.cancel()
                    isPressed = false
                    if (up != null && !lpFired) {
                        latestTap()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (isAiTyping) "VENOM LIVE" else "English / Hinglish",
            color = if (isAiActive || isAiTyping) glowPrimary else KEY_MUTED,
            fontSize = if (isAiTyping) 10.5.sp else 11.sp,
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
                    isPressed -> KEY_SPECIAL_PRESSED
                    else -> KEY_SPECIAL_FILL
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
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    latestBackspace()
                    val repeatJob = scope.launch {
                        delay(BACKSPACE_INITIAL_DELAY_MS)
                        while (isActive) {
                            latestBackspace()
                            delay(BACKSPACE_REPEAT_MS)
                        }
                    }
                    waitForUpOrCancellation()
                    repeatJob.cancel()
                    isPressed = false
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
                    isPressed -> KEY_SPECIAL_PRESSED
                    else -> KEY_SPECIAL_FILL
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
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    val up = waitForUpOrCancellation()
                    isPressed = false
                    if (up != null) {
                        latestClick()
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
    val pillShape = RoundedCornerShape(KEY_CORNER + 2.dp)

    Box(
        modifier = modifier
            .height(height)
            .keyElevationShadow(KEY_CORNER + 2.dp)
            .clip(pillShape)
            .background(if (isPressed) accentColor.copy(alpha = 0.82f) else accentColor)
            .pointerInput("ACTION_ENTER") {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    val up = waitForUpOrCancellation()
                    isPressed = false
                    if (up != null) {
                        latestClick()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        when {
            actionLower == "send" -> Icon(
                painter = painterResource(id = R.drawable.ic_send),
                contentDescription = "Send",
                tint = ACTION_ICON_DARK,
                modifier = Modifier.size(19.dp)
            )
            actionLower == "done" -> Icon(
                painter = painterResource(id = R.drawable.ic_check),
                contentDescription = "Done",
                tint = ACTION_ICON_DARK,
                modifier = Modifier.size(20.dp)
            )
            actionLower == "search" -> SearchVectorIcon(
                tint = ACTION_ICON_DARK,
                modifier = Modifier.size(19.dp)
            )
            else -> EnterVectorIcon(
                tint = ACTION_ICON_DARK,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Subtle Gboard key bevel shadow & 0.5dp top highlight rim helpers
// ---------------------------------------------------------------------------

private fun Modifier.keyElevationShadow(cornerRadius: Dp): Modifier = drawBehind {
    val r = cornerRadius.toPx()
    val drop = 1.dp.toPx()
    drawRoundRect(
        color = KEY_SHADOW,
        topLeft = Offset(0f, drop),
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
        val inset = cornerRadius.toPx() * 0.75f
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
// Razor-sharp monochrome Canvas vector icons (1.75dp Round stroke)
// ---------------------------------------------------------------------------

@Composable
private fun ShiftVectorIcon(
    capsLock: Boolean,
    shifted: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.75.dp.toPx()
        val arrowBottom = if (capsLock) h * 0.74f else h * 0.82f
        val bodyBottom = arrowBottom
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
            drawPath(
                path = arrow,
                color = tint,
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        if (capsLock) {
            drawLine(
                color = tint,
                start = Offset(w * 0.30f, h * 0.88f),
                end = Offset(w * 0.70f, h * 0.88f),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun BackspaceVectorIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.75.dp.toPx()
        val tag = Path().apply {
            moveTo(w * 0.34f, h * 0.22f)
            lineTo(w * 0.86f, h * 0.22f)
            lineTo(w * 0.86f, h * 0.78f)
            lineTo(w * 0.34f, h * 0.78f)
            lineTo(w * 0.12f, h * 0.50f)
            close()
        }
        drawPath(
            path = tag,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        // Crisp X inside backspace tag
        drawLine(
            color = tint,
            start = Offset(w * 0.46f, h * 0.38f),
            end = Offset(w * 0.69f, h * 0.62f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.69f, h * 0.38f),
            end = Offset(w * 0.46f, h * 0.62f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun EmojiVectorIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.7.dp.toPx()
        val r = minOf(w, h) * 0.40f
        val cx = w / 2f
        val cy = h / 2f
        drawCircle(
            color = tint,
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = stroke)
        )
        // Eyes
        val eyeR = stroke * 0.55f
        drawCircle(color = tint, radius = eyeR, center = Offset(cx - r * 0.34f, cy - r * 0.20f))
        drawCircle(color = tint, radius = eyeR, center = Offset(cx + r * 0.34f, cy - r * 0.20f))
        // Smile
        val smile = Path().apply {
            moveTo(cx - r * 0.42f, cy + r * 0.16f)
            quadraticBezierTo(cx, cy + r * 0.62f, cx + r * 0.42f, cy + r * 0.16f)
        }
        drawPath(
            path = smile,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun GlobeVectorIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.65.dp.toPx()
        val r = minOf(w, h) * 0.41f
        val cx = w / 2f
        val cy = h / 2f
        drawCircle(
            color = tint,
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = stroke)
        )
        // Equator
        drawLine(
            color = tint,
            start = Offset(cx - r, cy),
            end = Offset(cx + r, cy),
            strokeWidth = stroke * 0.85f
        )
        // Meridian ellipse
        drawOval(
            color = tint,
            topLeft = Offset(cx - r * 0.46f, cy - r),
            size = Size(r * 0.92f, r * 2f),
            style = Stroke(width = stroke * 0.85f)
        )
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
        drawCircle(
            color = tint,
            radius = r,
            center = center,
            style = Stroke(width = stroke)
        )
        drawLine(
            color = tint,
            start = Offset(center.x + r * 0.72f, center.y + r * 0.72f),
            end = Offset(w * 0.84f, h * 0.84f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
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
        drawPath(
            path = linePath,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        val arrowHead = Path().apply {
            moveTo(w * 0.36f, h * 0.42f)
            lineTo(w * 0.18f, h * 0.60f)
            lineTo(w * 0.36f, h * 0.78f)
        }
        drawPath(
            path = arrowHead,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
