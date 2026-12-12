package com.venomai.free.applock

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScreenScaffold
import com.venomai.free.ui.theme.VenomColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppLockPrivacyScreen(
    config: AppLockConfig,
    hasVoiceGuardianEnrolled: Boolean,
    onBack: () -> Unit,
    onSetRealPin: (String) -> Boolean,
    onSetDecoyPin: (String) -> Boolean,
    onClearDecoyPin: () -> Unit,
    onSaveConfig: (AppLockConfig) -> Unit,
    onTestLockNow: () -> Unit
) {
    var realPinInput by remember { mutableStateOf("") }
    var decoyPinInput by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    SectionScreenScaffold(
        title = "AppLock & Privacy",
        subtitle = "PIN, Fingerprint, Face, Voice Unlock & Screenshot Shield",
        onBack = onBack
    ) {
        // Master Lock Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (config.enabled) VenomColors.EmeraldAccent else VenomColors.CyanAccent
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AppLock Protection",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = if (config.hasRealPin) "PIN active (SHA-256 encrypted)" else "Pehle 4-6 digit PIN set karein",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = config.enabled,
                        onCheckedChange = { wantOn ->
                            if (wantOn && !config.hasRealPin) {
                                isError = true
                                feedback = "Pehle neeche apna 4-6 digit PIN set karein."
                            } else {
                                onSaveConfig(config.copy(enabled = wantOn))
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VenomColors.EmeraldAccent
                        )
                    )
                }

                // Set / Change Real PIN
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = realPinInput,
                        onValueChange = { realPinInput = it.filter { c -> c.isDigit() }.take(6) },
                        label = { Text(if (config.hasRealPin) "Change PIN (4-6 digits)" else "Set PIN (4-6 digits)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VenomColors.CyanAccent,
                            unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                            focusedTextColor = VenomColors.TextPrimary,
                            unfocusedTextColor = VenomColors.TextPrimary
                        )
                    )
                    Button(
                        onClick = {
                            if (onSetRealPin(realPinInput)) {
                                realPinInput = ""
                                isError = false
                                feedback = "Real PIN saved & AppLock enabled!"
                            } else {
                                isError = true
                                feedback = "4 se 6 digits ka valid numeric PIN daalein."
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.CyanAccent,
                            contentColor = Color.Black
                        )
                    ) {
                        Text("Set", fontWeight = FontWeight.Bold)
                    }
                }

                // Fake Decoy PIN
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = decoyPinInput,
                        onValueChange = { decoyPinInput = it.filter { c -> c.isDigit() }.take(6) },
                        label = { Text(if (config.hasDecoyPin) "Update Fake Decoy PIN" else "Optional Fake Decoy PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VenomColors.AmberAccent,
                            unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                            focusedTextColor = VenomColors.TextPrimary,
                            unfocusedTextColor = VenomColors.TextPrimary
                        )
                    )
                    OutlinedButton(
                        onClick = {
                            if (onSetDecoyPin(decoyPinInput)) {
                                decoyPinInput = ""
                                isError = false
                                feedback = "Fake Decoy PIN saved — isse daalne par blank safe screen khulegi."
                            } else {
                                isError = true
                                feedback = "Decoy PIN 4-6 digits ka aur Real PIN se alag hona chahiye."
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, VenomColors.AmberAccent)
                    ) {
                        Text("Save", color = VenomColors.AmberAccent)
                    }
                }

                if (config.hasDecoyPin) {
                    Text(
                        text = "Remove Fake Decoy PIN",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent,
                        modifier = Modifier.clickable {
                            onClearDecoyPin()
                            isError = false
                            feedback = "Fake Decoy PIN removed."
                        }
                    )
                }

                feedback?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isError) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent
                    )
                }
            }
        }

        // Biometric, Voice & FLAG_SECURE Shield
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.VioletAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Unlock Methods & Privacy Shield",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                PrivacyToggleRow(
                    title = "Fingerprint & Face Unlock",
                    subtitle = "Lock screen khulte hi device biometric auto-prompt dikhega",
                    checked = config.biometricEnabled,
                    onCheckedChange = { onSaveConfig(config.copy(biometricEnabled = it)) }
                )
                PrivacyToggleRow(
                    title = "Voice Guardian Unlock",
                    subtitle = if (hasVoiceGuardianEnrolled) "Apni enrolled owner awaaz se unlock karein" else "Pehle Owner Voice ID mein Voice Guardian enroll karein",
                    checked = config.voiceUnlockEnabled && hasVoiceGuardianEnrolled,
                    onCheckedChange = { onSaveConfig(config.copy(voiceUnlockEnabled = it && hasVoiceGuardianEnrolled)) }
                )
                PrivacyToggleRow(
                    title = "FLAG_SECURE Privacy Shield",
                    subtitle = "Screenshots aur Recent Apps preview ko block/blur karta hai",
                    checked = config.flagSecureEnabled,
                    onCheckedChange = { onSaveConfig(config.copy(flagSecureEnabled = it)) }
                )
            }
        }

        // Auto-Lock Timer & Per-Section Lock
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Auto-Lock Timer",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AutoLockTimeout.entries.forEach { t ->
                        val active = config.autoLockTimeout == t
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) VenomColors.CyanAccent.copy(alpha = 0.18f) else VenomColors.GlassFill)
                                .border(
                                    1.dp,
                                    if (active) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { onSaveConfig(config.copy(autoLockTimeout = t)) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = t.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) VenomColors.CyanAccent else VenomColors.TextPrimary
                            )
                        }
                    }
                }

                Text(
                    text = "Protected Sections (5 galat tries par 30s lockout)",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppLockSection.entries.forEach { sec ->
                        val active = sec.id in config.lockedSections
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) VenomColors.EmeraldAccent.copy(alpha = 0.18f) else VenomColors.GlassFill)
                                .border(
                                    1.dp,
                                    if (active) VenomColors.EmeraldAccent else VenomColors.GlassBorderSubtle,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    val next = config.lockedSections.toMutableSet()
                                    if (active) next.remove(sec.id) else next.add(sec.id)
                                    onSaveConfig(config.copy(lockedSections = next))
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (active) "${sec.label} ✓" else sec.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) VenomColors.EmeraldAccent else VenomColors.TextPrimary
                            )
                        }
                    }
                }

                if (config.enabled && config.hasRealPin) {
                    OutlinedButton(
                        onClick = onTestLockNow,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, VenomColors.EmeraldAccent)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_shield),
                            contentDescription = null,
                            tint = VenomColors.EmeraldAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Lock Venom Now", color = VenomColors.EmeraldAccent)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = VenomColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = VenomColors.VioletAccent
            )
        )
    }
}

