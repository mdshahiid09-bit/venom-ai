package com.venomai.free.ui.screens
import com.venomai.free.config.DeveloperIdentity

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.UpdateUiState
import com.venomai.free.data.update.GitHubUpdateManager
import com.venomai.free.ui.components.ChangelogMarkdownView
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.ClayPastelBackground
import com.venomai.free.ui.components.claySurface
import com.venomai.free.ui.theme.VenomColors

@Composable
fun ForcedUpdateScreen(
    state: UpdateUiState.UpdateRequired,
    onStartDownload: () -> Unit,
    onInstallApk: () -> Unit,
    onSkip: () -> Unit = {},
    onDownloadInBackground: () -> Unit = onSkip
) {
    val effectiveTotalBytes = state.totalBytes.takeIf { it > 0L } ?: state.release.apkSizeBytes
    val hasKnownSize = effectiveTotalBytes > 0L
    val isReadyToInstall = state.downloadedApkPath != null && !state.isDownloading

    val rawProgressFraction = when {
        isReadyToInstall -> 1f
        state.isDownloading && hasKnownSize -> (state.downloadedBytes.toFloat() / effectiveTotalBytes.toFloat()).coerceIn(0f, 1f)
        state.isDownloading -> (state.progressPercent / 100f).coerceIn(0f, 1f)
        else -> 0f
    }

    val animatedProgress by animateFloatAsState(
        targetValue = rawProgressFraction,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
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

    val displayPercent = when {
        isReadyToInstall -> 100
        hasKnownSize && state.isDownloading -> ((state.downloadedBytes * 100L) / effectiveTotalBytes).toInt().coerceIn(0, 100)
        else -> state.progressPercent.coerceIn(0, 100)
    }

    val preDownloadSizeText = if (hasKnownSize) {
        GitHubUpdateManager.formatFileSize(effectiveTotalBytes)
    } else {
        "Size unavailable"
    }

    val progressSizeText = when {
        isReadyToInstall -> {
            val verifiedBytes = state.downloadedBytes.takeIf { it > 0L } ?: effectiveTotalBytes
            if (verifiedBytes > 0L) {
                "${GitHubUpdateManager.formatFileSize(verifiedBytes)} / ${GitHubUpdateManager.formatFileSize(verifiedBytes)}"
            } else {
                "Download verified"
            }
        }
        state.isDownloading && hasKnownSize -> {
            "${GitHubUpdateManager.formatFileSize(state.downloadedBytes)} / ${GitHubUpdateManager.formatFileSize(effectiveTotalBytes)}"
        }
        state.isDownloading && state.downloadedBytes > 0L -> {
            "${GitHubUpdateManager.formatFileSize(state.downloadedBytes)} • Calculating size..."
        }
        state.isDownloading -> "Calculating size..."
        else -> preDownloadSizeText
    }

    ClayPastelBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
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
                    text = "APP UPDATE AVAILABLE",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Puffy 3D Clay Progress Gauge
            Box(
                modifier = Modifier
                    .size(196.dp)
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 98.dp, depth = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(174.dp)) {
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

                    val sweep = when {
                        isReadyToInstall -> 360f
                        state.isDownloading && hasKnownSize -> 360f * animatedProgress
                        state.isDownloading -> 95f
                        else -> 0f
                    }
                    if (sweep > 0f) {
                        val startAngle = if (state.isDownloading && !hasKnownSize) orbitAngle else -90f
                        drawArc(
                            brush = Brush.linearGradient(
                                listOf(ClayColors.AccentCyan, ClayColors.AccentBlue, VenomColors.EmeraldAccent)
                            ),
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = Offset(center.x - radius, center.y - radius),
                            size = Size(radius * 2f, radius * 2f),
                            style = Stroke(width = 13f, cap = StrokeCap.Round)
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (state.isDownloading || isReadyToInstall) {
                        Text(
                            text = if (state.isDownloading && !hasKnownSize) "..." else "$displayPercent%",
                            style = MaterialTheme.typography.displaySmall,
                            color = ClayColors.TextDark,
                            fontSize = 34.sp
                        )
                        Text(
                            text = if (isReadyToInstall) "READY TO INSTALL" else "DOWNLOADING",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isReadyToInstall) VenomColors.EmeraldAccent else ClayColors.AccentBlue,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.venom_official_logo),
                            contentDescription = DeveloperIdentity.APP_NAME,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(66.dp)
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

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = state.release.releaseTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = ClayColors.TextDark,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Current v${state.currentVersion}  →  Latest v${state.release.versionName}",
                style = MaterialTheme.typography.titleSmall,
                color = ClayColors.AccentBlue,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Clay Release Notes & Real Download Metadata Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 26.dp, depth = 9.dp)
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "What's New",
                        style = MaterialTheme.typography.titleMedium,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x1A2563EB))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = preDownloadSizeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = ClayColors.AccentBlue,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = state.release.apkFileName,
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Smoothly scrollable formatted Markdown changelog (zero raw syntax)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp, max = 230.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x0D475569))
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    ChangelogMarkdownView(markdown = state.release.releaseNotes)
                }

                if (state.isDownloading || isReadyToInstall) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(Color(0x286B7CA8))
                    ) {
                        if (animatedProgress > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                                    .height(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(ClayColors.AccentCyan, ClayColors.AccentBlue, VenomColors.EmeraldAccent)
                                        )
                                    )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = progressSizeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = ClayColors.TextMuted,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                isReadyToInstall -> "Verified APK Ready"
                                state.speedBytesPerSec > 0L -> GitHubUpdateManager.formatSpeed(state.speedBytesPerSec)
                                else -> "Connecting..."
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
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.CrimsonAccent,
                        lineHeight = 18.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Tactile Clay Download / Install Button
            val btnInteraction = remember { MutableInteractionSource() }
            val btnPressed by btnInteraction.collectIsPressedAsState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .claySurface(
                        color = when {
                            state.isDownloading -> ClayColors.AccentCyan
                            isReadyToInstall -> ClayColors.ChipSuccessGreen
                            else -> ClayColors.AccentCyan
                        },
                        cornerRadius = 28.dp,
                        depth = 9.dp,
                        isPressed = btnPressed
                    )
                    .clickable(
                        enabled = true,
                        interactionSource = btnInteraction,
                        indication = null
                    ) {
                        when {
                            state.isDownloading -> onDownloadInBackground()
                            isReadyToInstall -> onInstallApk()
                            else -> onStartDownload()
                        }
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
                        state.isDownloading -> "Download in Background"
                        isReadyToInstall -> "Install ${DeveloperIdentity.APP_NAME} v${state.release.versionName}"
                        hasKnownSize -> "Confirm & Auto-Download ($preDownloadSizeText)"
                        else -> "Download & Update Now"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!state.isDownloading) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .claySurface(
                            color = ClayColors.SurfaceWhite,
                            cornerRadius = 24.dp,
                            depth = 5.dp
                        )
                        .clickable { onSkip() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Download Later",
                        style = MaterialTheme.typography.titleSmall,
                        color = ClayColors.TextMuted,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
