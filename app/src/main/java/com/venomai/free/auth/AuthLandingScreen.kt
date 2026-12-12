package com.venomai.free.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

@Composable
fun AuthLandingScreen(
    authState: VenomAuthUiState,
    onContinueWithGoogle: () -> Unit
) {
    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF060913),
            Color(0xFF0A1224),
            Color(0xFF050811)
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                // Glowing Venom AI Identity Badge
                Box(
                    modifier = Modifier
                        .size(86.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    VenomColors.CyanAccent.copy(alpha = 0.35f),
                                    VenomColors.VioletAccent.copy(alpha = 0.14f)
                                )
                            )
                        )
                        .border(1.5.dp, VenomColors.CyanAccent.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_venom_notif),
                        contentDescription = "Venom AI",
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(44.dp)
                    )
                }

                Text(
                    text = "Welcome to Venom AI",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = VenomColors.TextPrimary,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "Apne Google account se 1-tap sign in karein — aapka Plan, License Key aur Voice Profile hamesha safely synced rahega.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))

                // 3 Clear Production Benefits
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderAccent = VenomColors.CyanAccent.copy(alpha = 0.55f)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AuthFeatureRow(
                            title = "1-Tap Google Authentication",
                            subtitle = "Instant account picker — koi password ya form bharne ki zaroorat nahi.",
                            accent = VenomColors.CyanAccent
                        )
                        AuthFeatureRow(
                            title = "Zero Plan & License Key Mismatch",
                            subtitle = "Har License Key strictly aapke Google UID se bind hoti hai — Pro/Max access 100% accurate.",
                            accent = VenomColors.EmeraldAccent
                        )
                        AuthFeatureRow(
                            title = "Free, Pro & Max Tiers Included",
                            subtitle = "Sign-in ke baad Free plan turant chalu hota hai, ya apni Pro/Max license key activate karein.",
                            accent = VenomColors.VioletAccent
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!authState.errorMessage.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(VenomColors.CrimsonAccent.copy(alpha = 0.14f))
                            .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = authState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.CrimsonAccent
                        )
                    }
                }

                Button(
                    onClick = onContinueWithGoogle,
                    enabled = !authState.isSigningIn,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF0F172A),
                        disabledContainerColor = Color.White.copy(alpha = 0.65f),
                        disabledContentColor = Color(0xFF0F172A)
                    )
                ) {
                    if (authState.isSigningIn) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp,
                            color = Color(0xFF0F172A)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Signing in with Google...",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF4285F4).copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "G",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF4285F4)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Continue with Google",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Text(
                    text = "Secure Firebase Authentication • Your Gemini API key stays encrypted on-device.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun AuthFeatureRow(
    title: String,
    subtitle: String,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(10.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = VenomColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        }
    }
}
