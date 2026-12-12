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
import com.venomai.free.ui.screens.SectionScreenScaffold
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

    SectionScreenScaffold(
        title = "Secret Settings",
        subtitle = "Human Companion 3-Tier Upgrade • Emotions, Moods & Safety",
        onBack = onBack
    ) {
        // Master Toggle + Next Session Notice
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
                            text = "Human Emotions Girlfriend Mode",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "Dynamic moods, genuine empathy, time-of-day warmth & natural Hinglish",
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
                    text = "Note: Badlav agli baar Venom start hone par lagega — awaaz se level nahi badal sakte.",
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
                                text = "Intense (18+) sirf Pro & Max plan ke liye hai — Upgrade Plan",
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
                                text = "Confirmation 1: Main 18+ adult hoon aur Intense romantic tone enable karna chahta hoon.",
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
                                text = "Confirmation 2: Mujhe pata hai ki explicit/pornographic bhasha allowed nahi hai aur Google safety filters hamesha active rahenge.",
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
                    text = "• Friendly: Bina judge kiye seedha jawab, zero flirting.\n• Romantic: Playful warmth aur isharon wali flirting.\n• Intense (18+): Gehri adult warmth — par koi private parts ke naam, step-by-step acts ya pornographic bhasha kabhi nahi, aur Google safety filter sabse upar.\n• Minor Protection: 18 se kam umar ke kisi ke saath kuch nahi. Kisi bachche ki awaaz ya baat sunai dete hi poori conversation automatically Friendly par aa jati hai.",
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
                        statusMessage = "Intense (18+) sirf Pro & Max plan par available hai."
                        return@Button
                    }
                    if (parsedAge < 18 || !confirm1 || !confirm2) {
                        isError = true
                        statusMessage = "Intense (18+) ke liye 18+ age aur dono confirmations mandatory hain."
                        return@Button
                    }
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
                statusMessage = "Saved! Badlav agle Venom session start hone par lagu honge."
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
    }
}
