package com.venomai.free.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.venomai.free.R
import com.venomai.free.taskagent.AgyInterviewBus
import com.venomai.free.taskagent.AgyInterviewPayload
import com.venomai.free.ui.haptics.HapticStyle
import com.venomai.free.ui.haptics.VenomHaptics
import com.venomai.free.ui.theme.VenomColors

/**
 * Observes AgyInterviewBus and displays the theme-matching Voice-to-Agy Pop-up Interview Card.
 * Accepts either tap selection, custom typed input, or spoken answers via Venom Live (zero Android TTS).
 */
@Composable
fun AgyInterviewPopupHost() {
    val active by AgyInterviewBus.activeInterview.collectAsStateWithLifecycle()
    val payload = active ?: return
    AgyInterviewPopupCard(
        payload = payload,
        onSelectOption = { opt -> AgyInterviewBus.answerByTap(opt) },
        onSubmitCustom = { text -> AgyInterviewBus.answerByCustomText(text) },
        onDismiss = { AgyInterviewBus.dismiss() }
    )
}

@Composable
private fun AgyInterviewPopupCard(
    payload: AgyInterviewPayload,
    onSelectOption: (com.venomai.free.taskagent.AgyInterviewOption) -> Unit,
    onSubmitCustom: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    var customDraft by remember(payload.id) { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 390.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(VenomColors.MidnightSurface)
                    .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header: step badge + Voice or Tap pill + Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(VenomColors.CyanAccent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_spark_dot),
                                contentDescription = null,
                                tint = VenomColors.CyanAccent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = if (payload.totalSteps > 1) {
                                "Step ${payload.stepIndex} of ${payload.totalSteps}"
                            } else {
                                "Quick Question"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.CyanAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Voice or Tap",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = VenomColors.EmeraldAccent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(VenomColors.EmeraldAccent.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(VenomColors.GlassFillStrong)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = VenomColors.TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                // Question text
                Text(
                    text = payload.question,
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )

                // Selectable option buttons
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    payload.options.forEachIndexed { idx, opt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(VenomColors.GlassFillStrong)
                                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
                                .clickable {
                                    VenomHaptics.perform(view, HapticStyle.CLICK)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectOption(opt)
                                }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(VenomColors.CyanAccent.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.CyanAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = opt.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (payload.allowCustomText) {
                    HorizontalDivider(color = VenomColors.GlassBorderSubtle)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customDraft,
                            onValueChange = { customDraft = it },
                            placeholder = {
                                Text("Or type custom answer...", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextMuted)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = VenomColors.GlassFillStrong,
                                unfocusedContainerColor = VenomColors.GlassFillStrong,
                                focusedTextColor = VenomColors.TextPrimary,
                                unfocusedTextColor = VenomColors.TextPrimary,
                                focusedBorderColor = VenomColors.CyanAccent,
                                unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                                cursorColor = VenomColors.CyanAccent
                            )
                        )
                        Button(
                            onClick = {
                                VenomHaptics.perform(view, HapticStyle.CLICK)
                                onSubmitCustom(customDraft)
                            },
                            enabled = customDraft.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VenomColors.CyanAccent,
                                contentColor = VenomColors.onAccent(VenomColors.CyanAccent)
                            )
                        ) {
                            Text("Send", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = VenomColors.TextSecondary)
                    }
                }
            }
        }
    }
}
