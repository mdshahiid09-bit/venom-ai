package com.venomai.free.secret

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SecretSettingsScreen(
    config: SecretGirlfriendConfig,
    isProOrMaxPlan: Boolean,
    onBack: () -> Unit,
    onSaveConfig: (SecretGirlfriendConfig) -> Unit,
    onOpenBuyPlan: () -> Unit
) {
    var enabled by remember(config) { mutableStateOf(config.enabled) }
    var customName by remember(config) { mutableStateOf(config.customName) }
    var selectedLevel by remember(config) { mutableStateOf(config.level) }
    var selectedVibe by remember(config) { mutableStateOf(config.vibe) }
    var ageInput by remember(config) { mutableStateOf(if (config.declaredAge > 0) config.declaredAge.toString() else "") }
    var confirm1 by remember(config) { mutableStateOf(config.confirm1AdultConsent) }
    var confirm2 by remember(config) { mutableStateOf(config.confirm2PolicyAck) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var showIntenseConfirmDialog by remember { mutableStateOf(false) }

    SectionScaffold(
        title = "Secret Settings",
        subtitle = "Human Companion • Emotions, Vibes, Levels & Safety",
        onBack = onBack
    ) {
        if (!isProOrMaxPlan) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = VenomColors.AmberAccent
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Paid Plan Required",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.AmberAccent
                    )
                    Text(
                        text = "Secret Settings & Human Companion Mode are exclusively available on active PRO and MAX plans. Upgrade to unlock natural human emotions, custom companion vibes, and all companion levels.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                    Button(
                        onClick = onOpenBuyPlan,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.AmberAccent,
                            contentColor = Color.Black
                        )
                    ) {
                        Text("Upgrade Plan", fontWeight = FontWeight.Bold)
                    }
                }
            }
            return@SectionScaffold
        }

        // Master Toggle + Immediate Apply Notice
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (enabled) VenomColors.VioletAccent else VenomColors.GlassBorder
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Human Emotions",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "Natural moods, genuine empathy, conversational reactions & time-of-day warmth",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VenomColors.VioletAccent
                        )
                    )
                }
                Text(
                    text = "Changes save securely and apply immediately to active Chat and Live Voice sessions. Companion levels cannot be switched by voice command.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.AmberAccent
                )
            }
        }

        // Custom Name & 4 Personality Vibes
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Name & Personality Vibe",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    label = { Text("Companion Name (e.g. Aanya, Riya)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CyanAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecretGfPersonalityVibe.entries.forEach { vibe ->
                        val active = selectedVibe == vibe
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) VenomColors.CyanAccent.copy(alpha = 0.18f) else VenomColors.GlassFill)
                                .border(
                                    1.dp,
                                    if (active) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { selectedVibe = vibe }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = vibe.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) VenomColors.CyanAccent else VenomColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }

        // 3-Tier Level Selector
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.VioletAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Choose Level (3 Options)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                SecretGfLevel.entries.forEach { level ->
                    val selected = selectedLevel == level
                    val lockedByPlan = level.requiresProOrMax && !isProOrMaxPlan
                    val accent = when (level) {
                        SecretGfLevel.FRIENDLY -> VenomColors.EmeraldAccent
                        SecretGfLevel.ROMANTIC -> VenomColors.CyanAccent
                        SecretGfLevel.INTENSE_18_PLUS -> VenomColors.CrimsonAccent
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) accent.copy(alpha = 0.14f) else VenomColors.GlassFill)
                            .border(1.dp, if (selected) accent else VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                            .clickable { selectedLevel = level }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = level.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) accent else VenomColors.TextPrimary
                            )
                            Text(
                                text = if (lockedByPlan) "LOCKED • PRO/MAX" else level.badge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (lockedByPlan) VenomColors.AmberAccent else accent
                            )
                        }
                        Text(
                            text = level.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                }

                // Intense (18+) Gate: Pro/Max check + Age + 2 explicit confirmations
                if (selectedLevel == SecretGfLevel.INTENSE_18_PLUS) {
                    if (!isProOrMaxPlan) {
                        OutlinedButton(
                            onClick = onOpenBuyPlan,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, VenomColors.AmberAccent)
                        ) {
                            Text(
                                text = "Intense (18+) requires an active Pro or Max plan — Upgrade Plan",
                                color = VenomColors.AmberAccent,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = ageInput,
                            onValueChange = { ageInput = it.filter { c -> c.isDigit() }.take(2) },
                            label = { Text("Confirm Your Age (Must be 18+)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VenomColors.CrimsonAccent,
                                unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                                focusedTextColor = VenomColors.TextPrimary,
                                unfocusedTextColor = VenomColors.TextPrimary
                            )
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = confirm1,
                                onCheckedChange = { confirm1 = it },
                                colors = CheckboxDefaults.colors(checkedColor = VenomColors.CrimsonAccent)
                            )
                            Text(
                                text = "I confirm that I am 18 years or older and choose to enable Intense (18+) emotional warmth.",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextPrimary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = confirm2,
                                onCheckedChange = { confirm2 = it },
                                colors = CheckboxDefaults.colors(checkedColor = VenomColors.CrimsonAccent)
                            )
                            Text(
                                text = "I understand that explicit or pornographic content is strictly prohibited and safety filters remain permanently active.",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }

        // Security & Minor Protection Policy Card
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.EmeraldAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Security & Safety Policy",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.EmeraldAccent
                )
                Text(
                    text = "• Friendly: Warm, supportive friendship with zero romantic behavior.\n• Romantic: Natural affectionate conversation, playful flirting, and emotional warmth.\n• Intense (18+): Deeper adult emotional intimacy — strictly non-explicit and non-pornographic, with platform safety filters permanently active.\n• Minor Protection: Zero romantic or intense behavior involving anyone under 18. If minor context is detected, the session automatically locks to Friendly mode.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )
            }
        }

        // Save Button
        Button(
            onClick = {
                val parsedAge = ageInput.toIntOrNull() ?: 0
                if (selectedLevel == SecretGfLevel.INTENSE_18_PLUS) {
                    if (!isProOrMaxPlan) {
                        isError = true
                        statusMessage = "Intense (18+) requires an active Pro or Max plan."
                        return@Button
                    }
                    if (parsedAge < 18 || !confirm1 || !confirm2) {
                        isError = true
                        statusMessage = "Intense (18+) requires age 18+ and both consent confirmations."
                        return@Button
                    }
                    showIntenseConfirmDialog = true
                    return@Button
                }
                onSaveConfig(
                    config.copy(
                        enabled = enabled,
                        customName = customName.trim().ifEmpty { "Aanya" },
                        level = selectedLevel,
                        vibe = selectedVibe,
                        declaredAge = parsedAge,
                        confirm1AdultConsent = confirm1,
                        confirm2PolicyAck = confirm2
                    )
                )
                isError = false
                statusMessage = "Saved securely and applied to active Chat & Live Voice sessions."
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = VenomColors.VioletAccent,
                contentColor = Color.White
            )
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Save Secret Settings", fontWeight = FontWeight.Bold)
        }

        statusMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.labelMedium,
                color = if (isError) VenomColors.CrimsonAccent else VenomColors.EmeraldAccent
            )
        }

        if (showIntenseConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showIntenseConfirmDialog = false },
                title = { Text("Confirm Intense (18+) Mode") },
                text = {
                    Text("You confirm you are 18+ and acknowledge that all content remains strictly non-explicit, non-pornographic, and protected by permanent safety filters.")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showIntenseConfirmDialog = false
                            val parsedAge = ageInput.toIntOrNull() ?: 0
                            onSaveConfig(
                                config.copy(
                                    enabled = enabled,
                                    customName = customName.trim().ifEmpty { "Aanya" },
                                    level = selectedLevel,
                                    vibe = selectedVibe,
                                    declaredAge = parsedAge,
                                    confirm1AdultConsent = confirm1,
                                    confirm2PolicyAck = confirm2
                                )
                            )
                            isError = false
                            statusMessage = "Intense (18+) saved securely and applied."
                        }
                    ) {
                        Text("Confirm & Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showIntenseConfirmDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}
