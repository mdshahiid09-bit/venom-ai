package com.venomai.free.ui.screens

import com.venomai.free.ui.theme.VenomColors
import com.venomai.free.config.DeveloperIdentity

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.venomai.free.data.chat.ChatAttachment
import com.venomai.free.data.model.TranscriptAttachmentRef
import com.venomai.free.ui.chat.AgentProgressCard
import com.venomai.free.ui.chat.ExactLocationCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.Text
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.ToolChipStatus
import com.venomai.free.data.model.TranscriptMessage
import com.venomai.free.data.model.TranscriptRole
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.claySurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    uiState: VenomUiState,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenVisionSettings: () -> Unit = onOpenSettings,
    onSendText: (String) -> Unit,
    onSendTextWithAttachments: (String, List<ChatAttachment>) -> Unit = { txt, _ -> onSendText(txt) },
    isTypedChatLockedByOwnerVoice: Boolean = false,
    onRequestClearChat: () -> Unit,
    onStartNewSession: () -> Unit = {},
    onOpenChatHistory: () -> Unit = {},
    onStartMic: () -> Unit,
    onDismissError: () -> Unit,
    onCopiedFeedback: () -> Unit,
    taskState: com.venomai.free.taskagent.TaskAgentUiState = com.venomai.free.taskagent.TaskAgentUiState(),
    onOpenTaskSettings: () -> Unit = onOpenSettings,
    onSubmitTask: (String, List<ChatAttachment>) -> Unit = { _, _ -> },
    onSelectTaskInputMode: (com.venomai.free.taskagent.TaskInputMode) -> Unit = {},
    onConfirmPendingTask: () -> Unit = {},
    onCancelPendingTask: () -> Unit = {},
    onRunTaskMacro: (com.venomai.free.taskagent.TaskMacro) -> Unit = {},
    onModifyTaskFileWithAi: (com.venomai.free.taskagent.TaskMediaArtifact, String) -> Unit = { _, _ -> },
    onRegenerateTaskMedia: (com.venomai.free.taskagent.TaskMediaArtifact, String) -> Unit = { _, _ -> },
    onClearTaskChat: () -> Unit = {},
    onTaskFeedback: (String) -> Unit = {},
    isVerifiedMasterAdmin: Boolean = false,
    onOpenAdminCenter: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedChatTab by remember { mutableStateOf(SectionScrollRegistry.getTab("chat_sub_tab")) } // 0 = Live Transcript, 1 = Tasks
    val initialChatScroll = remember { SectionScrollRegistry.getLazyState("chat_transcript_list") }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialChatScroll.first,
        initialFirstVisibleItemScrollOffset = initialChatScroll.second
    )
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            SectionScrollRegistry.putTab("chat_sub_tab", selectedChatTab)
            SectionScrollRegistry.putLazyState(
                "chat_transcript_list",
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }
    var inputText by remember { mutableStateOf("") }
    var pendingAttachments by remember { mutableStateOf<List<ChatAttachment>>(emptyList()) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var attachNotice by remember { mutableStateOf<String?>(null) }
    var isProcessingAttachment by remember { mutableStateOf(false) }
    var fullscreenImageAttachment by remember { mutableStateOf<TranscriptAttachmentRef?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val appContext = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uiScope = rememberCoroutineScope()

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        showAttachMenu = false
        if (uris.isNotEmpty()) {
            isProcessingAttachment = true
            attachNotice = null
            uiScope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    uris.take(4).mapNotNull { loadChatAttachmentFromUri(appContext, it, forceImage = true) }
                }
                isProcessingAttachment = false
                if (loaded.isNotEmpty()) {
                    pendingAttachments = (pendingAttachments + loaded).takeLast(4)
                    attachNotice = null
                } else {
                    attachNotice = "Could not load selected image(s)."
                }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        showAttachMenu = false
        val capturedUri = pendingCameraUri
        pendingCameraUri = null
        if (success && capturedUri != null) {
            isProcessingAttachment = true
            attachNotice = null
            uiScope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    loadChatAttachmentFromUri(appContext, capturedUri, forceImage = true)
                }
                isProcessingAttachment = false
                if (loaded != null) {
                    pendingAttachments = (pendingAttachments + loaded).takeLast(4)
                    attachNotice = null
                } else {
                    attachNotice = "Could not process captured photo."
                }
            }
        }
    }

    val launchCameraCapture: () -> Unit = {
        runCatching {
            val captureDir = File(appContext.cacheDir, "camera_captures").apply { mkdirs() }
            val photoFile = File(captureDir, "cam_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                photoFile
            )
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure {
            attachNotice = "Camera could not be opened on this device."
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted) {
            launchCameraCapture()
        } else {
            attachNotice = "Camera permission is needed to take a photo."
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        showAttachMenu = false
        if (uri != null) {
            isProcessingAttachment = true
            attachNotice = null
            uiScope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    loadChatAttachmentFromUri(appContext, uri, forceImage = false)
                }
                isProcessingAttachment = false
                if (loaded != null) {
                    pendingAttachments = (pendingAttachments + loaded).takeLast(4)
                    attachNotice = null
                } else {
                    attachNotice = "File could not be read (max 4 MB for PDF/documents)."
                }
            }
        }
    }
    val assistantTitle = DeveloperIdentity.ASSISTANT_NAME.uppercase()

    val hasAnyContent = uiState.transcripts.isNotEmpty() ||
        uiState.liveInputPreview.isNotBlank() ||
        uiState.liveOutputPreview.isNotBlank()

    LaunchedEffect(uiState.transcripts.size, uiState.liveInputPreview, uiState.liveOutputPreview) {
        val totalItems = uiState.transcripts.size +
            (if (uiState.liveInputPreview.isNotBlank()) 1 else 0) +
            (if (uiState.liveOutputPreview.isNotBlank()) 1 else 0)
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .padding(horizontal = 18.dp)
            .padding(top = 12.dp, bottom = 108.dp)
    ) {
        // V3 Tasks drawer trigger (3-dot overflow removed — all actions live in Left Drawer)
        var tasksDrawerTrigger by remember { mutableIntStateOf(0) }
        var tasksArtifactsTrigger by remember { mutableIntStateOf(0) }
        var showQuickSessionSheet by remember { mutableStateOf(false) }

        if (selectedChatTab == 1) {
            // Balanced V3 Tasks Header: Menu (left) • Live Model Switcher pill (center) • + & Settings gear (right)
            val agyHeaderStatus = taskState.agyBridgeStatus
            val activeSessionModel = taskState.sessions
                .firstOrNull { it.id == taskState.activeSessionId }
                ?.modelId
                ?.takeIf { it.isNotBlank() }
                ?: taskState.config.primaryModel
                    .ifBlank { taskState.config.primaryProvider.displayName }
                    .removePrefix("models/")
            val statusDotColor = when {
                taskState.config.primaryProvider != com.venomai.free.taskagent.TaskAiProvider.ANTIGRAVITY_CLI -> VenomColors.CyanAccent
                agyHeaderStatus.bridgeOnline && agyHeaderStatus.authenticated -> VenomColors.EmeraldAccent
                agyHeaderStatus.bridgeOnline -> VenomColors.AmberAccent
                else -> VenomColors.CrimsonAccent
            }
            val activeThreadRec = taskState.sessions.firstOrNull { it.id == taskState.activeSessionId }
            val hasThreadMessages = taskState.messages.isNotEmpty()
            val threadArtifactCount = remember(taskState.messages) {
                com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.countUniqueArtifacts(taskState.messages)
            }
            val threadProjectLabel = remember(activeThreadRec?.workspaceDir) {
                val dir = activeThreadRec?.workspaceDir.orEmpty().trim()
                if (dir.isBlank()) "" else com.venomai.free.taskagent.AgyReferencePreferences.extractProjectName(dir)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left: Circular Menu button (opens sessions/modules drawer)
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(VenomColors.GlassFill)
                        .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                        .clickable { tasksDrawerTrigger++ },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Menu",
                        tint = VenomColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    if (taskState.runningSessionIds.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 6.dp, end = 6.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(VenomColors.CyanAccent)
                                .border(1.dp, VenomColors.DeepSpace, CircleShape)
                        )
                    }
                }

                // Center: Thread title + active project subtitle when in a conversation, else model switcher
                if (hasThreadMessages) {
                    Column(
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = activeThreadRec?.title?.takeIf { it.isNotBlank() } ?: "New chat",
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = threadProjectLabel.ifBlank { shortAgyModelName(activeSessionModel) }
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = VenomColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        AgyModelSwitcherHeader(
                            currentModel = activeSessionModel,
                            availableModels = agyHeaderStatus.models,
                            onRefreshModels = {
                                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.refreshAgyBridgeStatus()
                            },
                            onSelectModel = { newModel ->
                                val orch = com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator
                                val embeddedEff = com.venomai.free.taskagent.AgySelectionAndDedupeHelpers.extractEmbeddedEffort(newModel)
                                val nextEffort = embeddedEff ?: taskState.config.agyEffort
                                orch?.updateConfig { cfg ->
                                    cfg.copy(agyEffort = nextEffort)
                                        .withSavedModelFor(cfg.primaryProvider, newModel, clearValidationFlag = true)
                                }
                                if (taskState.activeSessionId.isNotBlank()) {
                                    orch?.updateSessionModel(taskState.activeSessionId, newModel, nextEffort)
                                }
                                onTaskFeedback("Switched model to ${shortAgyModelName(newModel)}")
                            }
                        )
                    }
                }

                // Right: Artifact pill (when present) + always-visible `+` button (with running count badge) + Settings gear
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hasThreadMessages && threadArtifactCount > 0) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(VenomColors.GlassFill)
                                .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                                .clickable { tasksArtifactsTrigger++ }
                                .padding(horizontal = 9.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_layers),
                                contentDescription = "Artifacts",
                                tint = VenomColors.TextPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "$threadArtifactCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    val runningCount = taskState.runningSessionIds.size
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(VenomColors.GlassFill)
                            .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                            .clickable {
                                if (runningCount > 0) {
                                    showQuickSessionSheet = true
                                } else {
                                    com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.createNewSession()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_add),
                            contentDescription = "New Session",
                            tint = VenomColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        if (runningCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 2.dp, end = 2.dp)
                                    .size(15.dp)
                                    .clip(CircleShape)
                                    .background(VenomColors.EmeraldAccent)
                                    .border(1.dp, VenomColors.DeepSpace, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$runningCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = VenomColors.onAccent(VenomColors.EmeraldAccent),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(VenomColors.GlassFill)
                            .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                            .clickable(onClick = onOpenTaskSettings),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_settings),
                            contentDescription = "Open Menu",
                            tint = VenomColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (showQuickSessionSheet) {
                AgyQuickSessionSwitcherSheet(
                    taskState = taskState,
                    onNewSession = {
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.createNewSession()
                    },
                    onSelectSession = { sid ->
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.switchSession(sid)
                    },
                    onStopSession = { sid ->
                        com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.stopSession(sid)
                    },
                    onDismiss = { showQuickSessionSheet = false }
                )
            }
        } else {
            // Clay Header for Live Transcript (kept untouched)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ClayCircleIconButton(
                    iconRes = R.drawable.ic_menu,
                    contentDescription = "Open Menu",
                    tint = ClayColors.TextDark,
                    onClick = onOpenMenu
                )

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Live Transcript",
                        style = MaterialTheme.typography.titleLarge,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val m = com.venomai.free.data.model.VenomPresets.shortModelDisplayName(
                        uiState.activeLiveModelId ?: uiState.settings.modelId
                    )
                    val activeHeaderModel = if (uiState.isUsingFallbackLiveModel) "$m (Fallback)" else m
                    val isFallbackShown = uiState.isUsingFallbackLiveModel
                    Text(
                        text = activeHeaderModel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isFallbackShown) Color(0xFFD97706) else ClayColors.AccentBlue,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isVerifiedMasterAdmin) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x1FF59E0B))
                                .border(1.dp, Color(0x66FBBF24), CircleShape)
                                .clickable(onClick = onOpenAdminCenter)
                                .padding(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "ADMIN • CREATOR",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    letterSpacing = 0.8.sp
                                ),
                                color = Color(0xFFFCD34D),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ClayCircleIconButton(
                        iconRes = R.drawable.ic_add,
                        contentDescription = "New Chat Session",
                        tint = ClayColors.AccentBlue,
                        onClick = onStartNewSession
                    )
                    ClayCircleIconButton(
                        iconRes = R.drawable.ic_history,
                        contentDescription = "Chat History",
                        tint = ClayColors.TextDark,
                        onClick = onOpenChatHistory
                    )
                    if (uiState.transcripts.isNotEmpty()) {
                        ClayCircleIconButton(
                            iconRes = R.drawable.ic_trash,
                            contentDescription = "Clear Transcript",
                            tint = Color(0xFFFB7185),
                            color = Color(0x1FEF4444),
                            onClick = onRequestClearChat
                        )
                    }
                    ClayCircleIconButton(
                        iconRes = R.drawable.ic_settings,
                        contentDescription = "Open Settings",
                        tint = ClayColors.TextDark,
                        onClick = onOpenSettings
                    )
                }
            }
        }

        // V2 Slim 40dp Glass Transcript | Tasks Segmented Switcher (white alpha + subtle blue underline glow)
        Spacer(modifier = Modifier.height(8.dp))
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(VenomColors.GlassFill.copy(alpha = 0.72f))
                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(20.dp))
                .padding(3.dp)
        ) {
            val pillWidth = maxWidth / 2
            val indicatorOffset by animateDpAsState(
                targetValue = if (selectedChatTab == 0) 0.dp else pillWidth,
                animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
                label = "chatTabIndicator"
            )
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(pillWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(17.dp))
                    .background(VenomColors.GlassFillStrong)
                    .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(17.dp))
            ) {
                // Subtle desaturated Venom blue bottom accent glow
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(0.42f)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    VenomColors.CyanAccent.copy(alpha = 0.85f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }
            Row(modifier = Modifier.fillMaxSize()) {
                listOf("Transcript" to 0, "Tasks" to 1).forEach { (tabTitle, idx) ->
                    val active = selectedChatTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(17.dp))
                            .clickable { selectedChatTab = idx },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tabTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) VenomColors.TextPrimary else VenomColors.TextSecondary,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (selectedChatTab == 1) {
            Spacer(modifier = Modifier.height(6.dp))
            TasksTabBody(
                taskState = taskState,
                onSubmitTask = onSubmitTask,
                onSelectInputMode = onSelectTaskInputMode,
                onConfirmPending = onConfirmPendingTask,
                onCancelPending = onCancelPendingTask,
                onRunMacro = onRunTaskMacro,
                onModifyFileWithAi = onModifyTaskFileWithAi,
                onRegenerateMedia = onRegenerateTaskMedia,
                onOpenTaskSettings = onOpenTaskSettings,
                onFeedback = onTaskFeedback,
                onNavigateBackToTranscript = { selectedChatTab = 0 },
                isVerifiedMasterAdmin = isVerifiedMasterAdmin,
                onOpenAdminCenter = onOpenAdminCenter,
                onClearTaskChat = onClearTaskChat,
                externalDrawerOpenRequest = tasksDrawerTrigger,
                externalArtifactsOpenRequest = tasksArtifactsTrigger,
                modifier = Modifier.weight(1f)
            )
            return
        }

        if (uiState.errorBanner != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .claySurface(color = ClayColors.ChipErrorPink, cornerRadius = 28.dp, depth = 7.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = uiState.errorBanner,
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

        Spacer(modifier = Modifier.height(12.dp))

        if (!hasAnyContent) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 30.dp, depth = 10.dp)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_waveform),
                        contentDescription = null,
                        tint = ClayColors.AccentBlue,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No Live Transcript Yet",
                        style = MaterialTheme.typography.titleLarge,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Tap the center mic button to talk. Your live conversation bubbles and clay tool chips appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ClayColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    val startInteraction = remember { MutableInteractionSource() }
                    val startPressed by startInteraction.collectIsPressedAsState()
                    Box(
                        modifier = Modifier
                            .claySurface(
                                color = ClayColors.UserBubbleSky,
                                cornerRadius = 28.dp,
                                depth = 7.dp,
                                isPressed = startPressed
                            )
                            .clickable(
                                interactionSource = startInteraction,
                                indication = null,
                                onClick = onStartMic
                            )
                            .padding(horizontal = 22.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "Start Live Voice",
                            style = MaterialTheme.typography.labelLarge,
                            color = ClayColors.TextDark,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(uiState.transcripts, key = { it.id }) { msg ->
                    AnimatedVisibility(visible = true, enter = fadeIn(tween(240))) {
                        if (msg.role == TranscriptRole.TOOL) {
                            ClayToolChip(
                                toolName = msg.toolName ?: "tool",
                                result = msg.text,
                                status = msg.toolStatus ?: ToolChipStatus.SUCCESS
                            )
                        } else if (msg.locationCard != null) {
                            ExactLocationCard(state = msg.locationCard)
                        } else if (msg.agentProgress != null) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AgentProgressCard(state = msg.agentProgress)
                                if (msg.text.isNotBlank() || msg.attachments.isNotEmpty()) {
                                    ClayTranscriptBubble(
                                        message = msg,
                                        assistantLabel = assistantTitle,
                                        onCopy = {
                                            clipboard.setText(AnnotatedString(msg.text))
                                            onCopiedFeedback()
                                        },
                                        onImageClick = { attRef -> fullscreenImageAttachment = attRef }
                                    )
                                }
                            }
                        } else {
                            ClayTranscriptBubble(
                                message = msg,
                                assistantLabel = assistantTitle,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(msg.text))
                                    onCopiedFeedback()
                                },
                                onImageClick = { attRef -> fullscreenImageAttachment = attRef }
                            )
                        }
                    }
                }

                if (uiState.liveInputPreview.isNotBlank()) {
                    item(key = "live_input") {
                        ClayTranscriptBubble(
                            message = TranscriptMessage(
                                id = "live_input",
                                role = TranscriptRole.USER,
                                text = uiState.liveInputPreview,
                                timestampMs = System.currentTimeMillis(),
                                isFinal = false
                            ),
                            assistantLabel = assistantTitle,
                            onCopy = {}
                        )
                    }
                }

                if (uiState.liveOutputPreview.isNotBlank()) {
                    item(key = "live_output") {
                        ClayTranscriptBubble(
                            message = TranscriptMessage(
                                id = "live_output",
                                role = TranscriptRole.VENOM,
                                text = uiState.liveOutputPreview,
                                timestampMs = System.currentTimeMillis(),
                                isFinal = false
                            ),
                            assistantLabel = assistantTitle,
                            onCopy = {}
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Attachment Picker Menu (Camera, Photo, File + Dedicated Vision AI Selector) triggered by '+' button
        AnimatedVisibility(visible = showAttachMenu) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 8.dp)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (uiState.chatVisionConfig.hasApiKey()) ClayColors.AccentBlue.copy(alpha = 0.12f)
                            else Color(0x22F59E0B)
                        )
                        .clickable {
                            showAttachMenu = false
                            onOpenVisionSettings()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val vCfg = uiState.chatVisionConfig
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_eye),
                            contentDescription = null,
                            tint = ClayColors.AccentBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Vision AI: ${vCfg.provider.displayName} • ${vCfg.effectiveModel()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ClayColors.TextDark,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = if (vCfg.hasApiKey()) "Change" else "Setup Key",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (vCfg.hasApiKey()) ClayColors.AccentBlue else Color(0xFFD97706),
                        fontWeight = FontWeight.Bold
                    )
                }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x1FF59E0B))
                        .border(1.dp, Color(0x55F59E0B), RoundedCornerShape(16.dp))
                        .clickable {
                            showAttachMenu = false
                            val hasCamPerm = ContextCompat.checkSelfPermission(
                                appContext,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasCamPerm) {
                                launchCameraCapture()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_camera),
                            contentDescription = null,
                            tint = ClayColors.TextDark,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Camera",
                            style = MaterialTheme.typography.labelMedium,
                            color = ClayColors.TextDark,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ClayColors.AccentBlue.copy(alpha = 0.14f))
                        .border(1.dp, ClayColors.AccentBlue.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .clickable { imagePickerLauncher.launch("image/*") }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_image),
                            contentDescription = null,
                            tint = ClayColors.TextDark,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Photo",
                            style = MaterialTheme.typography.labelMedium,
                            color = ClayColors.TextDark,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x1F10B981))
                        .border(1.dp, Color(0x5510B981), RoundedCornerShape(16.dp))
                        .clickable { filePickerLauncher.launch(arrayOf("*/*")) }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_attach_file),
                            contentDescription = null,
                            tint = ClayColors.TextDark,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "File",
                            style = MaterialTheme.typography.labelMedium,
                            color = ClayColors.TextDark,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            }
        }

        if (isProcessingAttachment) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = ClayColors.AccentCyan
                )
                Text(
                    text = "Preparing image...",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.TextMuted
                )
            }
        }

        attachNotice?.takeIf { it.isNotBlank() }?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFEF4444),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }

        // Pending Attachments Preview Strip (Real Image Thumbnails + File Chips)
        if (pendingAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pendingAttachments.forEachIndexed { idx, att ->
                    val thumbBitmap = remember(att.localFilePath, att.base64Data) {
                        if (att.isImage) loadThumbnailImageBitmap(att.localFilePath, att.base64Data, maxSidePx = 220) else null
                    }
                    if (att.isImage && thumbBitmap != null) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.5.dp, ClayColors.AccentBlue.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        ) {
                            Image(
                                bitmap = thumbBitmap,
                                contentDescription = att.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(3.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC111827))
                                    .clickable {
                                        pendingAttachments = pendingAttachments.filterIndexed { i, _ -> i != idx }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_close),
                                    contentDescription = "Remove attachment",
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(ClayColors.UserBubbleSky)
                                .border(1.dp, ClayColors.AccentBlue.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                painter = painterResource(
                                    id = if (att.isImage) R.drawable.ic_image else R.drawable.ic_attach_file
                                ),
                                contentDescription = null,
                                tint = ClayColors.TextDark,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = att.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = ClayColors.TextDark,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                painter = painterResource(id = R.drawable.ic_close),
                                contentDescription = "Remove attachment",
                                tint = Color(0xFFEF4444),
                                modifier = Modifier
                                    .size(13.dp)
                                    .clickable {
                                        pendingAttachments = pendingAttachments.filterIndexed { i, _ -> i != idx }
                                    }
                            )
                        }
                    }
                }
            }
        }

        if (isTypedChatLockedByOwnerVoice) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ClayColors.SurfaceWhite.copy(alpha = 0.85f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = com.venomai.free.data.live.VoiceGateStateMachine.TYPED_CHAT_LOCK_MESSAGE,
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Clay Live Text Input Bar with '+' Attachment Button
        val sendLocked = isTypedChatLockedByOwnerVoice
        val submitTypedMessage = {
            if (!sendLocked) {
                val trimmed = inputText.trim()
                if (trimmed.isNotEmpty() || pendingAttachments.isNotEmpty()) {
                    val toSend = pendingAttachments
                    pendingAttachments = emptyList()
                    showAttachMenu = false
                    inputText = ""
                    if (toSend.isNotEmpty()) {
                        onSendTextWithAttachments(trimmed, toSend)
                    } else {
                        onSendText(trimmed)
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (sendLocked) 0.48f else 1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val plusInteraction = remember { MutableInteractionSource() }
            val plusPressed by plusInteraction.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .claySurface(
                        color = if (showAttachMenu && !sendLocked) ClayColors.AccentCyan else ClayColors.SurfaceWhite,
                        cornerRadius = 24.dp,
                        depth = 7.dp,
                        isPressed = plusPressed && !sendLocked
                    )
                    .clickable(
                        enabled = !sendLocked,
                        interactionSource = plusInteraction,
                        indication = null
                    ) { showAttachMenu = !showAttachMenu },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (showAttachMenu && !sendLocked) "×" else "+",
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (showAttachMenu && !sendLocked) com.venomai.free.ui.theme.VenomColors.onAccent(ClayColors.AccentCyan) else ClayColors.TextDark,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 28.dp, depth = 7.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { if (!sendLocked) inputText = it },
                    enabled = !sendLocked,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            text = when {
                                sendLocked -> "Locked by Owner Voice ID"
                                pendingAttachments.isNotEmpty() -> "Ask about attached image/file..."
                                else -> "Ask Venom AI or send command..."
                            },
                            color = ClayColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitTypedMessage() }),
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        disabledBorderColor = Color.Transparent,
                        focusedTextColor = ClayColors.TextDark,
                        unfocusedTextColor = ClayColors.TextDark,
                        disabledTextColor = ClayColors.TextMuted,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent
                    )
                )
            }

            val sendInteraction = remember { MutableInteractionSource() }
            val sendPressed by sendInteraction.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .claySurface(
                        color = ClayColors.AccentCyan,
                        cornerRadius = 24.dp,
                        depth = 8.dp,
                        isPressed = sendPressed && !sendLocked
                    )
                    .clickable(
                        enabled = !sendLocked,
                        interactionSource = sendInteraction,
                        indication = null
                    ) { submitTypedMessage() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_send),
                    contentDescription = "Send text",
                    tint = com.venomai.free.ui.theme.VenomColors.onAccent(ClayColors.AccentCyan),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    // Full-screen zoomable image preview when user taps any sent image in chat
    fullscreenImageAttachment?.let { attRef ->
        FullScreenChatImageDialog(
            attachment = attRef,
            onDismiss = { fullscreenImageAttachment = null }
        )
    }
}

