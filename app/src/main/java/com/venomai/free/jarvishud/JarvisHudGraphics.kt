package com.venomai.free.jarvishud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shared chamfered holographic glass card frame reproducing reference images 1 & 2:
 * deep obsidian (#030610) -> midnight navy (#071426), cyan (#00E5FF) -> violet (#9333FF)
 * rim glow, top-edge specular glass reflection, L-brackets, and optional scan sweep.
 */
fun Modifier.jarvisGlassFrame(
    primary: Color,
    secondary: Color,
    accent: Color,
    glassColor: Color,
    glassOpacity: Float,
    cutCornerDp: Dp = 14.dp,
    drawBrackets: Boolean = true,
    scanSweep: Float = -1f,
    ambientBoost: Float = 0f,
    smokedObsidian: Boolean = false
): Modifier = this
    .drawBehind {
        val w = size.width
        val h = size.height
        val cut = cutCornerDp.toPx().coerceAtMost(minOf(w, h) * 0.28f)
        val path = buildHudChamferPath(w, h, cut)

        // Subtle outer neon halo (refined for VisionOS smoked obsidian clarity)
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                listOf(
                    primary.copy(alpha = (if (smokedObsidian) 0.14f else 0.18f + ambientBoost).coerceIn(0f, 0.38f)),
                    secondary.copy(alpha = (if (smokedObsidian) 0.12f else 0.16f + ambientBoost).coerceIn(0f, 0.35f))
                )
            ),
            style = Stroke(width = (if (smokedObsidian) 4.dp else 6.dp).toPx())
        )

        // High-contrast Smoked Obsidian glass fill so underlying icons never bleed through
        val effectiveAlpha = if (smokedObsidian) {
            JarvisHudFloatingLayoutHelper.effectiveFloatingGlassOpacity(glassOpacity)
        } else {
            glassOpacity.coerceIn(0.48f, 0.96f)
        }
        drawPath(
            path = path,
            brush = Brush.verticalGradient(
                if (smokedObsidian) {
                    listOf(
                        Color(0xF00A1120).copy(alpha = effectiveAlpha.coerceAtLeast(0.92f)),
                        Color(0xEB070C17).copy(alpha = effectiveAlpha.coerceAtLeast(0.90f)),
                        Color(0xE6060A14).copy(alpha = effectiveAlpha.coerceAtLeast(0.90f))
                    )
                } else {
                    listOf(
                        Color(0xFF0E1D34).copy(alpha = (effectiveAlpha * 0.94f).coerceIn(0.45f, 0.95f)),
                        glassColor.copy(alpha = effectiveAlpha),
                        Color(0xFF030610).copy(alpha = (effectiveAlpha * 0.97f).coerceIn(0.55f, 0.96f))
                    )
                }
            )
        )

        // Delicate cyan/violet top sheen
        drawCircle(
            brush = Brush.radialGradient(
                listOf(primary.copy(alpha = (if (smokedObsidian) 0.08f else 0.13f) + ambientBoost * 0.3f), Color.Transparent),
                center = Offset(w * 0.18f, h * 0.08f),
                radius = w * 0.56f
            ),
            center = Offset(w * 0.18f, h * 0.08f),
            radius = w * 0.56f
        )
        drawCircle(
            brush = Brush.radialGradient(
                listOf(secondary.copy(alpha = if (smokedObsidian) 0.09f else 0.14f), Color.Transparent),
                center = Offset(w * 0.86f, h * 0.88f),
                radius = w * 0.54f
            ),
            center = Offset(w * 0.86f, h * 0.88f),
            radius = w * 0.54f
        )

        // Faint technical dot-grid overlay (skipped on smoked obsidian for clean flagship look)
        if (!smokedObsidian && drawBrackets && h > 90.dp.toPx()) {
            val step = 18.dp.toPx()
            var x = step
            while (x < w - step * 0.4f) {
                var y = step
                while (y < h - step * 0.4f) {
                    drawCircle(primary.copy(alpha = 0.045f), 0.9.dp.toPx(), Offset(x, y))
                    y += step
                }
                x += step
            }
        }

        // Crisp 1dp gradient neon stroke (#00E5FF -> #7C3AED -> #00E5FF)
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                if (smokedObsidian) {
                    listOf(Color(0xCC00E5FF), Color(0xBB7C3AED), Color(0xCC00E5FF))
                } else {
                    listOf(primary, accent, secondary)
                },
                start = Offset.Zero,
                end = Offset(w, h)
            ),
            style = Stroke(width = (if (smokedObsidian) 1.dp else 1.2.dp).toPx())
        )

        // Bright top specular rim sheen
        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent)
            ),
            start = Offset(cut, 1.dp.toPx()),
            end = Offset(w - cut, 1.dp.toPx()),
            strokeWidth = 1.1.dp.toPx()
        )

        // Corner L-brackets
        if (drawBrackets) {
            val bl = 11.dp.toPx()
            val bw = 2.dp.toPx()
            drawLine(primary, Offset(0f, 0f), Offset(bl, 0f), bw, StrokeCap.Square)
            drawLine(primary, Offset(0f, 0f), Offset(0f, bl), bw, StrokeCap.Square)
            drawLine(secondary, Offset(w, h), Offset(w - bl, h), bw, StrokeCap.Square)
            drawLine(secondary, Offset(w, h), Offset(w, h - bl), bw, StrokeCap.Square)
            drawLine(accent.copy(alpha = 0.9f), Offset(0f, h - cut), Offset(cut, h), 1.8.dp.toPx(), StrokeCap.Square)
        }
    }
    .drawWithContent {
        drawContent()
        if (scanSweep in 0f..1f) {
            val y = size.height * scanSweep
            val band = 42.dp.toPx().coerceAtMost(size.height)
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.Transparent, primary.copy(alpha = 0.06f), Color.Transparent),
                    startY = (y - band / 2f).coerceAtLeast(0f),
                    endY = (y + band / 2f).coerceAtMost(size.height)
                ),
                topLeft = Offset(0f, (y - band / 2f).coerceAtLeast(0f)),
                size = Size(size.width, band)
            )
        }
    }

