package com.venomai.free.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.ui.theme.LocalVenomUiThemeSpec
import com.venomai.free.ui.theme.VenomColors
import kotlin.math.cos
import kotlin.math.sin

private data class WelcomeSuggestionChip(
    @DrawableRes val iconRes: Int,
    val title: String,
    val prompt: String
)

private val defaultWelcomeChips = listOf(
    WelcomeSuggestionChip(
        iconRes = R.drawable.ic_layers,
        title = "Explain this project",
        prompt = "Analyze the current workspace structure and summarize the main modules, entry points, and architecture."
    ),
    WelcomeSuggestionChip(
        iconRes = R.drawable.ic_bolt,
        title = "Fix bugs & run tests",
        prompt = "Inspect recent changes, check for failing tests or compile errors, and propose the cleanest minimal fix."
    ),
    WelcomeSuggestionChip(
        iconRes = R.drawable.ic_spark_dot,
        title = "Design a Compose UI",
        prompt = "Help me build a clean, theme-aware Jetpack Compose screen with smooth animations and proper state handling."
    )
)

/**
 * Empty state & welcome experience for Venom Code.
 * Zero triangles, low-overhead single infinite transition, auto-adapts to every UiDesignTheme.
 */
@Composable
fun VenomCodeWelcomeHero(
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val themeSpec = LocalVenomUiThemeSpec.current
    val isDark = VenomColors.isDarkMode
    val cyan = VenomColors.CyanAccent
    val primaryAccent = VenomColors.VioletAccent
    val cardRadius = themeSpec.cornerRadiusDp.coerceIn(14, 24).dp

    val inf = rememberInfiniteTransition(label = "venomCodeWelcome")
    val driftPhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "particleDrift"
    )
    val glowPulse by inf.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowPulse"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
    ) {
        // Subtle glowing gradient + gentle floating circular particles (ZERO triangles)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val center = Offset(w * 0.5f, h * 0.34f)
            val glowRadius = (minOf(w, h) * 0.62f).coerceAtLeast(120f)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        cyan.copy(alpha = (if (isDark) 0.14f else 0.10f) * glowPulse),
                        primaryAccent.copy(alpha = (if (isDark) 0.06f else 0.05f) * glowPulse),
                        Color.Transparent
                    ),
                    center = center,
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = center
            )

            // 7 subtle floating soft particles
            val seeds = listOf(
                Triple(0.16f, 0.20f, 3.2f),
                Triple(0.84f, 0.18f, 2.6f),
                Triple(0.24f, 0.58f, 2.2f),
                Triple(0.78f, 0.52f, 3.6f),
                Triple(0.50f, 0.14f, 2.0f),
                Triple(0.12f, 0.76f, 2.4f),
                Triple(0.88f, 0.74f, 2.8f)
            )
            seeds.forEachIndexed { idx, (fx, fy, rDp) ->
                val phase = driftPhase + idx * 0.9f
                val px = w * fx + sin(phase) * 14f
                val py = h * fy + cos(phase * 0.8f) * 10f
                val pColor = if (idx % 2 == 0) cyan else primaryAccent
                drawCircle(
                    color = pColor.copy(alpha = if (isDark) 0.24f else 0.18f),
                    radius = rDp * density,
                    center = Offset(px, py)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Glowing circular Venom Code emblem
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                cyan.copy(alpha = if (isDark) 0.26f else 0.18f),
                                VenomColors.GlassFillStrong
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = cyan.copy(alpha = 0.55f * glowPulse),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_spark_dot),
                    contentDescription = "Venom Code",
                    tint = cyan,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "How can Venom Code help you?",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 21.sp,
                    lineHeight = 27.sp
                ),
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Describe your task and let Venom Code handle it.",
                style = MaterialTheme.typography.bodyMedium,
                color = VenomColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 310.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                defaultWelcomeChips.forEach { chip ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(cardRadius))
                            .background(VenomColors.GlassFill.copy(alpha = if (isDark) 0.86f else 0.94f))
                            .border(
                                width = 1.dp,
                                color = VenomColors.GlassBorderSubtle,
                                shape = RoundedCornerShape(cardRadius)
                            )
                            .clickable { onSuggestionClick(chip.prompt) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(cyan.copy(alpha = 0.14f))
                                .border(1.dp, cyan.copy(alpha = 0.30f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = chip.iconRes),
                                contentDescription = null,
                                tint = cyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = chip.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            painter = painterResource(id = R.drawable.ic_arc_chevron_right),
                            contentDescription = null,
                            tint = VenomColors.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}
