package com.venomai.free.ui.screens.imagestudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Single source of truth for Venom AI Image Studio styles, prompt directives,
 * display-layer reply parsing, local favorites, and OOM-safe bitmap processing.
 * Zero changes to agy engine, bridge, or backend data models.
 */
enum class ImageStylePreset(val label: String, val directive: String) {
    AUTO(
        label = "Auto",
        directive = "cinematic ultra-realistic HD photography look, natural balanced lighting, crisp high detail, clean composition, no watermarks or unwanted text"
    ),
    CINEMATIC_HD(
        label = "Cinematic HD",
        directive = "dramatic cinematic film frame, volumetric lighting, rich color grading, shallow depth of field, sharp ultra-realistic detail, no watermarks"
    ),
    PORTRAIT(
        label = "Portrait",
        directive = "photorealistic studio/natural-light portrait, lifelike skin texture, natural eye catchlights, subtle bokeh background, flattering soft lighting"
    ),
    ANIME(
        label = "Anime",
        directive = "high-craft modern anime illustration, expressive clean linework, luminous cel shading, rich vibrant background detail"
    ),
    RENDER_3D(
        label = "3D Render",
        directive = "clean stylized 3D CGI render, physically based materials, soft global illumination, crisp studio reflections, smooth geometry"
    ),
    ILLUSTRATION(
        label = "Illustration",
        directive = "editorial digital illustration, harmonious color palette, refined brushwork, clear focal hierarchy, clean polished finish"
    ),
    LOGO_POSTER(
        label = "Logo/Poster",
        directive = "clean professional graphic design composition, crisp vector-inspired geometry, strong contrast, balanced negative space, legible layout"
    ),
    AS_IS(
        label = "As-is",
        directive = ""
    )
}

object ImageStyleDirectives {
    /**
     * Builds the compact additive image directive ONLY when Image Mode is ON
     * and the selected style is not AS_IS.
     */
    fun buildDirective(
        preset: ImageStylePreset,
        enhancePrompt: Boolean
    ): String {
        if (preset == ImageStylePreset.AS_IS) return ""
        return buildString {
            append("\n\n[IMAGE STUDIO DIRECTIVE]\n")
            append("Style: ${preset.directive}.\n")
            append("Quality: Generate HD output (long side at least 1024px, ideally 1536+ when supported). Avoid watermarks or distorted text unless explicitly requested.\n")
            if (enhancePrompt) {
                append("Prompt Enhancement: First expand the user's short idea into a rich, vivid scene prompt (subject, setting, lighting, camera framing, mood), then generate the image.\n")
            }
            append("At the very end of your reply, include this single-line structured summary so the app UI can display it cleanly:\n")
            append("TITLE: <3-6 words> | CAPTION: <one short sentence> | PROMPT: <final prompt used> | FILE: <exact saved file path>")
        }
    }

    /**
     * Light heuristic to show an optional "Image mode on karo?" suggestion chip.
     * Never auto-enables or alters outgoing messages.
     */
    fun looksLikeImageIntent(text: String): Boolean {
        val low = text.lowercase()
        val keywords = listOf(
            "image banao", "photo banao", "picture banao", "poster banao",
            "logo banao", "thumbnail banao", "wallpaper banao",
            "generate image", "create image", "draw ", "make a photo",
            "इमेज बनाओ", "फोटो बनाओ", "तस्वीर बनाओ"
        )
        return keywords.any { low.contains(it) }
    }
}

data class ParsedImageMeta(
    val title: String,
    val caption: String,
    val promptUsed: String?,
    val filePath: String?,
    val bodyWithoutMeta: String
)

/**
 * Display-layer parser for optional structured reply line:
 * TITLE: ... | CAPTION: ... | PROMPT: ... | FILE: ...
 * Safe fallback: never throws or drops content if absent.
 */
