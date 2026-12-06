package com.venomai.free.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.UpdateUiState
import com.venomai.free.data.update.GitHubUpdateManager
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.ClayPastelBackground
import com.venomai.free.ui.components.claySurface
import com.venomai.free.ui.theme.VenomColors

@Composable
fun ForcedUpdateScreen(
    state: UpdateUiState.UpdateRequired,
    onStartDownload: () -> Unit,
    onInstallApk: () -> Unit
) {
    val animatedProgress by animateFloatAsState(
        targetValue = (state.progressPercent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "updateProgress"
    )

    val infinite = rememberInfiniteTransition(label = "updateOrbit")
    val orbitAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbitAngle"
    )

    val isReadyToInstall = state.downloadedApkPath != null && !state.isDownloading

    ClayPastelBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Clay Badge
            Row(
                modifier = Modifier
                    .claySurface(color = ClayColors.UserBubbleSky, cornerRadius = 28.dp, depth = 6.dp)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_update),
                    contentDescription = null,
                    tint = ClayColors.AccentBlue,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "REQUIRED SYSTEM UPDATE",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Puffy 3D Clay Progress Gauge
            Box(
                modifier = Modifier
                    .size(214.dp)
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 107.dp, depth = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(190.dp)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = size.minDimension / 2f - 12f

                    drawCircle(
                        color = Color(0x286B7CA8),
                        radius = radius,
                        center = center,
                        style = Stroke(width = 12f)
                    )

                    if (state.isDownloading) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(Color.Transparent, ClayColors.AccentBlue, Color.Transparent),
                                center = center
                            ),
                            startAngle = orbitAngle,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = Offset(center.x - radius - 8f, center.y - radius - 8f),
                            size = Size((radius + 8f) * 2f, (radius + 8f) * 2f),
                            style = Stroke(width = 4f, cap = StrokeCap.Round)
                        )
                    }

                    val sweep = if (state.isDownloading || isReadyToInstall) {
                        360f * animatedProgress
                    } else {
                        90f
                    }
                    drawArc(
                        brush = Brush.linearGradient(
                            listOf(ClayColors.AccentCyan, ClayColors.AccentBlue, VenomColors.EmeraldAccent)
                        ),
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = 13f, cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (state.isDownloading || isReadyToInstall) {
                        Text(
                            text = "${state.progressPercent}%",
                            style = MaterialTheme.typography.displaySmall,
                            color = ClayColors.TextDark,
                            fontSize = 36.sp
                        )
                        Text(
                            text = if (isReadyToInstall) "READY TO INSTALL" else "DOWNLOADING",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isReadyToInstall) VenomColors.EmeraldAccent else ClayColors.AccentBlue,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_venom_logo),
                            contentDescription = "Venom Ai",
                            tint = Color.Unspecified,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = state.release.tagName,
                            style = MaterialTheme.typography.titleMedium,
                            color = ClayColors.AccentBlue,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = state.release.releaseTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = ClayColors.TextDark,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Current v${state.currentVersion}  →  Latest v${state.release.versionName}",
                style = MaterialTheme.typography.titleMedium,
                color = ClayColors.AccentBlue,
                fontWeight = FontWeight.SemiBold
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Clay Release Notes & Progress Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 28.dp, depth = 9.dp)
                    .padding(18.dp)
            ) {
                Text(
                    text = "What's New",
                    style = MaterialTheme.typography.titleMedium,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = state.release.releaseNotes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ClayColors.TextMuted
                )

                if (state.isDownloading || isReadyToInstall) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(Color(0x286B7CA8))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedProgress.coerceAtLeast(0.03f))
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(ClayColors.AccentCyan, ClayColors.AccentBlue)
                                    )
                                )
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${GitHubUpdateManager.formatMegabytes(state.downloadedBytes)} / ${GitHubUpdateManager.formatMegabytes(state.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ClayColors.TextMuted
                        )
                        Text(
                            text = if (state.isDownloading) {
                                GitHubUpdateManager.formatSpeed(state.speedBytesPerSec)
                            } else {
                                "Verified APK Ready"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.EmeraldAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (state.errorMessage != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.CrimsonAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Tactile Clay Download / Install Button
            val btnInteraction = remember { MutableInteractionSource() }
            val btnPressed by btnInteraction.collectIsPressedAsState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .claySurface(
                        color = when {
                            state.isDownloading -> ClayColors.SurfaceSoft
                            isReadyToInstall -> ClayColors.ChipSuccessGreen
                            else -> ClayColors.AccentCyan
                        },
                        cornerRadius = 28.dp,
                        depth = 9.dp,
                        isPressed = !state.isDownloading && btnPressed
                    )
                    .clickable(
                        enabled = !state.isDownloading,
                        interactionSource = btnInteraction,
                        indication = null
                    ) {
                        if (isReadyToInstall) onInstallApk() else onStartDownload()
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(
                        id = if (isReadyToInstall) R.drawable.ic_install else R.drawable.ic_download
                    ),
                    contentDescription = null,
                    tint = ClayColors.TextDark,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = when {
                        state.isDownloading -> "Downloading Update (${state.progressPercent}%)..."
                        isReadyToInstall -> "Install Venom Ai v${state.release.versionName}"
                        else -> "Download & Update Now"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
