package com.venomai.free.ui.chat

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.ExactLocationCardState
import com.venomai.free.data.tools.ExactLocationResolver

@Composable
fun ExactLocationCard(
    state: ExactLocationCardState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val isOk = state.status == ExactLocationResolver.STATUS_OK
    val accent = if (isOk) Color(0xFF38BDF8) else Color(0xFFF59E0B)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0B1220).copy(alpha = 0.88f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accent.copy(alpha = 0.12f),
                            Color(0xFF0B1220).copy(alpha = 0.94f)
                        )
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(
                            id = if (isOk) R.drawable.ic_location_pin else R.drawable.ic_warning
                        ),
                        contentDescription = if (isOk) "Exact location" else "Location unavailable",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isOk) "Exact Current Location" else "Location Unavailable",
                        color = Color(0xFFF8FAFC),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    val sub = if (isOk) {
                        val parts = mutableListOf<String>()
                        state.accuracyMeters?.let { parts.add("±${it}m") }
                        if (state.provider.isNotBlank()) parts.add(state.provider)
                        parts.joinToString(" • ").ifBlank { "Fresh GPS fix" }
                    } else {
                        when (state.status) {
                            ExactLocationResolver.STATUS_GPS_OFF -> "GPS is turned off"
                            ExactLocationResolver.STATUS_PERMISSION_DENIED -> "Permission required"
                            ExactLocationResolver.STATUS_TIMEOUT -> "Signal timeout"
                            else -> "Fix unavailable"
                        }
                    }
                    Text(
                        text = sub,
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                }
            }

            if (isOk) {
                Text(
                    text = state.formattedLocation,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 22.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LocationActionChip(
                        label = "Open in Maps",
                        iconRes = R.drawable.ic_external_link,
                        accent = accent,
                        modifier = Modifier.weight(1.25f)
                    ) {
                        val url = state.mapsUrl.ifBlank {
                            val lat = state.latitude
                            val lon = state.longitude
                            if (lat != null && lon != null) ExactLocationResolver.buildMapsUrl(lat, lon) else ""
                        }
                        if (url.isNotBlank()) {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.onFailure {
                                Toast.makeText(context, "No maps app available", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    LocationActionChip(
                        label = "Copy",
                        iconRes = R.drawable.ic_copy,
                        accent = Color(0xFF94A3B8),
                        modifier = Modifier.weight(0.85f)
                    ) {
                        val copyText = buildString {
                            append(state.formattedLocation)
                            if (state.mapsUrl.isNotBlank()) {
                                append("\n")
                                append(state.mapsUrl)
                            }
                        }
                        clipboard.setText(AnnotatedString(copyText))
                        Toast.makeText(context, "Location copied", Toast.LENGTH_SHORT).show()
                    }
                    LocationActionChip(
                        label = "Share",
                        iconRes = R.drawable.ic_share,
                        accent = Color(0xFF94A3B8),
                        modifier = Modifier.weight(0.85f)
                    ) {
                        val shareText = buildString {
                            append("My current location: ")
                            append(state.formattedLocation)
                            if (state.mapsUrl.isNotBlank()) {
                                append("\n")
                                append(state.mapsUrl)
                            }
                        }
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        runCatching {
                            context.startActivity(
                                Intent.createChooser(intent, "Share location")
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = state.message.ifBlank {
                        "Turn on Location permission and GPS to retrieve your exact village, city, and state."
                    },
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                if (state.status == ExactLocationResolver.STATUS_GPS_OFF ||
                    state.status == ExactLocationResolver.STATUS_PERMISSION_DENIED
                ) {
                    LocationActionChip(
                        label = "Location Settings",
                        iconRes = R.drawable.ic_settings,
                        accent = accent,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val settingsIntent = if (state.status == ExactLocationResolver.STATUS_PERMISSION_DENIED) {
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                        } else {
                            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                        }
                        runCatching {
                            context.startActivity(settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocationActionChip(
    label: String,
    iconRes: Int,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                tint = Color(0xFFF8FAFC),
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = Color(0xFFF8FAFC),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}