fun parseImageStudioReply(rawText: String, fallbackFileName: String): ParsedImageMeta {
    val cleanRaw = rawText.trim()
    val structRegex = Regex("(?im)^\\s*TITLE:\\s*([^|\\n]+)\\|\\s*CAPTION:\\s*([^|\\n]+)(?:\\|\\s*PROMPT:\\s*([^|\\n]+))?(?:\\|\\s*FILE:\\s*([^\\n]+))?\\s*$")
    val match = structRegex.find(cleanRaw)
    val fallbackTitle = fallbackFileName
        .substringBeforeLast('.')
        .replace(Regex("[_-]+"), " ")
        .trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(5)
        .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
        .ifBlank { "Generated Image" }

    return if (match != null) {
        val t = match.groupValues.getOrNull(1)?.trim().orEmpty().ifBlank { fallbackTitle }
        val c = match.groupValues.getOrNull(2)?.trim().orEmpty()
        val p = match.groupValues.getOrNull(3)?.trim()?.takeIf { it.isNotBlank() }
        val f = match.groupValues.getOrNull(4)?.trim()?.takeIf { it.isNotBlank() }
        val stripped = cleanRaw.replace(match.value, "").trim()
        ParsedImageMeta(
            title = t,
            caption = c,
            promptUsed = p,
            filePath = f,
            bodyWithoutMeta = stripped
        )
    } else {
        val firstLine = cleanRaw
            .lineSequence()
            .map { it.replace(Regex("\\*\\*|__|`|\\*"), "").trim() }
            .firstOrNull { it.isNotBlank() && !it.startsWith("file:///") }
            .orEmpty()
        ParsedImageMeta(
            title = fallbackTitle,
            caption = firstLine.take(140),
            promptUsed = null,
            filePath = null,
            bodyWithoutMeta = cleanRaw
        )
    }
}

/**
 * Additive local favorites storage (SharedPreferences keyed by local file path).
 */
object ImageFavoritesStore {
    private const val PREFS_NAME = "venom_image_studio_favorites"
    private const val KEY_PATHS = "favorite_paths"

    fun getAll(context: Context): Set<String> {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return sp.getStringSet(KEY_PATHS, emptySet())?.toSet() ?: emptySet()
    }

    fun isFavorite(context: Context, path: String): Boolean {
        return getAll(context).contains(path)
    }

    fun toggle(context: Context, path: String): Boolean {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val next = getAll(context).toMutableSet()
        val nowFav = if (next.contains(path)) {
            next.remove(path)
            false
        } else {
            next.add(path)
            true
        }
        sp.edit().putStringSet(KEY_PATHS, next).apply()
        return nowFav
    }
}

enum class MarkupTool { PEN, RECT, CIRCLE, ARROW, ERASER }

data class MarkupStroke(
    val tool: MarkupTool,
    val colorArgb: Int,
    val widthPx: Float,
    val points: List<Pair<Float, Float>> // normalized 0f..1f image coordinates
)

data class EditPin(
    val id: Int,
    val xFrac: Float, // 0f..1f
    val yFrac: Float, // 0f..1f
    val note: String
)

/**
 * OOM-safe read-only bounds check, HD detection, and local copy writers.
 * Original files are NEVER overwritten.
 */
