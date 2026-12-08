package com.venomai.free.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.remote.RemoteMaintenanceState
import com.venomai.free.data.remote.RemoteSupportLinks
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.ClayPastelBackground
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.claySurface
import com.venomai.free.ui.theme.VenomColors

@Composable
fun MaintenanceScreen(
    maintenance: RemoteMaintenanceState,
    supportLinks: RemoteSupportLinks,
    hasActiveOwnerBypass: Boolean,
    isVerifyingKey: Boolean,
    errorMessage: String?,
    onRefreshStatus: () -> Unit,
    onActivateOwnerKey: (String) -> Unit,
    onContinueAsOwner: () -> Unit
) {
    val context = LocalContext.current
    var showOwnerBypass by remember { mutableStateOf(false) }
    var ownerKeyDraft by remember { mutableStateOf("") }

    fun openSafeUrl(raw: String) {
        val clean = raw.trim()
        if (!clean.startsWith("https://") && !clean.startsWith("mailto:")) return
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(clean)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            // No handler available
        }
    }

    ClayPastelBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .claySurface(
                        color = ClayColors.ChipRunningYellow,
                        cornerRadius = 26.dp,
                        depth = 8.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_shield),
                    contentDescription = "Maintenance Lock",
                    tint = Color(0xFFB45309),
                    modifier = Modifier.size(36.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x26F59E0B))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "MAINTENANCE LOCK ACTIVE",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFB45309),
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = maintenance.title.ifBlank { "${DeveloperIdentity.APP_NAME} Scheduled Maintenance" },
                style = MaterialTheme.typography.headlineSmall,
                color = ClayColors.TextDark,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = maintenance.message.ifBlank {
                        "${DeveloperIdentity.APP_NAME} is temporarily locked by ${DeveloperIdentity.DEVELOPER_NAME} for maintenance or system upgrades. Services will automatically resume once maintenance ends."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = ClayColors.TextDark
                )

                if (maintenance.scheduledWindow.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Scheduled Window: ${maintenance.scheduledWindow}",
                        style = MaterialTheme.typography.labelLarge,
                        color = VenomColors.VioletAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = onRefreshStatus,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ClayColors.AccentBlue)
                ) {
                    Text("Check Live Status Now", fontWeight = FontWeight.SemiBold)
                }

                if (hasActiveOwnerBypass) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onContinueAsOwner,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent)
                    ) {
                        Text(
                            "Enter App Anyway (Admin Lifetime)",
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            val hasSupport = supportLinks.whatsappUrl.isNotBlank() ||
                supportLinks.telegramUrl.isNotBlank() ||
                supportLinks.instagramUrl.isNotBlank() ||
                supportLinks.supportEmail.isNotBlank()

            if (hasSupport) {
                Spacer(modifier = Modifier.height(14.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Owner Support",
                        style = MaterialTheme.typography.titleSmall,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (supportLinks.whatsappUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = { openSafeUrl(supportLinks.whatsappUrl) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("WhatsApp") }
                        }
                        if (supportLinks.instagramUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = { openSafeUrl(supportLinks.instagramUrl) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("Instagram") }
                        }
                        if (supportLinks.telegramUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = { openSafeUrl(supportLinks.telegramUrl) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text("Telegram") }
                        }
                    }
                    if (supportLinks.supportEmail.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { openSafeUrl("mailto:${supportLinks.supportEmail.trim()}") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(supportLinks.supportEmail) }
                    }
                }
            }

            if (!hasActiveOwnerBypass) {
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedButton(
                    onClick = { showOwnerBypass = !showOwnerBypass },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(if (showOwnerBypass) "Hide Owner Bypass" else "Owner Master Key Bypass")
                }

                if (showOwnerBypass) {
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = ownerKeyDraft,
                            onValueChange = { ownerKeyDraft = it.uppercase() },
                            label = { Text("Enter VNM-ADMIN-* Master Key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = ClayColors.TextDark,
                                unfocusedTextColor = ClayColors.TextDark
                            )
                        )
                        if (!errorMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.CrimsonAccent
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { onActivateOwnerKey(ownerKeyDraft) },
                            enabled = !isVerifyingKey && ownerKeyDraft.trim().length >= 6,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(if (isVerifyingKey) "Verifying..." else "Unlock With Master Key")
                        }
                    }
                }
            }
        }
    }
}
