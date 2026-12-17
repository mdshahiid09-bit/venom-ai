package com.venomai.free.ui.components

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.venomai.free.R
import com.venomai.free.data.remote.AnnouncementEvaluator
import com.venomai.free.data.remote.AnnouncementType
import com.venomai.free.data.remote.RemoteAnnouncement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private sealed interface PosterLoadState {
    data object Idle : PosterLoadState
    data object Loading : PosterLoadState
    data class Ready(val bitmap: ImageBitmap) : PosterLoadState
    data object Failed : PosterLoadState
}

@Composable
fun AnnouncementPopupModal(
    announcement: RemoteAnnouncement?,
    queuePosition: Int = 1,
    queueTotal: Int = 1,
    onDismiss: (RemoteAnnouncement) -> Unit,
    onSkipAll: () -> Unit = {},
    onOpenInAppRoute: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val maxCardHeight = (LocalConfiguration.current.screenHeightDp * 0.84f).dp

    BackHandler(enabled = announcement != null) {
        announcement?.let(onDismiss)
    }

    AnimatedVisibility(
        visible = announcement != null,
        enter = fadeIn(animationSpec = tween(220)) + scaleIn(
            initialScale = 0.94f,
            animationSpec = tween(220)
        ),
        exit = fadeOut(animationSpec = tween(180)) + scaleOut(
            targetScale = 0.94f,
            animationSpec = tween(180)
        ),
        modifier = modifier
            .fillMaxSize()
            .zIndex(30f)
    ) {
        val currentAnn = announcement ?: return@AnimatedVisibility

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .systemBarsPadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { /* consume backdrop taps */ }
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = currentAnn,
                contentKey = { it.id + ":" + it.reshowVersion },
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { it / 6 })
                        .togetherWith(fadeOut(tween(170)) + slideOutHorizontally(tween(200)) { -it / 6 })
                },
                label = "announcementQueueCard"
            ) { ann ->
                val annType = AnnouncementType.fromRaw(ann.type)
                val accentColor = when (annType) {
                    AnnouncementType.GENERAL -> Color(0xFF00E5FF)
                    AnnouncementType.IMPORTANT -> Color(0xFFA855F7)
                    AnnouncementType.WARNING -> Color(0xFFF59E0B)
                    AnnouncementType.UPDATE -> Color(0xFF10B981)
                }

                val validImageUrl = remember(ann.imageUrl) {
                    ann.imageUrl.trim().takeIf { AnnouncementEvaluator.isValidAnnouncementImageSource(it) }
                }
                val posterState by produceState<PosterLoadState>(
                    initialValue = if (validImageUrl != null) PosterLoadState.Loading else PosterLoadState.Idle,
                    key1 = validImageUrl
                ) {
                    if (validImageUrl == null) {
                        value = PosterLoadState.Idle
                    } else {
                        value = PosterLoadState.Loading
                        val bmp = loadRemoteImageBitmap(validImageUrl)
                        value = if (bmp != null) PosterLoadState.Ready(bmp) else PosterLoadState.Failed
                    }
                }

                val rawAction = ann.actionUrl.trim()
                val isInAppRoute = rawAction.startsWith("venom://", ignoreCase = true)
                val validHttpsAction = remember(rawAction) {
                    rawAction.takeIf { AnnouncementEvaluator.isValidHttpsUrl(it) }
                }
                val hasAction = isInAppRoute || validHttpsAction != null
                val actionLabel = ann.actionLabel.trim().ifBlank { "Explore Now" }
                val triggerAction = {
                    if (isInAppRoute) {
                        onDismiss(ann)
                        onOpenInAppRoute(rawAction.lowercase())
                    } else if (validHttpsAction != null) {
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(validHttpsAction))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Exception) {
                            // No browser available
                        }
                    }
                }

                val showPosterLayout = validImageUrl != null && posterState !is PosterLoadState.Failed

                if (showPosterLayout) {
                    // 100% Clean Full-Bleed Neon Poster Card (ZERO text overlay on top of poster)
                    Surface(
                        modifier = Modifier
                            .widthIn(max = 430.dp)
                            .fillMaxWidth()
                            .heightIn(min = 320.dp, max = maxCardHeight)
                            .border(
                                width = 1.5.dp,
                                brush = Brush.linearGradient(
                                    listOf(
                                        Color(0xFF00E5FF).copy(alpha = 0.72f),
                                        Color(0xFFA855F7).copy(alpha = 0.72f)
                                    )
                                ),
                                shape = RoundedCornerShape(26.dp)
                            ),
                        shape = RoundedCornerShape(26.dp),
                        color = Color(0xFF060914),
                        shadowElevation = 24.dp
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (hasAction) Modifier.clickable { triggerAction() } else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            when (val st = posterState) {
                                is PosterLoadState.Ready -> {
                                    Image(
                                        bitmap = st.bitmap,
                                        contentDescription = ann.title.ifBlank { "Venom AI Announcement Poster" },
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = maxCardHeight)
                                    )
                                }
                                else -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(420.dp)
                                            .background(Color(0xFF070B18)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = Color(0xFF00E5FF),
                                            strokeWidth = 3.dp,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                }
                            }

                            // Floating Top Overlay Controls: Counter (1 / 4) + Skip All + X Close
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (queueTotal > 1) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(Color(0xCC060914))
                                            .border(1.dp, Color(0x6600E5FF), RoundedCornerShape(50))
                                            .padding(horizontal = 11.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = "${queuePosition.coerceAtLeast(1)} / $queueTotal",
                                            color = Color(0xFFE0F7FF),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.size(1.dp))
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (queueTotal > 1) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(Color(0xCC060914))
                                                .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(50))
                                                .clickable { onSkipAll() }
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = "Skip All",
                                                color = Color(0xFFE2E8F0),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xD9060914))
                                            .border(1.dp, Color(0x88FFFFFF), CircleShape)
                                            .clickable { onDismiss(ann) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_close),
                                            contentDescription = "Close announcement",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            // Optional Floating Neon Action CTA Pill (ONLY when Admin sets actionUrl)
                            if (hasAction) {
                                Button(
                                    onClick = { triggerAction() },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 18.dp, vertical = 16.dp)
                                        .fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xE60B1226),
                                        contentColor = Color.White
                                    ),
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.2.dp,
                                        Brush.horizontalGradient(listOf(Color(0xFF00E5FF), Color(0xFFA855F7)))
                                    ),
                                    contentPadding = PaddingValues(vertical = 13.dp)
                                ) {
                                    Text(
                                        text = actionLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Clean Obsidian-Neon Text Fallback Card (ONLY when imageUrl is blank or failed)
                    Surface(
                        modifier = Modifier
                            .widthIn(max = 430.dp)
                            .fillMaxWidth()
                            .heightIn(max = maxCardHeight)
                            .border(
                                width = 1.2.dp,
                                brush = Brush.linearGradient(
                                    listOf(accentColor.copy(alpha = 0.65f), Color(0xFF283246))
                                ),
                                shape = RoundedCornerShape(26.dp)
                            ),
                        shape = RoundedCornerShape(26.dp),
                        color = Color(0xFF0B1020),
                        shadowElevation = 20.dp
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(accentColor, Color(0xFFA855F7))
                                        )
                                    )
                            )

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 18.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(accentColor.copy(alpha = 0.16f))
                                                .padding(horizontal = 11.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                text = annType.badgeLabel.uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = accentColor,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.8.sp
                                            )
                                        }
                                        if (queueTotal > 1) {
                                            Text(
                                                text = "${queuePosition.coerceAtLeast(1)} / $queueTotal",
                                                color = Color(0xFF94A3B8),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (queueTotal > 1) {
                                            Text(
                                                text = "Skip All",
                                                color = Color(0xFF94A3B8),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .clickable { onSkipAll() }
                                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF1A2236))
                                                .clickable { onDismiss(ann) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                painter = painterResource(id = R.drawable.ic_close),
                                                contentDescription = "Close announcement",
                                                tint = Color(0xFFE2E8F0),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                if (ann.title.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = ann.title.trim(),
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            lineHeight = 28.sp
                                        ),
                                        color = Color(0xFFF8FAFC)
                                    )
                                }

                                if (ann.message.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f, fill = false)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        Text(
                                            text = ann.message.trim(),
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                lineHeight = 22.sp
                                            ),
                                            color = Color(0xFFCBD5E1)
                                        )
                                    }
                                }

                                if (hasAction) {
                                    Spacer(modifier = Modifier.height(18.dp))
                                    Button(
                                        onClick = { triggerAction() },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accentColor,
                                            contentColor = Color(0xFF060914)
                                        ),
                                        contentPadding = PaddingValues(vertical = 13.dp)
                                    ) {
                                        Text(
                                            text = actionLabel,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun loadRemoteImageBitmap(urlString: String): ImageBitmap? = withContext(Dispatchers.IO) {
    val trimmed = urlString.trim()
    if (trimmed.startsWith("data:image/", ignoreCase = true)) {
        return@withContext try {
            val commaIdx = trimmed.indexOf(',')
            if (commaIdx <= 0 || commaIdx >= trimmed.length - 1) return@withContext null
            val base64Part = trimmed.substring(commaIdx + 1)
            val bytes = android.util.Base64.decode(base64Part, android.util.Base64.DEFAULT)
            if (bytes.isEmpty()) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 1600 || bounds.outHeight / sampleSize > 1600) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }
    var currentUrl = trimmed
    var redirects = 0
    while (redirects <= 3) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(currentUrl)
            if (url.protocol != "https") return@withContext null
            conn = (url.openConnection() as? HttpURLConnection) ?: return@withContext null
            conn.connectTimeout = 9000
            conn.readTimeout = 9000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", "VenomAI-Android/1.0")
            conn.doInput = true
            conn.connect()
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")?.trim().orEmpty()
                conn.disconnect()
                if (!loc.startsWith("https://")) return@withContext null
                currentUrl = loc
                redirects++
                continue
            }
            if (code !in 200..299) return@withContext null
            val contentType = conn.contentType?.lowercase().orEmpty()
            if (contentType.isNotBlank() && !contentType.startsWith("image/") && !contentType.contains("octet-stream")) {
                return@withContext null
            }
            val bytes = conn.inputStream.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > 8 * 1024 * 1024) return@withContext null
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
            if (bytes.isEmpty()) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 1600 || bounds.outHeight / sampleSize > 1600) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            return@withContext BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
        } catch (_: Exception) {
            return@withContext null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Exception) {
                // Ignore
            }
        }
    }
    null
}
