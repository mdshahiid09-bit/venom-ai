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
 * Phase 2: 22 Paid-Only Next-Gen Orbs using AGSL RuntimeShader (Android 13+ / API 33+)
 * layered with bespoke multi-layer 60fps Jetpack Compose Canvas renderers and automatic
 * Canvas fallback on Android 8–12 or Ultra Battery Saver low-power mode.
 */
private const val AGSL_ENERGY_CORE_SHADER = """
    uniform float2 iResolution;
    uniform float iTime;
    uniform float iAmp;
    uniform float4 iColorA;
    uniform float4 iColorB;
    uniform float4 iColorC;

    half4 main(float2 fragCoord) {
        float2 uv = (fragCoord - 0.5 * iResolution) / min(iResolution.x, iResolution.y);
        float d = length(uv);
        float angle = atan(uv.y, uv.x);
        float swirl = sin(angle * 4.0 + iTime * 2.2 - d * 9.0) * 0.5 + 0.5;
        float ripple = cos(d * 14.0 - iTime * 3.0 + iAmp * 4.0) * 0.5 + 0.5;
        float mix1 = clamp(swirl * 0.65 + ripple * 0.35, 0.0, 1.0);
        half4 col = mix(half4(iColorA), half4(iColorB), half(mix1));
        col = mix(col, half4(iColorC), half(smoothstep(0.18, 0.52, d)));
        float edge = 1.0 - smoothstep(0.46, 0.50, d);
        return half4(col.rgb * half(edge), half(edge));
    }
"""

