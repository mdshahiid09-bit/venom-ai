package com.venomai.free.ui.screens
import com.venomai.free.config.DeveloperIdentity

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.OrbStyle
import com.venomai.free.data.model.VenomPresets
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.VenomOrb
import com.venomai.free.ui.components.claySurface
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun HomeScreen(
    uiState: VenomUiState,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenShortcuts: () -> Unit = {},
    onOpenAlarmStudio: () -> Unit = {},
    onOpenOwnerVoiceId: () -> Unit = {},
    onOrbTap: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleScreenVision: () -> Unit = {},
    onMinimizeApp: () -> Unit,
    onDismissError: () -> Unit,
    onDismissAnnouncement: (com.venomai.free.data.remote.RemoteAnnouncement) -> Unit = {},
    onDismissAllAnnouncements: (List<com.venomai.free.data.remote.RemoteAnnouncement>) -> Unit = {},
    onAnnouncementViewed: (com.venomai.free.data.remote.RemoteAnnouncement) -> Unit = {},
    onToggleCamera: () -> Unit = {},
    onFlipCameraLens: () -> Unit = {},
    onCameraFrameCaptured: (ByteArray) -> Unit = {},
    isVerifiedMasterAdmin: Boolean = false,
    onOpenAdminCenter: () -> Unit = {},
    moodState: com.venomai.free.mood.VenomMoodState = com.venomai.free.mood.VenomMoodState(),
    isMoodPaidUnlocked: Boolean = false,
    onSelectMood: (String) -> Unit = {},
    onResetMood: () -> Unit = {},
    onOpenMoodStudio: () -> Unit = {},
    onOpenUpgradePlan: () -> Unit = {},
    suppressAnnouncementPopup: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val orbDp = (screenWidthDp * 0.60f).coerceIn(200f, 268f).dp
    val assistantTitle = uiState.effectiveAppName().uppercase()

    val isLive = uiState.connectionState == LiveConnectionState.CONNECTING ||
        uiState.connectionState == LiveConnectionState.RECONNECTING ||
        uiState.connectionState == LiveConnectionState.LISTENING ||
        uiState.connectionState == LiveConnectionState.INTERRUPTED ||
        uiState.connectionState == LiveConnectionState.THINKING ||
        uiState.connectionState == LiveConnectionState.SPEAKING

    val isReconnecting = uiState.connectionState == LiveConnectionState.RECONNECTING || (uiState.connectionState == LiveConnectionState.CONNECTING &&
        uiState.statusMessage.contains("Reconnect", ignoreCase = true))

    // Live Call-Style Session Duration Ticker (MM:SS)
    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isLive, uiState.telemetry.sessionStartedAtMs) {
        val startedAt = uiState.telemetry.sessionStartedAtMs
        if (!isLive || startedAt == null) {
            elapsedSeconds = 0L
        } else {
            while (true) {
                elapsedSeconds = ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        }
    }

    val durationText = remember(elapsedSeconds) {
        val mins = elapsedSeconds / 60L
        val secs = elapsedSeconds % 60L
        String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
    }

    val statusDotColor = when {
        uiState.isMuted && isLive -> Color(0xFFD97706)
        uiState.connectionState == LiveConnectionState.LISTENING || uiState.connectionState == LiveConnectionState.INTERRUPTED -> Color(0xFF10B981)
        uiState.connectionState == LiveConnectionState.THINKING ||
            uiState.connectionState == LiveConnectionState.CONNECTING || uiState.connectionState == LiveConnectionState.RECONNECTING -> ClayColors.AccentBlue
        uiState.connectionState == LiveConnectionState.SPEAKING -> Color(0xFFEC4899)
        uiState.connectionState == LiveConnectionState.ERROR -> Color(0xFFE11D48)
        else -> ClayColors.TextMuted
    }

    val announcementQueue = remember(
        uiState.rtdbState.snapshot.featureFlags.announcementsEnabled,
        uiState.rtdbState.snapshot.announcements,
        uiState.licenseState,
        uiState.rtdbState.snapshot.freePlanPolicy,
        uiState.serverTimeOffsetMs,
        uiState.dismissedAnnouncements,
        uiState.dismissedAnnouncementKeys
    ) {
        com.venomai.free.data.remote.AnnouncementEvaluator.selectActiveAnnouncementQueue(
            announcements = uiState.rtdbState.snapshot.announcements,
            announcementsEnabled = uiState.rtdbState.snapshot.featureFlags.announcementsEnabled,
            hasPaidAccess = uiState.currentEntitlements().effectivePlan != com.venomai.free.data.model.PlanTier.FREE,
            serverTimeOffsetMs = uiState.serverTimeOffsetMs,
            persistedRecords = uiState.dismissedAnnouncements,
            sessionDismissedKeys = uiState.dismissedAnnouncementKeys
        )
    }
    val activeAnnouncement = announcementQueue.firstOrNull()
    val displayedAnnouncement = if (suppressAnnouncementPopup) null else activeAnnouncement
    var announcementBatchTotal by remember { mutableStateOf(0) }
    LaunchedEffect(announcementQueue.size) {
        if (announcementQueue.isEmpty()) {
            announcementBatchTotal = 0
        } else if (announcementQueue.size > announcementBatchTotal) {
            announcementBatchTotal = announcementQueue.size
        }
    }
    val effectiveQueueTotal = maxOf(announcementBatchTotal, announcementQueue.size)
    val effectiveQueuePosition = if (effectiveQueueTotal > 0) {
        (effectiveQueueTotal - announcementQueue.size + 1).coerceIn(1, effectiveQueueTotal)
    } else 1

    LaunchedEffect(displayedAnnouncement?.id) {
        displayedAnnouncement?.let(onAnnouncementViewed)
    }

    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 14.dp, bottom = 112.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Slim Clay Header (left content weighted so right-corner Settings icon & timer NEVER squish)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ClayCircleIconButton(
                    iconRes = R.drawable.ic_menu,
                    contentDescription = "Command Modules",
                    tint = ClayColors.TextDark,
                    onClick = onOpenMenu
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = assistantTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = ClayColors.TextDark,
                        letterSpacing = 3.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Text(
                            text = uiState.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = ClayColors.TextMuted,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (uiState.isBargeInEnabled) {
                            Text(
                                text = "• Barge-In",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF10B981),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    val shownLiveModel = VenomPresets.shortModelDisplayName(
                        uiState.activeLiveModelId ?: uiState.settings.modelId
                    )
                    val isLiveFallback = uiState.isUsingFallbackLiveModel && isLive
                    Text(
                        text = if (isLiveFallback) {
                            "Live: $shownLiveModel (Fallback)"
                        } else if (isLive) {
                            "Live: $shownLiveModel"
                        } else {
                            "Model: $shownLiveModel"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isLiveFallback) Color(0xFFD97706) else ClayColors.AccentBlue,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isLive) {
                    // Live Call Timer Badge
                    Box(
                        modifier = Modifier
                            .claySurface(color = ClayColors.UserBubbleSky, cornerRadius = 24.dp, depth = 6.dp)
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = durationText,
                            style = MaterialTheme.typography.labelMedium,
                            color = ClayColors.TextDark,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                ClayCircleIconButton(
                    iconRes = R.drawable.ic_shortcuts_grid,
                    contentDescription = "Shortcuts",
                    tint = ClayColors.AccentBlue,
                    color = ClayColors.UserBubbleSky,
                    onClick = onOpenShortcuts
                )

                ClayCircleIconButton(
                    iconRes = R.drawable.ic_spark,
                    contentDescription = if (uiState.isLiveCameraEnabled) "Turn Off Live Camera" else "Turn On Live Camera",
                    tint = if (uiState.isLiveCameraEnabled) Color(0xFF10B981) else ClayColors.TextDark,
                    onClick = onToggleCamera
                )

                ClayCircleIconButton(
                    iconRes = R.drawable.ic_settings,
                    contentDescription = "Settings",
                    tint = ClayColors.TextDark,
                    onClick = onOpenSettings
                )
            }
        }

        com.venomai.free.ui.components.UrgentTickerBanner(
            ticker = uiState.rtdbState.snapshot.urgentTicker,
            effectivePlan = uiState.currentEntitlements().effectivePlan,
            modifier = Modifier.padding(top = 8.dp)
        )

        if (isVerifiedMasterAdmin) {
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0x28F59E0B))
                    .border(1.dp, Color(0x88F59E0B), CircleShape)
                    .clickable(onClick = onOpenAdminCenter)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "★ ADMIN • CREATOR",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFBBF24),
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        com.venomai.free.ui.components.VenomHomeAlarmPill(
            onOpenAlarmStudio = onOpenAlarmStudio,
            modifier = Modifier.padding(top = 8.dp)
        )

        val freeEnt = uiState.currentEntitlements()
        if (freeEnt.dailyVoiceSecondsLimit > 0) {
            Spacer(modifier = Modifier.height(6.dp))
            val usedTxt = com.venomai.free.data.model.PlanEntitlementEngine.formatSecondsShort(uiState.dailyVoiceSecondsUsed)
            val limitTxt = com.venomai.free.data.model.PlanEntitlementEngine.formatMinutesShort(freeEnt.dailyVoiceSecondsLimit / 60)
            val (badgeBg, badgeFg, badgeText) = when {
                isLive && uiState.isFreeVoiceMeterActive -> Triple(
                    Color(0x2210B981),
                    Color(0xFF059669),
                    "TALKING (COUNTING) • $usedTxt / $limitTxt"
                )
                isLive -> Triple(
                    Color(0x2264748B),
                    ClayColors.TextMuted,
                    "SILENT (QUOTA PAUSED) • $usedTxt / $limitTxt"
                )
                else -> Triple(
                    Color(0x1E5B7CFA),
                    ClayColors.AccentBlue,
                    "FREE TALK QUOTA • $usedTxt / $limitTxt (Talk-Only)"
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(badgeBg)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeFg,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (uiState.currentEntitlements().ownerVoiceIdAllowed && uiState.ownerVoiceConfig.ownerLockEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            val isPaused = uiState.ownerVoiceConfig.isTemporarilyPaused()
            val blocked = uiState.voiceGateTelemetry.blockedCount
            val badgeBg = if (isPaused) Color(0x22F59E0B) else Color(0x2210B981)
            val badgeFg = if (isPaused) Color(0xFFD97706) else Color(0xFF059669)
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(badgeBg)
                    .clickable(onClick = onOpenOwnerVoiceId)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (isPaused) {
                        "OWNER VOICE LOCK PAUSED"
                    } else if (blocked > 0) {
                        "OWNER LOCK ON • $blocked NON-OWNER BLOCKED"
                    } else {
                        "OWNER LOCK ON • ${uiState.ownerVoiceConfig.strictness.label.uppercase()}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeFg,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (uiState.girlfriendMode.enabled && freeEnt.girlfriendModeAllowed) {
            Spacer(modifier = Modifier.height(8.dp))
            val gfLabel = if (freeEnt.dailyGirlfriendSecondsLimit > 0) {
                val usedGfTxt = com.venomai.free.data.model.PlanEntitlementEngine.formatSecondsShort(uiState.dailyGirlfriendSecondsUsed)
                val limitGfTxt = com.venomai.free.data.model.PlanEntitlementEngine.formatMinutesShort(freeEnt.dailyGirlfriendSecondsLimit / 60)
                "GIRLFRIEND MODE • ${uiState.girlfriendMode.companionName} • ${uiState.girlfriendMode.femaleVoiceId} · $usedGfTxt / $limitGfTxt"
            } else {
                "GIRLFRIEND MODE • ${uiState.girlfriendMode.companionName} • ${uiState.girlfriendMode.femaleVoiceId}"
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0x22EC4899))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = gfLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFDB2777),
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Reconnecting / Connection Lost Banner
        AnimatedVisibility(visible = isReconnecting, enter = fadeIn(), exit = fadeOut()) {
            Column {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .claySurface(color = ClayColors.ChipRunningYellow, cornerRadius = 28.dp, depth = 6.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = ClayColors.TextDark
                    )
                    Text(
                        text = "Connection lost — ${uiState.statusMessage}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = uiState.errorBanner != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            uiState.errorBanner?.let { err ->
                Column {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .claySurface(color = ClayColors.ChipErrorPink, cornerRadius = 28.dp, depth = 7.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_error),
                            contentDescription = "Error",
                            tint = Color(0xFFBE123C),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ClayColors.TextDark,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = "Dismiss",
                            tint = ClayColors.TextMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable(onClick = onDismissError)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        val activeMood = remember(moodState, isMoodPaidUnlocked) {
            com.venomai.free.mood.VenomMoodEngine.resolveActiveMood(moodState, isMoodPaidUnlocked)
        }
        var showMoodSheet by remember { mutableStateOf(false) }

        // Centered 3D Clay Ball Orb with subtle optional Venom Mood halo sync
        Box(contentAlignment = Alignment.Center) {
            if (moodState.featureEnabled && moodState.orbSyncEnabled && activeMood.id != com.venomai.free.mood.VenomMoodCatalog.DEFAULT_MOOD_ID) {
                val moodGlowColor = Color(activeMood.accentColorHex)
                Box(
                    modifier = Modifier
                        .size(orbDp + 22.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(moodGlowColor.copy(alpha = 0.24f), Color.Transparent)
                            )
                        )
                )
            }
            VenomOrb(
                connectionState = uiState.connectionState,
                inputAmplitude = if (uiState.isMuted) 0f else uiState.inputAmplitude,
                outputAmplitude = uiState.outputAmplitude,
                onTap = onOrbTap,
                orbSize = orbDp,
                orbStyle = OrbStyle.fromId(uiState.settings.orbStyleId),
                lowPowerMode = uiState.ultraBatterySaver.enabled && uiState.ultraBatterySaver.capOrbFps,
                pauseParticles = uiState.ultraBatterySaver.enabled && uiState.ultraBatterySaver.pauseParticles
            )
        }

        if (moodState.featureEnabled && moodState.showHomeChip) {
            Spacer(modifier = Modifier.height(8.dp))
            com.venomai.free.mood.ui.HomeMoodShortcutChip(
                activeMood = activeMood,
                onClick = { showMoodSheet = true }
            )
        }

        if (showMoodSheet) {
            com.venomai.free.mood.ui.VenomMoodPickerBottomSheet(
                moodState = moodState,
                isPaidUnlocked = isMoodPaidUnlocked,
                onDismiss = { showMoodSheet = false },
                onSelectMood = onSelectMood,
                onResetToNormal = onResetMood,
                onOpenFullStudio = onOpenMoodStudio,
                onUpgradeRequired = {
                    showMoodSheet = false
                    onOpenUpgradePlan()
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 15-Bar Real-Time 3D Clay Voice Waveform Visualizer
        ClayVoiceWaveform(
            connectionState = uiState.connectionState,
            isMuted = uiState.isMuted,
            inputAmplitude = uiState.inputAmplitude,
            outputAmplitude = uiState.outputAmplitude
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = when (uiState.connectionState) {
                LiveConnectionState.IDLE -> "Tap the orb to start talking"
                LiveConnectionState.CONNECTING -> if (isReconnecting) "Reconnecting..." else "Connecting..."
                LiveConnectionState.LISTENING -> if (uiState.isMuted) "Mic muted" else "Listening"
                LiveConnectionState.THINKING -> "Thinking..."
                LiveConnectionState.SPEAKING -> "Speaking"
                LiveConnectionState.INTERRUPTED -> "Listening"
                LiveConnectionState.RECONNECTING -> "Reconnecting..."
                LiveConnectionState.ERROR -> "Connection paused"
            },
            style = MaterialTheme.typography.labelLarge,
            color = ClayColors.TextMuted,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )

        // Ultra-clean ChatGPT / Gemini Live style Venom-only live streaming captions (max 3 lines, auto-fade)
        val venomCaption = uiState.liveOutputPreview.trim()
        val showVenomCaption = isLive && venomCaption.isNotEmpty() && (
            uiState.connectionState == LiveConnectionState.SPEAKING ||
                uiState.connectionState == LiveConnectionState.THINKING ||
                uiState.connectionState == LiveConnectionState.LISTENING
            )
        val captionScrollState = rememberScrollState()
        LaunchedEffect(venomCaption) {
            if (venomCaption.isNotEmpty()) {
                captionScrollState.animateScrollTo(captionScrollState.maxValue)
            }
        }
        AnimatedVisibility(
            visible = showVenomCaption,
            enter = fadeIn(animationSpec = tween(220)),
            exit = fadeOut(animationSpec = tween(320))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, start = 8.dp, end = 8.dp)
                    .claySurface(
                        color = ClayColors.SurfaceWhite.copy(alpha = 0.88f),
                        cornerRadius = 20.dp,
                        depth = 5.dp
                    )
                    .animateContentSize(animationSpec = tween(180))
                    .heightIn(max = 112.dp)
                    .verticalScroll(captionScrollState)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Text(
                    text = venomCaption,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ClayColors.TextDark,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Call-Style Controls Row: Mic + Screen Vision Toggle + Minimize (preserves mic & foreground service)
        AnimatedVisibility(visible = isLive, enter = fadeIn(), exit = fadeOut()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val muteInteraction = remember { MutableInteractionSource() }
                val mutePressed by muteInteraction.collectIsPressedAsState()
                Row(
                    modifier = Modifier
                        .claySurface(
                            color = if (uiState.isMuted) ClayColors.ChipRunningYellow else ClayColors.ChipSuccessGreen,
                            cornerRadius = 28.dp,
                            depth = 7.dp,
                            isPressed = mutePressed
                        )
                        .clickable(
                            interactionSource = muteInteraction,
                            indication = null,
                            onClick = onToggleMute
                        )
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        painter = painterResource(
                            id = if (uiState.isMuted) R.drawable.ic_mic_off else R.drawable.ic_mic
                        ),
                        contentDescription = if (uiState.isMuted) "Unmute microphone" else "Mute microphone",
                        tint = ClayColors.TextDark,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (uiState.isMuted) "MUTED" else "MIC LIVE",
                        style = MaterialTheme.typography.labelSmall,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold
                    )
                }

                val visionInteraction = remember { MutableInteractionSource() }
                val visionPressed by visionInteraction.collectIsPressedAsState()
                val visionPaused = uiState.isScreenVisionActive && !uiState.screenVisionPausedSensitiveApp.isNullOrBlank()
                val visionColor = when {
                    visionPaused -> ClayColors.ChipRunningYellow
                    uiState.isScreenVisionActive -> ClayColors.ChipSuccessGreen
                    else -> ClayColors.SurfaceWhite
                }
                val visionLabel = when {
                    visionPaused -> "PAUSED"
                    uiState.isScreenVisionActive -> "SCREEN ON"
                    else -> "SCREEN OFF"
                }
                Row(
                    modifier = Modifier
                        .claySurface(
                            color = visionColor,
                            cornerRadius = 28.dp,
                            depth = 7.dp,
                            isPressed = visionPressed
                        )
                        .clickable(
                            interactionSource = visionInteraction,
                            indication = null,
                            onClick = onToggleScreenVision
                        )
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_eye),
                        contentDescription = "Toggle Screen Vision",
                        tint = ClayColors.TextDark,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = visionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold
                    )
                }

                val minInteraction = remember { MutableInteractionSource() }
                val minPressed by minInteraction.collectIsPressedAsState()
                Row(
                    modifier = Modifier
                        .claySurface(
                            color = ClayColors.SurfaceWhite,
                            cornerRadius = 28.dp,
                            depth = 7.dp,
                            isPressed = minPressed
                        )
                        .clickable(
                            interactionSource = minInteraction,
                            indication = null,
                            onClick = onMinimizeApp
                        )
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_layers),
                        contentDescription = "Minimize to background",
                        tint = ClayColors.AccentBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "MINIMIZE",
                        style = MaterialTheme.typography.labelSmall,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (!uiState.settings.hasApiKey && uiState.errorBanner == null) {
            Spacer(modifier = Modifier.height(16.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 28.dp, depth = 8.dp)
                    .clickable(onClick = onOpenSettings)
                    .padding(18.dp)
            ) {
                Text(
                    text = "Gemini API Key Required",
                    style = MaterialTheme.typography.titleMedium,
                    color = ClayColors.AccentBlue,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tap here to open Settings and configure your free Google AI Studio key.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ClayColors.TextMuted
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))
    }

    com.venomai.free.ui.components.AnnouncementPopupModal(
        announcement = displayedAnnouncement,
        queuePosition = effectiveQueuePosition,
        queueTotal = effectiveQueueTotal,
        onDismiss = onDismissAnnouncement,
        onSkipAll = { onDismissAllAnnouncements(announcementQueue) },
        onOpenInAppRoute = { route ->
            when {
                route.contains("buy_plan") || route.contains("upgrade") -> onOpenUpgradePlan()
                route.contains("mood") -> onOpenMoodStudio()
                route.contains("settings") -> onOpenSettings()
                route.contains("menu") || route.contains("modules") -> onOpenMenu()
                else -> onOpenUpgradePlan()
            }
        }
    )

    }
}

@Composable
private fun ClayVoiceWaveform(
    connectionState: LiveConnectionState,
    isMuted: Boolean,
    inputAmplitude: Float,
    outputAmplitude: Float
) {
    val barCount = 15
    val infinite = rememberInfiniteTransition(label = "wavePhase")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhaseVal"
    )

    val rawLevel = when {
        connectionState == LiveConnectionState.SPEAKING -> outputAmplitude.coerceAtLeast(0.22f)
        (connectionState == LiveConnectionState.LISTENING || connectionState == LiveConnectionState.INTERRUPTED) && !isMuted -> inputAmplitude.coerceAtLeast(0.10f)
        connectionState == LiveConnectionState.THINKING ||
            connectionState == LiveConnectionState.CONNECTING || connectionState == LiveConnectionState.RECONNECTING -> 0.28f
        else -> 0.04f
    }

    val smoothLevel by animateFloatAsState(
        targetValue = rawLevel,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 260f),
        label = "waveLevel"
    )

    val barColor = when {
        isMuted && connectionState == LiveConnectionState.LISTENING -> Color(0xFFD97706)
        connectionState == LiveConnectionState.SPEAKING -> Color(0xFF9C7CF8)
        connectionState == LiveConnectionState.THINKING ||
            connectionState == LiveConnectionState.CONNECTING || connectionState == LiveConnectionState.RECONNECTING -> ClayColors.AccentBlue
        connectionState == LiveConnectionState.LISTENING || connectionState == LiveConnectionState.INTERRUPTED -> Color(0xFF0EA5E9)
        else -> Color(0xFF94A3B8)
    }

    Row(
        modifier = Modifier
            .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 28.dp, depth = 6.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .height(34.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val centerIndex = barCount / 2f
        for (i in 0 until barCount) {
            val distanceFactor = 1f - (abs(i - centerIndex) / (centerIndex + 0.5f))
            val waveOsc = (sin(phase + i * 0.65f) + 1f) * 0.5f
            val heightFraction = (0.18f + smoothLevel * distanceFactor * (0.45f + waveOsc * 0.55f))
                .coerceIn(0.16f, 1f)
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height((32f * heightFraction).dp)
                    .clip(CircleShape)
                    .background(barColor.copy(alpha = 0.45f + distanceFactor * 0.55f))
            )
        }
    }
}

@Composable
internal fun ClayCircleIconButton(
    iconRes: Int,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    color: Color = ClayColors.SurfaceWhite
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .size(46.dp)
            .claySurface(
                color = color,
                cornerRadius = 28.dp,
                depth = 7.dp,
                isPressed = pressed
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}
