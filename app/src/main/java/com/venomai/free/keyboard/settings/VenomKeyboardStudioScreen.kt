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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.venomai.free.R
import com.venomai.free.keyboard.KeyboardGlowTheme
import com.venomai.free.keyboard.KeyboardHeightPreset
import com.venomai.free.keyboard.KeyboardSpeedPreset
import com.venomai.free.keyboard.KeyboardTranslatorLanguage
import com.venomai.free.keyboard.VenomKeyboardBridge
import com.venomai.free.keyboard.VenomKeyboardRepository
import kotlinx.coroutines.delay
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors

@Composable
fun VenomKeyboardStudioScreen(
    isPaidPlan: Boolean,
    onUpgradeClick: () -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { VenomKeyboardRepository.init(context) }

    val settings by VenomKeyboardRepository.settingsFlow.collectAsState()
    val isServiceBound by VenomKeyboardBridge.isServiceBound.collectAsState()
    var enabledInSystem by remember { mutableStateOf(VenomKeyboardBridge.isKeyboardEnabledInSystem(context)) }
    var selectedAsDefault by remember { mutableStateOf(VenomKeyboardBridge.isKeyboardSelectedAsDefault(context)) }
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
        subtitle = "100% real Gboard-style keyboard with live neon AI typing",
        onBack = onBack
    ) {
        // Paid Plan Lock Banner (PRO / MAX / Owner Admin Only)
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
                    text = "Venom Keyboard AI live typing, Backspace correction, and Universal Translator are available exclusively on PRO & MAX plans.",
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

        // 1. Master Toggle & 1-Tap Setup Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (selectedAsDefault && settings.liveTypingEnabled && isPaidPlan) {
                VenomColors.EmeraldAccent.copy(alpha = 0.65f)
            } else {
                VenomColors.CyanAccent.copy(alpha = 0.45f)
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Live AI Typing",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (settings.liveTypingEnabled) {
                            "Venom can live-type only via built-in Venom Keyboard"
                        } else {
                            "OFF — Venom will honestly refuse live typing"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = settings.liveTypingEnabled && isPaidPlan,
                    enabled = isPaidPlan,
                    onCheckedChange = { on ->
                        VenomKeyboardRepository.update(context) { it.copy(liveTypingEnabled = on) }
                        onShowMessage(if (on) "Venom Live AI Typing enabled!" else "Venom Live AI Typing turned OFF.")
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.EmeraldAccent
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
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
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (!enabledInSystem) {
                            onShowMessage("Pehle '1. Enable' mein Venom Keyboard ko ON karo.")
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
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 2. Speed, Glow Theme & Layout Controls
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.5f)
        ) {
            Text(
                text = "Typing Speed & Style",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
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
                            .clickable {
                                VenomKeyboardRepository.update(context) { it.copy(speedPreset = preset) }
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = preset.label,
                                fontSize = 11.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) VenomColors.CyanAccent else VenomColors.TextSecondary,
                                maxLines = 1
                            )
                            Text(
                                text = preset.wpmHint,
                                fontSize = 9.sp,
                                color = VenomColors.TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text("Key Glow Color", style = MaterialTheme.typography.labelMedium, color = VenomColors.TextSecondary)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KeyboardGlowTheme.entries.forEach { theme ->
                    val sel = settings.glowTheme == theme
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) theme.primary.copy(alpha = 0.2f) else VenomColors.GlassFill)
                            .border(1.dp, if (sel) theme.primary else VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                            .clickable {
                                VenomKeyboardRepository.update(context) { it.copy(glowTheme = theme) }
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(theme.primary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = theme.label,
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) theme.primary else VenomColors.TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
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
                            .clickable {
                                VenomKeyboardRepository.update(context) { it.copy(heightPreset = hp) }
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = hp.label,
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) VenomColors.CyanAccent else VenomColors.TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            StudioToggleRow("Show Number Row (1–0)", settings.showNumberRow) { on ->
                VenomKeyboardRepository.update(context) { it.copy(showNumberRow = on) }
            }
            StudioToggleRow("Haptic Key Vibration", settings.hapticsEnabled) { on ->
                VenomKeyboardRepository.update(context) { it.copy(hapticsEnabled = on) }
            }
            StudioToggleRow("Soft Key Click Sound", settings.keySoundEnabled) { on ->
                VenomKeyboardRepository.update(context) { it.copy(keySoundEnabled = on) }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Universal Live Translator Target Language",
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                VenomKeyboardRepository.update(context) {
                                    it.copy(translatorTargetLanguage = lang)
                                }
                                onShowMessage("Translator target set to ${lang.displayName}")
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = lang.displayName,
                            fontSize = 11.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            color = if (sel) VenomColors.CyanAccent else VenomColors.TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 3. Built-in Live Test Box
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.45f)
        ) {
            Text(
                text = "Live Neon Typing Test",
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
                    val sample = "Venom AI live typing works fast and real across your Android screen!"
                    val res = VenomKeyboardBridge.enqueueLiveType(
                        text = sample,
                        isPaidPlan = isPaidPlan,
                        speedPreset = settings.speedPreset
                    )
                    if (res != com.venomai.free.keyboard.LiveTypeGateResult.ALLOWED) {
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
                Text("Test Live Neon Typing", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }

        // 4. Privacy Lock Info Pill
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
                Text(
                    text = "Password / OTP Privacy Lock: Always ON",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.EmeraldAccent,
                    fontWeight = FontWeight.Bold
                )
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
