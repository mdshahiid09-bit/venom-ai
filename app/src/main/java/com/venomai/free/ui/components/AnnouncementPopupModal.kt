package com.venomai.free.ui.components

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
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

@Composable
fun AnnouncementPopupModal(
    announcement: RemoteAnnouncement?,
    onDismiss: (RemoteAnnouncement) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val maxCardHeight = (LocalConfiguration.current.screenHeightDp * 0.84f).dp

    BackHandler(enabled = announcement != null) {
        announcement?.let(onDismiss)
    }

    AnimatedVisibility(
        visible = announcement != null,
        enter = fadeIn(animationSpec = tween(220)) + scaleIn(
            initialScale = 0.93f,
            animationSpec = tween(220)
        ),
        exit = fadeOut(animationSpec = tween(180)) + scaleOut(
            targetScale = 0.93f,
            animationSpec = tween(180)
        ),
        modifier = modifier
            .fillMaxSize()
            .zIndex(30f)
    ) {
        val ann = announcement ?: return@AnimatedVisibility
        val annType = AnnouncementType.fromRaw(ann.type)
        val accentColor = when (annType) {
            AnnouncementType.GENERAL -> Color(0xFF3B82F6)
            AnnouncementType.IMPORTANT -> Color(0xFF8B5CF6)
            AnnouncementType.WARNING -> Color(0xFFF59E0B)
            AnnouncementType.UPDATE -> Color(0xFF10B981)
        }
        val surfaceColor = if (isDark) Color(0xFF151A25) else Color(0xFFFFFFFF)
        val borderColor = if (isDark) Color(0xFF283246) else Color(0xFFE2E8F0)
        val titleColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
        val bodyColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155)
        val closeBgColor = if (isDark) Color(0xFF222A3A) else Color(0xFFF1F5F9)
        val closeTint = if (isDark) Color(0xFFE2E8F0) else Color(0xFF475569)

        val validImageUrl = remember(ann.imageUrl) {
            ann.imageUrl.trim().takeIf { AnnouncementEvaluator.isValidHttpsUrl(it) }
        }
        val loadedBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = validImageUrl) {
            if (validImageUrl == null) {
                value = null
            } else {
                value = loadRemoteImageBitmap(validImageUrl)
            }
        }

        val validActionUrl = remember(ann.actionUrl) {
            ann.actionUrl.trim().takeIf { AnnouncementEvaluator.isValidHttpsUrl(it) }
        }
        val actionLabel = ann.actionLabel.trim().ifBlank { "Open Link" }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .systemBarsPadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { /* consume backdrop taps to prevent accidental pass-through */ }
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxCardHeight)
                    .border(1.dp, borderColor, RoundedCornerShape(26.dp)),
                shape = RoundedCornerShape(26.dp),
                color = surfaceColor,
                shadowElevation = 18.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .background(accentColor)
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
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(accentColor.copy(alpha = if (isDark) 0.22f else 0.12f))
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = annType.badgeLabel.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentColor,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(closeBgColor)
                                    .clickable { onDismiss(ann) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_close),
                                    contentDescription = "Close announcement",
                                    tint = closeTint,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (loadedBitmap != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Image(
                                bitmap = loadedBitmap!!,
                                contentDescription = ann.title.ifBlank { "Announcement banner" },
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                        }

                        if (ann.title.isNotBlank()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = ann.title.trim(),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 28.sp
                                ),
                                color = titleColor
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
                                    color = bodyColor
                                )
                            }
                        }

                        if (validActionUrl != null) {
                            Spacer(modifier = Modifier.height(18.dp))
                            Button(
                                onClick = {
                                    try {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse(validActionUrl)
                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    } catch (_: Exception) {
                                        // No browser app available
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accentColor,
                                    contentColor = Color.White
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

private suspend fun loadRemoteImageBitmap(urlString: String): ImageBitmap? = withContext(Dispatchers.IO) {
    var conn: HttpURLConnection? = null
    try {
        val url = URL(urlString)
        if (url.protocol != "https") return@withContext null
        conn = (url.openConnection() as? HttpURLConnection) ?: return@withContext null
        conn.connectTimeout = 7000
        conn.readTimeout = 7000
        conn.instanceFollowRedirects = false
        conn.doInput = true
        conn.connect()
        if (conn.responseCode !in 200..299) return@withContext null
        val contentType = conn.contentType?.lowercase().orEmpty()
        if (contentType.isNotBlank() && !contentType.startsWith("image/")) return@withContext null
        val bytes = conn.inputStream.use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(chunk)
                if (read <= 0) break
                total += read
                if (total > 4 * 1024 * 1024) return@withContext null
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        }
        if (bytes.isEmpty()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 1440 || bounds.outHeight / sampleSize > 1440) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    } catch (_: Exception) {
        null
    } finally {
        try {
            conn?.disconnect()
        } catch (_: Exception) {
            // Ignore
        }
    }
}
