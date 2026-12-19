package com.venomai.free.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.data.model.PlanTier
import com.venomai.free.data.remote.OptionBUrgentTickerEvaluator
import com.venomai.free.data.remote.RemoteUrgentTicker
import com.venomai.free.ui.theme.VenomColors

private const val PREFS_TICKER = "venom_urgent_ticker_prefs"
private const val KEY_DISMISSED_AT = "dismissed_updated_at_ms"

/**
 * Dismissible top ticker banner driven by public/urgent_ticker.
 * Respects audience filtering ("all" | "free" | "paid"), per-updatedAtMs dismiss,
 * and safe https:// or venom:// action URLs.
 */
@Composable
fun UrgentTickerBanner(
    ticker: RemoteUrgentTicker,
    effectivePlan: PlanTier,
    modifier: Modifier = Modifier,
    onInternalDeepLink: ((Uri) -> Unit)? = null
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS_TICKER, Context.MODE_PRIVATE) }
    var dismissedAtMs by remember(ticker.updatedAtMs) {
        mutableLongStateOf(prefs.getLong(KEY_DISMISSED_AT, -1L))
    }

    if (!OptionBUrgentTickerEvaluator.shouldShow(ticker, effectivePlan, dismissedAtMs)) {
        return
    }

    val accent = when (ticker.severity.trim().lowercase()) {
        "critical", "error", "danger" -> VenomColors.CrimsonAccent
        "warning", "warn" -> VenomColors.AmberAccent
        "success" -> VenomColors.EmeraldAccent
        else -> VenomColors.CyanAccent
    }
    val hasAction = ticker.actionUrl.trim().let {
        it.startsWith("https://", ignoreCase = true) || it.startsWith("venom://", ignoreCase = true)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(VenomColors.GlassFillStrong.copy(alpha = 0.94f))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .clickable(enabled = hasAction) {
                val clean = ticker.actionUrl.trim()
                val uri = runCatching { Uri.parse(clean) }.getOrNull() ?: return@clickable
                if (clean.startsWith("venom://", ignoreCase = true)) {
                    onInternalDeepLink?.invoke(uri)
                } else if (clean.startsWith("https://", ignoreCase = true)) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = ticker.text.trim(),
            color = VenomColors.TextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (hasAction) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Open ›",
                color = accent,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "✕",
            color = VenomColors.TextMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(CircleShape)
                .clickable {
                    val mark = if (ticker.updatedAtMs > 0L) ticker.updatedAtMs else 1L
                    dismissedAtMs = mark
                    prefs.edit().putLong(KEY_DISMISSED_AT, mark).apply()
                }
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
