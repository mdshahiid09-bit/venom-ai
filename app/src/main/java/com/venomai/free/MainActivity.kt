package com.venomai.free

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import com.venomai.free.ui.navigation.NavigationTransitionPolicy
import com.venomai.free.ui.navigation.TransitionDirection
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.venomai.free.ui.haptics.HapticStyle
import com.venomai.free.ui.haptics.VenomHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.venomai.free.data.model.AppScreen
import com.venomai.free.data.model.LiveConnectionState
import com.venomai.free.data.model.MainTab
import com.venomai.free.data.model.UpdateUiState
import androidx.core.view.WindowCompat
import com.venomai.free.ui.components.AmbientGlassBackground
import com.venomai.free.ui.components.ClayPastelBackground
import com.venomai.free.ui.components.GlassConfirmationDialog
import com.venomai.free.ui.components.VenomBottomBar
import com.venomai.free.ui.screens.ApiKeySectionScreen
import com.venomai.free.ui.screens.ChatScreen
import com.venomai.free.ui.screens.TaskAgentSettingsScreen
import com.venomai.free.whatsapp.ui.WhatsAppAutomationScreen
import com.venomai.free.ui.screens.ImageGenerateSettingsScreen
import com.venomai.free.ui.screens.TranscriptChatModelSettingsScreen
import com.venomai.free.data.model.UiDesignTheme
import com.venomai.free.ui.screens.CustomizationScreen
import com.venomai.free.ui.screens.UiDesignCustomizationScreen
import com.venomai.free.ui.screens.ForcedUpdateScreen
import com.venomai.free.ui.screens.HomeScreen
import com.venomai.free.ui.screens.MaintenanceScreen
import com.venomai.free.ui.screens.LogsSectionScreen
import com.venomai.free.ui.screens.MemoriesSectionScreen
import com.venomai.free.ui.screens.MenuHubScreen
import com.venomai.free.ui.screens.ModelsSectionScreen
import com.venomai.free.ui.screens.PermissionsSectionScreen
import com.venomai.free.ui.screens.FavoriteContactsScreen
import com.venomai.free.ui.screens.CallerIdShieldScreen
import com.venomai.free.ui.screens.OwnerFaceLockScreen
import com.venomai.free.ui.screens.FavoriteContactsSettingsScreen
import com.venomai.free.ui.screens.GirlfriendModeScreen
import com.venomai.free.ui.screens.GlobalInstructionsScreen
import com.venomai.free.ui.screens.InterruptBargeInScreen
import com.venomai.free.ui.screens.PersonalInfoScreen
import com.venomai.free.ui.screens.BuyPlanScreen
import com.venomai.free.ui.screens.OwnerVoiceIdScreen
import com.venomai.free.ui.screens.PlansLicenseScreen
import com.venomai.free.ui.screens.AdminCommandCenterScreen
import com.venomai.free.ui.screens.PersonaSectionScreen
import com.venomai.free.ui.screens.ChatVisionSettingsScreen
import com.venomai.free.ui.screens.SettingsScreen
import com.venomai.free.settings.overlay.VoiceOverlaySettingsScreen
import com.venomai.free.settings.overlay.ScreenEdgeSettingsScreen
import com.venomai.free.settings.overlay.ScreenVisionGlowStudioScreen
import com.venomai.free.ui.screens.SplashScreen
import com.venomai.free.ui.screens.TelemetrySectionScreen
import com.venomai.free.ui.screens.UltraBatterySaverScreen
import com.venomai.free.ui.screens.AboutSectionScreen
import com.venomai.free.ui.screens.UpdatesSectionScreen
import com.venomai.free.ui.screens.AppInstallMonitorSectionScreen
import com.venomai.free.ui.screens.ThermalCoolingSectionScreen
import com.venomai.free.ui.screens.ProductivitySectionScreen
import com.venomai.free.ui.screens.AdvanceBrainScreen
import com.venomai.free.ui.screens.MySkillsScreen
import com.venomai.free.ui.screens.ScreenVisionControlSectionScreen
import com.venomai.free.ui.screens.VoiceAudioSectionScreen
import com.venomai.free.ui.screens.WakeWordDebugScreen
import com.venomai.free.ui.screens.BackupRestoreScreen
import com.venomai.free.ui.screens.IdentityLanguageStudioScreen
import com.venomai.free.ui.screens.VoiceStudioScreen
import com.venomai.free.ui.screens.VoicePersonalitySectionScreen
import com.venomai.free.ui.theme.VenomAiTheme
import com.venomai.free.ui.theme.VenomColors
import com.venomai.free.viewmodel.VenomViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: VenomViewModel by viewModels()
    private var wasStopped: Boolean = false

    override fun onStart() {
        super.onStart()
        if (wasStopped) {
            wasStopped = false
            viewModel.onAppReopenedFromBackground()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            wasStopped = true
            viewModel.onAppBackgrounded()
            viewModel.closeLiveCamera(silent = true)
        }
    }

    private var faceUnlockReceiver: com.venomai.free.facelock.ScreenUnlockFaceGuardReceiver? = null
    private var lastAppOpenFaceCheckMs: Long = 0L

    private fun registerOwnerFaceUnlockGuard() {
        if (faceUnlockReceiver != null) return
        runCatching {
            val receiver = com.venomai.free.facelock.ScreenUnlockFaceGuardReceiver()
            val filter = android.content.IntentFilter(android.content.Intent.ACTION_USER_PRESENT)
            androidx.core.content.ContextCompat.registerReceiver(
                applicationContext,
                receiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
            faceUnlockReceiver = receiver
        }
    }

    private fun triggerAppOpenFaceGuardIfEnabled() {
        val cfg = com.venomai.free.facelock.OwnerFaceLockStore.loadConfig(applicationContext)
        val prof = com.venomai.free.facelock.OwnerFaceLockStore.loadProfile(applicationContext)
        if (!cfg.enabled || !cfg.checkOnAppOpenAndLive || !prof.isComplete()) return
        val now = System.currentTimeMillis()
        if (now - lastAppOpenFaceCheckMs < 20_000L) return
        lastAppOpenFaceCheckMs = now
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                applicationContext,
                android.Manifest.permission.CAMERA
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            startActivity(
                android.content.Intent(this, com.venomai.free.facelock.OwnerFaceGuardActivity::class.java).apply {
                    putExtra(com.venomai.free.facelock.OwnerFaceGuardActivity.EXTRA_TRIGGER_SOURCE, "App Open")
                }
            )
        }
    }

    override fun onDestroy() {
        faceUnlockReceiver?.let { receiver ->
            runCatching { applicationContext.unregisterReceiver(receiver) }
            faceUnlockReceiver = null
        }
        if (isFinishing) {
            runCatching {
                com.venomai.free.data.tools.ScreenVisionSessionBridge.autoPauseForPrivacyOrLock(null)
            }
            runCatching {
                com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
            }
        }
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        com.venomai.free.security.VenomCrashGuard.install(applicationContext)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        handleIncomingIntent(intent)
        registerOwnerFaceUnlockGuard()
        triggerAppOpenFaceGuardIfEnabled()
        setContent {
            val rootState by viewModel.uiState.collectAsStateWithLifecycle()
            val appLockConfig by viewModel.appLockConfig.collectAsStateWithLifecycle()
            val isAppLocked by viewModel.isAppLocked.collectAsStateWithLifecycle()
            val isDecoyActive by viewModel.isDecoyModeActive.collectAsStateWithLifecycle()
            val agenticProgress by viewModel.agenticProgress.collectAsStateWithLifecycle()

            LaunchedEffect(appLockConfig.enabled, appLockConfig.flagSecureEnabled) {
                if (appLockConfig.enabled && appLockConfig.flagSecureEnabled) {
                    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            com.venomai.free.taskagent.AgyReferencePreferences.ensureLoaded(this@MainActivity)
            val colorSchemePref by com.venomai.free.taskagent.AgyReferencePreferences.colorSchemeFlow.collectAsStateWithLifecycle()
            val systemIsDark = androidx.compose.foundation.isSystemInDarkTheme()
            val rawDesignTheme = UiDesignTheme.fromId(rootState.settings.uiDesignThemeId)
            // Real live Light / Dark / System override:
            // LIGHT always overrides dark UiDesignTheme; DARK always overrides light UiDesignTheme;
            // SYSTEM follows live system dark mode + saved design theme.
            val (resolvedDarkMode, resolvedDesignTheme) = when (colorSchemePref) {
                com.venomai.free.taskagent.AgyColorScheme.LIGHT ->
                    false to if (rawDesignTheme.spec.isDark) UiDesignTheme.DEFAULT else rawDesignTheme
                com.venomai.free.taskagent.AgyColorScheme.DARK ->
                    true to if (!rawDesignTheme.spec.isDark) UiDesignTheme.DEFAULT else rawDesignTheme
                com.venomai.free.taskagent.AgyColorScheme.SYSTEM ->
                    (if (rawDesignTheme != UiDesignTheme.DEFAULT) rawDesignTheme.spec.isDark else systemIsDark) to rawDesignTheme
            }
            VenomAiTheme(
                darkMode = resolvedDarkMode,
                designTheme = resolvedDesignTheme
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    com.venomai.free.ui.onboarding.cinematic.CinematicOnboardingHost(
                        initialApiKey = rootState.settings.apiKey,
                        onSaveApiKey = { key -> viewModel.saveApiKey(key) },
                        onPersonaSelected = { persona ->
                            com.venomai.free.audio.CinematicVoiceDirector.saveSelectedPersona(this@MainActivity, persona)
                            viewModel.updateSettings("Character set to ${persona.displayName} (${persona.recommendedGeminiVoiceId})") {
                                it.copy(
                                    voiceName = persona.recommendedGeminiVoiceId,
                                    systemInstruction = persona.defaultSystemInstruction
                                )
                            }
                        }
                    ) {
                        VenomRootApp(viewModel = viewModel)
                    }
                    if (agenticProgress.active && !isAppLocked && !isDecoyActive) {
                        Box(
                            modifier = Modifier
                                .align(androidx.compose.ui.Alignment.TopCenter)
                                .padding(top = 46.dp, start = 18.dp, end = 18.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                                .background(com.venomai.free.ui.theme.VenomColors.MidnightSurface.copy(alpha = 0.94f))
                                .border(1.dp, com.venomai.free.ui.theme.VenomColors.VioletAccent, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            val stepSummary = agenticProgress.steps.joinToString(" -> ") { it.title }
                            androidx.compose.material3.Text(
                                text = "${agenticProgress.goalTitle}: $stepSummary",
                                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                                color = com.venomai.free.ui.theme.VenomColors.CyanAccent
                            )
                        }
                    }
                    if (isDecoyActive) {
                        com.venomai.free.applock.DecoyDashboardOverlay(
                            onExitDecoyToLock = { viewModel.lockAppNow() }
                        )
                    } else if (isAppLocked) {
                        com.venomai.free.applock.AppLockOverlay(
                            config = appLockConfig,
                            onVerifyPin = { viewModel.verifyAppLockPin(it) },
                            onBiometricSuccess = { viewModel.unlockAppViaBiometricOrVoice() },
                            onVoiceUnlockAttempt = { viewModel.verifyVoiceUnlockWithMic() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(com.venomai.free.keyboard.VenomKeyboardBridge.EXTRA_OPEN_KEYBOARD_STUDIO, false)) {
            intent.removeExtra(com.venomai.free.keyboard.VenomKeyboardBridge.EXTRA_OPEN_KEYBOARD_STUDIO)
            viewModel.navigateTo(AppScreen.VenomKeyboardStudioSection)
        }
        intent.getStringExtra(com.venomai.free.taskagent.TaskMultiSessionController.EXTRA_OPEN_TASK_SESSION_ID)
            ?.takeIf { it.isNotBlank() }
            ?.let { sid ->
                intent.removeExtra(com.venomai.free.taskagent.TaskMultiSessionController.EXTRA_OPEN_TASK_SESSION_ID)
                com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator?.switchSession(sid)
                viewModel.selectTab(MainTab.CHAT)
                viewModel.navigateTo(AppScreen.Main)
            }
        if (intent.getBooleanExtra("venom_auto_start_live", false)) {
            intent.removeExtra("venom_auto_start_live")
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                viewModel.startLiveSession()
            }
        }
        when (intent.getStringExtra(EXTRA_OPEN_SCREEN)) {
            "VoiceOverlaySection" -> {
                intent.removeExtra(EXTRA_OPEN_SCREEN)
                viewModel.navigateTo(AppScreen.VoiceOverlaySection)
            }
            "ScreenEdgeSection" -> {
                intent.removeExtra(EXTRA_OPEN_SCREEN)
                viewModel.navigateTo(AppScreen.ScreenEdgeSection)
            }
            "VenomAlarmSection" -> {
                intent.removeExtra(EXTRA_OPEN_SCREEN)
                viewModel.navigateTo(AppScreen.VenomAlarmSection)
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_SCREEN = "venom_open_screen"
    }
}

@Composable
private fun VenomRootApp(viewModel: VenomViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val rootView = LocalView.current
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            VenomHaptics.init(context)
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    var showExitConfirmDialog by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true
        if (micGranted) {
            viewModel.toggleLiveSession()
        } else {
            viewModel.notifyPermissionDenied(
                "Microphone permission is required for Gemini Live voice sessions."
            )
        }
    }

    var pendingWakeWordAction by remember { mutableStateOf<String?>(null) }
    val wakeWordMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingWakeWordAction
        pendingWakeWordAction = null
        if (granted) {
            when (action) {
                "test" -> viewModel.startWakeWordTest()
                else -> viewModel.setWakeWordEnabled(true)
            }
        } else {
            viewModel.notifyPermissionDenied(
                "Microphone permission is required for 'Hey Venom' offline wake word."
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.startForcedUpdateDownload()
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.toggleLiveCamera()
        } else {
            viewModel.notifyPermissionDenied("Camera permission is required for Live Camera Vision PiP.")
        }
    }

    fun requestCameraAndToggle() {
        if (uiState.isLiveCameraEnabled) {
            viewModel.toggleLiveCamera()
            return
        }
        val camGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (camGranted) {
            viewModel.toggleLiveCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val useDarkStatusBar = com.venomai.free.ui.theme.VenomColors.isDarkMode
    LaunchedEffect(useDarkStatusBar) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !useDarkStatusBar
        controller.isAppearanceLightNavigationBars = !useDarkStatusBar
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    fun requestMicAndToggle() {
        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (micGranted) {
            viewModel.toggleLiveSession()
        } else {
            val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            micPermissionLauncher.launch(perms.toTypedArray())
        }
    }

    fun startUpdateWithNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startForcedUpdateDownload()
        }
    }

    fun openGoogleAiStudio() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(viewModel.getEffectiveGoogleAiStudioUrl())).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            viewModel.notifyPermissionDenied("No browser found to open Google AI Studio.")
        }
    }

    val forcedUpdate = uiState.updateState as? UpdateUiState.UpdateRequired
    if (forcedUpdate != null && !forcedUpdate.isBackgroundMode && uiState.currentScreen != AppScreen.Splash) {
        BackHandler(enabled = true) { viewModel.skipUpdateForNow() }

        ForcedUpdateScreen(
            state = forcedUpdate,
            onStartDownload = { startUpdateWithNotificationPermission() },
            onInstallApk = { viewModel.installDownloadedUpdate() },
            onSkip = { viewModel.skipUpdateForNow() },
            onDownloadInBackground = { viewModel.continueUpdateDownloadInBackground() }
        )

        if (uiState.showInstallPermissionDialog) {
            GlassConfirmationDialog(
                iconRes = R.drawable.ic_install,
                title = "Allow App Installs",
                message = "Android requires permission for Venom Ai to install the downloaded update APK. Grant permission and return to install.",
                confirmText = "Open Settings",
                onConfirm = {
                    viewModel.dismissInstallPermissionDialog()
                    context.startActivity(viewModel.updateManager.createUnknownSourcesSettingsIntent())
                },
                onDismiss = { viewModel.dismissInstallPermissionDialog() }
            )
        }
        return
    }

    val userGov = uiState.userGovernance
    if (userGov.banned && !uiState.licenseState.isOwnerMasterBypass() && uiState.currentScreen != AppScreen.Splash) {
        BackHandler(enabled = true) { }
        com.venomai.free.ui.components.UserBanLockScreen(
            governance = userGov,
            supportLinks = uiState.rtdbState.snapshot.supportLinks,
            onRefreshStatus = { viewModel.refreshRemoteConfig(force = true) }
        )
        return
    }

    val activeGovSig = userGov.activeNoticeSignature()
    val isGovernanceNoticeVisible = activeGovSig.isNotBlank() &&
        activeGovSig != uiState.dismissedUserNoticeSignature &&
        uiState.currentScreen != AppScreen.Splash
    if (isGovernanceNoticeVisible) {
        com.venomai.free.ui.components.UserGovernanceNoticeDialog(
            governance = userGov,
            onDismiss = { viewModel.dismissUserGovernanceNotice() }
        )
    }

    if (uiState.showSmartReviewDialog && uiState.currentScreen != AppScreen.Splash) {
        com.venomai.free.ui.components.SmartReviewPromptDialog(
            config = uiState.rtdbState.snapshot.reviewPrompt,
            onRateNow = { viewModel.dismissSmartReviewPrompt(rated = true) },
            onLater = { viewModel.dismissSmartReviewPrompt(rated = false) }
        )
    }

    if (uiState.showSupportTicketDialog && uiState.currentScreen != AppScreen.Splash) {
        com.venomai.free.ui.components.InAppSupportTicketDialog(
            isSubmitting = uiState.isSubmittingSupportTicket,
            supportNote = uiState.rtdbState.snapshot.supportLinks.supportNote,
            onSubmit = { cat, sub, msg -> viewModel.submitSupportTicket(cat, sub, msg) },
            onDismiss = { viewModel.dismissSupportTicketDialog() }
        )
    }

    val maintenance = uiState.rtdbState.snapshot.maintenance
    if (maintenance.enabled && !uiState.isMaintenanceBypassed() && uiState.currentScreen != AppScreen.Splash) {
        BackHandler(enabled = true) { }
        MaintenanceScreen(
            maintenance = maintenance,
            supportLinks = uiState.rtdbState.snapshot.supportLinks,
            hasActiveOwnerBypass = uiState.licenseState.isOwnerMasterBypass(),
            isVerifyingKey = uiState.licenseState.isVerifying,
            errorMessage = uiState.licenseState.errorMessage,
            onRefreshStatus = { viewModel.refreshRemoteConfig(force = true) },
            onActivateOwnerKey = { viewModel.activateLicenseKey(it) },
            onContinueAsOwner = { viewModel.bypassMaintenanceForSession() }
        )
        return
    }

    val onDoubleBackExit = com.venomai.free.ui.components.rememberDoubleBackExit(
        onExit = {
            com.venomai.free.ui.screens.VenomCategoryHubState.resetAll()
            com.venomai.free.ui.screens.SectionScrollRegistry.clearAll()
            (context as? android.app.Activity)?.finish()
        }
    )
    // Unified BackHandler: Sub-screen -> previous screen | Non-Home tab -> Home | Home -> 2s double-tap exit
    LaunchedEffect(uiState.currentScreen) {
        if (uiState.currentScreen == AppScreen.Splash) {
            com.venomai.free.ui.screens.VenomCategoryHubState.resetAll()
            com.venomai.free.ui.screens.SectionScrollRegistry.clearAll()
        }
    }
    BackHandler(enabled = uiState.currentScreen != AppScreen.Splash) {
        when {
            uiState.currentScreen != AppScreen.Main -> viewModel.navigateBack()
            uiState.activeTab != MainTab.HOME -> { com.venomai.free.ui.screens.VenomCategoryHubState.resetAll(); viewModel.selectTab(MainTab.HOME) }
            else -> onDoubleBackExit()
        }
    }

    val bgUpdate = forcedUpdate?.takeIf { it.isBackgroundMode }
    if (uiState.showInstallPermissionDialog && bgUpdate != null) {
        GlassConfirmationDialog(
            iconRes = R.drawable.ic_install,
            title = "Allow App Installs",
            message = "Android requires 'Install unknown apps' permission for Venom Ai to install v${bgUpdate.release.versionName}. Open Settings to allow it, then confirm installation.",
            confirmText = "Open Settings",
            onConfirm = {
                viewModel.dismissInstallPermissionDialog()
                context.startActivity(viewModel.updateManager.createUnknownSourcesSettingsIntent())
            },
            onDismiss = { viewModel.dismissInstallPermissionDialog() }
        )
    }

    // Mandatory 1-Tap Google Sign-In Landing Gate (shown right after Splash when signed out)
    if (uiState.currentScreen != AppScreen.Splash && !authState.isChecking && authState.user == null) {
        com.venomai.free.auth.AuthLandingScreen(
            authState = authState,
            onContinueWithGoogle = { viewModel.signInWithGoogle(context) }
        )
        return
    }

    val rootContent: @Composable () -> Unit = {
        AnimatedContent(
            targetState = uiState.currentScreen,
            transitionSpec = {
                val duration = NavigationTransitionPolicy.SCREEN_TRANSITION_MS
                val divisor = NavigationTransitionPolicy.SLIDE_OFFSET_DIVISOR
                when (NavigationTransitionPolicy.resolveDirection(initialState, targetState)) {
                    TransitionDirection.FADE -> {
                        fadeIn(tween(duration, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(tween(duration, easing = FastOutSlowInEasing))
                    }
                    TransitionDirection.FORWARD -> {
                        (slideInHorizontally(tween(duration, easing = FastOutSlowInEasing)) { it / divisor } +
                            fadeIn(tween(duration, easing = FastOutSlowInEasing))) togetherWith
                            (slideOutHorizontally(tween(duration, easing = FastOutSlowInEasing)) { -it / divisor } +
                                fadeOut(tween(duration / 2, easing = FastOutSlowInEasing)))
                    }
                    TransitionDirection.BACKWARD -> {
                        (slideInHorizontally(tween(duration, easing = FastOutSlowInEasing)) { -it / divisor } +
                            fadeIn(tween(duration, easing = FastOutSlowInEasing))) togetherWith
                            (slideOutHorizontally(tween(duration, easing = FastOutSlowInEasing)) { it / divisor } +
                                fadeOut(tween(duration / 2, easing = FastOutSlowInEasing)))
                    }
                }
            },
            label = "screenTransition"
        ) { screen ->
            when (screen) {
                AppScreen.Splash -> androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxSize()
                ) {
                    SplashScreen(
                        isGirlfriendMode = uiState.girlfriendMode.enabled,
                        progress = uiState.splashProgress,
                        stageLabel = uiState.splashStageLabel
                    )
                    val fest = uiState.rtdbState.snapshot.festivalTheme
                    if (com.venomai.free.data.remote.AdminPhaseCPolicyEvaluator.isFestivalThemeActive(
                            config = fest,
                            nowMs = System.currentTimeMillis()
                        )
                    ) {
                        com.venomai.free.ui.components.FestivalBadgePill(
                            theme = fest,
                            modifier = Modifier
                                .align(androidx.compose.ui.Alignment.TopCenter)
                                .padding(top = 42.dp)
                        )
                    }
                }

                AppScreen.SettingsHub -> SettingsScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onNavigateSection = { viewModel.navigateTo(it) },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) }
                )

                AppScreen.MenuHub -> {
                    val venomMoodState by viewModel.venomMoodState.collectAsStateWithLifecycle()
                    val telegramState by viewModel.telegramState.collectAsStateWithLifecycle()
                    MenuHubScreen(
                        uiState = uiState,
                        onBack = { viewModel.navigateBack() },
                        onNavigateSection = { viewModel.navigateTo(it) },
                        onOpenChat = { viewModel.selectTab(MainTab.CHAT) },
                        isVerifiedMasterAdmin = com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(authState.user),
                        activeMoodBadge = com.venomai.free.mood.VenomMoodEngine.resolveActiveMood(venomMoodState, com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(uiState.currentEntitlements())).let { "${it.emoji} ${it.name}" },
                        telegramBadge = if (telegramState.config.enabled && telegramState.hasBotToken) "ACTIVE" else "PRO"
                    )
                }

                AppScreen.ApiKeySection -> ApiKeySectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onSaveApiKey = { viewModel.saveApiKey(it) },
                    onTestApiKey = { viewModel.testAndVerifyGeminiApiKey(it) },
                    onOpenAiStudio = { openGoogleAiStudio() }
                )

                AppScreen.ChatVisionSection -> ChatVisionSettingsScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onSaveConfig = { viewModel.saveChatVisionConfig(it) },
                    onTestConnection = { viewModel.testChatVisionConnection(it) }
                )

                AppScreen.ModelsSection -> ModelsSectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) }
                )

                AppScreen.VoiceAudioSection -> VoiceAudioSectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) },
                    onToggleWakeWord = { enabled ->
                        if (enabled && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                            pendingWakeWordAction = "enable"
                            wakeWordMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else if (enabled && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(context)) {
                            viewModel.showSnackbar("Allow 'Display over other apps' so Venom can show the bottom sheet.")
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        android.net.Uri.parse("package:${context.packageName}")
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        } else {
                            viewModel.setWakeWordEnabled(enabled)
                        }
                    },
                    onToggleWakeWordBackground = { enabled -> viewModel.setWakeWordBackgroundEnabled(enabled) },
                    onScanVoskModel = { viewModel.downloadOfflineWakeWordModel(autoEnableAfter = false) },
                    onImportVoskFolder = { uri -> viewModel.importVoskModelFromFolder(uri) },
                    onImportVoskZip = { uri -> viewModel.importVoskModelFromZip(uri) },
                    onStartWakeWordTest = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                            pendingWakeWordAction = "test"
                            wakeWordMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            viewModel.startWakeWordTest()
                        }
                    },
                    onStopWakeWordTest = { viewModel.stopWakeWordTest() }
                )

                AppScreen.WakeWordDebugSection -> WakeWordDebugScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() }
                )

                AppScreen.PersonaSection -> PersonaSectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) },
                    onPreviewVoice = { voiceId -> viewModel.previewVoice(voiceId) }
                )

                AppScreen.TelemetrySection -> TelemetrySectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() }
                )

                AppScreen.PermissionsSection -> PermissionsSectionScreen(
                    onBack = { viewModel.navigateBack() },
                    onFeedback = { viewModel.showSnackbar(it) }
                )

                AppScreen.MemoriesSection -> MemoriesSectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onAddMemory = { txt, cat -> viewModel.addManualMemory(txt, cat) },
                    onDeleteMemory = { VenomHaptics.perform(rootView, HapticStyle.REJECT); viewModel.deleteMemory(it) },
                    onEditMemory = { id, txt, cat -> viewModel.editMemory(id, txt, cat) },
                    onToggleMemoryPaused = { viewModel.toggleMemoryPaused(it) },
                    onToggleAutoMemory = { viewModel.toggleAutoMemoryEnabled(it) },
                    onToggleCrossSessionRecall = { viewModel.toggleCrossSessionRecallEnabled(it) },
                    accountUid = authState.user?.uid,
                    isAdminUnlimited = viewModel.hasAdminUnlimitedAccess()
                )

                AppScreen.VoicePersonalitySection -> VoicePersonalitySectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) }
                )

                AppScreen.LogsSection -> LogsSectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onClearLogs = { viewModel.clearLogs() }
                )

                AppScreen.UpdatesSection -> UpdatesSectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onCheckUpdates = { viewModel.checkForUpdates(silent = false) },
                    onRequestReset = { viewModel.requestResetSettings() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) }
                )

                AppScreen.AppInstallMonitorSection -> AppInstallMonitorSectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) },
                    onTestGeminiVoiceAlert = { viewModel.testAppInstallVoiceAlert() },
                    onClearHistory = { viewModel.clearAppInstallHistory() }
                )

                AppScreen.ThermalCoolingSection -> ThermalCoolingSectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) },
                    onRefreshSensor = { viewModel.refreshThermalSensor() },
                    onCoolDownNow = { viewModel.triggerManualCoolDownNow() },
                    onTestThermalAlert = { viewModel.testThermalVoiceAlert() }
                )

                AppScreen.ProductivitySection -> ProductivitySectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) },
                    onStartPomodoro = { viewModel.startPomodoroFromSettings() },
                    onStopPomodoro = { viewModel.stopPomodoroFromSettings() },
                    onSpeakMorningBriefing = { viewModel.speakMorningBriefingNow() },
                    onCancelReminder = { id -> viewModel.cancelScheduledReminder(id) }
                )

                AppScreen.AdvanceBrainSection -> AdvanceBrainScreen(
                    isAdmin = viewModel.hasAdminUnlimitedAccess(),
                    activePersonaLabel = when {
                        uiState.girlfriendMode.enabled -> "Girlfriend Mode"
                        viewModel.hasAdminUnlimitedAccess() -> "Master Admin Boss"
                        else -> "Friend"
                    },
                    onBack = { viewModel.navigateBack() }
                )

                AppScreen.AboutSection -> AboutSectionScreen(
                    onBack = { viewModel.navigateBack() },
                    appName = uiState.effectiveAppName(),
                    developerName = uiState.effectiveDeveloperName()
                )

                AppScreen.VoiceOverlaySection -> VoiceOverlaySettingsScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onOpenUpgrade = { viewModel.navigateTo(AppScreen.BuyPlanSection) }
                )

                AppScreen.ScreenEdgeSection -> ScreenEdgeSettingsScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onOpenUpgrade = { viewModel.navigateTo(AppScreen.BuyPlanSection) }
                )

                AppScreen.ScreenVisionGlowStudioSection -> ScreenVisionGlowStudioScreen(
                    onBack = { viewModel.navigateBack() },
                    onShowMessage = { viewModel.showSnackbar(it) }
                )

                AppScreen.VenomLabSection -> com.venomai.free.keyboard.settings.VenomLabScreen(
                    isPaidPlan = viewModel.hasAdminUnlimitedAccess() ||
                        com.venomai.free.telegram.TelegramAutomationEngine.isPaidUnlocked(uiState.currentEntitlements()),
                    isAdmin = viewModel.hasAdminUnlimitedAccess(),
                    onOpenKeyboardStudio = { viewModel.navigateTo(AppScreen.VenomKeyboardStudioSection) },
                    onOpenSkillsStudio = { viewModel.navigateTo(AppScreen.MySkillsSection) },
                    onOpenAdminGitHubOps = { viewModel.navigateTo(AppScreen.AdminGitHubOpsSection) },
                    onOpenNotesStudio = { viewModel.navigateTo(AppScreen.VenomNotesSection) },
                    onOpenDiagnosticsLab = { viewModel.navigateTo(AppScreen.DiagnosticsLabSection) },
                    onOpenVoiceMacros = { viewModel.navigateTo(AppScreen.VoiceMacrosSection) },
                    onOpenJarvisHudStudio = { viewModel.navigateTo(AppScreen.JarvisHudStudioSection) },
                    onOpenAlarmStudio = { viewModel.navigateTo(AppScreen.VenomAlarmSection) },
                    onOpenGamesHub = { viewModel.navigateTo(AppScreen.VenomGamesHubSection) },
                    onBack = { viewModel.navigateBack() }
                )

                AppScreen.VenomAlarmSection -> com.venomai.free.alarm.VenomAlarmStudioScreen(
                    onShowMessage = { viewModel.showSnackbar(it) },
                    onBack = { viewModel.navigateBack() }
                )

                AppScreen.VenomGamesHubSection -> com.venomai.free.games.VenomGamesHubScreen(
                    userPlanName = when {
                        viewModel.hasAdminUnlimitedAccess() -> "ADMIN"
                        com.venomai.free.telegram.TelegramAutomationEngine.isPaidUnlocked(uiState.currentEntitlements()) -> "PRO"
                        else -> "FREE"
                    },
                    isAdmin = viewModel.hasAdminUnlimitedAccess(),
                    onOpenUpgrade = { viewModel.navigateTo(AppScreen.BuyPlanSection) },
                    onBack = { viewModel.navigateBack() },
                    onShowMessage = { viewModel.showSnackbar(it) },
                    isLiveConnected = viewModel.isLiveSessionActive(uiState.connectionState),
                    isLiveMicMuted = uiState.isMuted,
                    onStartLiveVoice = { viewModel.startLiveSession() },
                    onToggleLiveMic = { viewModel.toggleMute() },
                    onSendLivePrompt = { viewModel.sendLiveText(it) },
                    liveOutputPreview = uiState.liveOutputPreview,
                    isVenomSpeaking = uiState.outputAmplitude > 0.04f
                )

                AppScreen.JarvisHudStudioSection -> com.venomai.free.jarvishud.JarvisHudStudioScreen(
                    isPaidPlan = viewModel.hasAdminUnlimitedAccess() ||
                        com.venomai.free.telegram.TelegramAutomationEngine.isPaidUnlocked(uiState.currentEntitlements()),
                    onShowMessage = { viewModel.showSnackbar(it) },
                    onOpenUpgrade = { viewModel.navigateTo(AppScreen.BuyPlanSection) },
                    onBack = { viewModel.navigateBack() }
                )

                AppScreen.VoiceMacrosSection -> com.venomai.free.macros.VoiceMacrosScreen(
                    onExecuteStepTool = { toolName, args -> viewModel.executeMacroStepTool(toolName, args) },
                    onShowMessage = { viewModel.showSnackbar(it) },
                    onBack = { viewModel.navigateBack() }
                )

                AppScreen.DiagnosticsLabSection -> {
                    val vgDiagState by viewModel.voiceGuardianUiState.collectAsStateWithLifecycle()
                    com.venomai.free.diagnostics.DiagnosticsLabScreen(
                        uiState = uiState,
                        voiceGuardianState = vgDiagState,
                        onShowMessage = { viewModel.showSnackbar(it) },
                        onBack = { viewModel.navigateBack() }
                    )
                }

                AppScreen.VenomNotesSection -> com.venomai.free.notes.VenomNotesScreen(
                    isPaidPlan = viewModel.hasAdminUnlimitedAccess() ||
                        com.venomai.free.telegram.TelegramAutomationEngine.isPaidUnlocked(uiState.currentEntitlements()),
                    onShowMessage = { viewModel.showSnackbar(it) },
                    onBack = { viewModel.navigateBack() }
                )

                AppScreen.ShortcutsHubSection -> com.venomai.free.ui.screens.ShortcutsHubScreen(
                    onOpenSection = { key ->
                        when (key) {
                            "tab_chat" -> {
                                viewModel.selectTab(MainTab.CHAT)
                                viewModel.navigateTo(AppScreen.Main)
                            }
                            "tab_memories" -> {
                                viewModel.selectTab(MainTab.MEMORIES)
                                viewModel.navigateTo(AppScreen.Main)
                            }
                            "tab_modules" -> {
                                viewModel.selectTab(MainTab.MODULES)
                                viewModel.navigateTo(AppScreen.Main)
                            }
                            else -> {
                                val targetScreen: AppScreen = when (key) {
                                    "voice_studio" -> AppScreen.VoiceStudioSection
                                    "girlfriend_mode" -> AppScreen.GirlfriendModeSection
                                    "venom_lab" -> AppScreen.VenomLabSection
                                    "venom_alarm" -> AppScreen.VenomAlarmSection
                                    "venom_notes" -> AppScreen.VenomNotesSection
                                    "models" -> AppScreen.ModelsSection
                                    "mode_voices" -> AppScreen.ModeVoicesSection
                                    "interrupt_barge_in" -> AppScreen.InterruptBargeInSection
                                    "venom_mood" -> AppScreen.VenomMoodSection
                                    "thermal_cooling" -> AppScreen.ThermalCoolingSection
                                    "ultra_battery_saver" -> AppScreen.UltraBatterySaverSection
                                    "my_skills" -> AppScreen.MySkillsSection
                                    "venom_keyboard" -> AppScreen.VenomKeyboardStudioSection
                                    "advance_brain" -> AppScreen.AdvanceBrainSection
                                    "personal_info" -> AppScreen.PersonalInfoSection
                                    "custom_instructions" -> AppScreen.CustomInstructionsSection
                                    "venom_rules" -> AppScreen.VenomRulesSection
                                    "voice_macros" -> AppScreen.VoiceMacrosSection
                                    "screen_vision_control" -> AppScreen.ScreenVisionControlSection
                                    "screen_vision_glow" -> AppScreen.ScreenVisionGlowStudioSection
                                    "jarvis_hud" -> AppScreen.JarvisHudStudioSection
                                    "customization" -> AppScreen.CustomizationSection
                                    "ui_design_studio" -> AppScreen.UiDesignStudioSection
                                    "owner_voice_id" -> AppScreen.OwnerVoiceIdSection
                                    "owner_face_lock" -> AppScreen.OwnerFaceLockSection
                                    "app_lock_privacy" -> AppScreen.AppLockPrivacySection
                                    "caller_id_shield" -> AppScreen.CallerIdShieldSection
                                    "permissions" -> AppScreen.PermissionsSection
                                    "plans_license" -> AppScreen.PlansLicenseSection
                                    "favorite_contacts" -> AppScreen.FavoriteContactsSection
                                    "image_generate" -> AppScreen.ImageGenerateSection
                                    "chat_history" -> AppScreen.ChatHistorySection
                                    "backup_restore" -> AppScreen.BackupRestoreSection
                                    "settings_hub" -> AppScreen.SettingsHub
                                    else -> AppScreen.SettingsHub
                                }
                                viewModel.navigateTo(targetScreen)
                            }
                        }
                    },
                    onRunVoiceCommand = { label, command ->
                        viewModel.selectTab(MainTab.HOME)
                        viewModel.navigateTo(AppScreen.Main)
                        viewModel.sendLiveText(command)
                        viewModel.showSnackbar("Running shortcut: $label")
                    },
                    onShowMessage = { viewModel.showSnackbar(it) },
                    onBack = { viewModel.navigateBack() }
                )

                AppScreen.AdminGitHubOpsSection -> com.venomai.free.githubops.AdminGitHubOpsScreen(
                    isAdmin = viewModel.hasAdminUnlimitedAccess(),
                    onSpeakSummary = { summary -> viewModel.speakGitHubOpsSummary(summary) },
                    onShowMessage = { viewModel.showSnackbar(it) },
                    onBack = { viewModel.navigateBack() }
                )

                AppScreen.MySkillsSection -> MySkillsScreen(
                    isPaidPlan = viewModel.hasAdminUnlimitedAccess() ||
                        com.venomai.free.telegram.TelegramAutomationEngine.isPaidUnlocked(uiState.currentEntitlements()),
                    onBack = { viewModel.navigateBack() }
                )

                AppScreen.VenomKeyboardStudioSection -> com.venomai.free.keyboard.settings.VenomKeyboardStudioScreen(
                    isPaidPlan = viewModel.hasAdminUnlimitedAccess() ||
                        com.venomai.free.telegram.TelegramAutomationEngine.isPaidUnlocked(uiState.currentEntitlements()),
                    onUpgradeClick = { viewModel.navigateTo(AppScreen.BuyPlanSection) },
                    onBack = { viewModel.navigateBack() },
                    onShowMessage = { viewModel.showSnackbar(it) }
                )

                AppScreen.TelegramAutomationSection -> {
                    val telegramState by viewModel.telegramState.collectAsStateWithLifecycle()
                    com.venomai.free.telegram.ui.TelegramAutomationScreen(
                    state = telegramState,
                    isPaidUnlocked = com.venomai.free.telegram.TelegramAutomationEngine.isPaidUnlocked(uiState.currentEntitlements()),
                    onBack = { viewModel.navigateBack() },
                    onOpenUpgradePlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) },
                    onUpdateConfig = { fn -> viewModel.updateTelegramConfig(fn) },
                    onSaveAndVerifyBotToken = { viewModel.saveAndVerifyTelegramBotToken(it) },
                    onClearBotToken = { viewModel.clearTelegramBotToken() },
                    onDiscoverChatsAndUpdates = { viewModel.discoverTelegramChatsAndUpdates() },
                    onAddManualChat = { id, alias -> viewModel.addManualTelegramChat(id, alias) },
                    onDeleteSavedChat = { viewModel.deleteSavedTelegramChat(it) },
                    onSendTestMessage = { id, msg -> viewModel.sendTelegramTestMessage(id, msg) }
                )
                }

                AppScreen.YouTubeAutomationSection -> {
                    val youtubeState by viewModel.youtubeState.collectAsStateWithLifecycle()
                    com.venomai.free.youtube.ui.YouTubeAutomationScreen(
                    state = youtubeState,
                    isPaidUnlocked = com.venomai.free.youtube.YouTubeAutomationEngine.isPaidUnlocked(uiState.currentEntitlements()),
                    onBack = { viewModel.navigateBack() },
                    onOpenUpgradePlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) },
                    onSaveApiKey = { viewModel.saveYouTubeApiKey(it) },
                    onClearApiKey = { viewModel.clearYouTubeApiKey() },
                    onSaveOAuthToken = { viewModel.saveYouTubeOAuthToken(it) },
                    onClearOAuthToken = { viewModel.clearYouTubeOAuthToken() },
                    onToggleAutoMonitor = { en, mins -> viewModel.toggleYouTubeAutoMonitor(en, mins) },
                    onAddChannel = { handle, isOwn -> viewModel.addTrackedYouTubeChannel(handle, isOwn) },
                    onSetOwnChannel = { viewModel.setOwnYouTubeChannel(it) },
                    onRemoveChannel = { viewModel.removeTrackedYouTubeChannel(it) },
                    onSyncAllChannels = { viewModel.syncAllYouTubeChannels() },
                    onLoadVideoComments = { vid, title -> viewModel.loadYouTubeVideoComments(vid, title) },
                    onUpdateCommentDraft = { cid, draft, sel -> viewModel.updateYouTubeCommentDraft(cid, draft, sel) },
                    onPostSingleCommentReply = { cid, reply -> viewModel.postSingleYouTubeCommentReply(cid, reply) },
                    onPostBatchCommentReplies = { viewModel.postBatchYouTubeCommentReplies() },
                    onUpdateVideoMetadata = { vid, t, d, tags -> viewModel.updateYouTubeVideoMetadata(vid, t, d, tags) }
                )
                }

                AppScreen.VenomMoodSection -> {
                    val venomMoodState by viewModel.venomMoodState.collectAsStateWithLifecycle()
                    com.venomai.free.mood.ui.VenomMoodScreen(
                    moodState = venomMoodState,
                    isPaidUnlocked = com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(uiState.currentEntitlements()),
                    onBack = { viewModel.navigateBack() },
                    onSelectMood = { VenomHaptics.perform(rootView, HapticStyle.TICK); viewModel.selectMoodFromUi(it) },
                    onResetToNormal = { viewModel.resetMoodToNormal() },
                    onUpdateToggles = { fn -> viewModel.updateMoodSettings(fn) },
                    onSaveCustomMood = { existingId, name, emoji, stylePrompt, colorHex, voiceId ->
                        viewModel.saveCustomMoodFromUi(existingId, name, emoji, stylePrompt, colorHex, voiceId)
                    },
                    onDeleteCustomMood = { viewModel.deleteCustomMoodFromUi(it) },
                    onOpenUpgradePlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) }
                )
                }

                AppScreen.ScreenVisionControlSection -> ScreenVisionControlSectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) },
                    onToggleLiveScreenVision = { viewModel.toggleLiveScreenVision() },
                    onOpenGlowStudio = { viewModel.navigateTo(AppScreen.ScreenVisionGlowStudioSection) }
                )

                AppScreen.ModeVoicesSection -> {
                    val modeCfg by viewModel.venomModeConfig.collectAsStateWithLifecycle()
                    val isPaidAgenticAllowed = com.venomai.free.modes.VenomModePolicy.isAdvancedAgenticAllowed(
                        planTier = uiState.currentEntitlements().effectivePlan,
                        isAdmin = viewModel.hasAdminUnlimitedAccess()
                    )
                    com.venomai.free.modes.ModeVoicesScreen(
                        config = modeCfg,
                        isPaidAgenticAllowed = isPaidAgenticAllowed,
                        activeLiveModelId = uiState.activeLiveModelId?.takeIf { it.isNotBlank() } ?: uiState.settings.modelId,
                        onBack = { viewModel.navigateBack() },
                        onPreviewVoice = { voiceId -> viewModel.previewVoice(voiceId) },
                        onOpenBuyPlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) },
                        onApplyConfig = { viewModel.applyVenomModeConfig(it) }
                    )
                }

                AppScreen.VenomRulesSection -> {
                    val rules by viewModel.venomRules.collectAsStateWithLifecycle()
                    val pendingRestart by viewModel.venomRulesPendingRestart.collectAsStateWithLifecycle()
                    com.venomai.free.rules.VenomRulesScreen(
                        rules = rules,
                        hasPendingSessionRestart = pendingRestart,
                        onBack = { viewModel.navigateBack() },
                        onAddRule = { viewModel.addVenomRule(it) },
                        onToggleRule = { id, en -> viewModel.toggleVenomRule(id, en) },
                        onDeleteRule = { viewModel.deleteVenomRule(it) },
                        onRestartSessionNow = { viewModel.restartVenomSessionForRules() }
                    )
                }

                AppScreen.MusicYouTubeSection -> {
                    val mediaCfg by viewModel.musicYouTubeConfig.collectAsStateWithLifecycle()
                    com.venomai.free.media.MusicYouTubeScreen(
                        config = mediaCfg,
                        onBack = { viewModel.navigateBack() },
                        onSaveConfig = { viewModel.saveMusicYouTubeConfig(it) }
                    )
                }

                AppScreen.CommsSocialStudioSection -> {
                    val smtpCfg by viewModel.smtpEmailConfig.collectAsStateWithLifecycle()
                    val alertCfg by viewModel.messageAlertConfig.collectAsStateWithLifecycle()
                    val socialCfg by viewModel.socialMediaConfig.collectAsStateWithLifecycle()
                    val scheduled by viewModel.scheduledPosts.collectAsStateWithLifecycle()
                    com.venomai.free.comms.CommsSocialStudioScreen(
                        smtpConfig = smtpCfg,
                        alertConfig = alertCfg,
                        socialConfig = socialCfg,
                        scheduledPosts = scheduled,
                        memoryTexts = uiState.memories.map { it.text },
                        onBack = { viewModel.navigateBack() },
                        onSaveSmtp = { viewModel.saveSmtpEmailConfig(it) },
                        onDeleteSmtp = { viewModel.deleteSmtpEmailConfig() },
                        onSaveAlerts = { viewModel.saveMessageAlertConfig(it) },
                        onSaveSocial = { viewModel.saveSocialMediaConfig(it) },
                        onSchedulePost = { viewModel.scheduleSocialPost(it) },
                        onDeleteScheduledPost = { viewModel.deleteScheduledSocialPost(it) },
                        onTestSpeakAlert = { viewModel.testSpeakMessageAlertWithGeminiLive() }
                    )
                }

                AppScreen.SecretSettingsSection -> {
                    val secretCfg by viewModel.secretGfConfig.collectAsStateWithLifecycle()
                    val isProOrMax = viewModel.hasAdminUnlimitedAccess() ||
                        uiState.currentEntitlements().effectivePlan == com.venomai.free.data.model.PlanTier.PRO ||
                        uiState.currentEntitlements().effectivePlan == com.venomai.free.data.model.PlanTier.MAX
                    com.venomai.free.secret.SecretSettingsScreen(
                        config = secretCfg,
                        isProOrMaxPlan = isProOrMax,
                        onBack = { viewModel.navigateBack() },
                        onSaveConfig = { viewModel.saveSecretGirlfriendConfig(it) },
                        onOpenBuyPlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) }
                    )
                }

                AppScreen.AppLockPrivacySection -> {
                    val lockCfg by viewModel.appLockConfig.collectAsStateWithLifecycle()
                    val vgState by viewModel.voiceGuardianUiState.collectAsStateWithLifecycle()
                    com.venomai.free.applock.AppLockPrivacyScreen(
                        config = lockCfg,
                        hasVoiceGuardianEnrolled = vgState.hasEnrolledVoice,
                        onBack = { viewModel.navigateBack() },
                        onSetRealPin = { viewModel.setAppLockRealPin(it) },
                        onSetDecoyPin = { viewModel.setAppLockDecoyPin(it) },
                        onClearDecoyPin = { viewModel.clearAppLockDecoyPin() },
                        onSaveConfig = { viewModel.saveAppLockConfig(it) },
                        onTestLockNow = { viewModel.lockAppNow() }
                    )
                }

                AppScreen.ChatHistorySection -> {
                    val savedSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
                    val activeId by viewModel.activeChatSessionId.collectAsStateWithLifecycle()
                    com.venomai.free.ui.screens.ChatHistoryScreen(
                        sessions = savedSessions,
                        activeSessionId = activeId,
                        onBack = { viewModel.navigateBack() },
                        onStartNewSession = { viewModel.startNewChatSession() },
                        onResumeSession = { viewModel.openChatSession(it) },
                        onRenameSession = { id, title -> viewModel.renameChatSession(id, title) },
                        onDeleteSession = { viewModel.deleteChatSession(it) }
                    )
                }

                AppScreen.EventTriggersSection -> {
                    val trigCfg by viewModel.eventTriggersConfig.collectAsStateWithLifecycle()
                    val trigRules by viewModel.eventTriggerRules.collectAsStateWithLifecycle()
                    val trigLogs by viewModel.eventTriggerLogs.collectAsStateWithLifecycle()
                    com.venomai.free.triggers.EventTriggersScreen(
                        config = trigCfg,
                        rules = trigRules,
                        logs = trigLogs,
                        onBack = { viewModel.navigateBack() },
                        onSaveConfig = { viewModel.saveEventTriggersConfig(it) },
                        onAddRule = { viewModel.addEventTriggerRule(it) },
                        onToggleRule = { id, en -> viewModel.toggleEventTriggerRule(id, en) },
                        onDeleteRule = { viewModel.deleteEventTriggerRule(it) },
                        onTestFireRule = { viewModel.testFireEventTriggerRule(it) }
                    )
                }

                AppScreen.BackupRestoreSection -> {
                    val backupRestorePhase by viewModel.backupRestorePhase.collectAsStateWithLifecycle()
                    BackupRestoreScreen(
                    memoriesCount = uiState.memories.size,
                    conversationsCount = uiState.transcripts.size,
                    favoriteContactsCount = uiState.favoriteContacts.size,
                    phase = backupRestorePhase,
                    onBuildBackupJson = { viewModel.buildCurrentBackupJson() },
                    onExportStatusMessage = { viewModel.notifyBackupExportMessage(it) },
                    onInspectBackupJson = { name, size, raw -> viewModel.inspectBackupJson(name, size, raw) },
                    onReportInvalidFile = { title, msg -> viewModel.reportBackupError(title, msg) },
                    onToggleCategory = { m, c, f -> viewModel.toggleBackupRestoreCategories(m, c, f) },
                    onStartRestoreNow = { viewModel.executeBackupRestoreNow() },
                    onResetPhase = { viewModel.resetBackupRestorePhase() },
                    onBack = {
                        viewModel.resetBackupRestorePhase()
                        viewModel.navigateBack()
                    }
                )
                }

                AppScreen.IdentityLanguageStudioSection -> IdentityLanguageStudioScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onApply = { userGender, venomGenderId, autoMatchVoice, languageId, understandAll ->
                        viewModel.applyIdentityAndLanguageSettings(
                            userGender = userGender,
                            venomGenderId = venomGenderId,
                            autoMatchVoice = autoMatchVoice,
                            languageId = languageId,
                            understandAllLanguages = understandAll
                        )
                    },
                    onApplyMultiLanguage = { userGender, venomGenderId, autoMatchVoice, languageId, allowedIds, understandAll ->
                        viewModel.applyIdentityAndLanguageSettings(
                            userGender = userGender,
                            venomGenderId = venomGenderId,
                            autoMatchVoice = autoMatchVoice,
                            languageId = languageId,
                            understandAllLanguages = understandAll,
                            allowedLanguageIds = allowedIds
                        )
                    }
                )

                AppScreen.TranscriptChatModelSection -> {
                    val transcriptChatModelConfig by viewModel.transcriptChatModelConfig.collectAsStateWithLifecycle()
                    val transcriptFetchedModels by viewModel.transcriptFetchedModels.collectAsStateWithLifecycle()
                    val isTranscriptFetchingModels by viewModel.isTranscriptFetchingModels.collectAsStateWithLifecycle()
                    val isTranscriptTestingConnection by viewModel.isTranscriptTestingConnection.collectAsStateWithLifecycle()
                    val transcriptModelStatusMessage by viewModel.transcriptModelStatusMessage.collectAsStateWithLifecycle()
                    TranscriptChatModelSettingsScreen(
                        config = transcriptChatModelConfig,
                        fetchedModels = transcriptFetchedModels,
                        isFetchingModels = isTranscriptFetchingModels,
                        isTestingConnection = isTranscriptTestingConnection,
                        statusMessage = transcriptModelStatusMessage,
                        onBack = { viewModel.navigateBack() },
                        onUpdateConfig = { viewModel.updateTranscriptChatModelConfig(it) },
                        onFetchLiveModels = { viewModel.fetchTranscriptLiveModels() },
                        onTestConnection = { viewModel.testTranscriptChatConnection() }
                    )
                }

                AppScreen.ImageGenerateSection -> {
                    val imageGenerateConfig by viewModel.imageGenerateConfig.collectAsStateWithLifecycle()
                    val imageGenerateStatus by viewModel.imageGenerateStatus.collectAsStateWithLifecycle()
                    ImageGenerateSettingsScreen(
                        config = imageGenerateConfig,
                        status = imageGenerateStatus,
                        onBack = { viewModel.navigateBack() },
                        onUpdateConfig = { viewModel.updateImageGenerateConfig(it) },
                        onOpenTaskSettings = { viewModel.navigateTo(AppScreen.TaskAgentSettingsHub) },
                        onOpenPermissions = { viewModel.navigateTo(AppScreen.PermissionsSection) }
                    )
                }

                AppScreen.WhatsAppAutomationSection -> WhatsAppAutomationScreen(
                    planTierName = if (viewModel.hasAdminUnlimitedAccess()) "ADMIN" else uiState.currentEntitlements().effectivePlan.name,
                    remoteConfig = uiState.rtdbState.snapshot.whatsappAutomation,
                    onBack = { viewModel.navigateBack() },
                    onFeedback = { viewModel.showSnackbar(it) }
                )

                AppScreen.TaskAgentSettingsHub -> {
                    val taskAgentState by viewModel.taskAgentState.collectAsStateWithLifecycle()
                    TaskAgentSettingsScreen(
                    taskState = taskAgentState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateConfig = { viewModel.updateTaskConfig(it) },
                    onSaveApiKey = { slot, key -> viewModel.saveTaskApiKey(slot, key) },
                    onFetchModels = { viewModel.fetchTaskModels() },
                    onFetchImageModels = { viewModel.fetchTaskImageModels() },
                    onFetchVideoModels = { viewModel.fetchTaskVideoModels() },
                    onTestConnection = { viewModel.testTaskConnection() },
                    onClearHistory = { viewModel.clearTaskHistory() },
                    onRefreshTrash = { viewModel.refreshTaskTrash() },
                    onRestoreTrash = { viewModel.restoreTaskTrash(it) },
                    onEmptyTrash = { viewModel.emptyTaskTrash() },
                    onRunMacro = {
                        viewModel.selectTab(MainTab.CHAT)
                        viewModel.runTaskMacro(it)
                    },
                    onFeedback = { viewModel.showSnackbar(it) }
                )
                }

                AppScreen.CustomizationSection -> CustomizationScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) },
                    onOpenPlansLicense = { viewModel.navigateTo(AppScreen.PlansLicenseSection) }
                )

                AppScreen.UiDesignStudioSection -> UiDesignCustomizationScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) },
                    onOpenPlansLicense = { viewModel.navigateTo(AppScreen.PlansLicenseSection) }
                )

                AppScreen.VoiceStudioSection -> VoiceStudioScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onApplyVoice = { voiceId, testLive -> viewModel.applyVoice(voiceId, testLive) },
                    onPreviewVoice = { voiceId -> viewModel.previewVoice(voiceId) }
                )

                AppScreen.PersonalInfoSection -> {
                    val savedChatSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
                    PersonalInfoScreen(
                        uiState = uiState,
                        authUser = authState.user,
                        chatSessionsCount = savedChatSessions.size,
                        onBack = { viewModel.navigateBack() },
                        onSaveProfile = { viewModel.saveUserProfile(it) },
                        onClearAllProfile = { viewModel.clearUserProfile() },
                        onSignOut = { viewModel.signOutGoogleAccount(context) },
                        onOpenPlans = { viewModel.navigateTo(AppScreen.PlansLicenseSection) },
                        onOpenAdminCenter = { viewModel.navigateTo(AppScreen.AdminCommandCenterSection) }
                    )
                }

                AppScreen.CustomInstructionsSection -> GlobalInstructionsScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onSaveInstructions = { viewModel.saveCustomInstructions(it) },
                    onClearInstructions = { viewModel.clearCustomInstructions() }
                )

                AppScreen.GirlfriendModeSection -> GirlfriendModeScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onSaveConfig = { viewModel.saveGirlfriendMode(it) },
                    onResetConfig = { viewModel.resetGirlfriendMode() },
                    onPreviewFemaleVoice = { voiceId -> viewModel.previewVoice(voiceId, girlfriendPreview = true) },
                    onStartLiveWithGirlfriend = { viewModel.startLiveWithGirlfriendMode() }
                )

                AppScreen.InterruptBargeInSection -> InterruptBargeInScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onToggleBargeIn = { viewModel.toggleBargeInEnabled(it) },
                    onToggleAntiSelfInterrupt = { viewModel.toggleAntiSelfInterruptGuard(it) },
                    onSelectSensitivity = { viewModel.selectBargeInSensitivity(it) },
                    onSelectCooldownMs = { viewModel.setBargeInCooldownMs(it) },
                    onSelectGateMode = { viewModel.setBargeInGateMode(it) },
                    onManualInterruptNow = { viewModel.manualInterruptCurrentSpeech() },
                    onRefreshTelemetry = { viewModel.refreshInterruptTelemetry() },
                    onResetTelemetry = { viewModel.resetInterruptTelemetry() }
                )

                AppScreen.OwnerFaceLockSection -> OwnerFaceLockScreen(
                    ownerDisplayName = uiState.userProfile.name.ifBlank { uiState.effectiveDeveloperName() },
                    onBack = { viewModel.navigateBack() },
                    onFeedback = { viewModel.showSnackbar(it) }
                )

                AppScreen.CallerIdShieldSection -> CallerIdShieldScreen(
                    isGirlfriendModeActive = uiState.girlfriendMode.enabled,
                    onBack = { viewModel.navigateBack() },
                    onFeedback = { viewModel.showSnackbar(it) }
                )

                AppScreen.WhatsAppVoiceNoteSection -> com.venomai.free.wavoice.WhatsAppVoiceNoteScreen(
                    isPaidOrAdmin = uiState.licenseState.isAdminLicense() ||
                        uiState.currentEntitlements().isAdminUnlimited ||
                        uiState.licenseState.planTier.name != "FREE",
                    onBack = { viewModel.navigateBack() },
                    onFeedback = { viewModel.showSnackbar(it) }
                )

                AppScreen.FavoriteContactsSection -> FavoriteContactsScreen(
                    contacts = uiState.favoriteContacts,
                    settings = uiState.favoriteContactsSettings,
                    onBack = { viewModel.navigateBack() },
                    onOpenSettings = { viewModel.navigateTo(AppScreen.FavoriteContactsSettingsSection) },
                    onAddContact = { viewModel.addFavoriteContact(it) },
                    onUpdateContact = { viewModel.updateFavoriteContact(it) },
                    onDeleteContact = { viewModel.deleteFavoriteContact(it) },
                    onCallContact = { viewModel.callFavoriteContact(it) },
                    onOpenWhatsApp = { c, msg -> viewModel.openFavoriteContactWhatsApp(c, msg) }
                )

                AppScreen.FavoriteContactsSettingsSection -> FavoriteContactsSettingsScreen(
                    settings = uiState.favoriteContactsSettings,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { viewModel.updateFavoriteContactsSettings(it) }
                )

                AppScreen.OwnerVoiceIdSection -> {
                    val voiceGuardianState by viewModel.voiceGuardianUiState.collectAsStateWithLifecycle()
                    OwnerVoiceIdScreen(
                        entitlements = uiState.currentEntitlements(),
                        config = uiState.ownerVoiceConfig,
                        enrolledOwners = uiState.enrolledOwners,
                        telemetry = uiState.voiceGateTelemetry,
                        recorder = viewModel.ownerVoiceRecorder,
                        onBack = { viewModel.navigateBack() },
                        onPauseLiveMic = { viewModel.pauseLiveMicForVoiceEnrollment() },
                        onUpdateConfig = { viewModel.updateOwnerVoiceConfig(it) },
                        onSaveOwner = { viewModel.saveEnrolledOwner(it) },
                        onDeleteOwner = { viewModel.deleteEnrolledOwner(it) },
                        onResetAdapt = { viewModel.resetOwnerAdaptation(it) },
                        onPause15Min = { viewModel.pauseOwnerVoiceLock15Min() },
                        onResumeLock = { viewModel.resumeOwnerVoiceLock() },
                        onOpenBuyPlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) },
                        onOpenPlansLicense = { viewModel.navigateTo(AppScreen.PlansLicenseSection) },
                        voiceGuardianState = voiceGuardianState,
                        onDownloadVoiceGuardianModels = { viewModel.downloadVoiceGuardianModels() },
                        onVerifyVoiceGuardianModels = { viewModel.verifyVoiceGuardianModels() },
                        onToggleVoiceGuardian = { viewModel.setVoiceGuardianEnabled(it) },
                        onChangeVoiceGuardianStrictness = { viewModel.setVoiceGuardianStrictness(it) },
                        onProcessVoiceGuardianSample = { pcm, expectedNeural ->
                            viewModel.processVoiceGuardianEnrollmentSample(pcm, expectedNeural)
                        },
                        onTestVoiceGuardianSample = { pcm -> viewModel.testVoiceGuardianSample(pcm) },
                        onSaveVoiceGuardianEnrollment = { samples, neural ->
                            viewModel.saveVoiceGuardianEnrollment(samples, neural)
                        },
                        onDeleteVoiceGuardianProfile = { viewModel.deleteVoiceGuardianProfile() },
                        geminiApiKey = uiState.settings.apiKey
                    )
                }

                AppScreen.PlansLicenseSection -> PlansLicenseScreen(
                    uiState = uiState,
                    authUser = authState.user,
                    onSignOut = { viewModel.signOutGoogleAccount(context) },
                    onBack = { viewModel.navigateBack() },
                    onRefreshPlans = { viewModel.refreshRemoteConfig(force = true) },
                    onActivateLicense = { viewModel.activateLicenseKey(it) },
                    onReverifyLicense = { viewModel.refreshCurrentLicense() },
                    onClearLicense = { viewModel.clearActiveLicense() },
                    onOpenBuyPlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) },
                    onOpenAdminCenter = { viewModel.navigateTo(AppScreen.AdminCommandCenterSection) }
                )

                AppScreen.AdminCommandCenterSection -> {
                    if (com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(authState.user)) {
                        val savedChatSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
                        val labConfig by viewModel.adminLabConfig.collectAsStateWithLifecycle()
                        val previewMode by viewModel.adminPlanPreviewMode.collectAsStateWithLifecycle()
                        val tokenBudget by viewModel.promptTokenBudget.collectAsStateWithLifecycle()
                        val roadmapItems by viewModel.adminRoadmapItems.collectAsStateWithLifecycle()
                        AdminCommandCenterScreen(
                            uiState = uiState,
                            authUser = authState.user,
                            chatSessionsCount = savedChatSessions.size,
                            labConfig = labConfig,
                            previewMode = previewMode,
                            tokenBudget = tokenBudget,
                            roadmapItems = roadmapItems,
                            onBack = { viewModel.navigateBack() },
                            onSelectPlanPreview = { viewModel.selectAdminPlanPreview(it) },
                            onSaveLabConfig = { viewModel.saveAdminLabConfig(it) },
                            onForceRefreshRtdb = { viewModel.forceAdminRefreshRtdbAndRole() },
                            onClearErrorLogs = { viewModel.clearLogs() },
                            onAddRoadmapItem = { title, note -> viewModel.addAdminRoadmapItem(title, note) },
                            onToggleRoadmapItem = { viewModel.toggleAdminRoadmapItem(it) },
                            onDeleteRoadmapItem = { viewModel.deleteAdminRoadmapItem(it) },
                            onFeedback = { viewModel.showSnackbar(it) }
                        )
                    } else {
                        LaunchedEffect(Unit) { viewModel.navigateBack() }
                    }
                }

                AppScreen.BuyPlanSection -> BuyPlanScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onRefreshSupport = { viewModel.refreshRemoteConfig(force = true) },
                    onGoToActivateKey = { viewModel.navigateTo(AppScreen.PlansLicenseSection) },
                    onFeedback = { viewModel.showSnackbar(it) }
                )

                AppScreen.UltraBatterySaverSection -> UltraBatterySaverScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateConfig = { viewModel.updateUltraBatterySaverConfig(it) },
                    onFeedback = { viewModel.showSnackbar(it) }
                )

                AppScreen.Main -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Crossfade(targetState = uiState.activeTab, animationSpec = tween(NavigationTransitionPolicy.TAB_TRANSITION_MS, easing = FastOutSlowInEasing), label = "tabTransition") { tab ->
                            when (tab) {
                                MainTab.HOME -> {
                                    val venomMoodState by viewModel.venomMoodState.collectAsStateWithLifecycle()
                                    HomeScreen(
                                    uiState = uiState,
                                    onOpenMenu = { viewModel.selectTab(MainTab.MODULES) },
                                    onOpenSettings = { viewModel.navigateTo(AppScreen.SettingsHub) },
                                    onOpenShortcuts = { viewModel.navigateTo(AppScreen.ShortcutsHubSection) },
                                    onOpenAlarmStudio = { viewModel.navigateTo(AppScreen.VenomAlarmSection) },
                                    onOpenOwnerVoiceId = { viewModel.navigateTo(AppScreen.OwnerVoiceIdSection) },
                                    onOrbTap = { VenomHaptics.perform(rootView, if (uiState.connectionState == LiveConnectionState.IDLE) HapticStyle.CONFIRM else HapticStyle.CLICK); requestMicAndToggle() },
                                    onToggleMute = { VenomHaptics.perform(rootView, HapticStyle.TOGGLE); viewModel.toggleMute() },
                                    onToggleScreenVision = { VenomHaptics.perform(rootView, HapticStyle.TOGGLE); viewModel.toggleLiveScreenVision() },
                                    onMinimizeApp = { (context as? Activity)?.moveTaskToBack(true) },
                                    onDismissError = { viewModel.dismissErrorBanner() },
                                    onDismissAnnouncement = { viewModel.dismissAnnouncement(it) },
                                    onDismissAllAnnouncements = { viewModel.dismissAllAnnouncements(it) },
                                    onAnnouncementViewed = { viewModel.markAnnouncementViewed(it) },
                                    onToggleCamera = { VenomHaptics.perform(rootView, HapticStyle.TOGGLE); requestCameraAndToggle() },
                                    onFlipCameraLens = { viewModel.flipLiveCameraLens() },
                                    onCameraFrameCaptured = { viewModel.onCameraFrameCaptured(it) },
                                    isVerifiedMasterAdmin = com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(authState.user),
                                    onOpenAdminCenter = { viewModel.navigateTo(AppScreen.AdminCommandCenterSection) },
                                    moodState = venomMoodState,
                                    isMoodPaidUnlocked = com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(uiState.currentEntitlements()),
                                    onSelectMood = { viewModel.selectMoodFromUi(it) },
                                    onResetMood = { VenomHaptics.perform(rootView, HapticStyle.CLICK); viewModel.resetMoodToNormal() },
                                    onOpenMoodStudio = { viewModel.navigateTo(AppScreen.VenomMoodSection) },
                                    onOpenUpgradePlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) },
                                    suppressAnnouncementPopup = isGovernanceNoticeVisible
                                )
                                }

                                MainTab.CHAT -> {
                                    val vgChatState by viewModel.voiceGuardianUiState.collectAsStateWithLifecycle()
                                    val taskAgentState by viewModel.taskAgentState.collectAsStateWithLifecycle()
                                    val chatLockedByOwner = com.venomai.free.data.live.VoiceGateStateMachine.isTypedChatLocked(
                                        voiceGuardianEnabled = vgChatState.isEnabled,
                                        voiceGuardianHasVoice = vgChatState.hasEnrolledVoice,
                                        ownerLockEnabled = uiState.ownerVoiceConfig.ownerLockEnabled,
                                        enrolledOwnersCount = uiState.enrolledOwners.size,
                                        temporaryPauseUntilMs = uiState.ownerVoiceConfig.temporaryPauseUntilMs
                                    )
                                    ChatScreen(
                                    uiState = uiState,
                                    onOpenMenu = { viewModel.selectTab(MainTab.MODULES) },
                                    onOpenSettings = { viewModel.navigateTo(AppScreen.SettingsHub) },
                                    onOpenVisionSettings = { viewModel.navigateTo(AppScreen.ChatVisionSection) },
                                    onSendText = { VenomHaptics.perform(rootView, HapticStyle.CLICK); viewModel.sendLiveText(it) },
                                    onSendTextWithAttachments = { txt, atts -> VenomHaptics.perform(rootView, HapticStyle.CLICK); viewModel.sendLiveText(txt, atts) },
                                    isTypedChatLockedByOwnerVoice = chatLockedByOwner,
                                    onRequestClearChat = { VenomHaptics.perform(rootView, HapticStyle.REJECT); viewModel.requestClearChat() },
                                    onStartNewSession = { viewModel.startNewChatSession() },
                                    onOpenChatHistory = { viewModel.navigateTo(AppScreen.ChatHistorySection) },
                                    onStartMic = { requestMicAndToggle() },
                                    onDismissError = { viewModel.dismissErrorBanner() },
                                    onCopiedFeedback = { VenomHaptics.perform(rootView, HapticStyle.TICK); viewModel.showSnackbar("Transcript copied to clipboard.") },
                                    taskState = taskAgentState,
                                    onOpenTaskSettings = { viewModel.navigateTo(AppScreen.TaskAgentSettingsHub) },
                                    onSubmitTask = { txt, atts -> VenomHaptics.perform(rootView, HapticStyle.CLICK); viewModel.submitTaskPrompt(txt, atts) },
                                    onSelectTaskInputMode = { viewModel.setTaskInputMode(it) },
                                    onConfirmPendingTask = { VenomHaptics.perform(rootView, HapticStyle.CONFIRM); viewModel.confirmPendingTaskAction() },
                                    onCancelPendingTask = { VenomHaptics.perform(rootView, HapticStyle.REJECT); viewModel.cancelPendingTaskAction() },
                                    onRunTaskMacro = { viewModel.runTaskMacro(it) },
                                    onModifyTaskFileWithAi = { art, ins -> viewModel.modifyTaskFileWithAi(art, ins) },
                                    onRegenerateTaskMedia = { art, pr -> viewModel.regenerateTaskMedia(art, pr) },
                                    onClearTaskChat = { VenomHaptics.perform(rootView, HapticStyle.REJECT); viewModel.clearTaskHistory() },
                                    onTaskFeedback = { viewModel.showSnackbar(it) },
                                    isVerifiedMasterAdmin = com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(authState.user),
                                    onOpenAdminCenter = { viewModel.navigateTo(AppScreen.AdminCommandCenterSection) }
                                )
                                }

                                MainTab.MEMORIES -> MemoriesSectionScreen(
                                    uiState = uiState,
                                    onBack = null,
                                    onAddMemory = { txt, cat -> viewModel.addManualMemory(txt, cat) },
                                    onDeleteMemory = { viewModel.deleteMemory(it) },
                                    onEditMemory = { id, txt, cat -> viewModel.editMemory(id, txt, cat) },
                                    onToggleMemoryPaused = { viewModel.toggleMemoryPaused(it) },
                                    onToggleAutoMemory = { viewModel.toggleAutoMemoryEnabled(it) },
                                    onToggleCrossSessionRecall = { viewModel.toggleCrossSessionRecallEnabled(it) },
                                    accountUid = authState.user?.uid,
                                    isAdminUnlimited = viewModel.hasAdminUnlimitedAccess(),
                                    extraBottomPadding = 112.dp
                                )

                                MainTab.MODULES -> {
                                    val venomMoodState by viewModel.venomMoodState.collectAsStateWithLifecycle()
                                    val telegramState by viewModel.telegramState.collectAsStateWithLifecycle()
                                    MenuHubScreen(
                                        uiState = uiState,
                                        onBack = null,
                                        onNavigateSection = { viewModel.navigateTo(it) },
                                        onOpenChat = { viewModel.selectTab(MainTab.CHAT) },
                                        isVerifiedMasterAdmin = com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(authState.user),
                                        activeMoodBadge = com.venomai.free.mood.VenomMoodEngine.resolveActiveMood(venomMoodState, com.venomai.free.mood.VenomMoodEngine.isPaidUnlocked(uiState.currentEntitlements())).let { "${it.emoji} ${it.name}" },
                                        telegramBadge = if (telegramState.config.enabled && telegramState.hasBotToken) "ACTIVE" else "PRO",
                                        extraBottomPadding = 112.dp
                                    )
                                }
                            }
                        }

                        VenomBottomBar(
                            activeTab = uiState.activeTab,
                            connectionState = uiState.connectionState,
                            onSelectTab = { VenomHaptics.perform(rootView, HapticStyle.TICK); viewModel.selectTab(it) },
                            onMicClick = { VenomHaptics.perform(rootView, if (uiState.connectionState == LiveConnectionState.IDLE) HapticStyle.CONFIRM else HapticStyle.CLICK); requestMicAndToggle() },
                            isLiveCameraEnabled = uiState.isLiveCameraEnabled,
                            onCameraClick = { VenomHaptics.perform(rootView, HapticStyle.TOGGLE); requestCameraAndToggle() },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )

                        if (uiState.isLiveCameraEnabled) {
                            com.venomai.free.ui.components.FullScreenLiveCameraOverlay(
                                useFrontCamera = uiState.useFrontCamera,
                                connectionState = uiState.connectionState,
                                isMuted = uiState.isMuted,
                                liveCaption = uiState.liveOutputPreview.ifBlank { uiState.liveInputPreview },
                                onToggleLens = { viewModel.flipLiveCameraLens() },
                                onClose = { viewModel.closeLiveCamera() },
                                onMicToggle = {
                                    if (uiState.connectionState == LiveConnectionState.IDLE || uiState.connectionState == LiveConnectionState.ERROR) {
                                        requestMicAndToggle()
                                    } else {
                                        viewModel.toggleMute()
                                    }
                                },
                                onCaptureAndAsk = { viewModel.captureCameraFrameAndAsk() },
                                onFrameCaptured = { viewModel.onCameraFrameCaptured(it) },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp, start = 16.dp, end = 16.dp)
            )
        }
    }

    ClayPastelBackground { rootContent() }

    if (showExitConfirmDialog) {
        val isLiveActive = uiState.connectionState == LiveConnectionState.CONNECTING ||
            uiState.connectionState == LiveConnectionState.RECONNECTING ||
            uiState.connectionState == LiveConnectionState.LISTENING ||
            uiState.connectionState == LiveConnectionState.INTERRUPTED ||
            uiState.connectionState == LiveConnectionState.THINKING ||
            uiState.connectionState == LiveConnectionState.SPEAKING

        GlassConfirmationDialog(
            iconRes = R.drawable.ic_warning,
            title = "Exit Venom Ai?",
            message = if (isLiveActive) {
                "A live voice session is currently active. Exiting will disconnect the microphone and close Venom Ai."
            } else {
                "Are you sure you want to exit Venom Ai?"
            },
            confirmText = "Exit App",
            dismissText = "Stay",
            accentColor = VenomColors.CrimsonAccent,
            onConfirm = {
                showExitConfirmDialog = false
                viewModel.stopLiveSession()
                (context as? Activity)?.finishAffinity()
            },
            onDismiss = { showExitConfirmDialog = false }
        )
    }

    if (uiState.showApiKeyMissingDialog) {
        GlassConfirmationDialog(
            iconRes = R.drawable.ic_key,
            title = "Gemini API Key Needed",
            message = "Open the API Key Vault to paste your personal key or generate a free one in Google AI Studio.",
            confirmText = "Open API Key Vault",
            accentColor = VenomColors.CyanAccent,
            onConfirm = {
                viewModel.dismissApiKeyDialog()
                viewModel.navigateTo(AppScreen.ApiKeySection)
            },
            onDismiss = { viewModel.dismissApiKeyDialog() }
        )
    }

    if (uiState.showClearChatDialog) {
        GlassConfirmationDialog(
            iconRes = R.drawable.ic_trash,
            title = "Clear Chat?",
            message = "This permanently removes all saved conversation bubbles and tool chips from this device.",
            confirmText = "Clear All",
            accentColor = VenomColors.CrimsonAccent,
            onConfirm = { viewModel.confirmClearChat() },
            onDismiss = { viewModel.dismissClearChatDialog() }
        )
    }

    if (uiState.showResetSettingsDialog) {
        GlassConfirmationDialog(
            iconRes = R.drawable.ic_warning,
            title = "Reset Venom Ai?",
            message = "This erases your saved Gemini API key, memories, preferences, and local transcripts.",
            confirmText = "Reset Data",
            accentColor = VenomColors.CrimsonAccent,
            onConfirm = { viewModel.confirmResetSettings() },
            onDismiss = { viewModel.dismissResetSettingsDialog() }
        )
    }

    if (uiState.readingModeEnabled) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(100f)
                .background(androidx.compose.ui.graphics.Color(0x2EFF8F00))
        )
    }

}
