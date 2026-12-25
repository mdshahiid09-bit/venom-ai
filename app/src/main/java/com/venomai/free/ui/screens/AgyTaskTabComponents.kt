package com.venomai.free.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.venomai.free.R
import com.venomai.free.taskagent.AgyAuthCardPhase
import com.venomai.free.taskagent.AgyAuthCardState
import com.venomai.free.taskagent.AgySessionRecord
import com.venomai.free.taskagent.LogLineEntry
import com.venomai.free.taskagent.TaskAgentUiState
import com.venomai.free.terminal.LinuxEnvState
import com.venomai.free.terminal.LinuxEnvStatus
import com.venomai.free.terminal.TerminalFormatters
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.claySurface
import com.venomai.free.ui.theme.VenomColors

/**
 * Launches a URL inside a Chrome Custom Tab (official Android Custom Tabs intent extras,
 * zero extra Gradle dependencies), falling back safely to the default system browser.
 */
fun openInCustomTabOrBrowser(
    context: Context,
    url: String,
    toolbarColorArgb: Int
): Boolean {
    val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
    val pm = context.packageManager

    // Try finding a browser implementing CustomTabsService first
    val serviceIntent = Intent("android.support.customtabs.action.CustomTabsService")
    val customTabPkg = runCatching {
        val resolved = pm.queryIntentServices(serviceIntent, 0)
        resolved.firstOrNull { it.serviceInfo?.packageName == "com.android.chrome" }?.serviceInfo?.packageName
            ?: resolved.firstOrNull()?.serviceInfo?.packageName
    }.getOrNull()

    if (!customTabPkg.isNullOrBlank()) {
        val customTabIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage(customTabPkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtras(
                Bundle().apply {
                    putBinder("android.support.customtabs.extra.SESSION", null)
                    putInt("android.support.customtabs.extra.TOOLBAR_COLOR", toolbarColorArgb)
                    putInt("android.support.customtabs.extra.TITLE_VISIBILITY", 1)
                }
            )
        }
        if (runCatching { context.startActivity(customTabIntent) }.isSuccess) {
            return true
        }
    }

    // Safe fallback to default system browser
    val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching { context.startActivity(fallback) }.isSuccess
}

/**
 * 1st-time Linux Environment setup card — rendered ONLY when user opens Chat -> Task Tab
 * (never added to main app onboarding). Auto-adapts Light Clay Pastel <-> Dark Obsidian Glass.
 */
