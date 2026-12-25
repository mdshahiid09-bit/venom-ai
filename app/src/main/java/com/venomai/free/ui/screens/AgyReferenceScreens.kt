package com.venomai.free.ui.screens

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.venomai.free.R
import com.venomai.free.taskagent.AgyColorScheme
import com.venomai.free.taskagent.AgyProfileInfo
import com.venomai.free.taskagent.AgyReferencePreferences
import com.venomai.free.taskagent.QuotaRingData
import com.venomai.free.taskagent.TaskAgentUiState
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

private val agyAvatarHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
}

private val agyAvatarMemoryCache = LruCache<String, ImageBitmap>(12)

/**
 * Loads the real Google profile photo URL asynchronously via OkHttp (with memory LRU cache).
 * Fallback: real first letter of user's display name or email (never hardcoded generic "G").
 */
@Composable
fun AgyProfileAvatar(
    pictureUrl: String,
    displayName: String,
    email: String,
    authenticated: Boolean,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val cleanUrl = pictureUrl.trim()
    val bitmap by produceState<ImageBitmap?>(initialValue = cleanUrl.takeIf { it.isNotBlank() }?.let { agyAvatarMemoryCache.get(it) }, cleanUrl) {
        if (cleanUrl.isBlank() || (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://"))) {
            value = null
            return@produceState
        }
        agyAvatarMemoryCache.get(cleanUrl)?.let {
            value = it
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(cleanUrl).build()
                agyAvatarHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val bytes = resp.body?.bytes() ?: return@runCatching null
                    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    if (decoded != null) agyAvatarMemoryCache.put(cleanUrl, decoded)
                    decoded
                }
            }.getOrNull()
        }
    }

    val initial = remember(displayName, email) {
        val src = displayName.trim().ifBlank { email.trim() }
        src.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString().orEmpty()
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                if (authenticated) VenomColors.CyanAccent.copy(alpha = 0.16f)
                else ClayColors.SurfaceSoft
            )
            .border(
                width = 1.dp,
                color = if (authenticated) VenomColors.CyanAccent.copy(alpha = 0.38f)
                else VenomColors.GlassBorderSubtle,
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        when {
            bmp != null -> Image(
                bitmap = bmp,
                contentDescription = displayName.ifBlank { email.ifBlank { "Profile" } },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            initial.isNotBlank() -> Text(
                text = initial,
                fontSize = (size.value * 0.42f).sp,
                color = VenomColors.CyanAccent,
                fontWeight = FontWeight.Bold
            )
            else -> Icon(
                painter = painterResource(id = R.drawable.ic_google_logo),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(size * 0.46f)
            )
        }
    }
}

/**
 * Helper to merge live AgyBridgeStatus profile fields with persisted AgyReferencePreferences profile.
 */
fun resolveEffectiveAgyProfile(
    liveEmail: String,
    liveName: String,
    livePictureUrl: String,
    livePlan: String,
    cached: AgyProfileInfo
): AgyProfileInfo {
    val email = liveEmail.trim().ifBlank { cached.email.trim() }
    val sameUser = cached.email.isBlank() || email.isBlank() || cached.email.equals(email, ignoreCase = true)
    return AgyProfileInfo(
        email = email,
        displayName = liveName.trim().ifBlank { if (sameUser) cached.displayName.trim() else "" },
        pictureUrl = livePictureUrl.trim().ifBlank { if (sameUser) cached.pictureUrl.trim() else "" },
        plan = livePlan.trim().ifBlank { if (sameUser) cached.plan.trim() else "" }
    )
}

/**
 * Unified Minimal Reference Top Bar used across ALL Studio / Menu modules:
 * Circular Back button + Centered Title + Optional Circular Refresh/Action button.
 */
@Composable
fun AgyMinimalScreenHeader(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    onActionClick: (() -> Unit)? = null,
    actionIconRes: Int = R.drawable.ic_refresh,
    actionContentDescription: String = "Refresh",
    actionText: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(ClayColors.SurfaceWhite)
                .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_arrow_back),
                contentDescription = "Back",
                tint = VenomColors.TextPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onActionClick != null && !actionText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(ClayColors.SurfaceWhite)
                    .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 13.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.CyanAccent,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        } else if (onActionClick != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ClayColors.SurfaceWhite)
                    .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                    .clickable(onClick = onActionClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = actionIconRes),
                    contentDescription = actionContentDescription,
                    tint = VenomColors.TextPrimary,
                    modifier = Modifier.size(17.dp)
                )
            }
        } else {
            Spacer(modifier = Modifier.size(40.dp))
        }
    }
}