@Composable
private fun ClayTranscriptBubble(
    message: TranscriptMessage,
    assistantLabel: String,
    onCopy: () -> Unit,
    onImageClick: (TranscriptAttachmentRef) -> Unit = {}
) {
    val isUser = message.role == TranscriptRole.USER
    val bubbleColor = if (isUser) ClayColors.UserBubbleSky else ClayColors.AssistantBubbleWhite
    val timeLabel = remember(message.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMs))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isUser) "YOU" else assistantLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (isUser) ClayColors.AccentBlue else ClayColors.TextMuted,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (message.isFinal) timeLabel else "LIVE...",
                style = MaterialTheme.typography.labelSmall,
                color = ClayColors.TextMuted
            )
            if (message.isFinal) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_copy),
                    contentDescription = "Copy text",
                    tint = ClayColors.TextMuted,
                    modifier = Modifier
                        .size(14.dp)
                        .clickable(onClick = onCopy)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .claySurface(color = bubbleColor, cornerRadius = 28.dp, depth = 8.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val imageAttachments = message.attachments.filter { it.isImage && !it.localFilePath.isNullOrBlank() }
                val fileAttachments = message.attachments.filter { !it.isImage || it.localFilePath.isNullOrBlank() }

                if (imageAttachments.isNotEmpty()) {
                    if (imageAttachments.size == 1) {
                        val att = imageAttachments.first()
                        val bmp = remember(att.localFilePath) {
                            loadThumbnailImageBitmap(att.localFilePath, null, maxSidePx = 900)
                        }
                        if (bmp != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = 240.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                                    .clickable { onImageClick(att) }
                            ) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = att.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(8.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0x99000000))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = att.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            imageAttachments.forEach { att ->
                                val bmp = remember(att.localFilePath) {
                                    loadThumbnailImageBitmap(att.localFilePath, null, maxSidePx = 480)
                                }
                                if (bmp != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(152.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
                                            .clickable { onImageClick(att) }
                                    ) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = att.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (fileAttachments.isNotEmpty() && imageAttachments.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        fileAttachments.forEach { att ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ClayColors.AccentBlue.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_attach_file),
                                        contentDescription = null,
                                        tint = ClayColors.TextDark,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = att.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ClayColors.TextDark,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = ClayColors.TextDark
                    )
                }
                if (!message.searchQuery.isNullOrBlank()) {
                    val context = LocalContext.current
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(ClayColors.AccentBlue.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Searched: ${message.searchQuery}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ClayColors.AccentBlue,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (message.searchSources.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                message.searchSources.forEach { src ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color(0x1A0EA5E9))
                                            .clickable {
                                                runCatching {
                                                    context.startActivity(
                                                        android.content.Intent(
                                                            android.content.Intent.ACTION_VIEW,
                                                            android.net.Uri.parse(src.url)
                                                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    )
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = src.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ClayColors.AccentBlue,
                                            maxLines = 1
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

@Composable
private fun ClayToolChip(
    toolName: String,
    result: String,
    status: ToolChipStatus
) {
    val chipColor = when (status) {
        ToolChipStatus.RUNNING -> ClayColors.ChipRunningYellow
        ToolChipStatus.SUCCESS -> ClayColors.ChipSuccessGreen
        ToolChipStatus.ERROR -> ClayColors.ChipErrorPink
    }
    val iconTint = when (status) {
        ToolChipStatus.RUNNING -> Color(0xFFA16207)
        ToolChipStatus.SUCCESS -> Color(0xFF15803D)
        ToolChipStatus.ERROR -> Color(0xFFBE123C)
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .claySurface(color = chipColor, cornerRadius = 28.dp, depth = 6.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            when (status) {
                ToolChipStatus.RUNNING -> CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 2.dp,
                    color = iconTint
                )
                ToolChipStatus.SUCCESS -> Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = "Success",
                    tint = iconTint,
                    modifier = Modifier.size(15.dp)
                )
                ToolChipStatus.ERROR -> Icon(
                    painter = painterResource(id = R.drawable.ic_error),
                    contentDescription = "Failed",
                    tint = iconTint,
                    modifier = Modifier.size(15.dp)
                )
            }

            Text(
                text = "$toolName: $result",
                style = MaterialTheme.typography.labelLarge,
                color = ClayColors.TextDark,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun loadChatAttachmentFromUri(
    context: Context,
    uri: Uri,
    forceImage: Boolean
): ChatAttachment? = runCatching {
    val resolver = context.contentResolver
    val detectedMime = resolver.getType(uri).orEmpty().ifBlank {
        if (forceImage) "image/jpeg" else "application/octet-stream"
    }
    var displayName = if (forceImage) "image.jpg" else "file"
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) {
                cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
            }
        }
    }

    val isImage = forceImage || detectedMime.startsWith("image/", ignoreCase = true)
    if (isImage) {
        val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
        if (rawBytes.isEmpty()) return@runCatching null

        val rotationDegrees = runCatching {
            val exif = ExifInterface(ByteArrayInputStream(rawBytes))
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        val rawMax = maxOf(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (rawMax / (sampleSize * 2) >= 1600) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: return@runCatching null

        val upright = if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded) decoded.recycle()
            rotated
        } else {
            decoded
        }

        val maxDim = 1600
        val scale = minOf(1f, maxDim.toFloat() / maxOf(upright.width, upright.height).toFloat())
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                upright,
                (upright.width * scale).toInt().coerceAtLeast(1),
                (upright.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            upright
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
        if (scaled !== upright) scaled.recycle()
        upright.recycle()
        val jpegBytes = out.toByteArray()

        // Save persistent local copy so chat bubbles show the REAL image across app restarts
        val savedPath = runCatching {
            val dir = File(context.filesDir, "chat_attachments").apply { mkdirs() }
            val target = File(dir, "img_${UUID.randomUUID()}.jpg")
            target.writeBytes(jpegBytes)
            target.absolutePath
        }.getOrNull()

        return@runCatching ChatAttachment(
            displayName = displayName,
            mimeType = "image/jpeg",
            base64Data = Base64.encodeToString(jpegBytes, Base64.NO_WRAP),
            isImage = true,
            sizeBytes = jpegBytes.size.toLong(),
            localFilePath = savedPath
        )
    }

    val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
    if (rawBytes.isEmpty()) return@runCatching null

    val lowerName = displayName.lowercase()
    val isTextLike = detectedMime.startsWith("text/", ignoreCase = true) ||
        detectedMime.contains("json", ignoreCase = true) ||
        detectedMime.contains("xml", ignoreCase = true) ||
        detectedMime.contains("csv", ignoreCase = true) ||
        lowerName.endsWith(".txt") || lowerName.endsWith(".md") ||
        lowerName.endsWith(".json") || lowerName.endsWith(".csv") ||
        lowerName.endsWith(".kt") || lowerName.endsWith(".java") ||
        lowerName.endsWith(".py") || lowerName.endsWith(".js") ||
        lowerName.endsWith(".ts") || lowerName.endsWith(".html") ||
        lowerName.endsWith(".css") || lowerName.endsWith(".xml") ||
        lowerName.endsWith(".log") || lowerName.endsWith(".yaml") ||
        lowerName.endsWith(".yml") || lowerName.endsWith(".gradle")

    if (isTextLike) {
        val text = rawBytes.decodeToString().take(48_000)
        return@runCatching ChatAttachment(
            displayName = displayName,
            mimeType = detectedMime,
            extractedText = text,
            isImage = false,
            sizeBytes = rawBytes.size.toLong()
        )
    }

    // Binary documents (PDF, audio, etc.) up to 4 MB via Gemini inlineData
    if (rawBytes.size > 4 * 1024 * 1024) return@runCatching null
    val finalMime = if (lowerName.endsWith(".pdf")) "application/pdf" else detectedMime
    ChatAttachment(
        displayName = displayName,
        mimeType = finalMime,
        base64Data = Base64.encodeToString(rawBytes, Base64.NO_WRAP),
        isImage = false,
        sizeBytes = rawBytes.size.toLong()
    )
}.getOrNull()

@Composable
private fun FullScreenChatImageDialog(
    attachment: TranscriptAttachmentRef,
    onDismiss: () -> Unit
) {
    val fullBitmap = remember(attachment.localFilePath) {
        loadThumbnailImageBitmap(attachment.localFilePath, null, maxSidePx = 1800)
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF005070D))
                .clickable(onClick = onDismiss)
        ) {
            if (fullBitmap != null) {
                Image(
                    bitmap = fullBitmap,
                    contentDescription = attachment.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 56.dp)
                        .align(Alignment.Center)
                )
            } else {
                Text(
                    text = "Image file is no longer available on device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = attachment.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0x66FFFFFF))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private fun loadThumbnailImageBitmap(
    localFilePath: String?,
    base64Fallback: String?,
    maxSidePx: Int = 720
): ImageBitmap? = runCatching {
    if (!localFilePath.isNullOrBlank()) {
        val file = File(localFilePath)
        if (file.exists() && file.length() > 0L) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxDim / (sample * 2) >= maxSidePx) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
            return@runCatching bmp.asImageBitmap()
        }
    }
    if (!base64Fallback.isNullOrBlank()) {
        val bytes = Base64.decode(base64Fallback, Base64.DEFAULT)
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
        return@runCatching bmp.asImageBitmap()
    }
    null
}.getOrNull()
