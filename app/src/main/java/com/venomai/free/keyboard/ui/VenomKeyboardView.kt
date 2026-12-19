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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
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
import kotlin.math.roundToInt

private val NUM_ROW = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
private val ALPHA_R1 = listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P")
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

private val BG_OBSIDIAN = Color(0xFF0E1117)
private val KEY_FILL = Color(0xFF1C212B)
private val KEY_SPECIAL_FILL = Color(0xFF161B23)
private val KEY_TEXT = Color(0xFFF3F6FC)
private val DELETE_GLOW = Color(0xFFFF5252)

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
    val keyCenters = remember { mutableStateMapOf<String, Offset>() }

    val glowTheme = settings.glowTheme
    val keyHeight = settings.heightPreset.keyHeightDp.dp
    val upperCase = capsLock || shiftOnce

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BG_OBSIDIAN)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        // Minimal Clean Top AI Strip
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
                    .padding(horizontal = 6.dp, vertical = 3.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(glowTheme.primary.copy(alpha = 0.12f))
                    .border(1.dp, glowTheme.primary.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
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
                Text(
                    text = "✕",
                    color = KEY_TEXT.copy(alpha = 0.6f),
                    fontSize = 11.sp,
                    modifier = Modifier.clickable { onClearMeaning() }
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Main Keyboard Grid + Live Neon Ribbon Trail Overlay
        Box(modifier = Modifier.fillMaxWidth()) {
            // Neon trail connecting recently pressed keys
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
                            quadraticTo(prev.x, prev.y, midX, midY)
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

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (layer) {
                    KeyboardLayer.ALPHA -> {
                        if (settings.showNumberRow) {
                            KeyRow(NUM_ROW, keyHeight * 0.78f, liveState, glowTheme.primary, glowTheme.secondary, keyCenters) { k ->
                                onCommitText(k, k)
                            }
                        }
                        KeyRow(
                            keys = ALPHA_R1.map { if (upperCase) it else it.lowercase() },
                            keyIds = ALPHA_R1,
                            height = keyHeight,
                            liveState = liveState,
                            glowPrimary = glowTheme.primary,
                            glowSecondary = glowTheme.secondary,
                            keyCenters = keyCenters
                        ) { k, id ->
                            onCommitText(k, id)
                            if (shiftOnce && !capsLock) shiftOnce = false
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            ALPHA_R2.forEach { id ->
                                val label = if (upperCase) id else id.lowercase()
                                KeyButton(
                                    label = label,
                                    keyId = id,
                                    height = keyHeight,
                                    modifier = Modifier.weight(1f),
                                    liveState = liveState,
                                    glowPrimary = glowTheme.primary,
                                    glowSecondary = glowTheme.secondary,
                                    onPositioned = { keyCenters[id] = it }
                                ) {
                                    onCommitText(label, id)
                                    if (shiftOnce && !capsLock) shiftOnce = false
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            SpecialKeyButton(
                                label = if (capsLock) "⇪" else "⇧",
                                keyId = "SHIFT",
                                height = keyHeight,
                                modifier = Modifier.weight(1.45f),
                                active = capsLock || shiftOnce,
                                accentColor = glowTheme.primary,
                                isGlowActive = false
                            ) {
                                val now = System.currentTimeMillis()
                                if (now - lastShiftTapMs < 320L) {
                                    capsLock = !capsLock
                                    shiftOnce = false
                                } else {
                                    if (capsLock) capsLock = false else shiftOnce = !shiftOnce
                                }
                                lastShiftTapMs = now
                            }
                            ALPHA_R3.forEach { id ->
                                val label = if (upperCase) id else id.lowercase()
                                KeyButton(
                                    label = label,
                                    keyId = id,
                                    height = keyHeight,
                                    modifier = Modifier.weight(1f),
                                    liveState = liveState,
                                    glowPrimary = glowTheme.primary,
                                    glowSecondary = glowTheme.secondary,
                                    onPositioned = { keyCenters[id] = it }
                                ) {
                                    onCommitText(label, id)
                                    if (shiftOnce && !capsLock) shiftOnce = false
                                }
                            }
                            val bsGlow = liveState.activeKeyId == "BACKSPACE"
                            SpecialKeyButton(
                                label = "⌫",
                                keyId = "BACKSPACE",
                                height = keyHeight,
                                modifier = Modifier.weight(1.45f),
                                active = bsGlow,
                                accentColor = DELETE_GLOW,
                                isGlowActive = bsGlow,
                                onPositioned = { keyCenters["BACKSPACE"] = it }
                            ) { onBackspace() }
                        }
                    }

                    KeyboardLayer.SYMBOLS -> {
                        KeyRow(SYM_R1, keyHeight, liveState, glowTheme.primary, glowTheme.secondary, keyCenters) { onCommitText(it, it) }
                        KeyRow(SYM_R2, keyHeight, liveState, glowTheme.primary, glowTheme.secondary, keyCenters) { onCommitText(it, "SYMBOLS") }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            SpecialKeyButton("=\\<", "SYM2", keyHeight, Modifier.weight(1.45f), false, glowTheme.primary, false) {
                                layer = KeyboardLayer.SYMBOLS_EXTRA
                            }
                            SYM_R3.forEach { sym ->
                                KeyButton(sym, "SYMBOLS", keyHeight, Modifier.weight(1f), liveState, glowTheme.primary, glowTheme.secondary) {
                                    onCommitText(sym, "SYMBOLS")
                                }
                            }
                            SpecialKeyButton("⌫", "BACKSPACE", keyHeight, Modifier.weight(1.45f), liveState.activeKeyId == "BACKSPACE", DELETE_GLOW, liveState.activeKeyId == "BACKSPACE") {
                                onBackspace()
                            }
                        }
                    }

                    KeyboardLayer.SYMBOLS_EXTRA -> {
                        KeyRow(SYM2_R1, keyHeight, liveState, glowTheme.primary, glowTheme.secondary, keyCenters) { onCommitText(it, "SYMBOLS") }
                        KeyRow(SYM2_R2, keyHeight, liveState, glowTheme.primary, glowTheme.secondary, keyCenters) { onCommitText(it, "SYMBOLS") }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            SpecialKeyButton("?123", "SYM1", keyHeight, Modifier.weight(1.45f), false, glowTheme.primary, false) {
                                layer = KeyboardLayer.SYMBOLS
                            }
                            SYM2_R3.forEach { sym ->
                                KeyButton(sym, "SYMBOLS", keyHeight, Modifier.weight(1f), liveState, glowTheme.primary, glowTheme.secondary) {
                                    onCommitText(sym, "SYMBOLS")
                                }
                            }
                            SpecialKeyButton("⌫", "BACKSPACE", keyHeight, Modifier.weight(1.45f), liveState.activeKeyId == "BACKSPACE", DELETE_GLOW, liveState.activeKeyId == "BACKSPACE") {
                                onBackspace()
                            }
                        }
                    }

                    KeyboardLayer.EMOJI -> {
                        EMOJI_ROWS.forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                row.forEach { em ->
                                    KeyButton(em, "EMOJI", keyHeight, Modifier.weight(1f), liveState, glowTheme.primary, glowTheme.secondary) {
                                        onCommitText(em, "EMOJI")
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Row: ?123 | , | Emoji | Globe | Spacebar | . | Dynamic Enter/Send
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpecialKeyButton(
                        label = if (layer == KeyboardLayer.ALPHA) "?123" else "ABC",
                        keyId = "MODE",
                        height = keyHeight,
                        modifier = Modifier.weight(1.35f),
                        active = layer != KeyboardLayer.ALPHA,
                        accentColor = glowTheme.primary,
                        isGlowActive = false
                    ) {
                        layer = if (layer == KeyboardLayer.ALPHA) KeyboardLayer.SYMBOLS else KeyboardLayer.ALPHA
                    }
                    KeyButton(",", "COMMA", keyHeight, Modifier.weight(0.9f), liveState, glowTheme.primary, glowTheme.secondary, { keyCenters["COMMA"] = it }) {
                        onCommitText(",", "COMMA")
                    }
                    SpecialKeyButton("😊", "EMOJI_TOGGLE", keyHeight, Modifier.weight(0.95f), layer == KeyboardLayer.EMOJI, glowTheme.primary, false) {
                        layer = if (layer == KeyboardLayer.EMOJI) KeyboardLayer.ALPHA else KeyboardLayer.EMOJI
                    }
                    SpecialKeyButton("🌐", "GLOBE", keyHeight, Modifier.weight(0.95f), false, glowTheme.primary, false) {
                        onSwitchKeyboard()
                    }
                    val spActive = liveState.activeKeyId == "SPACE"
                    Box(
                        modifier = Modifier
                            .weight(3.1f)
                            .height(keyHeight)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (spActive) glowTheme.primary.copy(alpha = 0.25f) else KEY_FILL)
                            .border(
                                width = if (spActive) 1.5.dp else 0.dp,
                                color = if (spActive) glowTheme.primary else Color.Transparent,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .onGloballyPositioned { coords ->
                                val p = coords.positionInParent()
                                keyCenters["SPACE"] = Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f)
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = { onCommitText(" ", "SPACE") },
                                    onLongPress = { onSwitchKeyboard() }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (liveState.isTyping) "Venom AI Live" else "Venom",
                            color = if (spActive) glowTheme.primary else KEY_TEXT.copy(alpha = 0.45f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    KeyButton(".", "PERIOD", keyHeight, Modifier.weight(0.9f), liveState, glowTheme.primary, glowTheme.secondary, { keyCenters["PERIOD"] = it }) {
                        onCommitText(".", "PERIOD")
                    }
                    val isSend = liveState.imeActionLabel.equals("Send", ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .weight(1.45f)
                            .height(keyHeight)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSend) Color(0xFF2979FF) else glowTheme.primary.copy(alpha = 0.22f))
                            .border(1.dp, if (isSend) Color(0xFF82B1FF) else glowTheme.primary.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                            .clickable { onEnterAction() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isSend) "➤" else "↵",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Floating Glowing Letter Bubble above active key during Venom Live Typing
            val activeId = liveState.activeKeyId
            val activeCenter = activeId?.let { keyCenters[it] }
            val activeLabel = liveState.activeKeyLabel
            if (activeCenter != null && !activeLabel.isNullOrEmpty() && activeId != "SPACE") {
                val bubbleAccent = if (liveState.activeKeyIsDelete) DELETE_GLOW else glowTheme.primary
                Box(
                    modifier = Modifier
                        .zIndex(5f)
                        .offset {
                            IntOffset(
                                x = (activeCenter.x - 42f).roundToInt(),
                                y = (activeCenter.y - 128f).roundToInt().coerceAtLeast(-24)
                            )
                        }
                        .size(width = 44.dp, height = 46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF101826))
                        .border(2.dp, Brush.linearGradient(listOf(bubbleAccent, glowTheme.secondary)), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = activeLabel,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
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
            .height(34.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when {
            liveState.isPrivacyLocked -> {
                Icon(
                    painter = painterResource(id = R.drawable.ic_shield),
                    contentDescription = "Privacy Lock",
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Privacy Lock ON • Password/OTP Safe",
                    color = Color(0xFF34D399),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            liveState.isTyping -> {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(glow.primary)
                )
                Text(
                    text = "${liveState.statusText.ifBlank { "VENOM LIVE" }} • ${liveState.currentWpm} WPM",
                    color = glow.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                CompactPill("Undo", KEY_TEXT.copy(alpha = 0.85f), KEY_FILL, onUndo)
                CompactPill("STOP", Color.White, DELETE_GLOW.copy(alpha = 0.85f), onStopTyping)
            }
            else -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(glow.primary.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_spark),
                        contentDescription = null,
                        tint = glow.primary,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("VENOM", color = glow.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                if (!liveState.clipboardPreview.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(KEY_FILL)
                            .clickable { onPasteClipboard() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = liveState.clipboardPreview,
                            color = KEY_TEXT.copy(alpha = 0.78f),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    CompactPill("Translate", glow.primary, glow.primary.copy(alpha = 0.18f), onTranslateClipboard)
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                if (liveState.canUndo) {
                    CompactPill("Undo", KEY_TEXT, KEY_FILL, onUndo)
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(KEY_FILL)
                        .clickable { onMicClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_mic),
                        contentDescription = "Voice",
                        tint = glow.primary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactPill(text: String, textColor: Color, bg: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(text = text, color = textColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun KeyRow(
    keys: List<String>,
    height: Dp,
    liveState: VenomKeyboardLiveState,
    glowPrimary: Color,
    glowSecondary: Color,
    keyCenters: MutableMap<String, Offset>,
    onPress: (String) -> Unit
) {
    KeyRow(keys, keys, height, liveState, glowPrimary, glowSecondary, keyCenters) { k, _ -> onPress(k) }
}

@Composable
private fun KeyRow(
    keys: List<String>,
    keyIds: List<String>,
    height: Dp,
    liveState: VenomKeyboardLiveState,
    glowPrimary: Color,
    glowSecondary: Color,
    keyCenters: MutableMap<String, Offset>,
    onPress: (String, String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        keys.forEachIndexed { idx, label ->
            val id = keyIds.getOrElse(idx) { label }
            KeyButton(
                label = label,
                keyId = id,
                height = height,
                modifier = Modifier.weight(1f),
                liveState = liveState,
                glowPrimary = glowPrimary,
                glowSecondary = glowSecondary,
                onPositioned = { keyCenters[id] = it }
            ) { onPress(label, id) }
        }
    }
}

@Composable
private fun KeyButton(
    label: String,
    keyId: String,
    height: Dp,
    modifier: Modifier = Modifier,
    liveState: VenomKeyboardLiveState,
    glowPrimary: Color,
    glowSecondary: Color,
    onPositioned: ((Offset) -> Unit)? = null,
    onClick: () -> Unit
) {
    val isActive = liveState.activeKeyId == keyId
    val isTrailing = !isActive && liveState.trailPoints.any { it.keyId == keyId }
    val scale by animateFloatAsState(
        targetValue = if (isActive) 0.90f else 1f,
        animationSpec = tween(durationMillis = 60),
        label = "keyScale_$keyId"
    )
    Box(
        modifier = modifier
            .height(height)
            .scale(scale)
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    isActive -> Brush.linearGradient(listOf(glowPrimary.copy(alpha = 0.55f), glowSecondary.copy(alpha = 0.45f)))
                    isTrailing -> Brush.linearGradient(listOf(glowPrimary.copy(alpha = 0.22f), glowSecondary.copy(alpha = 0.16f)))
                    else -> Brush.linearGradient(listOf(KEY_FILL, KEY_FILL))
                }
            )
            .border(
                width = if (isActive) 1.5.dp else if (isTrailing) 1.dp else 0.dp,
                color = when {
                    isActive -> glowPrimary
                    isTrailing -> glowPrimary.copy(alpha = 0.45f)
                    else -> Color.Transparent
                },
                shape = RoundedCornerShape(10.dp)
            )
            .onGloballyPositioned { coords ->
                if (onPositioned != null) {
                    val p = coords.positionInParent()
                    onPositioned(Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f))
                }
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isActive) Color.White else KEY_TEXT,
            fontSize = 18.sp,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun SpecialKeyButton(
    label: String,
    keyId: String,
    height: Dp,
    modifier: Modifier = Modifier,
    active: Boolean,
    accentColor: Color,
    isGlowActive: Boolean,
    onPositioned: ((Offset) -> Unit)? = null,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (isGlowActive) 0.90f else 1f,
        animationSpec = tween(durationMillis = 60),
        label = "spScale_$keyId"
    )
    Box(
        modifier = modifier
            .height(height)
            .scale(scale)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isGlowActive || active) accentColor.copy(alpha = 0.28f) else KEY_SPECIAL_FILL)
            .border(
                width = if (isGlowActive) 1.5.dp else if (active) 1.dp else 0.dp,
                color = if (isGlowActive || active) accentColor else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .onGloballyPositioned { coords ->
                if (onPositioned != null) {
                    val p = coords.positionInParent()
                    onPositioned(Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f))
                }
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active || isGlowActive) Color.White else KEY_TEXT.copy(alpha = 0.85f),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