private fun DrawScope.drawAgslOrGradientCore(
    center: Offset,
    r: Float,
    phase: Float,
    amp: Float,
    cA: Color,
    cB: Color,
    cC: Color,
    lowPowerMode: Boolean
) {
    val usedAgsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !lowPowerMode && r > 16f) {
        runCatching {
            val shader = RuntimeShader(AGSL_ENERGY_CORE_SHADER)
            shader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("iTime", phase * 0.0174533f)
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
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(cA, cB, cC),
                center = Offset(center.x - r * 0.16f, center.y - r * 0.18f),
                radius = r * 1.15f
            ),
            radius = r,
            center = center
        )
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
    lowPowerMode: Boolean
) {
    when (style) {
        OrbStyle.QUANTUM_SINGULARITY -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFF050510), Color(0xFF311068), Color(0xFF00E5FF), lowPowerMode)
            drawCircle(color = Color(0xFF02030A), radius = r * (0.46f + amp * 0.06f), center = center)
            rotate(degrees = phase * 1.4f, pivot = center) {
                drawOval(
                    brush = Brush.sweepGradient(listOf(Color(0xFF00E5FF), Color(0xFFA855F7), Color(0xFFFF6B00), Color(0xFF00E5FF))),
                    topLeft = Offset(center.x - r * 1.24f, center.y - r * 0.34f),
                    size = Size(r * 2.48f, r * 0.68f),
                    style = Stroke(width = r * (0.08f + amp * 0.05f))
                )
            }
            drawCircle(color = Color(0xFF7DD3FC).copy(alpha = 0.7f), radius = r * 0.50f, center = center, style = Stroke(width = r * 0.03f))
        }

        OrbStyle.CYBERNETIC_TESSERACT -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFF0A192F), Color(0xFF0EA5E9), Color(0xFF1E1B4B), lowPowerMode)
            val outer = r * (0.64f + amp * 0.08f)
            val inner = r * (0.36f + breathe * 0.05f)
            rotate(degrees = phase, pivot = center) {
                drawRect(color = Color(0xFF38BDF8), topLeft = Offset(center.x - outer, center.y - outer), size = Size(outer * 2f, outer * 2f), style = Stroke(width = r * 0.045f))
            }
            rotate(degrees = -phase * 1.5f, pivot = center) {
                drawRect(color = Color(0xFFE0F2FE), topLeft = Offset(center.x - inner, center.y - inner), size = Size(inner * 2f, inner * 2f), style = Stroke(width = r * 0.035f))
            }
            drawCircle(color = Color(0xFF38BDF8).copy(alpha = 0.45f), radius = r * 1.15f, center = center, style = Stroke(width = r * 0.025f))
        }

        OrbStyle.SOLAR_FLARE_CORONA -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFFFF7AD), Color(0xFFFF7B00), Color(0xFF991B1B), lowPowerMode)
            for (i in 0 until 12) {
                val deg = phase + i * 30f
                val rad = deg * (PI / 180.0)
                val flareLen = r * (1.14f + sin((phase * 2f + i * 45f) * PI / 180.0).toFloat() * 0.12f + amp * 0.18f)
                drawLine(
                    color = Color(0xFFFDBA74).copy(alpha = 0.75f),
                    start = Offset(center.x + cos(rad).toFloat() * r * 0.92f, center.y + sin(rad).toFloat() * r * 0.92f),
                    end = Offset(center.x + cos(rad).toFloat() * flareLen, center.y + sin(rad).toFloat() * flareLen),
                    strokeWidth = r * 0.055f,
                    cap = StrokeCap.Round
                )
            }
            drawSpecularSheen(center, r, 0.35f)
        }

        OrbStyle.BIOLUMINESCENT_JELLY -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFF99F6E4), Color(0xFF0D9488), Color(0xFF1E1B4B), lowPowerMode)
            for (i in 0 until 6) {
                val angle = (phase * 0.8f + i * 60f) * PI / 180.0
                val p1 = Offset(center.x + cos(angle).toFloat() * r * 0.45f, center.y + sin(angle).toFloat() * r * 0.45f)
                val p2 = Offset(center.x + cos(angle + 0.4).toFloat() * r * (1.12f + amp * 0.15f), center.y + sin(angle + 0.4).toFloat() * r * (1.12f + amp * 0.15f))
                drawLine(color = Color(0xFF5EEAD4).copy(alpha = 0.65f), start = p1, end = p2, strokeWidth = r * 0.04f, cap = StrokeCap.Round)
                drawCircle(color = Color(0xFFCCFBF1), radius = r * 0.055f, center = p2)
            }
            drawSpecularSheen(center, r, 0.30f)
        }

        OrbStyle.HYPERDRIVE_WARP -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFE0F2FE), Color(0xFF2563EB), Color(0xFF090D1F), lowPowerMode)
            for (i in 0 until 16) {
                val rad = (phase * 1.6f + i * 22.5f) * PI / 180.0
                val innerR = r * (0.35f + ((i % 3) * 0.15f))
                val outerR = r * (1.16f + amp * 0.22f)
                drawLine(
                    color = Color(0xFF93C5FD).copy(alpha = 0.72f),
                    start = Offset(center.x + cos(rad).toFloat() * innerR, center.y + sin(rad).toFloat() * innerR),
                    end = Offset(center.x + cos(rad).toFloat() * outerR, center.y + sin(rad).toFloat() * outerR),
                    strokeWidth = r * 0.03f,
                    cap = StrokeCap.Round
                )
            }
            drawCircle(color = Color.White.copy(alpha = 0.85f), radius = r * (0.18f + amp * 0.08f), center = center)
        }

        OrbStyle.LIQUID_MERCURY -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFF8FAFC), Color(0xFF94A3B8), Color(0xFF1E293B), lowPowerMode)
            val wobble = sin(phase * PI / 90.0).toFloat() * r * (0.06f + amp * 0.08f)
            drawCircle(
                brush = Brush.linearGradient(listOf(Color.White, Color(0xFFCBD5E1), Color(0xFF475569))),
                radius = r * 0.86f,
                center = Offset(center.x + wobble, center.y - wobble * 0.6f)
            )
            drawSpecularSheen(center, r, 0.55f)
            drawCircle(color = Color.White.copy(alpha = 0.55f), radius = r * 1.04f, center = center, style = Stroke(width = r * 0.03f))
        }

        OrbStyle.ARCANE_RUNIC_CIRCLE -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFFDE68A), Color(0xFF7C3AED), Color(0xFF1E103B), lowPowerMode)
            drawCircle(color = Color(0xFFFBBF24), radius = r * 1.14f, center = center, style = Stroke(width = r * 0.035f))
            drawCircle(color = Color(0xFFC4B5FD).copy(alpha = 0.75f), radius = r * 0.86f, center = center, style = Stroke(width = r * 0.025f))
            val tri = Path().apply {
                for (i in 0 until 3) {
                    val a = (phase + i * 120f) * PI / 180.0
                    val x = center.x + cos(a).toFloat() * r * 0.84f
                    val y = center.y + sin(a).toFloat() * r * 0.84f
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(tri, color = Color(0xFFFDE68A).copy(alpha = 0.85f), style = Stroke(width = r * 0.035f))
        }

        OrbStyle.PRISM_REFRACTION -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFFFFFFF), Color(0xFF38BDF8), Color(0xFFEC4899), lowPowerMode)
            rotate(degrees = phase, pivot = center) {
                drawCircle(
                    brush = Brush.sweepGradient(listOf(Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF3B82F6), Color(0xFFA855F7), Color(0xFFEF4444))),
                    radius = r * (1.12f + amp * 0.08f),
                    center = center,
                    style = Stroke(width = r * 0.07f)
                )
            }
            drawSpecularSheen(center, r, 0.45f)
        }

        OrbStyle.LIGHTNING_STORM_CORE -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFE0F2FE), Color(0xFF1D4ED8), Color(0xFF0F172A), lowPowerMode)
            for (i in 0 until 5) {
                val baseA = (phase * 2f + i * 72f) * PI / 180.0
                val midA = baseA + 0.18
                val p0 = center
                val p1 = Offset(center.x + cos(midA).toFloat() * r * 0.55f, center.y + sin(midA).toFloat() * r * 0.55f)
                val p2 = Offset(center.x + cos(baseA).toFloat() * r * (1.14f + amp * 0.16f), center.y + sin(baseA).toFloat() * r * (1.14f + amp * 0.16f))
                drawLine(color = Color(0xFFBAE6FD), start = p0, end = p1, strokeWidth = r * 0.045f, cap = StrokeCap.Round)
                drawLine(color = Color(0xFFFFFFFF), start = p1, end = p2, strokeWidth = r * 0.035f, cap = StrokeCap.Round)
            }
        }

        OrbStyle.SAKURA_VORTEX -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFFFF1F2), Color(0xFFF472B6), Color(0xFF831843), lowPowerMode)
            for (i in 0 until 5) {
                val deg = phase + i * 72f
                rotate(degrees = deg, pivot = center) {
                    drawOval(
                        color = Color(0xFFFBCFE8).copy(alpha = 0.72f),
                        topLeft = Offset(center.x - r * 0.16f, center.y - r * (1.14f + amp * 0.10f)),
                        size = Size(r * 0.32f, r * 0.52f)
                    )
                }
            }
            drawSpecularSheen(center, r, 0.30f)
        }

        OrbStyle.OBSIDIAN_MAGMA -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFFF6B00), Color(0xFF7F1D1D), Color(0xFF09090B), lowPowerMode)
            drawCircle(color = Color(0xFF18181B).copy(alpha = 0.78f), radius = r * 0.78f, center = center)
            for (i in 0 until 6) {
                val a = (phase * 0.4f + i * 60f) * PI / 180.0
                drawLine(
                    color = Color(0xFFFB923C),
                    start = Offset(center.x + cos(a).toFloat() * r * 0.22f, center.y + sin(a).toFloat() * r * 0.22f),
                    end = Offset(center.x + cos(a + 0.15).toFloat() * r * (1.06f + amp * 0.12f), center.y + sin(a + 0.15).toFloat() * r * (1.06f + amp * 0.12f)),
                    strokeWidth = r * 0.04f,
                    cap = StrokeCap.Round
                )
            }
        }

        OrbStyle.NEBULA_SUPERNOVA -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFFDF4FF), Color(0xFFC026D3), Color(0xFF1E1B4B), lowPowerMode)
            rotate(degrees = phase * 0.9f, pivot = center) {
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
            drawCircle(color = Color.White.copy(alpha = 0.9f), radius = r * (0.20f + amp * 0.12f), center = center)
        }

        OrbStyle.NEURAL_SYNAPSE -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFBAE6FD), Color(0xFF4F46E5), Color(0xFF0F172A), lowPowerMode)
            val nodes = List(6) { idx ->
                val a = (phase * 0.7f + idx * 60f) * PI / 180.0
                val dist = r * (0.72f + if (idx % 2 == 0) amp * 0.16f else breathe * 0.08f)
                Offset(center.x + cos(a).toFloat() * dist, center.y + sin(a).toFloat() * dist)
            }
            for (i in nodes.indices) {
                drawLine(color = Color(0xFF38BDF8).copy(alpha = 0.65f), start = center, end = nodes[i], strokeWidth = r * 0.028f)
                drawLine(color = Color(0xFFA5B4FC).copy(alpha = 0.50f), start = nodes[i], end = nodes[(i + 1) % nodes.size], strokeWidth = r * 0.022f)
                drawCircle(color = Color(0xFFE0F2FE), radius = r * 0.075f, center = nodes[i])
            }
        }

        OrbStyle.MATRIX_DIGITAL_RAIN -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFF4ADE80), Color(0xFF15803D), Color(0xFF022C22), lowPowerMode)
            for (col in -2..2) {
                val x = center.x + col * r * 0.28f
                val dropOffset = ((phase * 0.015f + (col + 3) * 0.37f) % 1f) * r * 1.1f - r * 0.55f
                drawLine(
                    color = Color(0xFF86EFAC).copy(alpha = 0.85f),
                    start = Offset(x, center.y + dropOffset - r * 0.24f),
                    end = Offset(x, center.y + dropOffset + r * 0.18f),
                    strokeWidth = r * 0.045f,
                    cap = StrokeCap.Round
                )
            }
            drawCircle(color = Color(0xFF22C55E), radius = r * 1.08f, center = center, style = Stroke(width = r * 0.03f))
        }

        OrbStyle.ARCTIC_DIAMOND -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFFFFFFF), Color(0xFF67E8F9), Color(0xFF0E7490), lowPowerMode)
            val diamond = Path().apply {
                for (i in 0 until 6) {
                    val a = (phase * 0.5f + i * 60f) * PI / 180.0
                    val x = center.x + cos(a).toFloat() * r * (0.94f + amp * 0.08f)
                    val y = center.y + sin(a).toFloat() * r * (0.94f + amp * 0.08f)
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(diamond, color = Color.White.copy(alpha = 0.85f), style = Stroke(width = r * 0.045f))
            drawSpecularSheen(center, r, 0.45f)
        }

        OrbStyle.PHOENIX_REBIRTH -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFFEF08A), Color(0xFFF97316), Color(0xFF9F1239), lowPowerMode)
            for (side in listOf(-1f, 1f)) {
                drawArc(
                    color = Color(0xFFFDE047).copy(alpha = 0.82f),
                    startAngle = if (side < 0) 140f else -40f,
                    sweepAngle = 80f,
                    useCenter = false,
                    topLeft = Offset(center.x - r * 1.24f, center.y - r * 1.08f),
                    size = Size(r * 2.48f, r * 2.16f),
                    style = Stroke(width = r * (0.07f + amp * 0.05f), cap = StrokeCap.Round)
                )
            }
            drawSpecularSheen(center, r, 0.30f)
        }

        OrbStyle.SONAR_ABYSS -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFF22D3EE), Color(0xFF0369A1), Color(0xFF041322), lowPowerMode)
            for (ring in 1..3) {
                val frac = ((phase / 360f) + ring * 0.33f) % 1f
                drawCircle(
                    color = Color(0xFF67E8F9).copy(alpha = (1f - frac) * 0.7f),
                    radius = r * (0.45f + frac * (0.80f + amp * 0.14f)),
                    center = center,
                    style = Stroke(width = r * 0.035f)
                )
            }
        }

        OrbStyle.SYNTHWAVE_SUN -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFFDE047), Color(0xFFEC4899), Color(0xFF4C1D95), lowPowerMode)
            for (band in 1..4) {
                val y = center.y + r * (0.12f + band * 0.18f)
                drawLine(
                    color = Color(0xFF2E1065).copy(alpha = 0.78f),
                    start = Offset(center.x - r * 0.88f, y),
                    end = Offset(center.x + r * 0.88f, y),
                    strokeWidth = r * (0.04f + band * 0.012f)
                )
            }
            drawCircle(color = Color(0xFF38BDF8), radius = r * 1.12f, center = center, style = Stroke(width = r * 0.04f))
        }

        OrbStyle.AUDIO_SPECTRUM_CROWN -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFA7F3D0), Color(0xFF3B82F6), Color(0xFF312E81), lowPowerMode)
            val bars = 24
            for (i in 0 until bars) {
                val rad = (phase * 0.5f + i * (360f / bars)) * PI / 180.0
                val wave = (sin((phase * 3f + i * 35f) * PI / 180.0).toFloat() * 0.5f + 0.5f)
                val len = r * (1.06f + wave * 0.14f + amp * 0.24f)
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
            drawCircle(color = Color(0xFFF59E0B).copy(alpha = 0.35f + amp * 0.25f), radius = r * (1.16f + breathe * 0.06f), center = center)
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFF09090B), Color(0xFF18181B), Color(0xFFF59E0B), lowPowerMode)
            drawCircle(color = Color(0xFF020205), radius = r * 0.84f, center = center)
            rotate(degrees = phase, pivot = center) {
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
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFFFEF3C7), Color(0xFF1E3A8A), Color(0xFF0F172A), lowPowerMode)
            rotate(degrees = phase, pivot = center) {
                drawOval(
                    color = Color(0xFFFCD34D).copy(alpha = 0.85f),
                    topLeft = Offset(center.x - r * 1.18f, center.y - r * 0.54f),
                    size = Size(r * 2.36f, r * 1.08f),
                    style = Stroke(width = r * 0.04f)
                )
            }
            rotate(degrees = -phase * 0.7f + 60f, pivot = center) {
                drawOval(
                    color = Color(0xFF93C5FD).copy(alpha = 0.75f),
                    topLeft = Offset(center.x - r * 1.12f, center.y - r * 0.48f),
                    size = Size(r * 2.24f, r * 0.96f),
                    style = Stroke(width = r * 0.032f)
                )
            }
        }

        OrbStyle.DNA_HELIX_CORE -> {
            drawAgslOrGradientCore(center, r, phase, amp, Color(0xFF6EE7B7), Color(0xFF2563EB), Color(0xFF1E1B4B), lowPowerMode)
            val steps = 8
            for (i in 0 until steps) {
                val t = i.toFloat() / (steps - 1)
                val y = center.y + (t - 0.5f) * r * 1.45f
                val angle = (phase * 1.5f + i * 45f) * PI / 180.0
                val xOff = sin(angle).toFloat() * r * (0.48f + amp * 0.10f)
                val left = Offset(center.x - xOff, y)
                val right = Offset(center.x + xOff, y)
                drawLine(color = Color.White.copy(alpha = 0.55f), start = left, end = right, strokeWidth = r * 0.025f)
                drawCircle(color = Color(0xFF34D399), radius = r * 0.065f, center = left)
                drawCircle(color = Color(0xFF60A5FA), radius = r * 0.065f, center = right)
            }
        }

        else -> {
            drawCircle(color = accent, radius = r, center = center)
        }
    }
}