/**
 * Usage Screen:
 * - Real Google profile card (photo, real name, real email, Upgrade / Manage subscription link)
 * - Gemini Models circular green rings from real `agy 1.6.4` TSV output (Weekly & Five Hour)
 * - Honest "Quota unavailable" state when CLI did not report numeric limits (ZERO fake 0% or "Live"!)
 */
@Composable
fun AgyUsageReferenceScreen(
    taskState: TaskAgentUiState,
    onFeedback: (String) -> Unit,
    onRefresh: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val agy = taskState.agyBridgeStatus
    val cachedProfile by AgyReferencePreferences.profileFlow.collectAsState()
    val profile = remember(agy.accountEmail, agy.accountName, agy.accountPictureUrl, agy.accountPlan, cachedProfile) {
        resolveEffectiveAgyProfile(
            liveEmail = agy.accountEmail,
            liveName = agy.accountName,
            livePictureUrl = agy.accountPictureUrl,
            livePlan = agy.accountPlan,
            cached = cachedProfile
        )
    }
    val tabColor = VenomColors.MidnightSurface.toArgb()
    val (weeklyRing, fiveHourRing) = remember(agy.quotaMetrics, agy.quotaText) {
        AgyReferencePreferences.parseQuotaRingMetrics(agy.quotaMetrics, agy.quotaText)
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Real Account / Plan Card
        AgyGlassCard(
            cornerRadius = 24.dp,
            borderColor = if (agy.authenticated) VenomColors.EmeraldAccent.copy(alpha = 0.28f) else VenomColors.GlassBorderSubtle,
            contentPadding = 16.dp
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AgyProfileAvatar(
                    pictureUrl = profile.pictureUrl,
                    displayName = profile.bestDisplayName,
                    email = profile.email,
                    authenticated = agy.authenticated,
                    size = 48.dp
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = profile.bestDisplayName.ifBlank {
                            if (agy.authenticated) "Signed in" else "Not signed in"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            profile.email.isNotBlank() -> profile.email
                            !agy.authenticated -> "Sign in to sync live usage"
                            agy.cliVersion.isNotBlank() -> "Antigravity CLI ${agy.cliVersion}"
                            else -> "Account email unavailable"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (profile.plan.isNotBlank()) {
                    AgyMiniMetaChip(
                        text = profile.plan,
                        accent = VenomColors.EmeraldAccent
                    )
                }
            }
            HorizontalDivider(color = VenomColors.GlassBorderSubtle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        val opened = openInCustomTabOrBrowser(context, "https://one.google.com/about/plans", tabColor)
                        if (!opened) onFeedback("Could not open subscription page.")
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_external_link),
                        contentDescription = null,
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Upgrade / Manage subscription",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.CyanAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_arc_chevron_right),
                    contentDescription = null,
                    tint = VenomColors.CyanAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Gemini Models Circular Quota Rings Card (or honest "Quota unavailable" Empty State)
        AgyGlassSectionHeader(
            title = "Gemini Models",
            trailingText = if (weeklyRing != null || fiveHourRing != null) "Live quota" else "Unavailable"
        )
        if (weeklyRing == null && fiveHourRing == null) {
            AgyGlassEmptyState(
                iconRes = R.drawable.ic_bolt,
                title = "Quota unavailable",
                subtitle = if (!agy.bridgeOnline) "Engine offline. Connect and refresh to load live limits."
                else if (!agy.authenticated) "Sign in with Google to view live usage limits."
                else "Antigravity CLI did not report numeric limits. Tap refresh to retry.",
                accent = VenomColors.AmberAccent,
                actionLabel = if (onRefresh != null) "Refresh Limits" else null,
                onAction = onRefresh
            )
        } else {
            AgyGlassCard(cornerRadius = 24.dp, contentPadding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuotaCircularRingCard(
                        title = "Weekly Limit Remaining",
                        data = weeklyRing,
                        accent = VenomColors.EmeraldAccent,
                        modifier = Modifier.weight(1f)
                    )
                    QuotaCircularRingCard(
                        title = "Five Hour Limit Remaining",
                        data = fiveHourRing,
                        accent = VenomColors.CyanAccent,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuotaCircularRingCard(
    title: String,
    data: QuotaRingData?,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val pct = data?.remainingPercent
    val trackColor = VenomColors.GlassBorderSubtle
    val ringColor = when {
        pct == null -> trackColor
        pct <= 15 -> VenomColors.CrimsonAccent
        pct <= 35 -> VenomColors.AmberAccent
        else -> accent
    }
    val animatedSweep by animateFloatAsState(
        targetValue = if (pct != null) 360f * (pct / 100f) else 0f,
        animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing),
        label = "quotaRingSweep"
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(ClayColors.SurfaceSoft)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(18.dp))
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(modifier = Modifier.size(90.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(86.dp)) {
                val strokeWidth = 8.5.dp.toPx()
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
                if (pct != null) {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = animatedSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
            }
            Text(
                text = if (pct != null) "$pct%" else "—",
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp),
                color = if (pct != null) VenomColors.TextPrimary else VenomColors.TextMuted,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
        Text(
            text = when {
                pct == null -> "Unavailable"
                data.resetText.isNotBlank() -> data.resetText
                else -> "Live"
            },
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = VenomColors.TextMuted,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Appearance Screen (Ultra-clean):
 * - Color scheme segmented pill ONLY: System | Light | Dark (wired live)
 */
@Composable
fun AgyAppearanceReferenceScreen(
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val selectedScheme by AgyReferencePreferences.colorSchemeFlow.collectAsState()

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(ClayColors.SurfaceWhite)
                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Color scheme",
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ClayColors.SurfaceSoft)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AgyColorScheme.entries.forEach { scheme ->
                    val active = selectedScheme == scheme
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) ClayColors.SurfaceWhite else Color.Transparent)
                            .border(
                                width = if (active) 1.dp else 0.dp,
                                color = if (active) VenomColors.CyanAccent.copy(alpha = 0.5f) else Color.Transparent,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                AgyReferencePreferences.setColorScheme(context, scheme)
                                onFeedback("Color scheme: ${scheme.label}")
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = scheme.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) VenomColors.TextPrimary else VenomColors.TextSecondary,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

/**
 * Real Google / Antigravity Account Profile Card:
 * Real profile photo (OkHttp LRU cached; fallback = real first letter of user's name/email),
 * real display name, real email, real plan (or honest "Active" if none returned),
 * and working Sign In / Switch Account / Sign Out actions.
 */
@Composable
fun AgyAccountProfileCard(
    authenticated: Boolean,
    profile: AgyProfileInfo,
    cliVersion: String,
    bridgeOnline: Boolean,
    onSignInOrSwitch: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayTitle = profile.bestDisplayName.ifBlank {
        if (authenticated) "Signed in" else "Not signed in"
    }
    val subtitleText = when {
        profile.email.isNotBlank() -> profile.email
        authenticated -> "Refresh to sync email"
        else -> "Sign in with Google to use Antigravity"
    }
    val statusBadge = when {
        profile.plan.isNotBlank() -> profile.plan
        authenticated -> "ACTIVE"
        bridgeOnline -> "SIGNED OUT"
        else -> "OFFLINE"
    }

    val badgeColor = when {
        authenticated -> VenomColors.EmeraldAccent
        bridgeOnline -> VenomColors.AmberAccent
        else -> VenomColors.TextMuted
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AgyGlassCard(
            cornerRadius = 24.dp,
            borderColor = if (authenticated) VenomColors.CyanAccent.copy(alpha = 0.30f) else VenomColors.GlassBorderSubtle,
            contentPadding = 18.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AgyProfileAvatar(
                    pictureUrl = profile.pictureUrl,
                    displayName = profile.bestDisplayName,
                    email = profile.email,
                    authenticated = authenticated,
                    size = 68.dp
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AgyMiniMetaChip(text = statusBadge, accent = badgeColor)
                    if (cliVersion.isNotBlank()) {
                        AgyMiniMetaChip(text = "CLI $cliVersion", accent = VenomColors.CyanAccent)
                    }
                }
            }

            HorizontalDivider(color = VenomColors.GlassBorderSubtle)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                        .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.42f), RoundedCornerShape(14.dp))
                        .clickable(onClick = onSignInOrSwitch)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_google_logo),
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (authenticated) "Switch Account" else "Sign in with Google",
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.CyanAccent,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                if (authenticated) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(VenomColors.CrimsonAccent.copy(alpha = 0.12f))
                            .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.36f), RoundedCornerShape(14.dp))
                            .clickable(onClick = onSignOut)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Sign Out",
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.CrimsonAccent,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * "+ No project ▾" Folder Picker ModalBottomSheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgyProjectPickerBottomSheet(
    currentPath: String,
    recentProjects: List<String>,
    onSelectProject: (String) -> Unit,
    onClearProject: () -> Unit,
    onBrowseFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    var newProjectName by remember { mutableStateOf("") }
    var showCreate by remember { mutableStateOf(false) }

    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.80f).dp
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ClayColors.SurfaceWhite,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Select Project Folder",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )

            // Quick Actions
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetActionPill("Browse folder", VenomColors.CyanAccent, Modifier.weight(1f)) {
                    onDismiss()
                    onBrowseFolder()
                }
                SheetActionPill("+ New project", VenomColors.VioletAccent, Modifier.weight(1f)) {
                    showCreate = !showCreate
                }
            }

            if (showCreate) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newProjectName,
                        onValueChange = { newProjectName = it },
                        placeholder = { Text("my-app") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = ClayColors.SurfaceSoft,
                            unfocusedContainerColor = ClayColors.SurfaceSoft,
                            focusedTextColor = VenomColors.TextPrimary,
                            unfocusedTextColor = VenomColors.TextPrimary,
                            focusedBorderColor = VenomColors.CyanAccent,
                            unfocusedBorderColor = VenomColors.GlassBorderSubtle
                        )
                    )
                    TextButton(onClick = {
                        val clean = newProjectName.trim().replace(Regex("[^A-Za-z0-9._-]"), "-")
                        if (clean.isNotEmpty()) {
                            val dir = File("/storage/emulated/0/VenomProjects", clean).apply { mkdirs() }
                            onSelectProject(dir.absolutePath)
                            onDismiss()
                        }
                    }) {
                        Text("Create", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (recentProjects.isNotEmpty()) {
                Text(
                    text = "RECENT PROJECTS",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = VenomColors.TextMuted,
                    fontWeight = FontWeight.Bold
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(180.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(recentProjects, key = { "proj_$it" }) { path ->
                        val active = path == currentPath
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) VenomColors.CyanAccent.copy(alpha = 0.12f) else ClayColors.SurfaceSoft)
                                .border(1.dp, if (active) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
                                .clickable { onSelectProject(path); onDismiss() }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AgyReferencePreferences.extractProjectName(path),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Text(
                                    text = path,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                                    color = VenomColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (active) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = VenomColors.CyanAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (currentPath.isNotBlank()) {
                TextButton(
                    onClick = { onClearProject(); onDismiss() },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("No project (clear)", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SheetActionPill(label: String, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = accent, fontWeight = FontWeight.Bold)
    }
}

/**
 * Shield Permission Quick Popup (composer Shield icon):
 * - "Proceed in sandbox" vs "Strict (ask every time)" toggle
 *   synced to ~/.gemini/antigravity-cli/settings.json (`toolPermission`)
 * - "All Permissions" link opening the full Permissions module screen.
 */
@Composable
fun AgyShieldPermissionDialog(
    currentMode: com.venomai.free.taskagent.AgyPermissionMode,
    onSelectMode: (com.venomai.free.taskagent.AgyPermissionMode) -> Unit,
    onOpenAllPermissions: () -> Unit,
    onDismiss: () -> Unit
) {
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp * 0.80f).dp
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxDialogHeight)
                .clip(RoundedCornerShape(24.dp))
                .background(ClayColors.SurfaceWhite)
                .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(VenomColors.EmeraldAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = null,
                        tint = VenomColors.EmeraldAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "Tool Permission",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
            com.venomai.free.taskagent.AgyPermissionMode.entries.forEach { mode ->
                val selected = currentMode == mode
                val accent = when (mode) {
                    com.venomai.free.taskagent.AgyPermissionMode.FULL_ACCESS -> VenomColors.AmberAccent
                    com.venomai.free.taskagent.AgyPermissionMode.AUTO_EDIT -> VenomColors.EmeraldAccent
                    com.venomai.free.taskagent.AgyPermissionMode.ASK -> VenomColors.CyanAccent
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) accent.copy(alpha = 0.12f) else ClayColors.SurfaceSoft)
                        .border(1.dp, if (selected) accent else VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                        .clickable { onSelectMode(mode); onDismiss() }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(mode.label, style = MaterialTheme.typography.bodySmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        Text(mode.subtitle, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = VenomColors.TextMuted)
                    }
                    if (selected) {
                        Icon(painter = painterResource(id = R.drawable.ic_check), contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
            HorizontalDivider(color = VenomColors.GlassBorderSubtle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDismiss(); onOpenAllPermissions() }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("All Permissions & Saved Rules", style = MaterialTheme.typography.labelLarge, color = VenomColors.CyanAccent, fontWeight = FontWeight.SemiBold)
                Icon(painter = painterResource(id = R.drawable.ic_arc_chevron_right), contentDescription = null, tint = VenomColors.CyanAccent, modifier = Modifier.size(16.dp))
            }
        }
    }
}
