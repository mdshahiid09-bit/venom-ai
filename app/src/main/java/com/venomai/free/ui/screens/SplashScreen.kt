package com.venomai.free.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.BuildConfig
import com.venomai.free.R
import com.venomai.free.config.DeveloperIdentity

@Composable
fun SplashScreen(isGirlfriendMode: Boolean = false) {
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

            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xB3CBD5E1),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
                    .alpha(alpha)
            )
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

            Spacer(modifier = Modifier.height(40.dp))

            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8)
            )
        }
    }
}
