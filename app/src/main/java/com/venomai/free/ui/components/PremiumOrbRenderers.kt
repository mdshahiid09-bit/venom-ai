package com.venomai.free.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.venomai.free.data.model.OrbStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Phase 2 (Upgraded v1.0.117): 22 Paid-Only Next-Gen Orbs using cached AGSL RuntimeShader
 * (Android 13+ / API 33+) with exact radius-normalized UVs, monotonic time (zero loop snap),
 * animated Canvas fallback for Android 8–12 / low-power mode, and rich 60fps voice-reactive motion.
 */
private const val AGSL_ENERGY_CORE_SHADER = """
    uniform float2 iCenter;
    uniform float iRadius;
    uniform float iTime;
    uniform float iAmp;
    uniform float4 iColorA;
    uniform float4 iColorB;
    uniform float4 iColorC;

    half4 main(float2 fragCoord) {
        float2 uv = (fragCoord - iCenter) / max(iRadius, 1.0);
        float d = length(uv);
        float angle = atan(uv.y, uv.x);
        float swirl1 = sin(angle * 4.0 + iTime * 2.4 - d * 6.5) * 0.5 + 0.5;
        float swirl2 = cos(angle * 3.0 - iTime * 1.7 + d * 5.0) * 0.5 + 0.5;
        float ripple = cos(d * 10.0 - iTime * 3.8 + iAmp * 5.5) * 0.5 + 0.5;
        float energy = clamp(swirl1 * 0.45 + swirl2 * 0.25 + ripple * 0.30, 0.0, 1.0);
        half4 col = mix(half4(iColorA), half4(iColorB), half(energy));
        col = mix(col, half4(iColorC), half(smoothstep(0.28, 0.96, d)));
        float coreGlow = (1.0 - smoothstep(0.0, 0.48 + iAmp * 0.16, d)) * (0.28 + iAmp * 0.35);
        col.rgb += half3(coreGlow);
        float edge = 1.0 - smoothstep(0.92, 1.0, d);
        return half4(col.rgb * half(edge), half(edge));
    }
"""

internal fun createCachedAgslOrbShader(): Any? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return runCatching { RuntimeShader(AGSL_ENERGY_CORE_SHADER) }.getOrNull()
}

private fun DrawScope.drawAgslOrGradientCore(
    center: Offset,
    r: Float,
    phase: Float,
    timeSec: Float,
    amp: Float,
    cA: Color,
    cB: Color,
    cC: Color,
    lowPowerMode: Boolean,
    cachedShader: Any? = null
) {
    val usedAgsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !lowPowerMode && r > 12f) {
        runCatching {
            val shader = (cachedShader as? RuntimeShader) ?: RuntimeShader(AGSL_ENERGY_CORE_SHADER)
            shader.setFloatUniform("iCenter", center.x, center.y)
            shader.setFloatUniform("iRadius", r.coerceAtLeast(1f))
            shader.setFloatUniform("iTime", timeSec)
            shader.setFloatUniform("iAmp", amp)
            shader.setFloatUniform("iColorA", cA.red, cA.green, cA.blue, cA.alpha)
            shader.setFloatUniform("iColorB", cB.red, cB.green, cB.blue, cB.alpha)
            shader.setFloatUniform("iColorC", cC.red, cC.green, cC.blue, cC.alpha)
            drawCircle(brush = ShaderBrush(shader), radius = r, center = center)
            true
        }.getOrDefault(false)
    } else {
        false
    }

    if (!usedAgsl) {
        // Animated multi-layer Canvas fallback (Android 8–12 or Ultra Battery Saver)
        val driftX = cos(timeSec * 1.4f) * r * 0.14f
        val driftY = sin(timeSec * 1.1f) * r * 0.14f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(cA, cB, cC),
                center = Offset(center.x - r * 0.12f + driftX, center.y - r * 0.14f + driftY),
                radius = r * (1.12f + amp * 0.15f)
            ),
            radius = r,
            center = center
        )
        rotate(degrees = phase * 1.2f, pivot = center) {
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        cA.copy(alpha = 0.28f),
                        Color.Transparent,
                        cB.copy(alpha = 0.34f),
                        Color.Transparent,
                        cA.copy(alpha = 0.28f)
                    ),
                    center = center
                ),
                radius = r * 0.96f,
                center = center
            )
        }
    }
}

