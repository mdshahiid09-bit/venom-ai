package com.venomai.free.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.BuildConfig
import com.venomai.free.R
import com.venomai.free.config.DeveloperIdentity

@Composable
fun SplashScreen(
    isGirlfriendMode: Boolean = false,
    progress: Float = 0.1f,
    stageLabel: String = "Initializing Venom A.I...."
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.84f,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "splashScale"
    )
    val gfScale by animateFloatAsState(
        targetValue = if (visible) 1f else 1.04f,
        animationSpec = tween(800, easing = FastOutSlowInEasing),
        label = "gfSplashScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(650),
        label = "splashAlpha"
    )
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0.05f, 1f),
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "splashRealProgress"
    )
    val shimmerTransition = rememberInfiniteTransition(label = "splashShimmer")
    val shimmerAlpha by shimmerTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "splashShimmerAlpha"
    )
    val pct = (animatedProgress * 100f).toInt().coerceIn(1, 100)

    if (isGirlfriendMode) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050712))
        ) {
            Image(
                painter = painterResource(id = R.drawable.bg_splash_girlfriend),
                contentDescription = "${DeveloperIdentity.APP_NAME} Companion Splash",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(alpha)
                    .scale(gfScale)
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 14.dp)
                    .widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xA6060916))
                    .border(1.dp, Color(0x4038BDF8), RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .alpha(alpha),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                SplashProgressBarContent(
                    animatedProgress = animatedProgress,
                    shimmerAlpha = shimmerAlpha,
                    pct = pct,
                    stageLabel = stageLabel,
                    versionText = "v${BuildConfig.VERSION_NAME}",
                    accentColors = listOf(Color(0xFF00E5FF), Color(0xFFA855F7), Color(0xFFEC4899))
                )
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF050812),
                        Color(0xFF0A1124),
                        Color(0xFF05070E)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp)
                .alpha(alpha),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.venom_official_logo),
                contentDescription = "${DeveloperIdentity.APP_NAME} Logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(168.dp)
                    .scale(scale)
            )

            Spacer(modifier = Modifier.height(26.dp))

            Text(
                text = DeveloperIdentity.APP_NAME.uppercase(),
                style = MaterialTheme.typography.displaySmall,
                color = Color(0xFFF8FAFC),
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "GEMINI LIVE VOICE ASSISTANT",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF38BDF8),
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.2.sp
            )

            Spacer(modifier = Modifier.height(34.dp))

            Box(modifier = Modifier.widthIn(max = 260.dp)) {
                SplashProgressBarContent(
                    animatedProgress = animatedProgress,
                    shimmerAlpha = shimmerAlpha,
                    pct = pct,
                    stageLabel = stageLabel,
                    versionText = "v${BuildConfig.VERSION_NAME}",
                    accentColors = listOf(Color(0xFF38BDF8), Color(0xFF6366F1), Color(0xFFA855F7))
                )
            }
        }
    }
}

@Composable
private fun SplashProgressBarContent(
    animatedProgress: Float,
    shimmerAlpha: Float,
    pct: Int,
    stageLabel: String,
    versionText: String,
    accentColors: List<Color>
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stageLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFE2E8F0),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "$pct%",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF38BDF8),
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(Color(0x3394A3B8))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress.coerceIn(0.05f, 1f))
                    .height(6.dp)
                    .clip(CircleShape)
                    .alpha(shimmerAlpha)
                    .background(Brush.horizontalGradient(accentColors))
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = versionText,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF94A3B8),
            fontSize = 11.sp
        )
    }
}