private fun buildHudChamferPath(w: Float, h: Float, cut: Float): Path = Path().apply {
    moveTo(0f, 0f)
    lineTo(w - cut, 0f)
    lineTo(w, cut)
    lineTo(w, h)
    lineTo(cut, h)
    lineTo(0f, h - cut)
    close()
}

/**
 * Reference Image 1 centerpiece: 3D beveled metallic V-shaped triangular Arc Reactor shield
 * inside concentric rotating precision tick dials, energy wisps, and floating micro-particles.
 */
@Composable
fun ArcReactorVEmblemCore(
    size: Dp,
    primary: Color,
    secondary: Color,
    accent: Color,
    rotationAngleDeg: Float,
    pulse: Float,
    showAzimuthDials: Boolean = true,
    showParticles: Boolean = true,
    voiceLevelProvider: () -> Float = { 0.2f },
    modifier: Modifier = Modifier
) {
        // Pre-remember TextStyle to avoid per-frame allocations inside Canvas
        val labelStyle = remember(accent) {
            TextStyle(
                color = accent.copy(alpha = 0.72f),
                fontSize = 7.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium
            )
        }
        val textMeasurer = rememberTextMeasurer()
    Canvas(modifier = modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = this.size.minDimension * 0.46f
        val amp = voiceLevelProvider().coerceIn(0.06f, 1f)

        // Outer ambient volumetric cyan-violet aura
        drawCircle(
            brush = Brush.radialGradient(
                listOf(
                    primary.copy(alpha = 0.28f + amp * 0.16f),
                    secondary.copy(alpha = 0.18f + pulse * 0.08f),
                    Color.Transparent
                ),
                center = c,
                radius = r * 1.18f
            ),
            center = c,
            radius = r * 1.18f
        )

        if (showAzimuthDials) {
            // Horizontal plasma wisps (subtle cyan-violet streaks)
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, primary.copy(alpha = 0.48f), Color.White.copy(alpha = 0.25f), secondary.copy(alpha = 0.52f), Color.Transparent)
                ),
                start = Offset(c.x - r * 1.12f, c.y),
                end = Offset(c.x + r * 1.12f, c.y),
                strokeWidth = (2.2f + amp * 3.5f).dp.toPx(),
                cap = StrokeCap.Round
            )

            // Outer thin bracket rings with degree ticks
            val outerR = r * 0.96f
            drawArc(
                color = primary.copy(alpha = 0.45f),
                startAngle = 128f,
                sweepAngle = 104f,
                useCenter = false,
                topLeft = Offset(c.x - outerR, c.y - outerR),
                size = Size(outerR * 2f, outerR * 2f),
                style = Stroke(1.3.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = secondary.copy(alpha = 0.50f),
                startAngle = -52f,
                sweepAngle = 104f,
                useCenter = false,
                topLeft = Offset(c.x - outerR, c.y - outerR),
                size = Size(outerR * 2f, outerR * 2f),
                style = Stroke(1.3.dp.toPx(), cap = StrokeCap.Round)
            )

            // Azimuth markers matching Ref Image 1 (80, 75, 60 / 10, 15, 25)
            val labels = listOf(
                215.0 to "80", 180.0 to "75", 145.0 to "60",
                -35.0 to "10", 0.0 to "15", 35.0 to "25"
            )
            val labelR = r * 1.04f
            labels.forEach { (deg, txt) ->
                val rad = deg * PI / 180.0
                val tx = c.x + (cos(rad) * labelR).toFloat() - 5.dp.toPx()
                val ty = c.y + (sin(rad) * labelR).toFloat() - 4.dp.toPx()
                if (tx in 0f..this.size.width - 12.dp.toPx() && ty in 0f..this.size.height - 10.dp.toPx()) {
                    drawText(textMeasurer, txt, Offset(tx, ty), labelStyle)
                }
            }

            // Rotating precision tick dial ring
            val tickCount = 48
            for (i in 0 until tickCount) {
                val deg = i * (360f / tickCount) + rotationAngleDeg * 0.25f
                val rad = deg * PI / 180.0
                val inner = if (i % 4 == 0) r * 0.73f else r * 0.77f
                val outer = r * 0.83f
                drawLine(
                    color = if (i % 6 == 0) accent.copy(alpha = 0.85f) else primary.copy(alpha = 0.34f),
                    start = Offset(c.x + (cos(rad) * inner).toFloat(), c.y + (sin(rad) * inner).toFloat()),
                    end = Offset(c.x + (cos(rad) * outer).toFloat(), c.y + (sin(rad) * outer).toFloat()),
                    strokeWidth = if (i % 4 == 0) 1.5.dp.toPx() else 0.8.dp.toPx()
                )
            }
        }

        // Counter-rotating cyan & violet segmented energy rings
        rotate(degrees = rotationAngleDeg, pivot = c) {
            val midR = r * 0.72f
            val tl = Offset(c.x - midR, c.y - midR)
            val sz = Size(midR * 2f, midR * 2f)
            for (s in 0..2) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(primary, accent, secondary, primary)),
                    startAngle = s * 120f + 8f,
                    sweepAngle = 82f,
                    useCenter = false,
                    topLeft = tl,
                    size = sz,
                    style = Stroke((if (showAzimuthDials) 2.6f else 1.8f).dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        rotate(degrees = -rotationAngleDeg * 1.35f, pivot = c) {
            val innerR = r * 0.60f
            val tl = Offset(c.x - innerR, c.y - innerR)
            val sz = Size(innerR * 2f, innerR * 2f)
            drawArc(
                color = secondary.copy(alpha = 0.88f),
                startAngle = 20f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = tl,
                size = sz,
                style = Stroke((if (showAzimuthDials) 2.2f else 1.5f).dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = primary.copy(alpha = 0.85f),
                startAngle = 200f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = tl,
                size = sz,
                style = Stroke((if (showAzimuthDials) 2.2f else 1.5f).dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Floating sine-wave cyan/violet micro-particles
        if (showParticles) {
            val phaseRad = rotationAngleDeg * PI / 180.0
            for (p in 0 until 18) {
                val baseAngle = (p * 20.0) * PI / 180.0 + phaseRad * (if (p % 2 == 0) 0.45 else -0.35)
                val orbit = r * (0.64f + 0.34f * abs(sin(phaseRad * 0.6 + p * 0.9)).toFloat())
                val px = c.x + (cos(baseAngle) * orbit).toFloat()
                val py = c.y + (sin(baseAngle) * orbit).toFloat()
                val pColor = if (p % 2 == 0) primary else secondary
                val pSize = (1.1f + (p % 3) * 0.65f + amp * 0.6f).dp.toPx()
                drawCircle(pColor.copy(alpha = 0.72f), pSize, Offset(px, py))
            }
        }

        // 3D beveled metallic triangular V-shaped Arc Reactor shield
        val s = r * (0.50f + amp * 0.04f + pulse * 0.02f)
        val outerTri = Path().apply {
            moveTo(c.x - s * 0.96f, c.y - s * 0.56f)
            lineTo(c.x + s * 0.96f, c.y - s * 0.56f)
            lineTo(c.x, c.y + s * 1.04f)
            close()
        }
        drawPath(
            path = outerTri,
            brush = Brush.linearGradient(
                listOf(Color(0xFFDCEBFF), Color(0xFF5D7694), Color(0xFF1A2940)),
                start = Offset(c.x - s, c.y - s * 0.6f),
                end = Offset(c.x + s, c.y + s)
            )
        )
        drawPath(
            path = outerTri,
            brush = Brush.linearGradient(listOf(primary, Color.White, secondary)),
            style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round)
        )

        // Recessed inner obsidian triangular bevel
        val midTri = Path().apply {
            moveTo(c.x - s * 0.70f, c.y - s * 0.40f)
            lineTo(c.x + s * 0.70f, c.y - s * 0.40f)
            lineTo(c.x, c.y + s * 0.76f)
            close()
        }
        drawPath(midTri, Color(0xFF06101F))
        drawPath(
            path = midTri,
            brush = Brush.linearGradient(listOf(accent, secondary, primary)),
            style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round)
        )

        // Inner glowing cyan-violet energy channels (forming the iconic V cutout)
        val vPath = Path().apply {
            moveTo(c.x - s * 0.44f, c.y - s * 0.24f)
            lineTo(c.x, c.y + s * 0.50f)
            lineTo(c.x + s * 0.44f, c.y - s * 0.24f)
        }
        drawPath(
            path = vPath,
            brush = Brush.linearGradient(listOf(primary, Color.White, secondary)),
            style = Stroke(width = (3.2f + amp * 1.4f).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Radiant inner triangular Arc core
        val coreTri = Path().apply {
            moveTo(c.x - s * 0.24f, c.y - s * 0.14f)
            lineTo(c.x + s * 0.24f, c.y - s * 0.14f)
            lineTo(c.x, c.y + s * 0.26f)
            close()
        }
        drawPath(
            path = coreTri,
            brush = Brush.radialGradient(
                listOf(Color.White, accent, primary.copy(alpha = 0.8f)),
                center = Offset(c.x, c.y),
                radius = s * 0.34f
            )
        )
    }
}

/**
 * Hardware-accelerated rotating 3D Earth Globe rendered mathematically via spherical projection.
 * Plots latitude/longitude wireframe, simplified continent silhouettes, orbital satellite rings,
 * optional radar sweep wedge, and a live target pulse at the user's real GPS (lat, lon).
 */
@Composable
fun HolographicEarthGlobe3D(
    size: Dp,
    primary: Color,
    secondary: Color,
    accent: Color,
    rotationDeg: Float,
    pulse: Float,
    targetLat: Double? = null,
    targetLon: Double? = null,
    showRadarSweep: Boolean = true,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = this.size.minDimension * 0.37f
        val rotRad = (rotationDeg * PI / 180.0)
        // Center globe gently around India/user's longitude offset so local continent is visible
        val baseLonDeg = targetLon ?: 77.2
        val baseLonRad = baseLonDeg * PI / 180.0

        // Outer Fresnel atmosphere glow
        drawCircle(
            brush = Brush.radialGradient(
                listOf(primary.copy(alpha = 0.26f), secondary.copy(alpha = 0.14f), Color.Transparent),
                center = c,
                radius = r * 1.42f
            ),
            center = c,
            radius = r * 1.42f
        )

        // Optional radar compass ticks around globe (Ref Image 2 Card 3)
        if (showRadarSweep) {
            val dialR = r * 1.24f
            drawCircle(primary.copy(alpha = 0.24f), dialR, c, style = Stroke(1.dp.toPx()))
            for (i in 0 until 36) {
                val rad = i * 10.0 * PI / 180.0
                val inner = if (i % 3 == 0) dialR - 6.dp.toPx() else dialR - 3.dp.toPx()
                drawLine(
                    color = primary.copy(alpha = if (i % 3 == 0) 0.58f else 0.24f),
                    start = Offset(c.x + (cos(rad) * inner).toFloat(), c.y + (sin(rad) * inner).toFloat()),
                    end = Offset(c.x + (cos(rad) * dialR).toFloat(), c.y + (sin(rad) * dialR).toFloat()),
                    strokeWidth = 0.9.dp.toPx()
                )
            }
            // Diagonal rotating radar sweep wedge
            rotate(degrees = rotationDeg * 1.6f, pivot = c) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, primary.copy(alpha = 0.34f), secondary.copy(alpha = 0.22f), Color.Transparent)),
                    startAngle = 0f,
                    sweepAngle = 68f,
                    useCenter = true,
                    topLeft = Offset(c.x - dialR, c.y - dialR),
                    size = Size(dialR * 2f, dialR * 2f)
                )
            }
        }

        // Translucent dark sphere body
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFF0E334D).copy(alpha = 0.85f), Color(0xFF071628).copy(alpha = 0.92f), Color(0xFF030812)),
                center = Offset(c.x - r * 0.24f, c.y - r * 0.24f),
                radius = r * 1.25f
            ),
            center = c,
            radius = r
        )

        fun project(latDeg: Double, lonDeg: Double): Pair<Offset, Double> {
            val phi = latDeg * PI / 180.0
            val theta = (lonDeg * PI / 180.0) - baseLonRad + sin(rotRad * 0.5) * 0.45
            val tilt = 0.28 // slight 3D tilt revealing northern hemisphere clearly
            val x = cos(phi) * sin(theta)
            val y0 = sin(phi)
            val z0 = cos(phi) * cos(theta)
            val y = y0 * cos(tilt) - z0 * sin(tilt)
            val z = y0 * sin(tilt) + z0 * cos(tilt)
            return Offset(c.x + (x * r).toFloat(), c.y - (y * r).toFloat()) to z
        }

        // Smooth horizon-faded dot-matrix spherical shell + latitude/longitude wireframe
        for (lat in -60..60 step 15) {
            var lon = -180
            while (lon < 180) {
                val (pt, z) = project(lat.toDouble(), lon.toDouble())
                if (z > 0.05) {
                    val horizonAlpha = (z * z * 0.42).toFloat().coerceIn(0.06f, 0.45f)
                    drawCircle(
                        color = primary.copy(alpha = horizonAlpha),
                        radius = (0.75f + z.toFloat() * 0.55f).dp.toPx(),
                        center = pt
                    )
                }
                lon += 12
            }
        }
        for (lat in listOf(-30.0, 0.0, 30.0)) {
            var prev: Offset? = null
            var lon = -180.0
            while (lon <= 180.0) {
                val (pt, z) = project(lat, lon)
                if (z >= 0.0 && prev != null) {
                    drawLine(primary.copy(alpha = 0.14f + (z * 0.14).toFloat()), prev, pt, 0.7.dp.toPx())
                }
                prev = if (z >= 0.0) pt else null
                lon += 12.0
            }
        }
        for (m in -120..180 step 60) {
            var prev: Offset? = null
            var lat = -80.0
            while (lat <= 80.0) {
                val (pt, z) = project(lat, m.toDouble())
                if (z >= 0.0 && prev != null) {
                    drawLine(primary.copy(alpha = 0.12f + (z * 0.12).toFloat()), prev, pt, 0.7.dp.toPx())
                }
                prev = if (z >= 0.0) pt else null
                lat += 10.0
            }
        }

        // Simplified real-world glowing continent polygons
        SIMPLIFIED_CONTINENTS.forEach { poly ->
            var prev: Offset? = null
            poly.forEach { (lat, lon) ->
                val (pt, z) = project(lat, lon)
                if (z >= -0.05) {
                    val prevPt = prev
                    if (prevPt != null) {
                        drawLine(
                            color = accent.copy(alpha = (0.36f + z * 0.45f).toFloat().coerceIn(0.18f, 0.85f)),
                            start = prevPt,
                            end = pt,
                            strokeWidth = 1.3.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    prev = pt
                } else {
                    prev = null
                }
            }
        }

        // Crisp spherical Fresnel rim
        drawCircle(
            brush = Brush.linearGradient(listOf(primary, accent, secondary)),
            radius = r,
            center = c,
            style = Stroke(1.6.dp.toPx())
        )

        // Inclined dual orbital satellite rings
        rotate(degrees = -14f, pivot = c) {
            drawOval(
                color = primary.copy(alpha = 0.48f),
                topLeft = Offset(c.x - r * 1.32f, c.y - r * 0.34f),
                size = Size(r * 2.64f, r * 0.68f),
                style = Stroke(1.dp.toPx())
            )
        }
        rotate(degrees = 16f, pivot = c) {
            drawOval(
                color = secondary.copy(alpha = 0.36f),
                topLeft = Offset(c.x - r * 1.18f, c.y - r * 0.42f),
                size = Size(r * 2.36f, r * 0.84f),
                style = Stroke(0.9.dp.toPx())
            )
        }

        // Real GPS target beacon dot (plotted mathematically at user's actual coordinates)
        if (targetLat != null && targetLon != null) {
            val (blip, z) = project(targetLat, targetLon)
            if (z >= -0.1) {
                drawCircle(primary.copy(alpha = 0.32f * (1f - pulse * 0.4f)), (5f + pulse * 8f).dp.toPx(), blip)
                drawCircle(accent.copy(alpha = 0.85f), 4.dp.toPx(), blip, style = Stroke(1.3.dp.toPx()))
                drawCircle(Color.White, 2.6.dp.toPx(), blip)
            }
        } else {
            // Subtle center standby pulse when awaiting GPS fix
            drawCircle(primary.copy(alpha = 0.25f * (1f - pulse * 0.4f)), (6f + pulse * 6f).dp.toPx(), c)
        }
    }
}