@Composable
fun AgyLinuxSetupCard(
    linuxEnv: LinuxEnvState,
    onInstallOrRetry: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isBusy = linuxEnv.status == LinuxEnvStatus.DOWNLOADING || linuxEnv.status == LinuxEnvStatus.EXTRACTING
    val isError = linuxEnv.status == LinuxEnvStatus.ERROR

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .animateContentSize(),
            padding = 22.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.VioletAccent.copy(alpha = 0.14f))
                        .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_layers),
                        contentDescription = null,
                        tint = VenomColors.VioletAccent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isBusy -> "Setting up Linux Engine..."
                            isError -> "Setup Needs Retry"
                            else -> "Linux Environment Setup"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "First-time setup for Antigravity CLI",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Size & Wi-Fi notice pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SetupNoticePill(
                    text = "~400 MB download",
                    accent = VenomColors.CyanAccent,
                    modifier = Modifier.weight(1f)
                )
                SetupNoticePill(
                    text = "Wi-Fi recommended",
                    accent = VenomColors.AmberAccent,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Includes ARM64 Linux, Node 22, Python 3, Git, and the official Antigravity CLI. Downloaded once and reused across updates.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )

            if (isBusy) {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = linuxEnv.currentStage.ifBlank { "Preparing environment..." },
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.CyanAccent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${linuxEnv.progressPercent}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (linuxEnv.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(6.dp)),
                    color = VenomColors.CyanAccent,
                    trackColor = VenomColors.GlassFillStrong
                )
                Spacer(modifier = Modifier.height(6.dp))
                val telemetry = buildString {
                    if (linuxEnv.totalBytes > 0L) {
                        append(TerminalFormatters.formatBytes(linuxEnv.downloadedBytes))
                        append(" / ")
                        append(TerminalFormatters.formatBytes(linuxEnv.totalBytes))
                    } else {
                        append(linuxEnv.statusMessage)
                    }
                    if (linuxEnv.speedBytesPerSec > 0L) {
                        append(" • ")
                        append(TerminalFormatters.formatBytes(linuxEnv.speedBytesPerSec))
                        append("/s")
                    }
                }
                Text(
                    text = telemetry,
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isError) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(VenomColors.CrimsonAccent.copy(alpha = 0.12f))
                        .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_error),
                        contentDescription = null,
                        tint = VenomColors.CrimsonAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = linuxEnv.statusMessage.ifBlank { "Download interrupted. Check internet connection and retry." },
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onLater,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (isBusy) "Hide" else "Later",
                        color = VenomColors.TextSecondary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Button(
                    onClick = onInstallOrRetry,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.VioletAccent,
                        contentColor = VenomColors.onAccent(VenomColors.VioletAccent)
                    ),
                    modifier = Modifier.weight(1.4f)
                ) {
                    Text(
                        text = when {
                            isBusy -> "Installing..."
                            isError -> "Retry Setup"
                            else -> "Install (~400 MB)"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupNoticePill(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Centered theme-matching "Sign in with Google" Auth Card for Antigravity CLI.
 * - Opens Google OAuth in Chrome Custom Tab (fallback to system browser)
 * - ZERO clipboard auto-read
 * - Auto-verifies immediately when user manually pastes a valid-looking Authorize code
 * - Supports EMPTY, AWAITING_CODE, VERIFYING (+Cancel), INVALID_OR_EXPIRED, OFFLINE_OR_TIMEOUT, CANCELLED, SUCCESS
 */
@Composable
fun AgyGoogleAuthCard(
    authState: AgyAuthCardState,
    bridgeOnline: Boolean,
    isLaunchingBrowser: Boolean,
    onSignInClick: () -> Unit,
    onCodeChanged: (String) -> Unit,
    onManualVerifyClick: () -> Unit,
    onCancelVerify: () -> Unit,
    onRetry: () -> Unit,
    onStartEngineClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Progressive Sign-In flow: HIDE Authorize code field initially!
    // Reveal smoothly ONLY after user taps "Sign in with Google", opens browser, and returns (or if code/error exists).
    var waitingForBrowserReturn by remember { mutableStateOf(false) }
    var returnedFromBrowser by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, waitingForBrowserReturn) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && waitingForBrowserReturn) {
                returnedFromBrowser = true
                waitingForBrowserReturn = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val showCodeField = returnedFromBrowser ||
        authState.codeInput.isNotBlank() ||
        authState.phase == AgyAuthCardPhase.VERIFYING ||
        authState.phase == AgyAuthCardPhase.INVALID_OR_EXPIRED ||
        authState.phase == AgyAuthCardPhase.OFFLINE_OR_TIMEOUT ||
        authState.phase == AgyAuthCardPhase.CANCELLED

    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .animateContentSize(),
            padding = 24.dp
        ) {
            // Centered Brand Icon & Heading
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(
                            if (authState.phase == AgyAuthCardPhase.SUCCESS) {
                                VenomColors.EmeraldAccent.copy(alpha = 0.16f)
                            } else {
                                VenomColors.VioletAccent.copy(alpha = 0.12f)
                            }
                        )
                        .border(
                            1.dp,
                            if (authState.phase == AgyAuthCardPhase.SUCCESS) {
                                VenomColors.EmeraldAccent.copy(alpha = 0.5f)
                            } else {
                                VenomColors.GlassBorder
                            },
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(
                            id = if (authState.phase == AgyAuthCardPhase.SUCCESS) R.drawable.ic_check else R.drawable.ic_google_logo
                        ),
                        contentDescription = null,
                        tint = if (authState.phase == AgyAuthCardPhase.SUCCESS) VenomColors.EmeraldAccent else Color.Unspecified,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Text(
                    text = when (authState.phase) {
                        AgyAuthCardPhase.SUCCESS -> "Signed in to Google"
                        AgyAuthCardPhase.VERIFYING -> "Verifying Authorize code..."
                        else -> "Sign in with Google"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = when (authState.phase) {
                        AgyAuthCardPhase.SUCCESS -> "Antigravity CLI session verified. Opening workspace..."
                        else -> "Official Google OAuth for Antigravity CLI — zero API keys needed."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }

            if (authState.phase == AgyAuthCardPhase.SUCCESS) {
                Spacer(modifier = Modifier.height(14.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = VenomColors.EmeraldAccent,
                    trackColor = VenomColors.GlassFillStrong
                )
                return@GlassCard
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Offline Engine Notice (when Linux engine isn't responding yet)
            if (!bridgeOnline && authState.phase != AgyAuthCardPhase.VERIFYING) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(VenomColors.AmberAccent.copy(alpha = 0.12f))
                        .border(1.dp, VenomColors.AmberAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onStartEngineClick)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_circle_alert),
                        contentDescription = null,
                        tint = VenomColors.AmberAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Linux engine is starting — tap here to restart or tap Sign in below to auto-start.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.AmberAccent,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // State-specific 3-step visual guide (Empty / Awaiting)
            if (authState.phase == AgyAuthCardPhase.EMPTY || authState.phase == AgyAuthCardPhase.AWAITING_CODE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ClayColors.SurfaceSoft)
                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuthGuideStepRow(number = "1", text = "Tap Sign in with Google", active = authState.phase == AgyAuthCardPhase.EMPTY)
                    AuthGuideStepRow(number = "2", text = "Copy the Authorize code from browser", active = authState.phase == AgyAuthCardPhase.AWAITING_CODE)
                    AuthGuideStepRow(number = "3", text = "Paste here — verifies automatically", active = authState.codeInput.isNotBlank())
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // Error / Offline / Cancelled honest banners
            when (authState.phase) {
                AgyAuthCardPhase.INVALID_OR_EXPIRED -> {
                    AuthFeedbackBanner(
                        iconRes = R.drawable.ic_error,
                        accent = VenomColors.CrimsonAccent,
                        message = authState.errorMessage ?: "Invalid or expired Authorize code. Re-open browser and paste a fresh code."
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                AgyAuthCardPhase.OFFLINE_OR_TIMEOUT -> {
                    AuthFeedbackBanner(
                        iconRes = R.drawable.ic_circle_alert,
                        accent = VenomColors.AmberAccent,
                        message = authState.errorMessage ?: "No internet connection or request timed out. Check connection and retry."
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                AgyAuthCardPhase.CANCELLED -> {
                    AuthFeedbackBanner(
                        iconRes = R.drawable.ic_info,
                        accent = VenomColors.TextSecondary,
                        message = authState.errorMessage ?: "Verification cancelled."
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                else -> Unit
            }

            // Primary Sign in with Google CTA
            Button(
                onClick = {
                    waitingForBrowserReturn = true
                    onSignInClick()
                },
                enabled = authState.phase != AgyAuthCardPhase.VERIFYING && !isLaunchingBrowser,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.VioletAccent.copy(alpha = 0.2f),
                    contentColor = VenomColors.TextPrimary
                ),
                border = androidx.compose.foundation.BorderStroke(1.dp, VenomColors.VioletAccent.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isLaunchingBrowser) {
                    CircularProgressIndicator(
                        color = VenomColors.CyanAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Opening browser...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_external_link),
                        contentDescription = null,
                        tint = VenomColors.CyanAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (authState.phase == AgyAuthCardPhase.INVALID_OR_EXPIRED) {
                            "Re-open Google Sign-In"
                        } else {
                            "Sign in with Google"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Authorize code manual-paste field — HIDDEN initially; smoothly animates in
            // ONLY after tapping Sign in with Google -> returning from browser (ZERO clipboard auto-read).
            AnimatedVisibility(
                visible = showCodeField,
                enter = expandVertically(animationSpec = tween(260, easing = FastOutSlowInEasing)) + fadeIn(tween(220)),
                exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(tween(160))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedTextField(
                        value = authState.codeInput,
                        onValueChange = onCodeChanged,
                        enabled = authState.phase != AgyAuthCardPhase.VERIFYING,
                        label = {
                            Text(
                                text = "Authorize code",
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        placeholder = {
                            Text(
                                text = "Paste Authorize code here...",
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextMuted
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = ClayColors.SurfaceSoft,
                            unfocusedContainerColor = ClayColors.SurfaceSoft,
                            focusedTextColor = VenomColors.TextPrimary,
                            unfocusedTextColor = VenomColors.TextPrimary,
                            focusedBorderColor = VenomColors.CyanAccent,
                            unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                            focusedLabelColor = VenomColors.CyanAccent,
                            unfocusedLabelColor = VenomColors.TextSecondary,
                            cursorColor = VenomColors.CyanAccent
                        )
                    )
                }
            }

            // Verifying state: inline spinner + Cancel button
            if (authState.phase == AgyAuthCardPhase.VERIFYING) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.CyanAccent.copy(alpha = 0.12f))
                        .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        color = VenomColors.CyanAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Verifying with Google...",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onCancelVerify) {
                        Text("Cancel", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Subtle manual Verify fallback (when typed char-by-char) or Retry button on error/offline
            if (authState.phase == AgyAuthCardPhase.OFFLINE_OR_TIMEOUT || authState.phase == AgyAuthCardPhase.INVALID_OR_EXPIRED) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRetry,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_refresh),
                            contentDescription = null,
                            tint = VenomColors.CyanAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                    if (authState.phase == AgyAuthCardPhase.INVALID_OR_EXPIRED) {
                        Button(
                            onClick = onSignInClick,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VenomColors.CyanAccent,
                                contentColor = VenomColors.onAccent(VenomColors.CyanAccent)
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Re-open Browser", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else if (authState.isManualSubmitVisible && authState.phase != AgyAuthCardPhase.VERIFYING) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onManualVerifyClick) {
                        Text("Verify code", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthGuideStepRow(
    number: String,
    text: String,
    active: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(
                    if (active) VenomColors.VioletAccent else VenomColors.GlassFillStrong
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) VenomColors.onAccent(VenomColors.VioletAccent) else VenomColors.TextSecondary,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (active) VenomColors.TextPrimary else VenomColors.TextSecondary,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal
        )
    }
}

@Composable
private fun AuthFeedbackBanner(
    @DrawableRes iconRes: Int,
    accent: Color,
    message: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.38f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.labelSmall,
            color = accent
        )
    }
}

/**
 * Sleek collapsible Terminal Logs chip/card — COLLAPSED by default,
 * expands ONLY when the user taps it.
 */
@Composable
fun AgyCollapsibleTerminalCard(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    isRunning: Boolean,
    statusLabel: String?,
    terminalOutput: String,
    logLines: List<LogLineEntry> = emptyList(),
    liveStepsCount: Int,
    onOpenFullConsole: () -> Unit,
    onCopyLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ClayColors.SurfaceWhite)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
            .animateContentSize()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpanded)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isRunning) VenomColors.CyanAccent else VenomColors.EmeraldAccent)
            )
            Icon(
                painter = painterResource(id = R.drawable.ic_bolt),
                contentDescription = null,
                tint = VenomColors.CyanAccent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = statusLabel?.takeIf { it.isNotBlank() } ?: "Terminal logs",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (liveStepsCount > 0) {
                Text(
                    text = "$liveStepsCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.CyanAccent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 1.dp)
                )
            }
            Text(
                text = if (expanded) "Hide" else "Logs",
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextSecondary,
                fontWeight = FontWeight.Medium
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalDivider(color = VenomColors.GlassBorderSubtle)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp, max = 180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ClayColors.SurfaceSoft)
                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    if (logLines.isNotEmpty()) {
                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            items(logLines, key = { it.id }) { line ->
                                Text(
                                    text = line.text,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    ),
                                    color = VenomColors.TextSecondary
                                )
                            }
                        }
                    } else {
                        Text(
                            text = terminalOutput.ifBlank { "No live terminal output yet. Run a task or open Console." },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            ),
                            color = VenomColors.TextSecondary
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onCopyLogs) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_copy),
                            contentDescription = null,
                            tint = VenomColors.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copy", color = VenomColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = onOpenFullConsole) {
                        Text("Open Console", color = VenomColors.CyanAccent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Full-width edge-to-edge Soft Frosted Neutral Glass Navigation Drawer / Menu.
 * Strictly constrained to visible screen bounds with reactive status-bar, cutout,
 * gesture/navigation-bar, and IME insets so the pinned footer (Settings + New Chat)
 * never clips on any Android device or OEM skin.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgyDrawerOverlay(
    visible: Boolean,
    taskState: TaskAgentUiState,
    agyOnline: Boolean,
    workspaceFileCount: Int,
    historySearchQuery: String,
    sessionClockNowMs: Long,
    isVerifiedMasterAdmin: Boolean,
    drawerMenuSessionId: String?,
    onDismiss: () -> Unit,
    onHistorySearchChange: (String) -> Unit,
    onNewTask: () -> Unit,
    onSelectSession: (AgySessionRecord) -> Unit,
    onOpenSessionMenu: (String) -> Unit,
    onDismissSessionMenu: () -> Unit,
    onTogglePinSession: (AgySessionRecord) -> Unit,
    onToggleArchiveSession: (AgySessionRecord) -> Unit = {},
    onRenameSession: (AgySessionRecord) -> Unit,
    onDeleteSession: (AgySessionRecord) -> Unit,
    onOpenSavedContext: () -> Unit,
    onOpenAgentMonitor: () -> Unit = {},
    onOpenProjectFiles: () -> Unit,
    onOpenFolder: () -> Unit = {},
    onOpenPendingDiffs: () -> Unit,
    onOpenGitBranchStatus: () -> Unit,
    onOpenTestRunner: () -> Unit,
    onOpenAuthAction: () -> Unit,
    onSignOut: () -> Unit,
    onOpenSafetySettings: () -> Unit,
    onOpenChatSettings: () -> Unit = {},
    onExpandLiveLogs: () -> Unit,
    onClearChat: () -> Unit = {},
    onOpenAdminCenter: () -> Unit
) {
    // Keep true full-height Dialog mounted during smooth slide-out/fade-out exit
    var showDialog by remember { mutableStateOf(visible) }
    var animateContent by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            showDialog = true
            animateContent = true
        } else if (showDialog) {
            animateContent = false
            kotlinx.coroutines.delay(220L)
            showDialog = false
        }
    }
    if (!showDialog) return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val view = LocalView.current
        val hostContext = LocalContext.current
        val density = LocalDensity.current
        val isDark = VenomColors.isDarkMode

        // Reactive insets state updated immediately via OnApplyWindowInsetsListener
        // (fixes OEM Android Dialogs where initial getRootWindowInsets() is null/0px)
        var listenerTopPx by remember { mutableStateOf(0) }
        var listenerNavBottomPx by remember { mutableStateOf(0) }
        var listenerGestureBottomPx by remember { mutableStateOf(0) }
        var listenerImeBottomPx by remember { mutableStateOf(0) }

        DisposableEffect(view, isDark) {
            val win = (view.parent as? DialogWindowProvider)?.window
            if (win != null) {
                WindowCompat.setDecorFitsSystemWindows(win, false)
                win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                win.setLayout(
                    android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.MATCH_PARENT
                )
                win.setGravity(android.view.Gravity.FILL)
                @Suppress("DEPRECATION")
                win.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                win.statusBarColor = android.graphics.Color.TRANSPARENT
                win.navigationBarColor = android.graphics.Color.TRANSPARENT
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    win.attributes = win.attributes.apply {
                        layoutInDisplayCutoutMode =
                            android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    win.isNavigationBarContrastEnforced = false
                    win.isStatusBarContrastEnforced = false
                }
                val ctrl = WindowCompat.getInsetsController(win, view)
                ctrl.isAppearanceLightStatusBars = !isDark
                ctrl.isAppearanceLightNavigationBars = !isDark
            }

            fun captureInsets(insets: WindowInsetsCompat?) {
                if (insets == null) return
                val top = insets.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()).top
                val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                val gest = insets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures()).bottom
                val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                if (top > 0) listenerTopPx = maxOf(listenerTopPx, top)
                if (nav >= 0) listenerNavBottomPx = nav
                if (gest >= 0) listenerGestureBottomPx = gest
                listenerImeBottomPx = ime
            }

            captureInsets(ViewCompat.getRootWindowInsets(view))
            (hostContext as? android.app.Activity)?.window?.decorView?.let {
                captureInsets(ViewCompat.getRootWindowInsets(it))
            }

            ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
                captureInsets(insets)
                insets
            }
            ViewCompat.requestApplyInsets(view)
            onDispose {
                ViewCompat.setOnApplyWindowInsetsListener(view, null)
            }
        }

        // Combine Compose window insets + reactive listener insets + host Activity insets
        val composeStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().value
        val composeCutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding().value
        val composeNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().value
        val composeTappableBottom = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding().value
        val composeImeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding().value

        val activityRootInsets = (hostContext as? android.app.Activity)?.window?.decorView?.let {
            ViewCompat.getRootWindowInsets(it)
        }
        val actTopPx = activityRootInsets?.getInsets(
            WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
        )?.top ?: 0
        val actNavPx = activityRootInsets?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        val actGestPx = activityRootInsets?.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())?.bottom ?: 0
        val actImePx = activityRootInsets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0

        val realTopInsetDp = com.venomai.free.taskagent.AgyDrawerLayoutHelper.computeEffectiveTopInsetDp(
            composeStatusTopDp = composeStatusTop,
            composeCutoutTopDp = composeCutoutTop,
            compatRootTopDp = with(density) { maxOf(listenerTopPx, actTopPx).toDp().value }
        ).dp
        val realBottomInsetDp = com.venomai.free.taskagent.AgyDrawerLayoutHelper.computeEffectiveBottomInsetDp(
            composeNavBottomDp = composeNavBottom,
            composeTappableBottomDp = composeTappableBottom,
            compatNavBottomDp = with(density) { maxOf(listenerNavBottomPx, actNavPx).toDp().value },
            compatGestureBottomDp = with(density) { maxOf(listenerGestureBottomPx, actGestPx).toDp().value },
            imeBottomDp = maxOf(composeImeBottom, with(density) { maxOf(listenerImeBottomPx, actImePx).toDp().value })
        ).dp

        // Soft Frosted Neutral Glass for DEFAULT / LIQUID_GLASS; full VenomDesignSystem tokens for active themes
        val activeDs = com.venomai.free.ui.designsystem.LocalVenomDesignSystem.current
        val useCustomDs = VenomColors.activeDesignTheme != com.venomai.free.data.model.UiDesignTheme.DEFAULT &&
            VenomColors.activeDesignTheme != com.venomai.free.data.model.UiDesignTheme.LIQUID_GLASS
        val drawerBg = if (useCustomDs) activeDs.colors.background else if (isDark) Color(0xFF0E1117) else Color(0xFFF5F6F8)
        val frostedFill = if (useCustomDs) activeDs.colors.surface else if (isDark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.84f)
        val frostedHairline = if (useCustomDs) activeDs.colors.outline else if (isDark) Color.White.copy(alpha = 0.09f) else Color(0xFF0F172A).copy(alpha = 0.08f)
        val activeRowFill = if (useCustomDs) activeDs.colors.primary.copy(alpha = if (isDark) 0.22f else 0.14f) else if (isDark) Color.White.copy(alpha = 0.11f) else Color(0xFF0F172A).copy(alpha = 0.07f)
        val textPrimary = if (useCustomDs) activeDs.colors.onSurface else if (isDark) Color(0xFFF3F5F8) else Color(0xFF141821)
        val textSecondary = if (useCustomDs) activeDs.colors.onSurfaceMuted else if (isDark) Color(0xFFB4BDCB) else Color(0xFF4B5565)
        val textMuted = if (useCustomDs) activeDs.colors.onSurfaceMuted else if (isDark) Color(0xFF7F8A9C) else Color(0xFF7A8494)
        val primaryPillBg = if (useCustomDs) activeDs.colors.primary else if (isDark) Color(0xFFF1F5F9) else Color(0xFF141821)
        val primaryPillFg = if (useCustomDs) activeDs.colors.onPrimary else if (isDark) Color(0xFF0E1117) else Color(0xFFF8FAFC)

        AnimatedVisibility(
            visible = animateContent,
            enter = slideInHorizontally(initialOffsetX = { -it / 5 }, animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
            exit = slideOutHorizontally(targetOffsetX = { -it / 5 }, animationSpec = tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(160))
        ) {
            var showArchivedOnly by remember { mutableStateOf(false) }
            var actionSheetSession by remember { mutableStateOf<AgySessionRecord?>(null) }
            val authed = taskState.agyBridgeStatus.authenticated
            val archivedCount = remember(taskState.sessions) {
                taskState.sessions.count { it.archived }
            }
            LaunchedEffect(archivedCount) {
                if (archivedCount == 0 && showArchivedOnly) showArchivedOnly = false
            }
            val recentSessions = remember(taskState.sessions, historySearchQuery, showArchivedOnly) {
                val q = historySearchQuery.trim()
                val filteredByArchive = taskState.sessions.filter { it.archived == showArchivedOnly }
                val base = if (q.isEmpty()) filteredByArchive
                else filteredByArchive.filter { it.title.contains(q, ignoreCase = true) }
                base.sortedWith(compareByDescending<AgySessionRecord> { it.pinned }.thenByDescending { it.updatedAtMs })
            }

            // Full-bleed background fills edge-to-edge behind system bars
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(drawerBg)
            ) {
                // Inner root Column strictly inside safe system insets (zero cutoff on any screen)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = realTopInsetDp, bottom = realBottomInsetDp)
                ) {
                    // 1. Minimal Top Header Bar (56.dp): "Menu" left + circular Close right
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Text(
                                text = "Menu",
                                style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp),
                                color = textPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            agyOnline && authed -> VenomColors.EmeraldAccent
                                            agyOnline -> VenomColors.AmberAccent
                                            else -> VenomColors.CrimsonAccent
                                        }
                                    )
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(frostedFill)
                                .border(0.8.dp, frostedHairline, CircleShape)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_close),
                                contentDescription = "Close menu",
                                tint = textSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    // 2. Compact 2x2 Real Modules Grid (neutral frosted glass tiles, zero fake items)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DrawerModuleTile(
                                iconRes = R.drawable.ic_document,
                                label = "Project Files",
                                badge = workspaceFileCount.takeIf { it > 0 }?.toString(),
                                fill = frostedFill,
                                borderColor = frostedHairline,
                                textColor = textPrimary,
                                iconTint = textSecondary,
                                mutedColor = textMuted,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onOpenProjectFiles()
                                    onDismiss()
                                }
                            )
                            DrawerModuleTile(
                                iconRes = R.drawable.ic_layers,
                                label = "Agent Monitor",
                                badge = taskState.runningSessionIds.size.takeIf { it > 0 }?.toString(),
                                badgeAccent = VenomColors.EmeraldAccent,
                                fill = frostedFill,
                                borderColor = frostedHairline,
                                textColor = textPrimary,
                                iconTint = textSecondary,
                                mutedColor = textMuted,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onOpenAgentMonitor()
                                    onDismiss()
                                }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DrawerModuleTile(
                                iconRes = R.drawable.ic_bolt,
                                label = "Terminal",
                                fill = frostedFill,
                                borderColor = frostedHairline,
                                textColor = textPrimary,
                                iconTint = textSecondary,
                                mutedColor = textMuted,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onOpenTestRunner()
                                    onDismiss()
                                }
                            )
                            when {
                                isVerifiedMasterAdmin -> {
                                    DrawerModuleTile(
                                        iconRes = R.drawable.ic_shield,
                                        label = "Admin Center",
                                        fill = frostedFill,
                                        borderColor = frostedHairline,
                                        textColor = textPrimary,
                                        iconTint = VenomColors.AmberAccent,
                                        mutedColor = textMuted,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            onDismiss()
                                            onOpenAdminCenter()
                                        }
                                    )
                                }
                                taskState.messages.isNotEmpty() -> {
                                    DrawerModuleTile(
                                        iconRes = R.drawable.ic_trash,
                                        label = "Clear Chat",
                                        fill = frostedFill,
                                        borderColor = frostedHairline,
                                        textColor = VenomColors.CrimsonAccent,
                                        iconTint = VenomColors.CrimsonAccent,
                                        mutedColor = textMuted,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            onClearChat()
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // 3. Sticky Compact Search Bar right above RECENT
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(frostedFill)
                            .border(0.8.dp, frostedHairline, RoundedCornerShape(22.dp))
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search chats",
                                tint = textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (historySearchQuery.isEmpty()) {
                                    Text(
                                        text = "Search chats & tasks...",
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp),
                                        color = textMuted,
                                        maxLines = 1
                                    )
                                }
                                androidx.compose.foundation.text.BasicTextField(
                                    value = historySearchQuery,
                                    onValueChange = onHistorySearchChange,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 14.sp,
                                        color = textPrimary
                                    ),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(textPrimary),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (historySearchQuery.isNotBlank()) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_close),
                                    contentDescription = "Clear search",
                                    tint = textMuted,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onHistorySearchChange("") }
                                )
                            }
                        }
                    }

                    // 4. RECENT Header Row (fixed height)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (showArchivedOnly) "ARCHIVED" else "RECENT",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                letterSpacing = 0.9.sp
                            ),
                            color = textMuted,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (archivedCount > 0) {
                            Text(
                                text = if (showArchivedOnly) "Show Recent" else "Archived ($archivedCount)",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = textSecondary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { showArchivedOnly = !showArchivedOnly }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    // 5. ONLY Recent LazyColumn uses weight(1f) so nothing ever gets pushed off-screen
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = true)
                            .fillMaxWidth()
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (recentSessions.isEmpty()) {
                                item(key = "ws_empty_hist") {
                                    Text(
                                        text = when {
                                            historySearchQuery.isNotBlank() -> "No matching chats"
                                            showArchivedOnly -> "No archived chats"
                                            else -> "No recent chats yet"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = textMuted,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp)
                                    )
                                }
                            } else {
                                items(recentSessions, key = { "drawer_s_${it.id}" }) { rec ->
                                    ThemeDrawerSessionRow(
                                        rec = rec,
                                        isActive = rec.id == taskState.activeSessionId,
                                        isRunning = rec.id in taskState.runningSessionIds,
                                        activeFill = activeRowFill,
                                        textPrimary = textPrimary,
                                        textSecondary = textSecondary,
                                        onSelect = {
                                            onSelectSession(rec)
                                            onDismiss()
                                        },
                                        onLongPress = { actionSheetSession = rec }
                                    )
                                }
                            }
                        }

                        // Subtle vertical fade gradient so scrolling rows tuck neatly under pinned bottom bar
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(28.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, drawerBg)
                                    )
                                )
                        )
                    }

                    // 6. Pinned Bottom Bar: Circular Settings button left + "+ New Chat" pill right
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(drawerBg)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(frostedFill)
                                .border(0.8.dp, frostedHairline, CircleShape)
                                .clickable {
                                    onDismiss()
                                    onOpenSafetySettings()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_settings),
                                contentDescription = "Settings",
                                tint = textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(CircleShape)
                                .background(primaryPillBg)
                                .clickable {
                                    onHistorySearchChange("")
                                    showArchivedOnly = false
                                    onNewTask()
                                    onDismiss()
                                }
                                .padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_add),
                                contentDescription = "New Chat",
                                tint = primaryPillFg,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "New Chat",
                                style = MaterialTheme.typography.labelLarge,
                                color = primaryPillFg,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Session Long-Press Actions Sheet (Rename, Archive/Unarchive, Pin/Unpin, Delete)
                actionSheetSession?.let { target ->
                    AgySessionActionsSheet(
                        session = target,
                        onDismiss = { actionSheetSession = null },
                        onRename = {
                            actionSheetSession = null
                            onRenameSession(target)
                        },
                        onToggleArchive = {
                            actionSheetSession = null
                            onToggleArchiveSession(target)
                        },
                        onTogglePin = {
                            actionSheetSession = null
                            onTogglePinSession(target)
                        },
                        onDelete = {
                            actionSheetSession = null
                            onDeleteSession(target)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerModuleTile(
    @DrawableRes iconRes: Int,
    label: String,
    badge: String? = null,
    badgeAccent: Color? = null,
    fill: Color,
    borderColor: Color,
    textColor: Color,
    iconTint: Color,
    mutedColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(fill)
            .border(0.8.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
            color = textColor,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!badge.isNullOrBlank()) {
            val pillColor = badgeAccent ?: mutedColor
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = pillColor,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(pillColor.copy(alpha = 0.14f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun DrawerCategoryLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.9.sp),
        color = VenomColors.TextMuted,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun DrawerActionItem(
    @DrawableRes iconRes: Int,
    label: String,
    subtitle: String? = null,
    badge: String? = null,
    accent: Color = VenomColors.TextPrimary,
    tintIcon: Boolean = true,
    onClick: () -> Unit
) {
    val badgeAccent = if (accent == VenomColors.TextPrimary) VenomColors.CyanAccent else accent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ClayColors.SurfaceSoft.copy(alpha = 0.85f))
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(badgeAccent.copy(alpha = 0.14f))
                .border(1.dp, badgeAccent.copy(alpha = 0.34f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = if (tintIcon) badgeAccent else Color.Unspecified,
                modifier = Modifier.size(16.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = accent,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = VenomColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!badge.isNullOrBlank()) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = VenomColors.CyanAccent,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThemeDrawerSessionRow(
    rec: AgySessionRecord,
    isActive: Boolean,
    isRunning: Boolean,
    activeFill: Color,
    textPrimary: Color,
    textSecondary: Color,
    onSelect: () -> Unit,
    onLongPress: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isActive) activeFill else Color.Transparent)
            .combinedClickable(
                onClick = onSelect,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            )
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isRunning) {
            PulsingGreenDot(size = 7.dp)
        } else if (rec.pinned) {
            Icon(
                painter = painterResource(id = R.drawable.ic_pin),
                contentDescription = "Pinned",
                tint = textSecondary.copy(alpha = 0.72f),
                modifier = Modifier.size(13.dp)
            )
        }
        Text(
            text = rec.title.ifBlank { "Untitled chat" },
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            color = if (isActive) textPrimary else textSecondary,
            fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgySessionActionsSheet(
    session: AgySessionRecord,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onToggleArchive: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VenomColors.MidnightSurface,
        contentColor = VenomColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(VenomColors.GlassBorderSubtle)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = session.title.ifBlank { "Untitled task" },
                style = MaterialTheme.typography.titleSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
            DrawerActionItem(
                iconRes = R.drawable.ic_document,
                label = "Rename",
                onClick = onRename
            )
            DrawerActionItem(
                iconRes = R.drawable.ic_layers,
                label = if (session.archived) "Unarchive" else "Archive",
                accent = VenomColors.CyanAccent,
                onClick = onToggleArchive
            )
            DrawerActionItem(
                iconRes = R.drawable.ic_pin,
                label = if (session.pinned) "Unpin" else "Pin",
                accent = VenomColors.AmberAccent,
                onClick = onTogglePin
            )
            HorizontalDivider(
                color = VenomColors.GlassBorderSubtle,
                modifier = Modifier.padding(vertical = 2.dp)
            )
            DrawerActionItem(
                iconRes = R.drawable.ic_trash,
                label = "Delete",
                accent = VenomColors.CrimsonAccent,
                onClick = onDelete
            )
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
fun PulsingGreenDot(size: androidx.compose.ui.unit.Dp = 8.dp) {
    val inf = rememberInfiniteTransition(label = "runningPulse")
    val pulseAlpha by inf.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(VenomColors.EmeraldAccent.copy(alpha = pulseAlpha))
    )
}

/**
 * Compact Quick Session Switcher sheet opened by tapping the header "+" button
 * when 1+ background tasks are running (or via "View Running Tasks" on the max-3 dialog).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AgyQuickSessionSwitcherSheet(
    taskState: TaskAgentUiState,
    onNewSession: () -> Unit,
    onSelectSession: (String) -> Unit,
    onStopSession: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val runningList = remember(taskState.sessions, taskState.runningSessionIds) {
        taskState.sessions.filter { it.id in taskState.runningSessionIds }
    }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ClayColors.SurfaceWhite,
        contentColor = VenomColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(VenomColors.GlassBorderSubtle)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Sessions",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${runningList.size}/${com.venomai.free.taskagent.TaskMultiSessionController.MAX_PARALLEL_TASKS} active",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (runningList.size >= com.venomai.free.taskagent.TaskMultiSessionController.MAX_PARALLEL_TASKS) {
                        VenomColors.AmberAccent
                    } else VenomColors.EmeraldAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // + New Session CTA
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                    .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.40f), RoundedCornerShape(16.dp))
                    .clickable {
                        onDismiss()
                        onNewSession()
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_add),
                    contentDescription = "New Session",
                    tint = VenomColors.CyanAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "New Session",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.CyanAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (runningList.isNotEmpty()) {
                Text(
                    text = "RUNNING",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.9.sp),
                    color = VenomColors.TextMuted,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 4.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(ClayColors.SurfaceSoft)
                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(18.dp))
                ) {
                    runningList.forEachIndexed { idx, rec ->
                        val stepText = taskState.runningSessionStepLabels[rec.id].orEmpty().ifBlank { "Running..." }
                        val isCurrent = rec.id == taskState.activeSessionId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isCurrent) VenomColors.CyanAccent.copy(alpha = 0.08f) else Color.Transparent)
                                .clickable {
                                    onDismiss()
                                    onSelectSession(rec.id)
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PulsingGreenDot(size = 8.dp)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = rec.title.ifBlank { "Untitled task" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Running • $stepText",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = VenomColors.EmeraldAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(VenomColors.CrimsonAccent.copy(alpha = 0.12f))
                                    .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.35f), CircleShape)
                                    .clickable { onStopSession(rec.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_stop_squircle),
                                    contentDescription = "Stop session",
                                    tint = VenomColors.CrimsonAccent,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                        if (idx < runningList.lastIndex) {
                            HorizontalDivider(color = VenomColors.GlassBorderSubtle, modifier = Modifier.padding(horizontal = 14.dp))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
