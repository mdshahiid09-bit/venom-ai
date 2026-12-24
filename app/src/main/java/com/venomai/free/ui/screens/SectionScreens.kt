package com.venomai.free.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.venomai.free.BuildConfig
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.R
import com.venomai.free.data.live.LiveModelCapabilities
import com.venomai.free.data.live.LiveThinkingLevel
import com.venomai.free.data.model.MemoryCategories
import com.venomai.free.data.model.MemoryEntry
import com.venomai.free.data.model.UpdateUiState
import com.venomai.free.data.model.VenomPresets
import com.venomai.free.data.model.VenomSettings
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.data.storage.MemoryAddOutcome
import com.venomai.free.data.storage.MemoryStore
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.GlassIconButton
import com.venomai.free.ui.theme.VenomColors

internal object SectionScrollRegistry {
    private val positions = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val lazyPositions = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Int>>()
    private val tabIndices = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun get(key: String): Int = positions[key] ?: 0
    fun put(key: String, value: Int) { positions[key] = value.coerceAtLeast(0) }

    fun getLazyState(key: String): Pair<Int, Int> = lazyPositions[key] ?: (0 to 0)
    fun putLazyState(key: String, firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int) {
        lazyPositions[key] = firstVisibleItemIndex.coerceAtLeast(0) to firstVisibleItemScrollOffset.coerceAtLeast(0)
    }

    fun getTab(key: String, default: Int = 0): Int = tabIndices[key] ?: default
    fun putTab(key: String, tab: Int) { tabIndices[key] = tab.coerceAtLeast(0) }

    fun clearAll() {
        positions.clear()
        lazyPositions.clear()
        tabIndices.clear()
    }
}

@Composable
fun SectionScaffold(
    title: String,
    subtitle: String,
    onBack: (() -> Unit)? = null,
    extraBottomPadding: androidx.compose.ui.unit.Dp = 16.dp,
    scrollKey: String = title,
    smoothReturnToTop: Boolean = false,
    onSmoothReturnHandled: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    val scrollState = rememberScrollState(initial = SectionScrollRegistry.get(scrollKey))
    val scope = rememberCoroutineScope()
    var autoScrollJob by remember { mutableStateOf<Job?>(null) }

    val latestSmoothHandled = androidx.compose.runtime.rememberUpdatedState(onSmoothReturnHandled)
    LaunchedEffect(smoothReturnToTop, scrollKey) {
        if (smoothReturnToTop) {
            // Wait 2 layout frames so scrollState.maxValue is measured accurately
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            val currentVal = scrollState.value
            val maxVal = scrollState.maxValue
            if (SmoothReturnScrollPolicy.shouldAutoScrollToTop(currentVal, maxVal)) {
                autoScrollJob?.cancel()
                val job = scope.launch {
                    scrollState.animateScrollTo(
                        value = 0,
                        animationSpec = tween(
                            durationMillis = SmoothReturnScrollPolicy.DURATION_MS,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
                autoScrollJob = job
            }
            // Clear flag AFTER launching animation so LaunchedEffect does NOT cancel itself!
            latestSmoothHandled.value()
        }
    }

    DisposableEffect(scrollKey) {
        onDispose {
            autoScrollJob?.cancel()
            SectionScrollRegistry.put(scrollKey, scrollState.value)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        autoScrollJob?.cancel()
                        autoScrollJob = null
                    }
                }
            }
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                GlassIconButton(
                    iconRes = R.drawable.ic_arrow_back,
                    contentDescription = "Back",
                    onClick = onBack
                )
                Spacer(modifier = Modifier.width(14.dp))
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
            }
        }
        content()
        Spacer(modifier = Modifier.height(extraBottomPadding))
    }
}

