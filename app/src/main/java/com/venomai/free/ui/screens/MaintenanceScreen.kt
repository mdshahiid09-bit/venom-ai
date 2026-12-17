package com.venomai.free.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.config.DeveloperIdentity
import com.venomai.free.data.remote.RemoteMaintenanceState
import com.venomai.free.data.remote.RemoteSupportLinks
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

    val pulseTransition = rememberInfiniteTransition(label = "maintenanceHalo")
    val haloScale by pulseTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "haloScale"
    )
    val haloAlpha by pulseTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "haloAlpha"
    )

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

    val obsidianBg = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF040712),
            Color(0xFF0A1128),
            Color(0xFF050816)
        )
    )
    val cardBg = Color(0xCC0D1429)
    val cardBorderBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFF00E5FF).copy(alpha = 0.45f),
            Color(0xFF8B5CF6).copy(alpha = 0.35f),
            Color(0xFFF59E0B).copy(alpha = 0.30f)
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(obsidianBg)
    ) {
        // Subtle top ambient cyan-violet glow
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(340.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF00E5FF).copy(alpha = 0.14f),
                            Color(0xFF8B5CF6).copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
        )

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
            // Animated Neon Shield Emblem
            Box(
                modifier = Modifier.size(112.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(106.dp)
                        .scale(haloScale)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF00E5FF).copy(alpha = haloAlpha),
                                    Color(0xFF8B5CF6).copy(alpha = haloAlpha * 0.45f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF101B38), Color(0xFF181538))
                            )
                        )
                        .border(
                            width = 1.5.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(Color(0xFF00E5FF), Color(0xFFA855F7))
                            ),
                            shape = RoundedCornerShape(24.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = "Maintenance Lock",
                        tint = Color(0xFF00E5FF),
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Neon Status Pill
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0x26F59E0B),
                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.72f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFBBF24))
                    )
                    Text(
                        text = "SYSTEM MAINTENANCE ACTIVE",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFDE68A),
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = maintenance.title.ifBlank { "${DeveloperIdentity.APP_NAME} System Upgrade" },
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp
                ),
                color = Color(0xFFF8FAFC),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Primary Dark Obsidian Glass Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.2.dp, cardBorderBrush, RoundedCornerShape(26.dp)),
                shape = RoundedCornerShape(26.dp),
                color = cardBg,
                shadowElevation = 18.dp
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = maintenance.message.ifBlank {
                            "${DeveloperIdentity.APP_NAME} is undergoing a live system upgrade by ${DeveloperIdentity.DEVELOPER_NAME}. Access will resume automatically as soon as maintenance completes."
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = Color(0xFFCBD5E1)
                    )

                    if (maintenance.scheduledWindow.isNotBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0x1F8B5CF6),
                            border = BorderStroke(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Scheduled Window: ${maintenance.scheduledWindow}",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(0xFFD8B4FE),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Neon Cyan-Violet Primary CTA
                    Button(
                        onClick = onRefreshStatus,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(Color(0xFF00D2FF), Color(0xFF6366F1))
                                    ),
                                    shape = RoundedCornerShape(16.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Check Live Status Now",
                                color = Color(0xFF040712),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.5.sp
                            )
                        }
                    }

                    if (hasActiveOwnerBypass) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onContinueAsOwner,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0x2910B981),
                                contentColor = Color(0xFF6EE7B7)
                            ),
                            border = BorderStroke(1.2.dp, Color(0xFF10B981).copy(alpha = 0.75f))
                        ) {
                            Text(
                                text = "Enter App Anyway (Admin Lifetime)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            val hasSupport = supportLinks.whatsappUrl.isNotBlank() ||
                supportLinks.telegramUrl.isNotBlank() ||
                supportLinks.instagramUrl.isNotBlank() ||
                supportLinks.supportEmail.isNotBlank()

            if (hasSupport) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            Color(0xFF334155).copy(alpha = 0.75f),
                            RoundedCornerShape(24.dp)
                        ),
                    shape = RoundedCornerShape(24.dp),
                    color = cardBg
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "Owner Support",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color(0xFFF1F5F9),
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        val hasSocial = supportLinks.whatsappUrl.isNotBlank() ||
                            supportLinks.instagramUrl.isNotBlank() ||
                            supportLinks.telegramUrl.isNotBlank()
                        if (hasSocial) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (supportLinks.whatsappUrl.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { openSafeUrl(supportLinks.whatsappUrl) },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.45f))
                                    ) {
                                        Text("WhatsApp", color = Color(0xFFE2E8F0), fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                if (supportLinks.instagramUrl.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { openSafeUrl(supportLinks.instagramUrl) },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, Color(0xFFA855F7).copy(alpha = 0.5f))
                                    ) {
                                        Text("Instagram", color = Color(0xFFE2E8F0), fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                if (supportLinks.telegramUrl.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { openSafeUrl(supportLinks.telegramUrl) },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.5f))
                                    ) {
                                        Text("Telegram", color = Color(0xFFE2E8F0), fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        if (supportLinks.supportEmail.isNotBlank()) {
                            if (hasSocial) Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { openSafeUrl("mailto:${supportLinks.supportEmail.trim()}") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color(0xFF475569))
                            ) {
                                Text(
                                    text = supportLinks.supportEmail,
                                    color = Color(0xFF93C5FD),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            if (!hasActiveOwnerBypass) {
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedButton(
                    onClick = { showOwnerBypass = !showOwnerBypass },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFF334155))
                ) {
                    Text(
                        text = if (showOwnerBypass) "Hide Owner Bypass" else "Owner Master Key Bypass",
                        color = Color(0xFF94A3B8),
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (showOwnerBypass) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF334155), RoundedCornerShape(22.dp)),
                        shape = RoundedCornerShape(22.dp),
                        color = cardBg
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            OutlinedTextField(
                                value = ownerKeyDraft,
                                onValueChange = { ownerKeyDraft = it.uppercase() },
                                label = { Text("Enter VNM-ADMIN-* Master Key", color = Color(0xFF94A3B8)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color(0xFFF8FAFC),
                                    unfocusedTextColor = Color(0xFFF8FAFC),
                                    focusedBorderColor = Color(0xFF00E5FF),
                                    unfocusedBorderColor = Color(0xFF334155),
                                    cursorColor = Color(0xFF00E5FF)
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
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { onActivateOwnerKey(ownerKeyDraft) },
                                enabled = !isVerifyingKey && ownerKeyDraft.trim().length >= 6,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF00E5FF),
                                    contentColor = Color(0xFF040712)
                                )
                            ) {
                                Text(
                                    text = if (isVerifyingKey) "Verifying..." else "Unlock With Master Key",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