private val SIMPLIFIED_CONTINENTS: List<List<Pair<Double, Double>>> = listOf(
    // Eurasia & India
    listOf(
        10.0 to 77.0, 22.0 to 68.0, 28.0 to 72.0, 26.0 to 89.0, 16.0 to 81.0, 8.0 to 77.0,
        22.0 to 92.0, 14.0 to 101.0, 22.0 to 114.0, 31.0 to 122.0, 40.0 to 120.0, 52.0 to 140.0,
        66.0 to 140.0, 70.0 to 95.0, 68.0 to 50.0, 60.0 to 25.0, 52.0 to 4.0, 40.0 to -9.0,
        36.0 to 14.0, 41.0 to 29.0, 32.0 to 35.0, 24.0 to 58.0, 26.0 to 50.0, 28.0 to 62.0, 22.0 to 68.0
    ),
    // Africa
    listOf(
        35.0 to -6.0, 32.0 to 15.0, 31.0 to 32.0, 12.0 to 44.0, 10.0 to 51.0, -5.0 to 40.0,
        -25.0 to 34.0, -34.0 to 20.0, -18.0 to 12.0, 5.0 to 8.0, 6.0 to -10.0, 18.0 to -16.0, 35.0 to -6.0
    ),
    // Australia
    listOf(
        -12.0 to 130.0, -18.0 to 146.0, -32.0 to 152.0, -37.0 to 140.0, -34.0 to 115.0, -21.0 to 115.0, -12.0 to 130.0
    ),
    // North America
    listOf(
        70.0 to -160.0, 60.0 to -110.0, 50.0 to -65.0, 30.0 to -81.0, 20.0 to -96.0, 10.0 to -84.0,
        24.0 to -110.0, 40.0 to -124.0, 58.0 to -136.0, 70.0 to -160.0
    ),
    // South America
    listOf(
        10.0 to -74.0, 2.0 to -50.0, -14.0 to -39.0, -34.0 to -54.0, -52.0 to -68.0, -20.0 to -70.0, 10.0 to -74.0
    )
)