@Composable
fun SectionNavCard(
    @DrawableRes iconRes: Int,
    accent: Color,
    title: String,
    subtitle: String,
    badge: String,
    preserveIconColors: Boolean = false,
    onClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderAccent = accent.copy(alpha = 0.52f),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (preserveIconColors) {
                    Image(
                        painter = painterResource(id = iconRes),
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(32.dp)
                    )
                } else {
                    Icon(
                        painter = painterResource(id = iconRes),
                        contentDescription = title,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (badge.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accent.copy(alpha = 0.14f))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = accent,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 17.sp),
                    color = VenomColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                painter = painterResource(id = R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = VenomColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun OptionTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color = VenomColors.CyanAccent,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(if (selected) accent.copy(alpha = 0.16f) else VenomColors.GlassFillStrong)
            .border(
                1.dp,
                if (selected) accent else VenomColors.GlassBorderSubtle,
                RoundedCornerShape(15.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
        }
        if (selected) {
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = "Selected",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = VenomColors.CyanAccent
            )
        )
    }
}

// 1. Dedicated API Key & Security Vault Screen
@Composable
fun ApiKeySectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onTestApiKey: (String) -> Unit = {},
    onOpenAiStudio: () -> Unit
) {
    var apiKeyDraft by remember(uiState.settings.apiKey) { mutableStateOf(uiState.settings.apiKey) }
    var showKey by remember { mutableStateOf(false) }

    SectionScaffold(
        title = "Gemini API Key Vault",
        subtitle = "Hardware-encrypted on-device credentials",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (uiState.settings.hasApiKey) VenomColors.EmeraldAccent else VenomColors.AmberAccent
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Key Status",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = when {
                        uiState.settings.hasApiKey && uiState.isApiKeyLiveVerified -> {
                            val last4 = uiState.settings.apiKey.takeLast(4)
                            "LIVE VERIFIED (••••$last4)"
                        }
                        uiState.settings.hasApiKey -> {
                            val last4 = uiState.settings.apiKey.takeLast(4)
                            "UNVERIFIED (••••$last4)"
                        }
                        else -> "NOT CONFIGURED"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        uiState.settings.hasApiKey && uiState.isApiKeyLiveVerified -> VenomColors.EmeraldAccent
                        uiState.settings.hasApiKey -> VenomColors.CyanAccent
                        else -> VenomColors.AmberAccent
                    },
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Venom Ai connects directly from your phone to Google's Gemini Live WebSocket API. Your key never leaves your device except to authenticate with Google.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = apiKeyDraft,
                onValueChange = { apiKeyDraft = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Gemini API Key (AIza...)") },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    Icon(
                        painter = painterResource(id = if (showKey) R.drawable.ic_eye_off else R.drawable.ic_eye),
                        contentDescription = if (showKey) "Hide key" else "Show key",
                        tint = VenomColors.TextSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { showKey = !showKey }
                    )
                },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = { onSaveApiKey(apiKeyDraft) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.CyanAccent,
                    contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save Gemini API Key", fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = { onTestApiKey(apiKeyDraft) },
                enabled = !uiState.isTestingApiKey && apiKeyDraft.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                border = BorderStroke(1.dp, VenomColors.EmeraldAccent),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_shield),
                    contentDescription = null,
                    tint = VenomColors.EmeraldAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (uiState.isTestingApiKey) "Verifying Live Connection..." else "Test & Verify Connection",
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (!uiState.apiKeyVerificationMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = uiState.apiKeyVerificationMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (uiState.isApiKeyLiveVerified) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                )
            }
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.65f)
        ) {
            Text(
                text = "Need a Free Gemini API Key?",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Open Google AI Studio, create a free API key in seconds, then paste and save it above.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onOpenAiStudio,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                border = BorderStroke(1.dp, VenomColors.VioletAccent),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_external_link),
                    contentDescription = null,
                    tint = VenomColors.VioletAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Get Free Gemini API Key",
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

// 2. Dedicated Live Models & Ultra-Fast Speed Engine Screen
@Composable
fun ModelsSectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit
) {
    SectionScaffold(
        title = "Live Models & Speed",
        subtitle = "All Gemini Live models & ultra-fast VAD",
        onBack = onBack
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Select Gemini Live Model",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Every model below uses its verified WebSocket setup schema automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            VenomPresets.models.forEach { model ->
                val caps = LiveModelCapabilities.resolve(model.id)
                val badge = when {
                    caps.isDefaultProduction -> "DEFAULT • 70+ LANGS"
                    caps.optimizedForEnglishOnly -> "ENGLISH + 1 FPS VISION"
                    caps.supportsContextUpdate -> "PROACTIVE VIDEO • THINKING"
                    caps.requiresNonBlockingToolsAlways -> "NON-BLOCKING TOOLS"
                    else -> "LOW LATENCY"
                }
                OptionTile(
                    title = "${model.label} [$badge]",
                    subtitle = "${model.id} • ${model.subtitle}",
                    selected = uiState.settings.modelId.equals(model.id, ignoreCase = true),
                    onClick = {
                        val nextThinking = if (caps.allowedThinkingLevels.isEmpty()) "" else uiState.settings.liveThinkingLevelId
                        onUpdateSettings("Switched model to ${model.label}") {
                            it.copy(modelId = model.id, liveThinkingLevelId = nextThinking)
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            val selectedCaps = LiveModelCapabilities.resolve(uiState.settings.modelId)
            if (selectedCaps.optimizedForEnglishOnly) {
                Text(
                    text = "Language Note: Gemini Live Duplex 1 is optimized for English and preset voices with 1 FPS live vision. Use Gemini Live 1 for 70+ languages including Hindi & Hinglish.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.AmberAccent
                )
            } else {
                Text(
                    text = "Capabilities: ${selectedCaps.supportedLanguagesSummary}",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
            }
            if (selectedCaps.allowedThinkingLevels.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Reasoning Depth (Thinking Level)",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (selectedCaps.requiresNonBlockingToolsAlways) {
                        "Extended Thinking supports LOW / MEDIUM / HIGH only and forces NON_BLOCKING tool declarations."
                    } else {
                        "Fast Default omits thinkingLevel; LOW / MEDIUM / HIGH enable NON_BLOCKING reasoning + interaction status tracking."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                val currentLevel = LiveThinkingLevel.fromWireOrNull(uiState.settings.liveThinkingLevelId)
                if (!selectedCaps.requiresNonBlockingToolsAlways) {
                    OptionTile(
                        title = "Fast Default (Omit thinkingLevel)",
                        subtitle = "Lowest Time to First Audio; supports blocking and non-blocking tools",
                        selected = currentLevel == null,
                        accent = VenomColors.CyanAccent,
                        onClick = {
                            onUpdateSettings("Thinking set to Fast Default") {
                                it.copy(liveThinkingLevelId = "")
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
                selectedCaps.allowedThinkingLevels.forEach { lvl ->
                    val isSelected = currentLevel == lvl ||
                        (currentLevel == null && selectedCaps.defaultThinkingLevel == lvl)
                    OptionTile(
                        title = lvl.label,
                        subtitle = if (lvl == LiveThinkingLevel.MINIMAL) {
                            "Lowest latency thinking; blocking tools allowed"
                        } else {
                            "Deeper reasoning (${lvl.wireValue}) with NON_BLOCKING tools"
                        },
                        selected = isSelected,
                        accent = VenomColors.VioletAccent,
                        onClick = {
                            onUpdateSettings("Thinking level set to ${lvl.label}") {
                                it.copy(liveThinkingLevelId = lvl.wireValue)
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }

        // Custom Live Model ID manual configuration card
        val isCustomActive = VenomPresets.isCustomModelId(uiState.settings.modelId)
        var customModelInput by remember(uiState.settings.modelId) {
            mutableStateOf(if (isCustomActive) uiState.settings.modelId else "")
        }
        var customModelError by remember { mutableStateOf<String?>(null) }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (isCustomActive) VenomColors.CyanAccent.copy(alpha = 0.75f) else VenomColors.VioletAccent.copy(alpha = 0.55f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Custom Live Model ID",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary
                )
                if (isCustomActive) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(VenomColors.CyanAccent.copy(alpha = 0.18f))
                            .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "CUSTOM ACTIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.CyanAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Manually enter any Gemini Live API model ID (with or without 'models/' prefix). Uses automatic WebSocket schema & compatibility retry.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = customModelInput,
                onValueChange = {
                    customModelInput = it
                    customModelError = null
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Custom Model ID") },
                placeholder = { Text("e.g. gemini-live-1 or gemini-4-live") },
                isError = customModelError != null,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary,
                    focusedLabelColor = VenomColors.CyanAccent,
                    unfocusedLabelColor = VenomColors.TextSecondary,
                    cursorColor = VenomColors.CyanAccent
                ),
                shape = RoundedCornerShape(14.dp)
            )
            customModelError?.let { err ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.CrimsonAccent
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val cleaned = VenomPresets.normalizeCustomModelId(customModelInput)
                        if (!VenomPresets.isValidCustomModelId(cleaned)) {
                            customModelError = "Enter a valid model ID (letters, numbers, '.', '-', '_' only)."
                        } else {
                            customModelError = null
                            onUpdateSettings("Applied Live model: $cleaned") {
                                it.copy(modelId = cleaned)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CyanAccent,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = "Apply Custom Model",
                        fontWeight = FontWeight.Bold
                    )
                }
                if (isCustomActive) {
                    OutlinedButton(
                        onClick = {
                            customModelInput = ""
                            customModelError = null
                            onUpdateSettings("Reset to Gemini Live 1") {
                                it.copy(modelId = LiveModelCapabilities.DEFAULT_PRODUCTION_MODEL_ID, liveThinkingLevelId = "")
                            }
                        },
                        border = BorderStroke(1.dp, VenomColors.GlassBorderSubtle),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = "Reset",
                            color = VenomColors.TextPrimary
                        )
                    }
                }
            }
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.55f)
        ) {
            Text(
                text = "Ultra-Fast Response Speed (VAD)",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Controls how quickly Gemini detects you finished speaking and starts answering.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            VenomPresets.vadPresets.forEach { preset ->
                OptionTile(
                    title = preset.label,
                    subtitle = preset.description,
                    selected = uiState.settings.vadSilenceMs == preset.silenceMs,
                    accent = VenomColors.EmeraldAccent,
                    onClick = {
                        onUpdateSettings("Response speed set to ${preset.label}") {
                            it.copy(vadSilenceMs = preset.silenceMs)
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Spacer(modifier = Modifier.height(8.dp))
            ToggleRow(
                title = "Instant Speech Pickup (High Sensitivity)",
                subtitle = "Detects the start of your voice immediately, even on short words.",
                checked = uiState.settings.highSpeechSensitivity,
                onCheckedChange = { enabled ->
                    onUpdateSettings("Speech pickup sensitivity updated.") {
                        it.copy(highSpeechSensitivity = enabled)
                    }
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
            ToggleRow(
                title = "Advanced Client VAD Override",
                subtitle = "OFF by default (recommended): preserves native telephony VAD on Gemini Live models and uses Hybrid client audioStreamEnd flush.",
                checked = uiState.settings.vadExplicitAdvancedOverride,
                onCheckedChange = { enabled ->
                    onUpdateSettings(
                        if (enabled) "Advanced client VAD override enabled." else "Native telephony VAD restored."
                    ) {
                        it.copy(vadExplicitAdvancedOverride = enabled)
                    }
                }
            )
        }
    }
}

// 3. Dedicated Voice, Accent & Loudspeaker Audio Screen
@Composable
fun VoiceAudioSectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit = {},
    onToggleWakeWordBackground: (Boolean) -> Unit = {},
    onScanVoskModel: () -> Unit = {},
    onImportVoskFolder: (android.net.Uri) -> Unit = {},
    onImportVoskZip: (android.net.Uri) -> Unit = {},
    onStartWakeWordTest: () -> Unit = {},
    onStopWakeWordTest: () -> Unit = {}
) {
    SectionScaffold(
        title = "Voice & Loudspeaker",
        subtitle = "Loudspeaker output, voice & accent studio",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.65f)
        ) {
            Text(
                text = "Audio Output & Microphone Engine",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))
            ToggleRow(
                title = "Loudspeaker Mode (Full Volume)",
                subtitle = "Plays Gemini voice loud & clear on the main speaker (or Bluetooth/headset) instead of the phone-call earpiece.",
                checked = uiState.settings.loudspeakerEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings(
                        if (enabled) "Loudspeaker mode enabled." else "Earpiece mode enabled."
                    ) { it.copy(loudspeakerEnabled = enabled) }
                }
            )
            Spacer(modifier = Modifier.height(14.dp))
            ToggleRow(
                title = "Mic Voice Boost & Hardware AGC",
                subtitle = "Boosts voice clarity so Gemini hears you instantly without needing to speak loudly.",
                checked = uiState.settings.micGainBoostEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings("Mic gain boost updated.") {
                        it.copy(micGainBoostEnabled = enabled)
                    }
                }
            )
            Spacer(modifier = Modifier.height(14.dp))
            ToggleRow(
                title = "Instant Voice Barge-In",
                subtitle = "Interrupt Venom Ai mid-sentence the instant you start speaking.",
                checked = uiState.settings.bargeInEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings("Barge-in updated.") {
                        it.copy(bargeInEnabled = enabled)
                    }
                }
            )
        }

        // Offline Wake Word ("Hey Venom" • Vosk) Card
        val ww = uiState.wakeWord
        val modelReady = ww.modelHealth == com.venomai.free.data.wakeword.VoskModelHealth.READY
        val modelColor = when (ww.modelHealth) {
            com.venomai.free.data.wakeword.VoskModelHealth.READY -> VenomColors.EmeraldAccent
            com.venomai.free.data.wakeword.VoskModelHealth.DOWNLOADING,
            com.venomai.free.data.wakeword.VoskModelHealth.EXTRACTING -> VenomColors.CyanAccent
            com.venomai.free.data.wakeword.VoskModelHealth.MISSING,
            com.venomai.free.data.wakeword.VoskModelHealth.CORRUPT -> VenomColors.CrimsonAccent
            else -> VenomColors.AmberAccent
        }
        val listenColor = when (ww.listeningStatus) {
            com.venomai.free.data.wakeword.WakeWordListeningStatus.LISTENING,
            com.venomai.free.data.wakeword.WakeWordListeningStatus.OFFLINE_COMMAND -> VenomColors.EmeraldAccent
            com.venomai.free.data.wakeword.WakeWordListeningStatus.TESTING,
            com.venomai.free.data.wakeword.WakeWordListeningStatus.PAUSED_FOR_LIVE -> VenomColors.CyanAccent
            com.venomai.free.data.wakeword.WakeWordListeningStatus.ERROR -> VenomColors.CrimsonAccent
            else -> VenomColors.TextMuted
        }
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = modelColor.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Offline Wake Word ('Hey Venom')",
                        style = MaterialTheme.typography.titleLarge,
                        color = VenomColors.TextPrimary
                    )
                    Text(
                        text = "100% offline Vosk detection • Online → Gemini Live • Offline → Device Tools",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            // Status Badges (Listening Status + Vosk Model Status)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(VenomColors.GlassFillStrong)
                        .border(1.dp, listenColor.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Column {
                        Text(
                            text = "LISTENING STATUS",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextMuted
                        )
                        Text(
                            text = ww.listeningStatus.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = listenColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(VenomColors.GlassFillStrong)
                        .border(1.dp, modelColor.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Column {
                        Text(
                            text = "OFFLINE ENGINE",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextMuted
                        )
                        Text(
                            text = ww.modelHealth.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = modelColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            val isBusy = ww.modelHealth == com.venomai.free.data.wakeword.VoskModelHealth.DOWNLOADING ||
                ww.modelHealth == com.venomai.free.data.wakeword.VoskModelHealth.EXTRACTING
            Text(
                text = ww.modelMessage,
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    modelReady -> VenomColors.TextSecondary
                    isBusy -> VenomColors.CyanAccent
                    else -> VenomColors.AmberAccent
                }
            )
            if (ww.downloadProgress != null) {
                Spacer(modifier = Modifier.height(8.dp))
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { (ww.downloadProgress.coerceIn(0, 100)) / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = VenomColors.CyanAccent,
                    trackColor = VenomColors.GlassFillStrong
                )
            }
            if (ww.lastDetectedPhrase.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Last wake: '${ww.lastDetectedPhrase}'${if (ww.lastWakeMode.isNotBlank()) " (${ww.lastWakeMode})" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.CyanAccent
                )
            }
            if (ww.lastOfflineCommandResult.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Offline action: ${ww.lastOfflineCommandResult}",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.EmeraldAccent
                )
            }
            if (ww.testStatusMessage.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = ww.testStatusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.VioletAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            ToggleRow(
                title = "Enable 'Hey Venom' Wake Word",
                subtitle = "Uses Vosk constrained grammar offline. Releases mic automatically before Gemini Live starts.",
                checked = uiState.settings.wakeWordEnabled,
                onCheckedChange = onToggleWakeWord
            )
            Spacer(modifier = Modifier.height(10.dp))
            ToggleRow(
                title = "Background Listening (Foreground Notification)",
                subtitle = "Keeps a compliant Android microphone foreground notification active so 'Hey Venom' works in background.",
                checked = uiState.settings.wakeWordBackgroundEnabled,
                onCheckedChange = onToggleWakeWordBackground
            )
            Spacer(modifier = Modifier.height(10.dp))
            ToggleRow(
                title = "Activation Beep Sound",
                subtitle = "Play a subtle confirmation chime when 'Hey Venom' wakes up.",
                checked = uiState.settings.wakeActivationSoundEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings("Activation sound updated.") { it.copy(wakeActivationSoundEnabled = enabled) }
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
            ToggleRow(
                title = "Gemini-Style Wake Popup Animation",
                subtitle = "Smooth pulse & slide animation for the floating bottom wake card.",
                checked = uiState.settings.wakePopupAnimationEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings("Popup animation updated.") { it.copy(wakePopupAnimationEnabled = enabled) }
                }
            )

            // Wake Sensitivity Slider (0.4 .. 0.7, default 0.5, recommended 0.4 - 0.6)
            Spacer(modifier = Modifier.height(12.dp))
            val sensVal = uiState.settings.wakeSensitivityLevel.coerceIn(0.4f, 0.7f)
            val sensRms = com.venomai.free.data.wakeword.WakeWordMatcher.sensitivityToRmsThreshold(sensVal)
            Text(
                text = "Wake Sensitivity: ${String.format("%.2f", sensVal)} (RMS $sensRms)",
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Default 0.50 • Recommended 0.40–0.60 • Max 0.70 (higher = more sensitive)",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextMuted
            )
            androidx.compose.material3.Slider(
                value = sensVal,
                onValueChange = { nextVal ->
                    val clamped = (Math.round(nextVal * 20f) / 20f).coerceIn(0.4f, 0.7f)
                    onUpdateSettings("Wake sensitivity set to ${String.format("%.2f", clamped)}.") {
                        it.copy(wakeSensitivityLevel = clamped)
                    }
                },
                valueRange = 0.4f..0.7f,
                steps = 5,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = VenomColors.VioletAccent,
                    activeTrackColor = VenomColors.VioletAccent,
                    inactiveTrackColor = VenomColors.GlassFillStrong
                )
            )

            // Popup Silence Timeout (5s / 8s / 15s)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Popup Silence Auto-Close Timeout",
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(5, 8, 15).forEach { secVal ->
                    val selected = uiState.settings.wakePopupSilenceTimeoutSec == secVal
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) VenomColors.CyanAccent else VenomColors.GlassFillStrong)
                            .border(
                                1.dp,
                                if (selected) VenomColors.CyanAccent else VenomColors.GlassBorder,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                onUpdateSettings("Popup silence timeout set to ${secVal}s.") {
                                    it.copy(wakePopupSilenceTimeoutSec = secVal)
                                }
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${secVal}s${if (secVal == 8) " (Default)" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) VenomColors.onAccent(VenomColors.CyanAccent) else VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Auto-refreshing System & Permission Shortcuts (Overlay, Default Assistant, Battery)
            Spacer(modifier = Modifier.height(14.dp))
            val wakeCtx = androidx.compose.ui.platform.LocalContext.current
            val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            var permRefreshTick by remember { mutableIntStateOf(0) }
            DisposableEffect(lifecycleOwner) {
                val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
                    if (ev == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        permRefreshTick++
                    }
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }
            val overlayGranted = remember(permRefreshTick) {
                com.venomai.free.data.wakeword.VenomOverlayController.canShowOverlay(wakeCtx)
            }
            val batteryIgnored = remember(permRefreshTick) {
                val pm = wakeCtx.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
                pm?.isIgnoringBatteryOptimizations(wakeCtx.packageName) == true
            }
            val micGranted = remember(permRefreshTick) {
                androidx.core.content.ContextCompat.checkSelfPermission(
                    wakeCtx,
                    android.Manifest.permission.RECORD_AUDIO
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(VenomColors.GlassFillStrong)
                    .border(
                        1.dp,
                        if (overlayGranted && batteryIgnored && micGranted) VenomColors.EmeraldAccent.copy(alpha = 0.55f) else VenomColors.AmberAccent.copy(alpha = 0.55f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (overlayGranted && batteryIgnored && micGranted) {
                            "24/7 Background Wake Ready ✓"
                        } else {
                            "24/7 Background Wake Setup (Recommended)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (overlayGranted && batteryIgnored && micGranted) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Overlay: ${if (overlayGranted) "Granted ✓" else "Off (Tap Overlay Setup)"} • Mic: ${if (micGranted) "Granted ✓" else "Denied"} • Battery: ${if (batteryIgnored) "Unrestricted ✓" else "Optimized (May Kill)"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        runCatching {
                            wakeCtx.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:${wakeCtx.packageName}")
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, if (overlayGranted) VenomColors.EmeraldAccent.copy(alpha = 0.55f) else VenomColors.AmberAccent.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        if (overlayGranted) "Overlay ✓" else "1-Tap Overlay Setup",
                        color = if (overlayGranted) VenomColors.EmeraldAccent else VenomColors.TextPrimary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            wakeCtx.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VenomColors.GlassBorder),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Default Assistant", color = VenomColors.TextPrimary, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = {
                    val openedDirect = if (!batteryIgnored) {
                        runCatching {
                            wakeCtx.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    android.net.Uri.parse("package:${wakeCtx.packageName}")
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                            true
                        }.getOrDefault(false)
                    } else {
                        false
                    }
                    if (!openedDirect) {
                        runCatching {
                            wakeCtx.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (batteryIgnored) VenomColors.GlassFillStrong else VenomColors.EmeraldAccent,
                    contentColor = if (batteryIgnored) VenomColors.EmeraldAccent else VenomColors.onAccent(VenomColors.EmeraldAccent)
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    if (batteryIgnored) "Battery Unrestricted: Enabled ✓" else "1-Tap Allow Battery Unrestricted",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "24/7 Tip: Keep 'Battery Unrestricted' & 'Overlay' ON so 'Hey Venom' auto-restarts even after closing the app. On Xiaomi/Oppo/Realme/Vivo, also lock Venom Ai in Recents or enable Autostart. Voice close commands: 'sleep', 'so jao', 'band ho jao', 'chale jao', 'band karo', 'bye'.",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextMuted
            )

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (ww.isTestingWakeWord) onStopWakeWordTest() else onStartWakeWordTest()
                    },
                    enabled = modelReady,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (ww.isTestingWakeWord) VenomColors.CrimsonAccent else VenomColors.VioletAccent,
                        contentColor = VenomColors.onAccent(if (ww.isTestingWakeWord) VenomColors.CrimsonAccent else VenomColors.VioletAccent)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = if (ww.isTestingWakeWord) "Stop Test" else "Test 'Hey Venom'",
                        fontWeight = FontWeight.Bold
                    )
                }
                if (!modelReady && !isBusy) {
                    OutlinedButton(
                        onClick = onScanVoskModel,
                        border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Download Engine (36 MB)", color = VenomColors.CyanAccent)
                    }
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Voice Profile",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))
            VenomPresets.voices.forEach { voice ->
                OptionTile(
                    title = voice.label,
                    subtitle = voice.profile,
                    selected = uiState.settings.voiceName == voice.id,
                    accent = VenomColors.VioletAccent,
                    onClick = {
                        onUpdateSettings("Voice set to ${voice.label}") {
                            it.copy(voiceName = voice.id)
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Regional Accent & Locale",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Applied on Gemini 3.8 Live and Gemini 4 Live models.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            VenomPresets.locales.forEach { locale ->
                OptionTile(
                    title = locale.label,
                    subtitle = locale.code,
                    selected = uiState.settings.languageCode == locale.code,
                    onClick = {
                        onUpdateSettings("Locale set to ${locale.label}") {
                            it.copy(languageCode = locale.code)
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

// 4. Dedicated Persona & System Instructions Screen
@Composable
fun PersonaSectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit,
    onPreviewVoice: (String) -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var activeCharacter by remember {
        mutableStateOf(com.venomai.free.audio.CinematicVoiceDirector.getSavedPersona(context))
    }
    var draft by remember(uiState.settings.systemInstruction) {
        mutableStateOf(uiState.settings.systemInstruction)
    }

    SectionScaffold(
        title = "Persona Studio",
        subtitle = "5 onboarding characters, Gemini Live voices & custom prompts",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = activeCharacter.primaryColor.copy(alpha = 0.55f)
        ) {
            Text(
                text = "Core Characters (Two-Way Onboarding Sync)",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Selecting a character syncs its Gemini Live voice and default custom instruction across Chat & Live Voice.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            com.venomai.free.audio.CinematicPersona.entries.forEach { persona ->
                val isSelected = activeCharacter == persona
                val accent = persona.primaryColor
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) accent.copy(alpha = 0.16f) else VenomColors.GlassFillStrong)
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) accent else VenomColors.GlassBorderSubtle,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable {
                            activeCharacter = persona
                            draft = persona.defaultSystemInstruction
                            com.venomai.free.audio.CinematicVoiceDirector.saveSelectedPersona(context, persona)
                            onUpdateSettings("Switched character to ${persona.displayName} (${persona.recommendedGeminiVoiceId}).") {
                                it.copy(
                                    voiceName = persona.recommendedGeminiVoiceId,
                                    systemInstruction = persona.defaultSystemInstruction
                                )
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.20f))
                            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = persona.displayName.take(2),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = persona.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = persona.recommendedGeminiVoiceId,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Text(
                            text = "${persona.tagline} • ${persona.voiceStyle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(VenomColors.GlassFill)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                            .clickable { onPreviewVoice(persona.recommendedGeminiVoiceId) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_speaker),
                            contentDescription = "Preview ${persona.displayName} voice",
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    if (isSelected) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_check),
                                contentDescription = "Active",
                                tint = Color.Black,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Quick Behavior Presets",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))
            VenomPresets.personaPresets.forEach { preset ->
                OptionTile(
                    title = preset.name,
                    subtitle = preset.summary,
                    selected = uiState.settings.systemInstruction.trim() == preset.prompt.trim(),
                    accent = VenomColors.VioletAccent,
                    onClick = {
                        draft = preset.prompt
                        onUpdateSettings("Applied ${preset.name} persona.") {
                            it.copy(systemInstruction = preset.prompt)
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "${activeCharacter.displayName} Custom Instruction",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                maxLines = 8,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        onUpdateSettings("Custom persona saved.") {
                            it.copy(systemInstruction = draft.trim().ifEmpty { activeCharacter.defaultSystemInstruction })
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CyanAccent,
                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Save Persona", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        draft = activeCharacter.defaultSystemInstruction
                        onUpdateSettings("Reset ${activeCharacter.displayName} to default instruction.") {
                            it.copy(
                                voiceName = activeCharacter.recommendedGeminiVoiceId,
                                systemInstruction = activeCharacter.defaultSystemInstruction
                            )
                        }
                    },
                    border = BorderStroke(1.dp, VenomColors.GlassBorderSubtle),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_refresh),
                        contentDescription = null,
                        tint = VenomColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset", color = VenomColors.TextPrimary)
                }
            }
        }
    }
}

// 5. Dedicated Live Audio Telemetry & Diagnostics Screen
@Composable
fun TelemetrySectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit
) {
    SectionScaffold(
        title = "Live Audio Telemetry",
        subtitle = "Real-time WebSocket, PCM & hardware status",
        onBack = onBack
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Live Signal Levels",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))
            SignalMeterRow("Microphone Input", uiState.inputAmplitude, VenomColors.EmeraldAccent)
            Spacer(modifier = Modifier.height(10.dp))
            SignalMeterRow("Speaker Output", uiState.outputAmplitude, VenomColors.VioletAccent)
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            TelemetryStatRow("Active Model", uiState.settings.modelId)
            TelemetryStatRow("Audio Output Route", if (uiState.settings.loudspeakerEnabled) "Loudspeaker (Media)" else "Earpiece (Call)")
            TelemetryStatRow("VAD Silence Window", "${uiState.settings.vadSilenceMs} ms")
            TelemetryStatRow(
                "Handshake Latency",
                if (uiState.telemetry.handshakeLatencyMs > 0) "${uiState.telemetry.handshakeLatencyMs} ms" else "Standby"
            )
            TelemetryStatRow("Capture Chunk", "${uiState.telemetry.captureChunkMs} ms (16kHz PCM)")
            TelemetryStatRow("Playback Stream", "${uiState.telemetry.outputSampleRateHz} Hz (24kHz PCM)")
            TelemetryStatRow("Packets Sent", uiState.telemetry.packetsSent.toString())
            TelemetryStatRow("Packets Received", uiState.telemetry.packetsReceived.toString())
            TelemetryStatRow("Hardware Echo Canceler", if (uiState.telemetry.aecActive) "Active" else "Standby")
            TelemetryStatRow("Hardware Noise Suppressor", if (uiState.telemetry.nsActive) "Active" else "Standby")
            TelemetryStatRow("Hardware Auto Gain (AGC)", if (uiState.telemetry.agcActive) "Active" else "Standby")
        }
    }
}

@Composable
private fun SignalMeterRow(label: String, level: Float, color: Color) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextSecondary)
            Text(text = "${(level * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = color)
        }
        Spacer(modifier = Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape)
                .background(Color(0x306B7CA8))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(level.coerceIn(0.02f, 1f))
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(color, VenomColors.CyanAccent)))
            )
        }
    }
}

@Composable
private fun TelemetryStatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextSecondary)
        Text(text = value, style = MaterialTheme.typography.titleMedium, color = VenomColors.TextPrimary)
    }
}

// 6. Dedicated Software Updates & Storage Screen
@Composable
fun UpdatesSectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onCheckUpdates: () -> Unit,
    onRequestReset: () -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit = { _, _ -> }
) {
    SectionScaffold(
        title = "Updates & Storage",
        subtitle = "GitHub Releases OTA & local data vault",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.55f)
        ) {
            Text(
                text = "${uiState.effectiveAppName()} v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.headlineSmall,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Build Code ${BuildConfig.VERSION_CODE} • Created & Developed by ${uiState.effectiveDeveloperName()}",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.CyanAccent
            )

            if (uiState.updateState is UpdateUiState.CheckError) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = uiState.updateState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.CrimsonAccent
                )
            } else if (uiState.updateState is UpdateUiState.UpToDate) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "You are running the latest published release.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.EmeraldAccent
                )
            } else if (uiState.updateState is UpdateUiState.UpdateRequired) {
                val upd = uiState.updateState
                Spacer(modifier = Modifier.height(10.dp))
                val statusTxt = when {
                    upd.isDownloading -> "Background download: ${upd.progressPercent}% (${com.venomai.free.data.update.GitHubUpdateManager.formatFileSize(upd.downloadedBytes)} / ${com.venomai.free.data.update.GitHubUpdateManager.formatFileSize(upd.totalBytes)})"
                    !upd.downloadedApkPath.isNullOrBlank() -> "v${upd.release.versionName} downloaded & ready to install."
                    !upd.errorMessage.isNullOrBlank() -> "Download error: ${upd.errorMessage}"
                    else -> "Update v${upd.release.versionName} available."
                }
                Text(
                    text = statusTxt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (!upd.errorMessage.isNullOrBlank()) VenomColors.CrimsonAccent else VenomColors.CyanAccent
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onCheckUpdates,
                enabled = uiState.updateState !is UpdateUiState.Checking,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.EmeraldAccent,
                    contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_refresh),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (uiState.updateState is UpdateUiState.Checking) "Checking GitHub..." else "Check for Updates Now",
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            ToggleRow(
                title = "Auto-Update Without Confirmation",
                subtitle = "Automatically download new updates in the background without asking",
                checked = uiState.settings.autoUpdateWithoutConfirmation,
                onCheckedChange = { enabled ->
                    onUpdateSettings(
                        if (enabled) "Auto-Update enabled" else "Auto-Update disabled"
                    ) { it.copy(autoUpdateWithoutConfirmation = enabled) }
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
            ToggleRow(
                title = "Hands-Free Auto-Install (Accessibility)",
                subtitle = "After download finishes, use Accessibility to auto-tap the verified Update button in the installer",
                checked = uiState.settings.autoInstallViaAccessibility,
                onCheckedChange = { enabled ->
                    onUpdateSettings(
                        if (enabled) "Auto-Install via Accessibility enabled" else "Auto-Install disabled"
                    ) { it.copy(autoInstallViaAccessibility = enabled) }
                }
            )
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CrimsonAccent.copy(alpha = 0.5f)
        ) {
            Text(
                text = "Local Data & Reset",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Saved transcript entries: ${uiState.transcripts.size}. Resetting erases your encrypted API key, voice preferences, and local transcripts.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onRequestReset,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, VenomColors.CrimsonAccent),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_trash),
                    contentDescription = null,
                    tint = VenomColors.CrimsonAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Erase All Local Data", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}


// 7. Dedicated Smart Memories Screen (Manual Add, Pause/Resume, Search, 5 Categories, Edit & Delete Confirmation)
@Composable
fun MemoriesSectionScreen(
    uiState: VenomUiState,
    onBack: (() -> Unit)?,
    onAddMemory: (text: String, category: String) -> MemoryAddOutcome,
    onDeleteMemory: (String) -> Unit,
    onEditMemory: (id: String, newText: String, newCategory: String) -> Unit,
    onToggleMemoryPaused: (Boolean) -> Unit,
    onToggleAutoMemory: (Boolean) -> Unit = {},
    onToggleCrossSessionRecall: (Boolean) -> Unit = {},
    accountUid: String? = null,
    isAdminUnlimited: Boolean = false,
    extraBottomPadding: androidx.compose.ui.unit.Dp = 16.dp
) {
    var activeMemoryTab by remember { mutableStateOf(0) } // 0 = Saved Facts, 1 = Session History
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<MemoryEntry?>(null) }
    var deletingEntry by remember { mutableStateOf<MemoryEntry?>(null) }

    val categories = remember { listOf("All") + MemoryCategories.all }
    val isAtMemoryLimit = uiState.memories.size >= MemoryStore.MAX_MEMORIES
    val filtered = remember(uiState.memories, searchQuery, selectedCategory) {
        uiState.memories.filter { entry ->
            val catOk = selectedCategory == "All" || entry.category.equals(selectedCategory, ignoreCase = true)
            val qOk = searchQuery.isBlank() ||
                entry.text.contains(searchQuery.trim(), ignoreCase = true) ||
                entry.category.contains(searchQuery.trim(), ignoreCase = true)
            catOk && qOk
        }.reversed()
    }

    SectionScaffold(
        title = "Smart Memories",
        subtitle = "${uiState.memories.size} / ${MemoryStore.MAX_MEMORIES} saved facts • ${if (uiState.settings.memoryPaused) "PAUSED" else "ACTIVE"}",
        onBack = onBack,
        extraBottomPadding = extraBottomPadding
    ) {
        // Sleek Smoked Obsidian Tab Switcher: Saved Facts | Session History
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(androidx.compose.ui.graphics.Color(0xEB070C17))
                .border(1.dp, androidx.compose.ui.graphics.Color(0xFF00E5FF).copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Saved Facts", "Session History").forEachIndexed { idx, label ->
                val selected = activeMemoryTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) androidx.compose.ui.graphics.Color(0xFF00E5FF).copy(alpha = 0.22f)
                            else androidx.compose.ui.graphics.Color.Transparent
                        )
                        .clickable { activeMemoryTab = idx }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) androidx.compose.ui.graphics.Color(0xFF00E5FF) else androidx.compose.ui.graphics.Color(0xFF9FB2CC)
                    )
                }
            }
        }

        if (activeMemoryTab == 1) {
            com.venomai.free.ui.components.SessionMemoryViewerSection(
                accountUid = accountUid,
                planTier = uiState.currentEntitlements().effectivePlan,
                isAdminUnlimited = isAdminUnlimited
            )
            return@SectionScaffold
        }

        // Primary Add Memory Action Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (isAtMemoryLimit) VenomColors.AmberAccent else VenomColors.VioletAccent
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAtMemoryLimit) "Memory Limit Reached" else "Personal Knowledge Vault",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isAtMemoryLimit) {
                            "200 / 200 facts saved. Delete a memory before adding a new one."
                        } else {
                            "Save permanent facts manually for Text Chat & Gemini Live."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isAtMemoryLimit) VenomColors.AmberAccent else VenomColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Button(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isAtMemoryLimit) VenomColors.AmberAccent else VenomColors.VioletAccent,
                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                    )
                ) {
                    Text(
                        text = "+ Add Memory",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Memory, Smart Auto-Memory & Cross-Session Recall Controls (100% Local On-Device)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (uiState.settings.memoryPaused) VenomColors.AmberAccent else VenomColors.EmeraldAccent
        ) {
            ToggleRow(
                title = if (uiState.settings.memoryPaused) "Memory Recording Paused" else "Memory Recording Active",
                subtitle = if (uiState.settings.memoryPaused) {
                    "New facts will not be saved until you resume."
                } else {
                    "All memories & session history stay 100% private locally on your device (max ${MemoryStore.MAX_MEMORIES})."
                },
                checked = !uiState.settings.memoryPaused,
                onCheckedChange = { active -> onToggleMemoryPaused(!active) }
            )
            Spacer(modifier = Modifier.height(10.dp))
            ToggleRow(
                title = "Smart Auto-Memory",
                subtitle = "Automatically extracts and saves your preferences, habits, goals, and key facts locally.",
                checked = uiState.settings.autoMemoryEnabled && !uiState.settings.memoryPaused,
                onCheckedChange = { enabled -> onToggleAutoMemory(enabled) }
            )
            Spacer(modifier = Modifier.height(10.dp))
            ToggleRow(
                title = "Cross-Session Recall",
                subtitle = "Remembers and references context from past Text Chat and Live Voice sessions.",
                checked = uiState.settings.crossSessionRecallEnabled,
                onCheckedChange = { enabled -> onToggleCrossSessionRecall(enabled) }
            )
        }

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Search memories by keyword or category...") },
            shape = RoundedCornerShape(22.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = VenomColors.CyanAccent,
                unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                focusedTextColor = VenomColors.TextPrimary,
                unfocusedTextColor = VenomColors.TextPrimary
            )
        )

        // Category Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { cat ->
                val active = selectedCategory == cat
                val count = if (cat == "All") uiState.memories.size else uiState.memories.count {
                    it.category.equals(cat, ignoreCase = true)
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) VenomColors.VioletAccent else VenomColors.GlassFillStrong)
                        .border(
                            1.dp,
                            if (active) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle,
                            CircleShape
                        )
                        .clickable { selectedCategory = cat }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "$cat ($count)",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextPrimary,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (uiState.memories.isEmpty()) "No Memories Saved Yet" else "No Matching Memories",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (uiState.memories.isEmpty()) {
                        "Tap '+ Add Memory' above or tell Venom Ai to remember a fact (e.g. 'Remember I work as an Android developer')."
                    } else {
                        "Try clearing your search or choosing another category."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
                if (uiState.memories.isEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { showAddDialog = true },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.VioletAccent,
                            contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                        )
                    ) {
                        Text("+ Add Memory", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            filtered.forEach { entry ->
                val dateLabel = remember(entry.effectiveUpdatedAt) {
                    java.text.SimpleDateFormat("d MMM yyyy, h:mm a", java.util.Locale.ENGLISH)
                        .format(java.util.Date(entry.effectiveUpdatedAt))
                }
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = entry.category.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.VioletAccent,
                                fontWeight = FontWeight.Bold
                            )
                            if (entry.isManual) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                                        .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.45f), CircleShape)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "MANUAL",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VenomColors.CyanAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextMuted
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = entry.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = VenomColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { editingEntry = entry },
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Edit", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { deletingEntry = entry },
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Delete", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        val defaultCategory = remember(selectedCategory) {
            if (selectedCategory != "All") selectedCategory else MemoryCategories.PERSONAL
        }
        var newText by remember { mutableStateOf("") }
        var newCat by remember { mutableStateOf(defaultCategory) }
        var attemptedSave by remember { mutableStateOf(false) }

        val cleanedText = newText.trim()
        val isDuplicate = remember(cleanedText, uiState.memories) {
            cleanedText.isNotEmpty() && uiState.memories.any {
                MemoryStore.normalizeForDedup(it.text) == MemoryStore.normalizeForDedup(cleanedText)
            }
        }
        val blockedByLimit = isAtMemoryLimit && !isDuplicate

        androidx.compose.ui.window.Dialog(onDismissRequest = { showAddDialog = false }) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = if (blockedByLimit) VenomColors.AmberAccent else VenomColors.VioletAccent
            ) {
                Text(
                    text = "Add Memory",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Saved permanently until you delete it (${uiState.memories.size} / ${MemoryStore.MAX_MEMORIES}).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = newText,
                    onValueChange = {
                        newText = it
                        attemptedSave = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 5,
                    isError = attemptedSave && cleanedText.isEmpty(),
                    label = { Text("Memory Content") },
                    placeholder = { Text("e.g. My project deadline is Friday, or I prefer black coffee.") },
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.VioletAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                if (attemptedSave && cleanedText.isEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Memory content cannot be empty.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent
                    )
                } else if (blockedByLimit) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "200 / 200 limit reached. Delete an existing memory first to add a new one.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.AmberAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                } else if (isDuplicate) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Matching memory already exists — saving will update its category instead of creating a duplicate.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CyanAccent
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelLarge,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MemoryCategories.all.forEach { cat ->
                        val active = newCat.equals(cat, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) VenomColors.VioletAccent else VenomColors.GlassFillStrong)
                                .border(
                                    1.dp,
                                    if (active) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle,
                                    CircleShape
                                )
                                .clickable { newCat = cat }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = cat,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextPrimary,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showAddDialog = false },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Cancel", color = VenomColors.TextSecondary)
                    }
                    Button(
                        onClick = {
                            if (cleanedText.isEmpty()) {
                                attemptedSave = true
                                return@Button
                            }
                            val outcome = onAddMemory(cleanedText, newCat)
                            if (!outcome.limitReached && outcome.entry != null) {
                                showAddDialog = false
                            }
                        },
                        enabled = cleanedText.isNotEmpty() && !blockedByLimit,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.VioletAccent,
                            contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    editingEntry?.let { entry ->
        var editText by remember(entry.id) { mutableStateOf(entry.text) }
        var editCat by remember(entry.id) { mutableStateOf(entry.category) }
        val cleanedEdit = editText.trim()
        val isDuplicateOther = remember(cleanedEdit, uiState.memories, entry.id) {
            cleanedEdit.isNotEmpty() && uiState.memories.any {
                it.id != entry.id &&
                    MemoryStore.normalizeForDedup(it.text) == MemoryStore.normalizeForDedup(cleanedEdit)
            }
        }
        androidx.compose.ui.window.Dialog(onDismissRequest = { editingEntry = null }) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Edit Memory",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    isError = cleanedEdit.isEmpty() || isDuplicateOther,
                    shape = RoundedCornerShape(16.dp)
                )
                if (cleanedEdit.isEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Memory content cannot be empty.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent
                    )
                } else if (isDuplicateOther) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Another saved memory already has the same content.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.AmberAccent
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MemoryCategories.all.forEach { cat ->
                        val active = editCat.equals(cat, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) VenomColors.VioletAccent else VenomColors.GlassFillStrong)
                                .clickable { editCat = cat }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = cat,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextPrimary
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { editingEntry = null },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Cancel", color = VenomColors.TextSecondary)
                    }
                    Button(
                        onClick = {
                            onEditMemory(entry.id, cleanedEdit, editCat)
                            editingEntry = null
                        },
                        enabled = cleanedEdit.isNotEmpty() && !isDuplicateOther,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.VioletAccent,
                            contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    deletingEntry?.let { entry ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { deletingEntry = null }) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.CrimsonAccent
            ) {
                Text(
                    text = "Delete Memory?",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "This will permanently delete the saved memory and remove it from Venom AI's future conversations:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.GlassFillStrong)
                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = entry.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { deletingEntry = null },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Cancel", color = VenomColors.TextSecondary)
                    }
                    Button(
                        onClick = {
                            onDeleteMemory(entry.id)
                            deletingEntry = null
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.CrimsonAccent,
                            contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Delete", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// 8. Dedicated App Logs Screen (Sanitized — API keys never printed)
@Composable
fun LogsSectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onClearLogs: () -> Unit
) {
    SectionScaffold(
        title = "System Logs",
        subtitle = "Live connection & tool diagnostics (API keys redacted)",
        onBack = onBack
    ) {
        if (uiState.logs.isNotEmpty()) {
            OutlinedButton(
                onClick = onClearLogs,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, VenomColors.GlassBorderSubtle),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_trash),
                    contentDescription = null,
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Clear Logs", color = VenomColors.TextPrimary)
            }
        }

        if (uiState.logs.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "No Logs Recorded",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextSecondary
                )
            }
        } else {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                uiState.logs.reversed().forEach { log ->
                    val time = remember(log.timestampMs) {
                        java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ENGLISH)
                            .format(java.util.Date(log.timestampMs))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "[$time ${log.tag}]",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (log.isError) VenomColors.CrimsonAccent else VenomColors.CyanAccent
                        )
                        Text(
                            text = log.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (log.isError) VenomColors.CrimsonAccent else VenomColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}


// 9. Dedicated Voice Personality Section Screen
@Composable
fun VoicePersonalitySectionScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onUpdateSettings: (String, (VenomSettings) -> VenomSettings) -> Unit
) {
    SectionScaffold(
        title = "Voice Personality",
        subtitle = "Choose how naturally your assistant speaks and responds",
        onBack = onBack
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Select Speaking Style",
                style = MaterialTheme.typography.titleLarge,
                color = VenomColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Automatically adapts to English or Hinglish, keeps natural pauses, and avoids repetitive greetings or overacting.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(14.dp))
            VenomPresets.voicePersonalities.forEach { personality ->
                val selected = uiState.settings.voicePersonality.equals(personality.id, ignoreCase = true)
                OptionTile(
                    title = personality.label,
                    subtitle = personality.summary,
                    selected = selected,
                    accent = VenomColors.VioletAccent,
                    onClick = {
                        onUpdateSettings("Personality set to ${personality.label}.") {
                            it.copy(voicePersonality = personality.id)
                        }
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}
// 11. Dedicated About & Permanent Developer Profile Screen (Read-Only)
@Composable
fun AboutSectionScreen(
    onBack: () -> Unit,
    appName: String = DeveloperIdentity.APP_NAME,
    developerName: String = DeveloperIdentity.DEVELOPER_NAME
) {
    SectionScaffold(
        title = "About $appName",
        subtitle = "Application identity & creator profile",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.55f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.venom_official_logo),
                    contentDescription = appName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(62.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = appName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextSecondary
                    )
                }
            }
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.55f)
        ) {
            Text(
                text = "DEVELOPER PROFILE",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.EmeraldAccent,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            AboutInfoRow(label = "App", value = appName)
            Spacer(modifier = Modifier.height(8.dp))
            AboutInfoRow(label = "Created & Developed by", value = developerName)
            Spacer(modifier = Modifier.height(8.dp))
            AboutInfoRow(label = "Role", value = DeveloperIdentity.DEVELOPER_ROLE)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "$appName is an advanced personal AI voice & device assistant designed and engineered by $developerName. Real-time voice intelligence is powered by Google's Gemini Live API.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        }
    }
}

@Composable
private fun AboutInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = VenomColors.TextSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}