/**
 * Full-screen glass Lock Overlay with auto BiometricPrompt, PIN keypad,
 * and Voice Unlock trigger.
 */
@Composable
fun AppLockOverlay(
    config: AppLockConfig,
    onVerifyPin: (String) -> PinVerifyResult,
    onBiometricSuccess: () -> Unit,
    onVoiceUnlockAttempt: suspend () -> Result<String>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enteredPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isVoiceVerifying by remember { mutableStateOf(false) }

    LaunchedEffect(config.biometricEnabled) {
        if (config.biometricEnabled && BiometricUnlockHelper.canAuthenticate(context)) {
            BiometricUnlockHelper.promptBiometric(
                context = context,
                onSuccess = onBiometricSuccess,
                onError = { /* User can enter PIN */ }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.98f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(VenomColors.CyanAccent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_shield),
                        contentDescription = "Locked",
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Text(
                    text = "Venom AI Locked",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )

                OutlinedTextField(
                    value = enteredPin,
                    onValueChange = {
                        enteredPin = it.filter { c -> c.isDigit() }.take(6)
                        errorMsg = null
                    },
                    label = { Text("Enter 4-6 Digit PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CyanAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )

                errorMsg?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent
                    )
                }

                Button(
                    onClick = {
                        when (val res = onVerifyPin(enteredPin)) {
                            PinVerifyResult.UnlockedReal, PinVerifyResult.UnlockedDecoy -> {
                                enteredPin = ""
                                errorMsg = null
                            }
                            is PinVerifyResult.WrongPin -> {
                                enteredPin = ""
                                errorMsg = "Galat PIN (${res.attemptsRemaining} tries left)"
                            }
                            is PinVerifyResult.LockedOut -> {
                                enteredPin = ""
                                errorMsg = "Too many attempts. Wait ${res.remainingSeconds}s."
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CyanAccent,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Unlock", fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (config.biometricEnabled && BiometricUnlockHelper.canAuthenticate(context)) {
                        OutlinedButton(
                            onClick = {
                                BiometricUnlockHelper.promptBiometric(
                                    context = context,
                                    onSuccess = onBiometricSuccess,
                                    onError = { errorMsg = it }
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, VenomColors.EmeraldAccent)
                        ) {
                            Text("Fingerprint / Face", color = VenomColors.EmeraldAccent, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (config.voiceUnlockEnabled) {
                        OutlinedButton(
                            onClick = {
                                if (!isVoiceVerifying) {
                                    isVoiceVerifying = true
                                    errorMsg = "Speak now (2s) to verify your owner voice..."
                                    scope.launch {
                                        val res = onVoiceUnlockAttempt()
                                        isVoiceVerifying = false
                                        res.onFailure { err ->
                                            errorMsg = err.localizedMessage ?: "Voice match failed."
                                        }
                                    }
                                }
                            },
                            enabled = !isVoiceVerifying,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, VenomColors.VioletAccent)
                        ) {
                            Text(
                                text = if (isVoiceVerifying) "Listening (2s)..." else "Voice Unlock",
                                color = VenomColors.VioletAccent,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean empty Decoy Dashboard shown when the user enters their Fake Decoy PIN.
 */
@Composable
fun DecoyDashboardOverlay(
    onExitDecoyToLock: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.GlassBorder) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_chat),
                    contentDescription = null,
                    tint = VenomColors.TextMuted,
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = "Venom AI",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "No conversations, no memories, and no saved notes yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary
                )
                OutlinedButton(
                    onClick = onExitDecoyToLock,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VenomColors.GlassBorder)
                ) {
                    Text("Lock", color = VenomColors.TextSecondary)
                }
            }
        }
    }
}