/**
 * Reference Image 2 Card 1: Animated 3D Isometric AI processor chip with glowing circuit pins.
 */
@Composable
fun IsometricAiChip3D(
    size: Dp,
    primary: Color,
    secondary: Color,
    accent: Color,
    pulse: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val rx = this.size.width * 0.36f
        val ry = this.size.height * 0.22f

        // Glowing pins radiating out from diamond edges
        for (i in -2..2) {
            val t = i * 0.28f
            val pinLen = 8.dp.toPx()
            val alpha = 0.45f + 0.35f * abs(sin(pulse * PI.toFloat() + i))
            // Upper-right edge pins
            val p1 = Offset(c.x + rx * t + rx * 0.5f, c.y + ry * t - ry * 0.5f)
            drawLine(primary.copy(alpha = alpha), p1, Offset(p1.x + pinLen, p1.y - pinLen * 0.55f), 1.4.dp.toPx(), StrokeCap.Round)
            // Lower-left edge pins
            val p2 = Offset(c.x + rx * t - rx * 0.5f, c.y + ry * t + ry * 0.5f)
            drawLine(secondary.copy(alpha = alpha), p2, Offset(p2.x - pinLen, p2.y + pinLen * 0.55f), 1.4.dp.toPx(), StrokeCap.Round)
        }

        // 3D base slab thickness
        val depth = 7.dp.toPx()
        val bottomDiamond = Path().apply {
            moveTo(c.x, c.y - ry + depth)
            lineTo(c.x + rx, c.y + depth)
            lineTo(c.x, c.y + ry + depth)
            lineTo(c.x - rx, c.y + depth)
            close()
        }
        drawPath(bottomDiamond, Brush.horizontalGradient(listOf(secondary.copy(alpha = 0.55f), primary.copy(alpha = 0.55f))))

        // Top glossy chip face
        val topDiamond = Path().apply {
            moveTo(c.x, c.y - ry)
            lineTo(c.x + rx, c.y)
            lineTo(c.x, c.y + ry)
            lineTo(c.x - rx, c.y)
            close()
        }
        drawPath(topDiamond, Brush.linearGradient(listOf(Color(0xFF0A243C), Color(0xFF1A1438))))
        drawPath(topDiamond, Brush.linearGradient(listOf(primary, accent, secondary)), style = Stroke(1.6.dp.toPx(), join = StrokeJoin.Round))

        // Inner glowing core die
        val coreDiamond = Path().apply {
            moveTo(c.x, c.y - ry * 0.48f)
            lineTo(c.x + rx * 0.48f, c.y)
            lineTo(c.x, c.y + ry * 0.48f)
            lineTo(c.x - rx * 0.48f, c.y)
            close()
        }
        drawPath(coreDiamond, Brush.radialGradient(listOf(primary.copy(alpha = 0.55f + pulse * 0.25f), secondary.copy(alpha = 0.25f)), c, rx * 0.5f))
        drawPath(coreDiamond, Color.White.copy(alpha = 0.85f), style = Stroke(1.2.dp.toPx()))
    }
}

