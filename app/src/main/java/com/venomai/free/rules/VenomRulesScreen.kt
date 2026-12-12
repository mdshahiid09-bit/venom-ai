package com.venomai.free.rules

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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

private val QUICK_RULE_PRESETS = listOf(
    "Keep answers short and crisp",
    "Call me Sir",
    "Never open WhatsApp without asking",
    "Reply in natural Hinglish"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VenomRulesScreen(
    rules: List<VenomRuleItem>,
    hasPendingSessionRestart: Boolean,
    onBack: () -> Unit,
    onAddRule: (String) -> Unit,
    onToggleRule: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit,
    onRestartSessionNow: () -> Unit
) {
    var ruleInput by remember { mutableStateOf("") }
    var safetyWarning by remember { mutableStateOf<String?>(null) }

    SectionScreenScaffold(
        title = "Venom Rules",
        subtitle = "Apne personal rules set karo — Venom inhe apni default style se upar rakhti hai",
        onBack = onBack
    ) {
        // Session Apply Notice + Instant Restart Button
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (hasPendingSessionRestart) VenomColors.AmberAccent else VenomColors.CyanAccent
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Badlav agli baar lagenge jab Venom naya session shuru karegi. Turant chahiye toh use restart karo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "Safety Guarantee: Rules kabhi Android permissions ya safety checks ke upar nahi jaate.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.EmeraldAccent
                )
                OutlinedButton(
                    onClick = onRestartSessionNow,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.7f))
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh),
                        contentDescription = null,
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Restart Venom Session Now",
                        style = MaterialTheme.typography.labelLarge,
                        color = VenomColors.CyanAccent
                    )
                }
            }
        }

        // Manual Add + Voice Tip + Quick Presets
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.VioletAccent
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Naya Rule Add Karo",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "Tip: Bas Venom se bol do \"ab se hamesha...\" aur wo khud yahan save kar degi.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )
                OutlinedTextField(
                    value = ruleInput,
                    onValueChange = {
                        ruleInput = it
                        safetyWarning = null
                    },
                    placeholder = { Text("Example: Keep answers short, call me Sir...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CyanAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                safetyWarning?.let { warn ->
                    Text(
                        text = warn,
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent
                    )
                }
                Button(
                    onClick = {
                        val trimmed = ruleInput.trim()
                        if (trimmed.isNotEmpty()) {
                            if (VenomRulesVoiceParser.isBlockedBySafetyPolicy(trimmed)) {
                                safetyWarning = "Rules Android permissions ya safety checks ko bypass nahi kar sakte."
                            } else {
                                onAddRule(trimmed)
                                ruleInput = ""
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CyanAccent,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Add Rule",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "Quick Add Presets",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QUICK_RULE_PRESETS.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(VenomColors.GlassFill)
                                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                                .clickable { onAddRule(preset) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "+ $preset",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }

        // Active Rules List or Default Empty State
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Saved Rules (${rules.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                if (rules.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(VenomColors.GlassFill)
                            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "Abhi koi rules nahi — Venom apne default par chal rahi hai.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                } else {
                    rules.forEach { rule ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(VenomColors.GlassFill)
                                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rule.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = if (rule.enabled) VenomColors.TextPrimary else VenomColors.TextMuted
                                )
                                Text(
                                    text = if (rule.source == "voice") "Saved via Voice" else "Added manually",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.TextMuted
                                )
                            }
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { onToggleRule(rule.id, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = VenomColors.EmeraldAccent
                                )
                            )
                            IconButton(onClick = { onDeleteRule(rule.id) }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_trash),
                                    contentDescription = "Delete Rule",
                                    tint = VenomColors.CrimsonAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