object ImageStudioBitmapOps {
    fun readBounds(path: String): Pair<Int, Int>? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
    }.getOrNull()

    fun isHd(path: String): Boolean {
        val bounds = readBounds(path) ?: return false
        return max(bounds.first, bounds.second) >= 1024
    }

    fun decodeSampled(path: String, maxDim: Int = 1600): Bitmap? = runCatching {
        val bounds = readBounds(path) ?: return null
        var inSample = 1
        while (max(bounds.first / inSample, bounds.second / inSample) > maxDim) {
            inSample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = inSample }
        BitmapFactory.decodeFile(path, opts)
    }.getOrNull()

    fun estimateEncodedBytes(
        srcBitmap: Bitmap,
        targetW: Int,
        targetH: Int,
        isPng: Boolean,
        quality: Int
    ): Long {
        val pixels = targetW.toLong() * targetH.toLong()
        return if (isPng) {
            (pixels * 1.4).toLong().coerceAtLeast(1024L)
        } else {
            val qFactor = (quality.coerceIn(10, 100) / 100.0)
            (pixels * (0.12 + 0.45 * qFactor)).toLong().coerceAtLeast(1024L)
        }
    }

    fun saveMarkupCopy(
        sourcePath: String,
        strokes: List<MarkupStroke>,
        suffix: String = "_markup"
    ): Result<File> = runCatching {
        val base = decodeSampled(sourcePath, maxDim = 2048) ?: error("Unable to decode image.")
        val mutable = base.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = AndroidCanvas(mutable)
        val w = mutable.width.toFloat()
        val h = mutable.height.toFloat()

        strokes.forEach { st ->
            if (st.points.isEmpty()) return@forEach
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (st.tool == MarkupTool.ERASER) android.graphics.Color.WHITE else st.colorArgb
                strokeWidth = st.widthPx * (max(w, h) / 720f)
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                if (st.tool == MarkupTool.ERASER) alpha = 210
            }
            val first = st.points.first()
            val last = st.points.last()
            when (st.tool) {
                MarkupTool.PEN, MarkupTool.ERASER -> {
                    val path = AndroidPath()
                    path.moveTo(first.first * w, first.second * h)
                    st.points.drop(1).forEach { pt -> path.lineTo(pt.first * w, pt.second * h) }
                    canvas.drawPath(path, paint)
                }
                MarkupTool.RECT -> {
                    canvas.drawRect(
                        RectF(first.first * w, first.second * h, last.first * w, last.second * h),
                        paint
                    )
                }
                MarkupTool.CIRCLE -> {
                    canvas.drawOval(
                        RectF(first.first * w, first.second * h, last.first * w, last.second * h),
                        paint
                    )
                }
                MarkupTool.ARROW -> {
                    val x1 = first.first * w; val y1 = first.second * h
                    val x2 = last.first * w; val y2 = last.second * h
                    canvas.drawLine(x1, y1, x2, y2, paint)
                    val angle = kotlin.math.atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
                    val headLen = paint.strokeWidth * 4.5f
                    val a1 = angle + Math.toRadians(150.0)
                    val a2 = angle - Math.toRadians(150.0)
                    canvas.drawLine(x2, y2, x2 + (headLen * kotlin.math.cos(a1)).toFloat(), y2 + (headLen * kotlin.math.sin(a1)).toFloat(), paint)
                    canvas.drawLine(x2, y2, x2 + (headLen * kotlin.math.cos(a2)).toFloat(), y2 + (headLen * kotlin.math.sin(a2)).toFloat(), paint)
                }
            }
        }

        val srcFile = File(sourcePath)
        val outName = "${srcFile.nameWithoutExtension}${suffix}_${System.currentTimeMillis() % 10000}.png"
        val outFile = File(srcFile.parentFile ?: File("/sdcard/Download"), outName)
        FileOutputStream(outFile).use { fos ->
            mutable.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        if (base != mutable) base.recycle()
        outFile
    }

    fun saveResizedCopy(
        sourcePath: String,
        targetWidth: Int,
        targetHeight: Int,
        aspectPresetRatio: Float?, // null = original/free
        isPng: Boolean,
        quality: Int
    ): Result<File> = runCatching {
        val base = decodeSampled(sourcePath, maxDim = 2560) ?: error("Unable to decode image.")
        val bw = base.width
        val bh = base.height
        val cropped = if (aspectPresetRatio != null && aspectPresetRatio > 0f) {
            val srcRatio = bw.toFloat() / bh.toFloat()
            if (srcRatio > aspectPresetRatio) {
                val cw = (bh * aspectPresetRatio).roundToInt().coerceIn(1, bw)
                val x = (bw - cw) / 2
                Bitmap.createBitmap(base, x, 0, cw, bh)
            } else {
                val ch = (bw / aspectPresetRatio).roundToInt().coerceIn(1, bh)
                val y = (bh - ch) / 2
                Bitmap.createBitmap(base, 0, y, bw, ch)
            }
        } else base

        val outW = targetWidth.coerceIn(64, 4096)
        val outH = targetHeight.coerceIn(64, 4096)
        val scaled = Bitmap.createScaledBitmap(cropped, outW, outH, true)

        val srcFile = File(sourcePath)
        val ext = if (isPng) "png" else "jpg"
        val outName = "${srcFile.nameWithoutExtension}_resized_${outW}x${outH}_${System.currentTimeMillis() % 10000}.$ext"
        val outFile = File(srcFile.parentFile ?: File("/sdcard/Download"), outName)
        FileOutputStream(outFile).use { fos ->
            val fmt = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            scaled.compress(fmt, quality.coerceIn(10, 100), fos)
        }
        if (cropped !== base) cropped.recycle()
        if (scaled !== cropped && scaled !== base) scaled.recycle()
        base.recycle()
        outFile
    }
}