/**
 * Dimensional holographic weather glyph with animated particle rain/sun/snow matched to real WMO code.
 */
@Composable
fun HolographicWeatherRainGlyph(
    kind: JarvisWeatherKind,
    size: Dp,
    primary: Color,
    secondary: Color,
    phase: Float,
    isNight: Boolean = false,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        if (kind == JarvisWeatherKind.CLEAR || kind == JarvisWeatherKind.PARTLY_CLOUDY) {
            if (isNight) {
                // Glowing crescent moon + subtle stars for 19:00–05:59 local time
                val moonC = Offset(w * 0.58f, h * 0.34f)
                val moonR = w * 0.18f
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFF9CE8FF).copy(alpha = 0.50f), secondary.copy(alpha = 0.18f), Color.Transparent), moonC, w * 0.34f),
                    w * 0.34f,
                    moonC
                )
                drawCircle(Color(0xFFEAF7FF), moonR, moonC)
                drawCircle(Color(0xFF071426), moonR * 0.84f, Offset(moonC.x + moonR * 0.42f, moonC.y - moonR * 0.18f))
                drawCircle(Color.White.copy(alpha = 0.85f), 1.3.dp.toPx(), Offset(w * 0.24f, h * 0.22f))
                drawCircle(primary.copy(alpha = 0.78f), 1.1.dp.toPx(), Offset(w * 0.78f, h * 0.18f))
                drawCircle(secondary.copy(alpha = 0.72f), 1.0.dp.toPx(), Offset(w * 0.34f, h * 0.16f))
            } else {
                val sunCenter = Offset(w * 0.58f, h * 0.34f)
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFFFE57F).copy(alpha = 0.72f), primary.copy(alpha = 0.20f), Color.Transparent), sunCenter, w * 0.30f),
                    w * 0.30f,
                    sunCenter
                )
                drawCircle(Color(0xFFFFF3C4), w * 0.14f, sunCenter)
            }
        }

        if (kind != JarvisWeatherKind.CLEAR) {
            val cloud = Path().apply {
                moveTo(w * 0.20f, h * 0.62f)
                cubicTo(w * 0.08f, h * 0.62f, w * 0.10f, h * 0.38f, w * 0.29f, h * 0.38f)
                cubicTo(w * 0.34f, h * 0.20f, w * 0.60f, h * 0.22f, w * 0.64f, h * 0.40f)
                cubicTo(w * 0.82f, h * 0.40f, w * 0.84f, h * 0.62f, w * 0.66f, h * 0.62f)
                close()
            }
            drawPath(cloud, Brush.verticalGradient(listOf(Color(0xFFB3E5FC).copy(alpha = 0.52f), secondary.copy(alpha = 0.30f))))
            drawPath(cloud, Brush.horizontalGradient(listOf(primary, secondary)), style = Stroke(1.6.dp.toPx(), join = StrokeJoin.Round))
        }

        if (kind == JarvisWeatherKind.RAIN || kind == JarvisWeatherKind.STORM) {
            for (i in 0 until 6) {
                val progress = ((phase / (2f * PI.toFloat())) + i * 0.19f) % 1f
                val dx = w * (0.24f + i * 0.10f)
                val yStart = h * (0.64f + progress * 0.26f)
                drawLine(
                    color = lerp(primary, secondary, i / 5f).copy(alpha = (1f - progress).coerceIn(0.2f, 0.95f)),
                    start = Offset(dx, yStart),
                    end = Offset(dx - 2.dp.toPx(), yStart + 5.dp.toPx()),
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        if (kind == JarvisWeatherKind.STORM) {
            val bolt = Path().apply {
                moveTo(w * 0.50f, h * 0.56f)
                lineTo(w * 0.42f, h * 0.72f)
                lineTo(w * 0.50f, h * 0.72f)
                lineTo(w * 0.44f, h * 0.90f)
            }
            drawPath(bolt, Color(0xFFFFD54F), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (kind == JarvisWeatherKind.SNOW) {
            for (i in 0 until 5) {
                val progress = ((phase / (2f * PI.toFloat())) + i * 0.21f) % 1f
                val x = w * (0.24f + i * 0.12f) + sin(progress * 6f + i) * 3.dp.toPx()
                val y = h * (0.66f + progress * 0.26f)
                drawCircle(Color.White.copy(alpha = 1f - progress * 0.5f), 2.dp.toPx(), Offset(x, y))
            }
        }
    }
}

/**
 * Dual-channel symmetrical cyan-to-violet audio frequency visualizer (Ref Image 1 header & voice portal).
 */
@Composable
fun DualChannelVoiceWaveform(
    primary: Color,
    secondary: Color,
    phase: Float,
    barCount: Int = 28,
    height: Dp = 30.dp,
    voiceLevelProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val gap = size.width / barCount
        val cy = size.height / 2f
        val amp = voiceLevelProvider().coerceIn(0.08f, 1f)
        for (i in 0 until barCount) {
            val norm = abs((i - (barCount - 1) / 2f) / (barCount / 2f))
            val env = (1f - norm * 0.78f).coerceIn(0.14f, 1f)
            val wave = abs(sin(phase * 1.4f + i * 0.55f))
            val bh = (size.height * (0.14f + 0.80f * amp * env * (0.35f + 0.65f * wave))).coerceAtLeast(2.5.dp.toPx())
            val x = i * gap + gap * 0.5f
            val col = lerp(primary, secondary, i.toFloat() / (barCount - 1).coerceAtLeast(1))
            drawLine(
                color = col.copy(alpha = 0.88f),
                start = Offset(x, cy - bh / 2f),
                end = Offset(x, cy + bh / 2f),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Dual flowing holographic sine-wave oscilloscope (Ref Image 2 Card 5: Communication HUD).
 */
@Composable
fun HolographicOscilloscopeWave(
    primary: Color,
    secondary: Color,
    phase: Float,
    voiceLevelProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
    ) {
        val w = size.width
        val cy = size.height / 2f
        val amp = (size.height * 0.36f * voiceLevelProvider().coerceIn(0.28f, 1f))
        val samples = 48
        val p1 = Path()
        val p2 = Path()
        for (i in 0..samples) {
            val t = i.toFloat() / samples
            val x = w * t
            val env = sin(t * PI).toFloat()
            val y1 = cy + sin(t * 14f + phase) * amp * env
            val y2 = cy + cos(t * 10f - phase * 1.2f) * amp * 0.65f * env
            if (i == 0) {
                p1.moveTo(x, y1)
                p2.moveTo(x, y2)
            } else {
                p1.lineTo(x, y1)
                p2.lineTo(x, y2)
            }
            if (i % 2 == 0) {
                val barCol = lerp(primary, secondary, t)
                drawLine(barCol.copy(alpha = 0.42f), Offset(x, cy - abs(y1 - cy) * 0.9f), Offset(x, cy + abs(y1 - cy) * 0.9f), 1.4.dp.toPx(), StrokeCap.Round)
            }
        }
        drawPath(p1, Brush.horizontalGradient(listOf(primary, secondary)), style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
        drawPath(p2, Brush.horizontalGradient(listOf(secondary.copy(alpha = 0.6f), primary.copy(alpha = 0.6f))), style = Stroke(1.1.dp.toPx(), cap = StrokeCap.Round))
    }
}

/**
 * Tiny holographic circular arc gauge (BAT, TMP, RAM, PING) used across Image 2 Card 4 & compact cards.
 */
@Composable
fun HolographicCircularGauge(
    label: String,
    valueText: String,
    fraction: Float,
    primary: Color,
    secondary: Color,
    isAlert: Boolean = false,
    size: Dp = 66.dp,
    modifier: Modifier = Modifier
) {
    val activeColor = if (isAlert) Color(0xFFFFB300) else primary
    val textMeasurer = rememberTextMeasurer()
    Canvas(modifier = modifier.size(size)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = this.size.minDimension * 0.42f
        val stroke = 4.5.dp.toPx()
        val arcSz = Size(r * 2f, r * 2f)
        val tl = Offset(c.x - r, c.y - r)

        drawCircle(Color(0x44081426), r + 3.dp.toPx(), c)
        drawCircle(activeColor.copy(alpha = 0.20f), r + 3.dp.toPx(), c, style = Stroke(1.dp.toPx()))
        drawArc(
            color = activeColor.copy(alpha = 0.16f),
            startAngle = 135f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = tl,
            size = arcSz,
            style = Stroke(stroke, cap = StrokeCap.Round)
        )
        drawArc(
            brush = Brush.sweepGradient(listOf(activeColor, secondary, activeColor)),
            startAngle = 135f,
            sweepAngle = 270f * fraction.coerceIn(0.03f, 1f),
            useCenter = false,
            topLeft = tl,
            size = arcSz,
            style = Stroke(stroke, cap = StrokeCap.Round)
        )
        val lblResult = textMeasurer.measure(
            label,
            TextStyle(color = Color(0xFF9FB8D4), fontSize = 8.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        )
        val valResult = textMeasurer.measure(
            valueText,
            TextStyle(color = Color(0xFFF4F9FF), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
        )
        drawText(lblResult, topLeft = Offset(c.x - lblResult.size.width / 2f, c.y - lblResult.size.height - 1.dp.toPx()))
        drawText(valResult, topLeft = Offset(c.x - valResult.size.width / 2f, c.y - 1.dp.toPx()))
    }
}

/**
 * Seamless full-width glow-halo mirror-symmetrical audio waveform (NO circular mic button).
 * Dense rounded bars with cyan -> crisp white core -> violet bloom reacting live to voice amplitude.
 */
@Composable
fun MirrorGlowVoiceWaveform(
    primary: Color,
    secondary: Color,
    phase: Float,
    barCount: Int = 44,
    height: Dp = 54.dp,
    voiceLevelProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val w = size.width
        val h = size.height
        val cy = h / 2f
        val amp = voiceLevelProvider().coerceIn(0.08f, 1f)

        // Subtle horizontal plasma center halo line
        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, primary.copy(alpha = 0.45f), Color.White.copy(alpha = 0.55f), secondary.copy(alpha = 0.45f), Color.Transparent)
            ),
            start = Offset(0f, cy),
            end = Offset(w, cy),
            strokeWidth = (1.6f + amp * 2.4f).dp.toPx(),
            cap = StrokeCap.Round
        )

        // Soft glowing center ellipse bloom
        drawOval(
            brush = Brush.radialGradient(
                listOf(primary.copy(alpha = 0.24f + amp * 0.16f), secondary.copy(alpha = 0.14f), Color.Transparent),
                center = Offset(w / 2f, cy),
                radius = w * 0.44f
            ),
            topLeft = Offset(w * 0.06f, 0f),
            size = Size(w * 0.88f, h)
        )

        val gap = w / barCount
        val half = (barCount - 1) / 2f
        for (i in 0 until barCount) {
            val norm = abs((i - half) / half.coerceAtLeast(1f))
            val env = (1f - norm * norm * 0.88f).coerceIn(0.08f, 1f)
            val wave1 = abs(sin(phase * 1.6f + i * 0.36f))
            val wave2 = abs(cos(phase * 0.9f - i * 0.22f))
            val bh = (h * (0.10f + 0.82f * amp * env * (0.35f + 0.40f * wave1 + 0.25f * wave2)))
                .coerceAtLeast(2.5.dp.toPx())
            val x = i * gap + gap * 0.5f
            val blend = i.toFloat() / (barCount - 1).coerceAtLeast(1)
            val barCol = if (norm < 0.22f) {
                lerp(Color.White, lerp(primary, secondary, blend), norm / 0.22f)
            } else {
                lerp(primary, secondary, blend)
            }
            // Outer bloom stroke
            drawLine(
                color = barCol.copy(alpha = 0.24f * env),
                start = Offset(x, cy - bh * 0.58f),
                end = Offset(x, cy + bh * 0.58f),
                strokeWidth = 4.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            // Crisp mirror bar core
            drawLine(
                color = barCol.copy(alpha = (0.45f + 0.52f * env).coerceIn(0.25f, 0.98f)),
                start = Offset(x, cy - bh / 2f),
                end = Offset(x, cy + bh / 2f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}
