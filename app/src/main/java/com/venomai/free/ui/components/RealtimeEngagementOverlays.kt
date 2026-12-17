package com.venomai.free.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.data.remote.RemoteFestivalThemeConfig
import com.venomai.free.data.remote.RemoteReviewPromptConfig
import com.venomai.free.data.remote.RemoteSponsorCardConfig
import com.venomai.free.ui.theme.VenomColors

private fun parseSafeAccentColor(hex: String, fallback: Color = VenomColors.CyanAccent): Color {
    val clean = hex.trim().removePrefix("#")
    return try {
        when (clean.length) {
            6 -> Color(android.graphics.Color.parseColor("#$clean"))
            8 -> Color(android.graphics.Color.parseColor("#$clean"))
            else -> fallback
        }
    } catch (_: Exception) {
        fallback
    }
}

@Composable
fun FestivalBadgePill(
    theme: RemoteFestivalThemeConfig,
    modifier: Modifier = Modifier
) {
    val label = theme.badgeText.ifBlank { theme.headline }
    if (label.isBlank()) return
    val accent = parseSafeAccentColor(theme.accentColorHex, VenomColors.AmberAccent)

    Surface(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(50),
        color = Color(0xEE141C30),
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.85f))
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 16.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}

@Composable
fun SponsorHighlightCard(
    sponsor: RemoteSponsorCardConfig,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xEE141C30),
        border = BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = sponsor.badgeLabel.ifBlank { "Partner Spotlight" },
                    color = VenomColors.CyanAccent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onDismiss) {
                    Text("Dismiss", color = Color(0xFF94A3B8), fontSize = 12.sp)
                }
            }
            Text(
                text = sponsor.title,
                color = Color(0xFFF1F5FF),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 20.sp
            )
            if (sponsor.subtitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = sponsor.subtitle,
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(sponsor.targetUrl)))
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
            ) {
                Text(
                    text = sponsor.ctaLabel.ifBlank { "Learn More" },
                    color = Color(0xFF060A17),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun SmartReviewPromptDialog(
    config: RemoteReviewPromptConfig,
    onRateNow: () -> Unit,
    onLater: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onLater,
        containerColor = Color(0xFF141C30),
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = config.title.ifBlank { "Enjoying Venom AI?" },
                color = VenomColors.CyanAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Text(
                text = config.message.ifBlank {
                    "Your quick feedback helps us keep Venom AI fast, reliable, and improving every week."
                },
                color = Color(0xFFF1F5FF),
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(config.reviewUrl)))
                    }
                    onRateNow()
                },
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
            ) {
                Text("Rate Now", color = Color(0xFF060A17), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onLater) {
                Text("Maybe Later", color = Color(0xFFF1F5FF))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InAppSupportTicketDialog(
    isSubmitting: Boolean,
    supportNote: String,
    onSubmit: (category: String, subject: String, message: String) -> Unit,
    onDismiss: () -> Unit
) {
    val categories = listOf("Billing", "Bug", "Feature", "Account")
    var selectedCategory by remember { mutableStateOf("Billing") }
    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = Color(0xFF141C30),
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Submit Support Ticket",
                color = VenomColors.CyanAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (supportNote.isNotBlank()) {
                    Text(
                        text = supportNote,
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                    Spacer(Modifier.height(10.dp))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VenomColors.CyanAccent.copy(alpha = 0.22f),
                                selectedLabelColor = VenomColors.CyanAccent
                            )
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("Describe your issue") },
                    minLines = 3,
                    maxLines = 5,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedCategory, subject, message) },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
            ) {
                Text(
                    text = if (isSubmitting) "Sending..." else "Submit Ticket",
                    color = Color(0xFF060A17),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text("Cancel", color = Color(0xFFF1F5FF))
            }
        }
    )
}