private fun DrawScope.drawSpecularSheen(center: Offset, r: Float, alpha: Float = 0.28f) {
    drawOval(
        brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = alpha), Color.Transparent)
        ),
        topLeft = Offset(center.x - r * 0.48f, center.y - r * 0.72f),
        size = Size(r * 0.96f, r * 0.42f)
    )
}

internal fun DrawScope.drawPremiumOrb(
    style: OrbStyle,
    center: Offset,
    r: Float,
    phase: Float,
    breathe: Float,
    amp: Float,
    accent: Color,
    lowPowerMode: Boolean,
    timeSec: Float = phase * 0.0174533f,
    cachedShader: Any? = null
) {
    when (style) {
        OrbStyle.QUANTUM_SINGULARITY -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFF050510), Color(0xFF311068), Color(0xFF00E5FF), lowPowerMode, cachedShader)
            drawCircle(color = Color(0xFF02030A), radius = r * (0.44f + amp * 0.07f), center = center)
            rotate(degrees = phase * 1.4f, pivot = center) {
                drawOval(
                    brush = Brush.sweepGradient(listOf(Color(0xFF00E5FF), Color(0xFFA855F7), Color(0xFFFF6B00), Color(0xFF00E5FF))),
                    topLeft = Offset(center.x - r * 1.24f, center.y - r * 0.34f),
                    size = Size(r * 2.48f, r * 0.68f),
                    style = Stroke(width = r * (0.08f + amp * 0.05f))
                )
            }
            rotate(degrees = -phase * 0.9f + 45f, pivot = center) {
                drawOval(
                    color = Color(0xFF7DD3FC).copy(alpha = 0.50f + amp * 0.3f),
                    topLeft = Offset(center.x - r * 1.12f, center.y - r * 0.24f),
                    size = Size(r * 2.24f, r * 0.48f),
                    style = Stroke(width = r * 0.03f)
                )
            }
            drawCircle(color = Color(0xFF7DD3FC).copy(alpha = 0.75f), radius = r * (0.50f + breathe * 0.04f), center = center, style = Stroke(width = r * 0.03f))
        }

        OrbStyle.CYBERNETIC_TESSERACT -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFF0A192F), Color(0xFF0EA5E9), Color(0xFF1E1B4B), lowPowerMode, cachedShader)
            val outer = r * (0.64f + amp * 0.10f)
            val inner = r * (0.36f + breathe * 0.06f)
            rotate(degrees = phase, pivot = center) {
                drawRect(color = Color(0xFF38BDF8), topLeft = Offset(center.x - outer, center.y - outer), size = Size(outer * 2f, outer * 2f), style = Stroke(width = r * 0.045f))
            }
            rotate(degrees = -phase * 1.5f, pivot = center) {
                drawRect(color = Color(0xFFE0F2FE), topLeft = Offset(center.x - inner, center.y - inner), size = Size(inner * 2f, inner * 2f), style = Stroke(width = r * 0.035f))
            }
            drawCircle(color = Color(0xFF38BDF8).copy(alpha = 0.48f + amp * 0.25f), radius = r * (1.15f + breathe * 0.04f), center = center, style = Stroke(width = r * 0.025f))
        }

        OrbStyle.SOLAR_FLARE_CORONA -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFFFF7AD), Color(0xFFFF7B00), Color(0xFF991B1B), lowPowerMode, cachedShader)
            for (i in 0 until 12) {
                val deg = phase + i * 30f
                val rad = deg * (PI / 180.0)
                val flareLen = r * (1.12f + sin(timeSec * 4.2f + i * 0.9f) * 0.14f + amp * 0.20f)
                drawLine(
                    color = Color(0xFFFDBA74).copy(alpha = 0.78f),
                    start = Offset(center.x + cos(rad).toFloat() * r * 0.90f, center.y + sin(rad).toFloat() * r * 0.90f),
                    end = Offset(center.x + cos(rad).toFloat() * flareLen, center.y + sin(rad).toFloat() * flareLen),
                    strokeWidth = r * 0.055f,
                    cap = StrokeCap.Round
                )
            }
            drawSpecularSheen(center, r, 0.35f)
        }

        OrbStyle.BIOLUMINESCENT_JELLY -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFF99F6E4), Color(0xFF0D9488), Color(0xFF1E1B4B), lowPowerMode, cachedShader)
            for (i in 0 until 6) {
                val angle = (phase * 0.8f + i * 60f) * PI / 180.0
                val sway = sin(timeSec * 3.0f + i * 1.1f) * 0.28
                val p1 = Offset(center.x + cos(angle).toFloat() * r * 0.45f, center.y + sin(angle).toFloat() * r * 0.45f)
                val p2 = Offset(center.x + cos(angle + 0.35 + sway).toFloat() * r * (1.12f + amp * 0.18f), center.y + sin(angle + 0.35 + sway).toFloat() * r * (1.12f + amp * 0.18f))
                drawLine(color = Color(0xFF5EEAD4).copy(alpha = 0.70f), start = p1, end = p2, strokeWidth = r * 0.04f, cap = StrokeCap.Round)
                drawCircle(color = Color(0xFFCCFBF1), radius = r * (0.055f + breathe * 0.02f), center = p2)
            }
            drawSpecularSheen(center, r, 0.30f)
        }

        OrbStyle.HYPERDRIVE_WARP -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFE0F2FE), Color(0xFF2563EB), Color(0xFF090D1F), lowPowerMode, cachedShader)
            // Outer rotating warp ring
            rotate(degrees = -phase * 1.2f, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, Color(0xFF38BDF8), Color(0xFF818CF8), Color.Transparent), center = center),
                    startAngle = 0f,
                    sweepAngle = 250f,
                    useCenter = false,
                    topLeft = Offset(center.x - r * 1.10f, center.y - r * 1.10f),
                    size = Size(r * 2.20f, r * 2.20f),
                    style = Stroke(width = r * 0.05f, cap = StrokeCap.Round)
                )
            }
            // Animated streaming hyperspace star-streaks rushing outward
            for (i in 0 until 16) {
                val rad = (phase * 1.35f + i * 22.5f) * PI / 180.0
                val streakCycle = ((timeSec * 1.35f + i * 0.19f) % 1f)
                val innerR = r * (0.28f + streakCycle * 0.48f)
                val outerR = r * (0.62f + streakCycle * (0.64f + amp * 0.24f))
                drawLine(
                    color = Color(0xFF93C5FD).copy(alpha = (0.35f + (1f - streakCycle) * 0.60f).coerceIn(0.2f, 0.95f)),
                    start = Offset(center.x + cos(rad).toFloat() * innerR, center.y + sin(rad).toFloat() * innerR),
                    end = Offset(center.x + cos(rad).toFloat() * outerR, center.y + sin(rad).toFloat() * outerR),
                    strokeWidth = r * (0.025f + streakCycle * 0.018f),
                    cap = StrokeCap.Round
                )
            }
            drawCircle(color = Color.White.copy(alpha = 0.88f), radius = r * (0.17f + breathe * 0.04f + amp * 0.10f), center = center)
        }

        OrbStyle.LIQUID_MERCURY -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFF8FAFC), Color(0xFF94A3B8), Color(0xFF1E293B), lowPowerMode, cachedShader)
            val wobbleX = cos(timeSec * 2.6f) * r * (0.07f + amp * 0.09f)
            val wobbleY = sin(timeSec * 2.1f) * r * (0.06f + amp * 0.07f)
            drawCircle(
                brush = Brush.linearGradient(listOf(Color.White, Color(0xFFCBD5E1), Color(0xFF475569))),
                radius = r * (0.84f + breathe * 0.03f),
                center = Offset(center.x + wobbleX, center.y + wobbleY)
            )
            drawSpecularSheen(center, r, 0.55f)
            drawCircle(color = Color.White.copy(alpha = 0.55f), radius = r * (1.05f + amp * 0.06f), center = center, style = Stroke(width = r * 0.03f))
        }

        OrbStyle.ARCANE_RUNIC_CIRCLE -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFFDE68A), Color(0xFF7C3AED), Color(0xFF1E103B), lowPowerMode, cachedShader)
            drawCircle(color = Color(0xFFFBBF24), radius = r * (1.14f + amp * 0.06f), center = center, style = Stroke(width = r * 0.035f))
            drawCircle(color = Color(0xFFC4B5FD).copy(alpha = 0.78f), radius = r * 0.86f, center = center, style = Stroke(width = r * 0.025f))
            val tri1 = Path().apply {
                for (i in 0 until 3) {
                    val a = (phase + i * 120f) * PI / 180.0
                    val x = center.x + cos(a).toFloat() * r * 0.84f
                    val y = center.y + sin(a).toFloat() * r * 0.84f
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            val tri2 = Path().apply {
                for (i in 0 until 3) {
                    val a = (-phase * 0.8f + 60f + i * 120f) * PI / 180.0
                    val x = center.x + cos(a).toFloat() * r * 0.68f
                    val y = center.y + sin(a).toFloat() * r * 0.68f
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(tri1, color = Color(0xFFFDE68A).copy(alpha = 0.88f), style = Stroke(width = r * 0.035f))
            drawPath(tri2, color = Color(0xFFC4B5FD).copy(alpha = 0.65f), style = Stroke(width = r * 0.024f))
        }

        OrbStyle.PRISM_REFRACTION -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFFFFFFF), Color(0xFF38BDF8), Color(0xFFEC4899), lowPowerMode, cachedShader)
            rotate(degrees = phase * 1.2f, pivot = center) {
                drawCircle(
                    brush = Brush.sweepGradient(listOf(Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF3B82F6), Color(0xFFA855F7), Color(0xFFEF4444))),
                    radius = r * (1.12f + amp * 0.09f),
                    center = center,
                    style = Stroke(width = r * 0.07f)
                )
            }
            drawSpecularSheen(center, r, 0.45f)
        }

        OrbStyle.LIGHTNING_STORM_CORE -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFE0F2FE), Color(0xFF1D4ED8), Color(0xFF0F172A), lowPowerMode, cachedShader)
            for (i in 0 until 6) {
                val jitter = sin(timeSec * 14f + i * 2.3f) * 0.16
                val baseA = (phase * 1.8f + i * 60f) * PI / 180.0
                val midA = baseA + 0.22 + jitter
                val p0 = center
                val p1 = Offset(center.x + cos(midA).toFloat() * r * 0.56f, center.y + sin(midA).toFloat() * r * 0.56f)
                val p2 = Offset(center.x + cos(baseA).toFloat() * r * (1.14f + amp * 0.20f), center.y + sin(baseA).toFloat() * r * (1.14f + amp * 0.20f))
                drawLine(color = Color(0xFFBAE6FD), start = p0, end = p1, strokeWidth = r * 0.048f, cap = StrokeCap.Round)
                drawLine(color = Color(0xFFFFFFFF), start = p1, end = p2, strokeWidth = r * 0.036f, cap = StrokeCap.Round)
            }
        }

        OrbStyle.SAKURA_VORTEX -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFFFF1F2), Color(0xFFF472B6), Color(0xFF831843), lowPowerMode, cachedShader)
            // Outer swirling sakura petals
            for (i in 0 until 6) {
                val deg = phase * 1.15f + i * 60f
                val pulseOffset = sin(timeSec * 3.0f + i) * r * 0.05f
                rotate(degrees = deg, pivot = center) {
                    drawOval(
                        color = Color(0xFFFBCFE8).copy(alpha = 0.80f),
                        topLeft = Offset(center.x - r * 0.15f, center.y - r * (1.16f + amp * 0.12f) - pulseOffset),
                        size = Size(r * 0.30f, r * 0.48f)
                    )
                }
            }
            // Inner counter-rotating blossom sparkles
            for (i in 0 until 5) {
                val rad = (-phase * 1.4f + i * 72f) * PI / 180.0
                val orbitR = r * (0.74f + breathe * 0.08f)
                drawCircle(
                    color = Color(0xFFFFF1F2).copy(alpha = 0.82f),
                    radius = r * (0.048f + amp * 0.025f),
                    center = Offset(center.x + cos(rad).toFloat() * orbitR, center.y + sin(rad).toFloat() * orbitR)
                )
            }
            drawSpecularSheen(center, r, 0.30f)
        }

        OrbStyle.OBSIDIAN_MAGMA -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFFF6B00), Color(0xFF7F1D1D), Color(0xFF09090B), lowPowerMode, cachedShader)
            drawCircle(color = Color(0xFF18181B).copy(alpha = 0.72f), radius = r * (0.76f - amp * 0.05f), center = center)
            for (i in 0 until 6) {
                val a = (phase * 0.65f + i * 60f) * PI / 180.0
                val glow = 0.65f + sin(timeSec * 3.5f + i) * 0.30f
                drawLine(
                    color = Color(0xFFFB923C).copy(alpha = glow.coerceIn(0.35f, 1f)),
                    start = Offset(center.x + cos(a).toFloat() * r * 0.22f, center.y + sin(a).toFloat() * r * 0.22f),
                    end = Offset(center.x + cos(a + 0.16).toFloat() * r * (1.08f + amp * 0.14f), center.y + sin(a + 0.16).toFloat() * r * (1.08f + amp * 0.14f)),
                    strokeWidth = r * 0.044f,
                    cap = StrokeCap.Round
                )
            }
        }

        OrbStyle.NEBULA_SUPERNOVA -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFFDF4FF), Color(0xFFC026D3), Color(0xFF1E1B4B), lowPowerMode, cachedShader)
            rotate(degrees = phase * 1.1f, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color(0xFF38BDF8), Color(0xFFE879F9), Color(0xFFF43F5E), Color(0xFF38BDF8))),
                    startAngle = 0f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(center.x - r * 1.18f, center.y - r * 1.18f),
                    size = Size(r * 2.36f, r * 2.36f),
                    style = Stroke(width = r * 0.06f, cap = StrokeCap.Round)
                )
            }
            rotate(degrees = -phase * 1.5f, pivot = center) {
                drawArc(
                    color = Color(0xFF38BDF8).copy(alpha = 0.60f),
                    startAngle = 30f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(center.x - r * 0.96f, center.y - r * 0.96f),
                    size = Size(r * 1.92f, r * 1.92f),
                    style = Stroke(width = r * 0.032f, cap = StrokeCap.Round)
                )
            }
            drawCircle(color = Color.White.copy(alpha = 0.92f), radius = r * (0.20f + breathe * 0.04f + amp * 0.12f), center = center)
        }

        OrbStyle.NEURAL_SYNAPSE -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFBAE6FD), Color(0xFF4F46E5), Color(0xFF0F172A), lowPowerMode, cachedShader)
            val nodes = List(6) { idx ->
                val a = (phase * 0.85f + idx * 60f) * PI / 180.0
                val dist = r * (0.72f + if (idx % 2 == 0) amp * 0.18f else breathe * 0.10f)
                Offset(center.x + cos(a).toFloat() * dist, center.y + sin(a).toFloat() * dist)
            }
            for (i in nodes.indices) {
                drawLine(color = Color(0xFF38BDF8).copy(alpha = 0.70f), start = center, end = nodes[i], strokeWidth = r * 0.028f)
                drawLine(color = Color(0xFFA5B4FC).copy(alpha = 0.55f), start = nodes[i], end = nodes[(i + 1) % nodes.size], strokeWidth = r * 0.022f)
                drawCircle(color = Color(0xFFE0F2FE), radius = r * (0.075f + amp * 0.025f), center = nodes[i])
            }
        }

        OrbStyle.MATRIX_DIGITAL_RAIN -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFF4ADE80), Color(0xFF15803D), Color(0xFF022C22), lowPowerMode, cachedShader)
            for (col in -2..2) {
                val x = center.x + col * r * 0.28f
                val dropOffset = ((timeSec * 0.85f + (col + 3) * 0.37f) % 1f) * r * 1.15f - r * 0.58f
                drawLine(
                    color = Color(0xFF86EFAC).copy(alpha = 0.88f),
                    start = Offset(x, center.y + dropOffset - r * 0.24f),
                    end = Offset(x, center.y + dropOffset + r * 0.18f),
                    strokeWidth = r * 0.045f,
                    cap = StrokeCap.Round
                )
            }
            drawCircle(color = Color(0xFF22C55E), radius = r * (1.08f + amp * 0.05f), center = center, style = Stroke(width = r * 0.032f))
        }

        OrbStyle.ARCTIC_DIAMOND -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFFFFFFF), Color(0xFF67E8F9), Color(0xFF0E7490), lowPowerMode, cachedShader)
            val diamond = Path().apply {
                for (i in 0 until 6) {
                    val a = (phase * 0.75f + i * 60f) * PI / 180.0
                    val x = center.x + cos(a).toFloat() * r * (0.94f + amp * 0.09f)
                    val y = center.y + sin(a).toFloat() * r * (0.94f + amp * 0.09f)
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(diamond, color = Color.White.copy(alpha = 0.88f), style = Stroke(width = r * 0.045f))
            drawSpecularSheen(center, r, 0.45f)
        }

        OrbStyle.PHOENIX_REBIRTH -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFFEF08A), Color(0xFFF97316), Color(0xFF9F1239), lowPowerMode, cachedShader)
            val wingFlap = sin(timeSec * 4.0f) * 12f
            for (side in listOf(-1f, 1f)) {
                drawArc(
                    color = Color(0xFFFDE047).copy(alpha = 0.86f),
                    startAngle = if (side < 0) 140f + wingFlap else -40f - wingFlap,
                    sweepAngle = 82f,
                    useCenter = false,
                    topLeft = Offset(center.x - r * 1.24f, center.y - r * 1.08f),
                    size = Size(r * 2.48f, r * 2.16f),
                    style = Stroke(width = r * (0.07f + amp * 0.05f), cap = StrokeCap.Round)
                )
            }
            drawSpecularSheen(center, r, 0.30f)
        }

        OrbStyle.SONAR_ABYSS -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFF22D3EE), Color(0xFF0369A1), Color(0xFF041322), lowPowerMode, cachedShader)
            for (ring in 1..3) {
                val frac = ((timeSec * 0.55f) + ring * 0.33f) % 1f
                drawCircle(
                    color = Color(0xFF67E8F9).copy(alpha = (1f - frac) * 0.78f),
                    radius = r * (0.45f + frac * (0.84f + amp * 0.16f)),
                    center = center,
                    style = Stroke(width = r * 0.036f)
                )
            }
        }

        OrbStyle.SYNTHWAVE_SUN -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFFDE047), Color(0xFFEC4899), Color(0xFF4C1D95), lowPowerMode, cachedShader)
            for (band in 1..4) {
                val scroll = ((timeSec * 0.45f + band * 0.25f) % 1f)
                val y = center.y + r * (0.08f + scroll * 0.78f)
                drawLine(
                    color = Color(0xFF2E1065).copy(alpha = 0.78f),
                    start = Offset(center.x - r * 0.86f, y),
                    end = Offset(center.x + r * 0.86f, y),
                    strokeWidth = r * (0.032f + scroll * 0.05f)
                )
            }
            drawCircle(color = Color(0xFF38BDF8), radius = r * (1.12f + breathe * 0.04f + amp * 0.06f), center = center, style = Stroke(width = r * 0.04f))
        }

        OrbStyle.AUDIO_SPECTRUM_CROWN -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFA7F3D0), Color(0xFF3B82F6), Color(0xFF312E81), lowPowerMode, cachedShader)
            val bars = 24
            for (i in 0 until bars) {
                val rad = (phase * 0.65f + i * (360f / bars)) * PI / 180.0
                val wave = (sin(timeSec * 5.2f + i * 0.7f) * 0.5f + 0.5f)
                val len = r * (1.06f + wave * 0.16f + amp * 0.26f)
                drawLine(
                    color = if (i % 2 == 0) Color(0xFF38BDF8) else Color(0xFFC084FC),
                    start = Offset(center.x + cos(rad).toFloat() * r * 0.94f, center.y + sin(rad).toFloat() * r * 0.94f),
                    end = Offset(center.x + cos(rad).toFloat() * len, center.y + sin(rad).toFloat() * len),
                    strokeWidth = r * 0.042f,
                    cap = StrokeCap.Round
                )
            }
        }

        OrbStyle.VOID_ECLIPSE -> {
            drawCircle(color = Color(0xFFF59E0B).copy(alpha = 0.35f + amp * 0.28f), radius = r * (1.16f + breathe * 0.07f), center = center)
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFF09090B), Color(0xFF18181B), Color(0xFFF59E0B), lowPowerMode, cachedShader)
            drawCircle(color = Color(0xFF020205), radius = r * 0.84f, center = center)
            rotate(degrees = phase * 1.15f, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color(0xFFFEF08A), Color(0xFFF97316), Color.Transparent, Color(0xFFFEF08A))),
                    startAngle = 0f,
                    sweepAngle = 240f,
                    useCenter = false,
                    topLeft = Offset(center.x - r * 0.94f, center.y - r * 0.94f),
                    size = Size(r * 1.88f, r * 1.88f),
                    style = Stroke(width = r * 0.065f, cap = StrokeCap.Round)
                )
            }
        }

        OrbStyle.CELESTIAL_ASTROLABE -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFFFEF3C7), Color(0xFF1E3A8A), Color(0xFF0F172A), lowPowerMode, cachedShader)
            rotate(degrees = phase, pivot = center) {
                drawOval(
                    color = Color(0xFFFCD34D).copy(alpha = 0.86f),
                    topLeft = Offset(center.x - r * 1.18f, center.y - r * 0.54f),
                    size = Size(r * 2.36f, r * 1.08f),
                    style = Stroke(width = r * 0.04f)
                )
            }
            rotate(degrees = -phase * 0.75f + 60f, pivot = center) {
                drawOval(
                    color = Color(0xFF93C5FD).copy(alpha = 0.78f),
                    topLeft = Offset(center.x - r * 1.12f, center.y - r * 0.48f),
                    size = Size(r * 2.24f, r * 0.96f),
                    style = Stroke(width = r * 0.032f)
                )
            }
        }

        OrbStyle.DNA_HELIX_CORE -> {
            drawAgslOrGradientCore(center, r, phase, timeSec, amp, Color(0xFF6EE7B7), Color(0xFF2563EB), Color(0xFF1E1B4B), lowPowerMode, cachedShader)
            val steps = 8
            for (i in 0 until steps) {
                val t = i.toFloat() / (steps - 1)
                val y = center.y + (t - 0.5f) * r * 1.45f
                val angle = (phase * 1.6f + i * 45f) * PI / 180.0
                val xOff = sin(angle).toFloat() * r * (0.48f + amp * 0.12f)
                val left = Offset(center.x - xOff, y)
                val right = Offset(center.x + xOff, y)
                drawLine(color = Color.White.copy(alpha = 0.58f), start = left, end = right, strokeWidth = r * 0.025f)
                drawCircle(color = Color(0xFF34D399), radius = r * 0.065f, center = left)
                drawCircle(color = Color(0xFF60A5FA), radius = r * 0.065f, center = right)
            }
        }

        else -> {
            drawCircle(color = accent, radius = r, center = center)
        }
    }
}
