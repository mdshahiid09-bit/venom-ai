package com.venomai.free.keyboard.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.venomai.free.R
import com.venomai.free.keyboard.KeyboardAiProvider
import com.venomai.free.keyboard.KeyboardConnectionTestResult
import com.venomai.free.keyboard.KeyboardGlowTheme
import com.venomai.free.keyboard.KeyboardHeightPreset
import com.venomai.free.keyboard.KeyboardSpeedPreset
import com.venomai.free.keyboard.KeyboardTranslatorLanguage
import com.venomai.free.keyboard.LiveTypeGateResult
import com.venomai.free.keyboard.VenomKeyboardAiEngine
import com.venomai.free.keyboard.VenomKeyboardBridge
import com.venomai.free.keyboard.VenomKeyboardRepository
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun VenomKeyboardStudioScreen(
    isPaidPlan: Boolean,
    onUpgradeClick: () -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { VenomKeyboardRepository.init(context) }

    val settings by VenomKeyboardRepository.settingsFlow.collectAsState()
    val isServiceBound by VenomKeyboardBridge.isServiceBound.collectAsState()
    var enabledInSystem by remember { mutableStateOf(VenomKeyboardBridge.isKeyboardEnabledInSystem(context)) }
    var selectedAsDefault by remember { mutableStateOf(VenomKeyboardBridge.isKeyboardSelectedAsDefault(context)) }

    // BYOK provider UI state
    val provider = settings.selectedProvider
    var apiKeyDraft by remember(provider) {
        mutableStateOf(VenomKeyboardRepository.getCustomApiKey(context, provider))
    }
    var revealKey by remember { mutableStateOf(false) }
    var modelSearch by remember { mutableStateOf("") }
    var fetchingModels by remember { mutableStateOf(false) }
    var testingConn by remember { mutableStateOf(false) }
    var connStatus by remember(provider) { mutableStateOf<KeyboardConnectionTestResult?>(null) }
    var fetchError by remember(provider) { mutableStateOf<String?>(null) }
    val usingAppGeminiKey = provider == KeyboardAiProvider.GEMINI &&
        apiKeyDraft.isBlank() &&
        VenomKeyboardRepository.isUsingAppGeminiKey(context)

    var testInput by remember { mutableStateOf("") }

    // Live 500ms polling + isServiceBound so "2. Select" flips immediately to green "Active ✓"
    LaunchedEffect(isServiceBound) {
        while (true) {
            enabledInSystem = VenomKeyboardBridge.isKeyboardEnabledInSystem(context)
            selectedAsDefault = isServiceBound || VenomKeyboardBridge.isKeyboardSelectedAsDefault(context)
            delay(500L)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                enabledInSystem = VenomKeyboardBridge.isKeyboardEnabledInSystem(context)
                selectedAsDefault = VenomKeyboardBridge.isKeyboardSelectedAsDefault(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SectionScaffold(
        title = "Venom Keyboard Studio",
        subtitle = "Gboard Dark IME • Multi-Provider BYOK AI & Live Translator",
        onBack = onBack
    ) {
        // Paid Plan Gate Banner
        if (!isPaidPlan) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VENOM_GOLD_LIGHT.copy(alpha = 0.78f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Paid Plan Required",
                        style = MaterialTheme.typography.titleMedium,
                        color = VENOM_GOLD_LIGHT,
                        fontWeight = FontWeight.Bold
                    )
                    VenomLabPremiumBadge("PRO / MAX")
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Live AI typing, Backspace correction, and Universal Translator require PRO or MAX.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onUpgradeClick,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = VENOM_GOLD_DEEP),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Upgrade to PRO / MAX", color = Color(0xFF1A1300), fontWeight = FontWeight.Bold)
                }
            }
        }

        // 1. Setup Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (selectedAsDefault) {
                VenomColors.EmeraldAccent.copy(alpha = 0.65f)
            } else {
                VenomColors.CyanAccent.copy(alpha = 0.45f)
            }
        ) {
            Text(
                text = "1. Setup & Activation",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { VenomKeyboardBridge.openSystemInputMethodSettings(context) },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(
                        1.dp,
                        if (enabledInSystem) VenomColors.EmeraldAccent else VenomColors.CyanAccent
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (enabledInSystem) "Enabled ✓" else "1. Enable",
                        color = if (enabledInSystem) VenomColors.EmeraldAccent else VenomColors.CyanAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (!enabledInSystem) {
                            onShowMessage("Turn ON Venom Keyboard in '1. Enable' first.")
                            VenomKeyboardBridge.openSystemInputMethodSettings(context)
                        } else {
                            VenomKeyboardBridge.showKeyboardPicker(context)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(
                        1.dp,
                        if (selectedAsDefault) VenomColors.EmeraldAccent else VenomColors.CyanAccent
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (selectedAsDefault) "Active ✓" else "2. Select",
                        color = if (selectedAsDefault) VenomColors.EmeraldAccent else VenomColors.CyanAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        // 2. AI Provider & Model (BYOK) Card — ZERO hardcoded models
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.5f)
        ) {
            Text(
                text = "2. AI Provider & Live Model (BYOK)",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Encrypted keys only • Live models fetched directly from provider API",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))

            // Segmented Provider Selector: Gemini | Groq | OpenRouter
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                KeyboardAiProvider.entries.forEach { p ->
                    val sel = provider == p
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) VenomColors.CyanAccent.copy(alpha = 0.22f) else VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (sel) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                VenomKeyboardRepository.selectProvider(context, p)
                                modelSearch = ""
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = p.displayName,
                            fontSize = 11.5.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) VenomColors.CyanAccent else VenomColors.TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = apiKeyDraft,
                onValueChange = {
                    apiKeyDraft = it
                    VenomKeyboardRepository.setCustomApiKey(context, provider, it)
                    connStatus = null
                    fetchError = null
                },
                label = { Text("${provider.displayName} API Key (Encrypted)") },
                placeholder = { Text(provider.baseHint, fontSize = 12.sp) },
                singleLine = true,
                visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    Text(
                        text = if (revealKey) "Hide" else "Show",
                        color = VenomColors.CyanAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { revealKey = !revealKey }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
            if (usingAppGeminiKey) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Using app Gemini key automatically (leave blank or paste custom key).",
                    fontSize = 11.sp,
                    color = VenomColors.EmeraldAccent
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val effectiveKey = VenomKeyboardRepository.resolveEffectiveApiKey(context, provider)
                        if (effectiveKey.isBlank()) {
                            fetchError = "Enter ${provider.displayName} API key first."
                            return@OutlinedButton
                        }
                        fetchingModels = true
                        fetchError = null
                        scope.launch {
                            val res = VenomKeyboardAiEngine.fetchLiveModels(provider, effectiveKey)
                            fetchingModels = false
                            if (res.isSuccess) {
                                VenomKeyboardRepository.saveFetchedModels(context, provider, res.models)
                                onShowMessage("Fetched ${res.models.size} live ${provider.displayName} models!")
                            } else {
                                fetchError = res.errorMessage ?: "Failed to fetch live models."
                            }
                        }
                    },
                    enabled = !fetchingModels,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VenomColors.CyanAccent),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (fetchingModels) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = VenomColors.CyanAccent)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = if (fetchingModels) "Fetching..." else "Fetch Live Models",
                        color = VenomColors.CyanAccent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = {
                        val effectiveKey = VenomKeyboardRepository.resolveEffectiveApiKey(context, provider)
                        if (effectiveKey.isBlank()) {
                            connStatus = KeyboardConnectionTestResult(
                                ok = false,
                                httpCode = 0,
                                latencyMs = 0L,
                                modelUsed = "",
                                message = "Enter ${provider.displayName} API key first."
                            )
                            return@Button
                        }
                        testingConn = true
                        connStatus = null
                        scope.launch {
                            val res = VenomKeyboardAiEngine.testConnection(
                                provider = provider,
                                apiKey = effectiveKey,
                                modelId = settings.selectedModelId
                            )
                            testingConn = false
                            connStatus = res
                            if (res.ok && res.modelUsed.isNotBlank() && settings.selectedModelId.isBlank()) {
                                VenomKeyboardRepository.selectModel(context, provider, res.modelUsed)
                            }
                        }
                    },
                    enabled = !testingConn,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (testingConn) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.Black)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = if (testingConn) "Testing..." else "Test Connection",
                        color = Color.Black,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            fetchError?.let { err ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = err, color = Color(0xFFFF6B6B), fontSize = 11.sp)
            }
            connStatus?.let { status ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = status.message,
                    color = if (status.ok) VenomColors.EmeraldAccent else Color(0xFFFF6B6B),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Live Model Selection Chips
            if (settings.availableModels.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                if (settings.availableModels.size > 8) {
                    OutlinedTextField(
                        value = modelSearch,
                        onValueChange = { modelSearch = it },
                        placeholder = { Text("Filter ${settings.availableModels.size} live models...", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
                val filteredModels = remember(settings.availableModels, modelSearch) {
                    val q = modelSearch.trim().lowercase()
                    if (q.isEmpty()) settings.availableModels.take(30)
                    else settings.availableModels.filter { it.lowercase().contains(q) }.take(30)
                }
                Text(
                    text = "Active Model: ${settings.selectedModelId.ifBlank { "Tap a model below" }}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = VenomColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filteredModels.forEach { m ->
                        val sel = settings.selectedModelId == m
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) VenomColors.EmeraldAccent.copy(alpha = 0.22f) else VenomColors.GlassFill)
                                .border(
                                    1.dp,
                                    if (sel) VenomColors.EmeraldAccent else VenomColors.GlassBorderSubtle,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { VenomKeyboardRepository.selectModel(context, provider, m) }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = m,
                                fontSize = 11.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) VenomColors.EmeraldAccent else VenomColors.TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 3. Live AI Typing Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.5f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "3. Live AI Typing",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (settings.liveTypingEnabled) "Active via built-in Venom Keyboard" else "OFF — refuses live typing honestly",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = settings.liveTypingEnabled && isPaidPlan,
                    enabled = isPaidPlan,
                    onCheckedChange = { on ->
                        VenomKeyboardRepository.update(context) { it.copy(liveTypingEnabled = on) }
                        onShowMessage(if (on) "Live AI Typing ON" else "Live AI Typing OFF")
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.EmeraldAccent
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Typing Speed", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                KeyboardSpeedPreset.entries.forEach { preset ->
                    val sel = settings.speedPreset == preset
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) VenomColors.CyanAccent.copy(alpha = 0.22f) else VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (sel) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { VenomKeyboardRepository.update(context) { it.copy(speedPreset = preset) } }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(preset.label, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) VenomColors.CyanAccent else VenomColors.TextSecondary, maxLines = 1)
                            Text(preset.wpmHint, fontSize = 9.sp, color = VenomColors.TextSecondary, maxLines = 1)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text("Translator Target Language", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                KeyboardTranslatorLanguage.entries.forEach { lang ->
                    val sel = settings.translatorTargetLanguage == lang
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) VenomColors.CyanAccent.copy(alpha = 0.22f) else VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (sel) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                VenomKeyboardRepository.update(context) { it.copy(translatorTargetLanguage = lang) }
                                onShowMessage("Translator target: ${lang.displayName}")
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(lang.displayName, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) VenomColors.CyanAccent else VenomColors.TextSecondary, maxLines = 1)
                    }
                }
            }
        }

        // 4. Appearance & Typing Feel Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.GlassBorderSubtle
        ) {
            Text(
                text = "4. Appearance & Typing Feel",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text("Glow Theme", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KeyboardGlowTheme.entries.forEach { theme ->
                    val sel = settings.glowTheme == theme
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) theme.primary.copy(alpha = 0.2f) else VenomColors.GlassFill)
                            .border(1.dp, if (sel) theme.primary else VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                            .clickable { VenomKeyboardRepository.update(context) { it.copy(glowTheme = theme) } }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(theme.primary))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(theme.label, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) theme.primary else VenomColors.TextSecondary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text("Keyboard Height", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyboardHeightPreset.entries.forEach { hp ->
                    val sel = settings.heightPreset == hp
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) VenomColors.CyanAccent.copy(alpha = 0.22f) else VenomColors.GlassFill)
                            .border(1.dp, if (sel) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                            .clickable { VenomKeyboardRepository.update(context) { it.copy(heightPreset = hp) } }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(hp.label, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) VenomColors.CyanAccent else VenomColors.TextSecondary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            StudioToggleRow("Show Number Row (1–0)", settings.showNumberRow) { on ->
                VenomKeyboardRepository.update(context) { it.copy(showNumberRow = on) }
            }
            StudioToggleRow("Haptic Key Vibration", settings.hapticsEnabled) { on ->
                VenomKeyboardRepository.update(context) { it.copy(hapticsEnabled = on) }
            }
            if (settings.hapticsEnabled) {
                Text(
                    text = "Haptic Strength: ${settings.hapticStrengthMs}ms",
                    fontSize = 11.sp,
                    color = VenomColors.TextSecondary
                )
                Slider(
                    value = settings.hapticStrengthMs.toFloat(),
                    onValueChange = { v ->
                        VenomKeyboardRepository.update(context) { it.copy(hapticStrengthMs = v.toInt()) }
                    },
                    valueRange = 6f..35f,
                    colors = SliderDefaults.colors(thumbColor = VenomColors.CyanAccent, activeTrackColor = VenomColors.CyanAccent)
                )
            }
            StudioToggleRow("Soft Key Click Sound", settings.keySoundEnabled) { on ->
                VenomKeyboardRepository.update(context) { it.copy(keySoundEnabled = on) }
            }
            Text(
                text = "Long-Press Delay: ${settings.longPressDelayMs}ms",
                fontSize = 11.sp,
                color = VenomColors.TextSecondary
            )
            Slider(
                value = settings.longPressDelayMs.toFloat(),
                onValueChange = { v ->
                    VenomKeyboardRepository.update(context) { it.copy(longPressDelayMs = v.toInt()) }
                },
                valueRange = 220f..600f,
                colors = SliderDefaults.colors(thumbColor = VenomColors.CyanAccent, activeTrackColor = VenomColors.CyanAccent)
            )
        }

        // 5. Privacy & Safety Pill
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.55f)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_shield),
                    contentDescription = null,
                    tint = VenomColors.EmeraldAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Password / OTP Privacy Lock: Always ON",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.EmeraldAccent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Manual Send: Always ON by default (AI never auto-sends messages)",
                        fontSize = 11.sp,
                        color = VenomColors.TextSecondary
                    )
                }
            }
        }

        // 6. Live Test Box
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.45f)
        ) {
            Text(
                text = "6. Live Test Box",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = testInput,
                onValueChange = { testInput = it },
                placeholder = { Text("Tap here to open Venom Keyboard...") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = {
                    val effectiveKey = VenomKeyboardRepository.resolveEffectiveApiKey(context, provider)
                    if (effectiveKey.isBlank()) {
                        onShowMessage("Configure your ${provider.displayName} API key (Card 2) to use AI features.")
                    }
                    val sample = "Venom AI live typing works real across WhatsApp, Notes & any app!"
                    val res = VenomKeyboardBridge.enqueueLiveType(
                        text = sample,
                        isPaidPlan = isPaidPlan,
                        speedPreset = settings.speedPreset
                    )
                    if (res != LiveTypeGateResult.ALLOWED) {
                        onShowMessage(VenomKeyboardBridge.refusalMessage(res))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_spark),
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Test Live Typing", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StudioToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary)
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
