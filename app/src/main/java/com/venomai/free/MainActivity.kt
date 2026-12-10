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
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.venomai.free.buildstudio.ui.BuildStudioAiProvidersScreen
import com.venomai.free.buildstudio.ui.BuildStudioAndroidBuilderScreen
import com.venomai.free.buildstudio.ui.BuildStudioBackupScreen
import com.venomai.free.buildstudio.ui.BuildStudioDeployScreen
import com.venomai.free.buildstudio.ui.BuildStudioProjectsScreen
import com.venomai.free.buildstudio.ui.BuildStudioScreen
import com.venomai.free.buildstudio.ui.BuildStudioWebsiteBuilderScreen
import com.venomai.free.data.model.AppScreen
import com.venomai.free.data.model.BuildStudioThemeMode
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
import com.venomai.free.ui.screens.FavoriteContactsSettingsScreen
import com.venomai.free.ui.screens.GirlfriendModeScreen
import com.venomai.free.ui.screens.GlobalInstructionsScreen
import com.venomai.free.ui.screens.InterruptBargeInScreen
import com.venomai.free.ui.screens.PersonalInfoScreen
import com.venomai.free.ui.screens.BuyPlanScreen
import com.venomai.free.ui.screens.OwnerVoiceIdScreen
import com.venomai.free.ui.screens.PlansLicenseScreen
import com.venomai.free.ui.screens.PersonaSectionScreen
import com.venomai.free.ui.screens.ChatVisionSettingsScreen
import com.venomai.free.ui.screens.SettingsScreen
import com.venomai.free.ui.screens.SplashScreen
import com.venomai.free.ui.screens.TelemetrySectionScreen
import com.venomai.free.ui.screens.UltraBatterySaverScreen
import com.venomai.free.ui.screens.AboutSectionScreen
import com.venomai.free.ui.screens.UpdatesSectionScreen
import com.venomai.free.ui.screens.VoiceAudioSectionScreen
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
            viewModel.closeLiveCamera(silent = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        viewModel.handleBuildStudioNotificationIntent(intent)
        if (intent?.getBooleanExtra("venom_auto_start_live", false) == true) {
            intent.removeExtra("venom_auto_start_live")
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                viewModel.startLiveSession()
            }
        }
        handleWakeWordLaunchIntent(intent)

        setContent {
            val rootState by viewModel.uiState.collectAsStateWithLifecycle()
            VenomAiTheme(
                darkMode = rootState.appDarkMode,
                designTheme = UiDesignTheme.fromId(rootState.settings.uiDesignThemeId)
            ) {
                VenomRootApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleBuildStudioNotificationIntent(intent)
        handleWakeWordLaunchIntent(intent)
    }

    private fun handleWakeWordLaunchIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(com.venomai.free.data.wakeword.WakeWordForegroundService.EXTRA_WAKE_WORD_TRIGGERED, false) == true) {
            intent.removeExtra(com.venomai.free.data.wakeword.WakeWordForegroundService.EXTRA_WAKE_WORD_TRIGGERED)
            val phrase = intent.getStringExtra(com.venomai.free.data.wakeword.WakeWordForegroundService.EXTRA_WAKE_PHRASE) ?: "Hey Venom"
            intent.removeExtra(com.venomai.free.data.wakeword.WakeWordForegroundService.EXTRA_WAKE_PHRASE)
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                viewModel.handleExternalWakeWordTrigger(phrase)
            }
        }
    }
}

@Composable
private fun VenomRootApp(viewModel: VenomViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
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

    val systemDark = isSystemInDarkTheme()
    val isBuildStudioScreen = uiState.currentScreen == AppScreen.BuildStudioSection ||
        uiState.currentScreen == AppScreen.BuildStudioAiProvidersSection ||
        uiState.currentScreen == AppScreen.BuildStudioProjectsSection ||
        uiState.currentScreen == AppScreen.BuildStudioWebsiteBuilderSection ||
        uiState.currentScreen == AppScreen.BuildStudioAndroidBuilderSection ||
        uiState.currentScreen == AppScreen.BuildStudioDeploySection ||
        uiState.currentScreen == AppScreen.BuildStudioBackupSection
    val activeUiDesign = UiDesignTheme.fromId(uiState.settings.uiDesignThemeId)
    val useDarkStatusBar = uiState.appDarkMode || (activeUiDesign != UiDesignTheme.DEFAULT && activeUiDesign.spec.isDark) || (isBuildStudioScreen && when (uiState.settings.buildStudioThemeMode) {
        BuildStudioThemeMode.DARK -> true
        BuildStudioThemeMode.LIGHT -> false
        BuildStudioThemeMode.SYSTEM -> systemDark
    })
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
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")).apply {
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
        // Block back exit during mandatory forced update
        BackHandler(enabled = true) { }

        ForcedUpdateScreen(
            state = forcedUpdate,
            onStartDownload = { startUpdateWithNotificationPermission() },
            onInstallApk = { viewModel.installDownloadedUpdate() }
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

    // Unified BackHandler: Sub-screen -> previous screen | Non-Home tab -> Home | Home -> Exit confirmation dialog
    BackHandler(enabled = uiState.currentScreen != AppScreen.Splash) {
        when {
            uiState.currentScreen != AppScreen.Main -> viewModel.navigateBack()
            uiState.activeTab != MainTab.HOME -> viewModel.selectTab(MainTab.HOME)
            else -> showExitConfirmDialog = true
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

    val rootContent: @Composable () -> Unit = {
        Crossfade(targetState = uiState.currentScreen, label = "screenTransition") { screen ->
            when (screen) {
                AppScreen.Splash -> SplashScreen()

                AppScreen.SettingsHub -> SettingsScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onNavigateSection = { viewModel.navigateTo(it) },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) }
                )

                AppScreen.MenuHub -> MenuHubScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onNavigateSection = { viewModel.navigateTo(it) },
                    onOpenChat = { viewModel.selectTab(MainTab.CHAT) }
                )

                AppScreen.ApiKeySection -> ApiKeySectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onSaveApiKey = { viewModel.saveApiKey(it) },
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

                AppScreen.PersonaSection -> PersonaSectionScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateSettings = { msg, fn -> viewModel.updateSettings(msg, fn) }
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
                    onDeleteMemory = { viewModel.deleteMemory(it) },
                    onEditMemory = { id, txt, cat -> viewModel.editMemory(id, txt, cat) },
                    onToggleMemoryPaused = { viewModel.toggleMemoryPaused(it) }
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
                    onRequestReset = { viewModel.requestResetSettings() }
                )

                AppScreen.AboutSection -> AboutSectionScreen(
                    onBack = { viewModel.navigateBack() },
                    appName = uiState.effectiveAppName(),
                    developerName = uiState.effectiveDeveloperName()
                )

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

                AppScreen.PersonalInfoSection -> PersonalInfoScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onSaveProfile = { viewModel.saveUserProfile(it) },
                    onClearAllProfile = { viewModel.clearUserProfile() }
                )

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
                    onManualInterruptNow = { viewModel.manualInterruptCurrentSpeech() },
                    onRefreshTelemetry = { viewModel.refreshInterruptTelemetry() },
                    onResetTelemetry = { viewModel.resetInterruptTelemetry() }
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

                AppScreen.OwnerVoiceIdSection -> OwnerVoiceIdScreen(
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
                    onOpenPlansLicense = { viewModel.navigateTo(AppScreen.PlansLicenseSection) }
                )

                AppScreen.PlansLicenseSection -> PlansLicenseScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onRefreshPlans = { viewModel.refreshRemoteConfig(force = true) },
                    onActivateLicense = { viewModel.activateLicenseKey(it) },
                    onReverifyLicense = { viewModel.refreshCurrentLicense() },
                    onClearLicense = { viewModel.clearActiveLicense() },
                    onOpenBuyPlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) }
                )

                AppScreen.BuyPlanSection -> BuyPlanScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onRefreshSupport = { viewModel.refreshRemoteConfig(force = true) },
                    onGoToActivateKey = { viewModel.navigateTo(AppScreen.PlansLicenseSection) },
                    onFeedback = { viewModel.showSnackbar(it) }
                )

                AppScreen.BuildStudioSection -> BuildStudioScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onSelectThemeMode = { mode ->
                        viewModel.updateSettings("Build Studio theme: ${mode.label}") {
                            it.copy(buildStudioThemeMode = mode)
                        }
                    },
                    onSelectChatTarget = { target -> viewModel.selectStudioChatTarget(target) },
                    onSelectWorkspaceProject = { id -> viewModel.selectStudioWorkspaceProject(id) },
                    onImportZipToWorkspace = { name, bytes -> viewModel.importZipToStudioWorkspace(name, bytes) },
                    onExportWorkspaceZip = { viewModel.exportActiveWorkspaceZip() },
                    onRollbackWorkspace = { viewModel.rollbackStudioWorkspaceCheckpoint() },
                    onExecuteWorkspaceCommand = { cmd -> viewModel.executeStudioWorkspaceCommand(cmd) },
                    onStartLocalhost = { viewModel.startLocalhostForActiveWebsite(openInChrome = true) },
                    onRestartLocalhost = { viewModel.restartLocalhostServer() },
                    onStopLocalhost = { viewModel.stopLocalhostServer() },
                    onOpenLocalhostChrome = { url -> viewModel.launchUrlInChrome(url) },
                    onSendChatMessage = { prompt -> viewModel.sendBuildStudioChatMessage(prompt) },
                    onStopChatGeneration = { viewModel.stopBuildStudioChatGeneration() },
                    onRegenerateLast = { viewModel.regenerateLastStudioResponse() },
                    onContinueLast = { viewModel.continueStudioResponse() },
                    onEditAndResubmit = { id, newText -> viewModel.editAndResubmitStudioPrompt(id, newText) },
                    onNewConversation = { viewModel.createNewStudioConversation() },
                    onSelectConversation = { id -> viewModel.selectStudioConversation(id) },
                    onRenameConversation = { id, title -> viewModel.renameStudioConversation(id, title) },
                    onDeleteConversation = { id -> viewModel.deleteStudioConversation(id) },
                    onClearChat = { viewModel.clearBuildStudioChat() },
                    onUpdateArtifact = { id, bytes, preview, pages ->
                        viewModel.updateStudioArtifact(id, bytes, preview, pages)
                    },
                    onRenameArtifact = { id, newName -> viewModel.renameStudioArtifact(id, newName) },
                    onDeleteArtifact = { id -> viewModel.deleteStudioArtifact(id) },
                    onPauseOrResumeTask = { id -> viewModel.pauseOrResumeStudioTask(id) },
                    onCancelTask = { id -> viewModel.cancelStudioTask(id) },
                    onRetryTask = { id -> viewModel.retryStudioTask(id) },
                    onClearFinishedTasks = { viewModel.clearFinishedStudioTasks() },
                    onExportDownloads = { fileName, mimeType, bytes ->
                        viewModel.exportBytesToDownloads(fileName, mimeType, bytes)
                    },
                    onExportSafUri = { uri, bytes ->
                        viewModel.exportBytesToSafUri(uri, bytes)
                    },
                    onCreateShareIntent = { fileName, mimeType, bytes ->
                        viewModel.createProjectShareIntent(fileName, mimeType, bytes)
                    },
                    onResolveFallbackPrompt = { approved ->
                        viewModel.resolvePendingFallbackSwitch(approved)
                    },
                    onOpenPlansLicense = { viewModel.navigateTo(AppScreen.PlansLicenseSection) },
                    onOpenBuyPlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) },
                    onOpenApiKey = { viewModel.navigateTo(AppScreen.ApiKeySection) },
                    onOpenAiProviders = { viewModel.navigateTo(AppScreen.BuildStudioAiProvidersSection) },
                    onOpenProjects = {
                        viewModel.refreshBuildStudioProjects()
                        viewModel.navigateTo(AppScreen.BuildStudioProjectsSection)
                    },
                    onOpenWebsiteBuilder = { viewModel.navigateTo(AppScreen.BuildStudioWebsiteBuilderSection) },
                    onOpenAndroidBuilder = { viewModel.navigateTo(AppScreen.BuildStudioAndroidBuilderSection) },
                    onOpenDeploy = { viewModel.navigateTo(AppScreen.BuildStudioDeploySection) },
                    onOpenBackup = { viewModel.navigateTo(AppScreen.BuildStudioBackupSection) },
                    onGetProjectFiles = { id -> viewModel.getBuildStudioProjectFiles(id) },
                    onSaveProjectFile = { id, path, content ->
                        viewModel.saveProjectFileInExplorer(id, path, content)
                    },
                    onToggleAutoVerify = { viewModel.toggleStudioAutoVerify(it) },
                    onToggleAutoCheckpoint = { viewModel.toggleStudioAutoCheckpoint(it) },
                    onToggleAutoExportZip = { viewModel.toggleStudioAutoExportZip(it) },
                    onToggleAutoRunWebsite = { viewModel.toggleAutoRunWebsite(it) },
                    onRenameProjectFile = { id, oldPath, newPath ->
                        viewModel.renameProjectFileInExplorer(id, oldPath, newPath)
                    },
                    onDeleteProjectFile = { id, filePath ->
                        viewModel.deleteProjectFileInExplorer(id, filePath)
                    },
                    onClearTerminal = { viewModel.clearStudioTerminalHistory() },
                    onCreateStarterProject = { name, tpl -> viewModel.createStarterStudioProject(name, tpl) },
                    onRenameProject = { id, newName -> viewModel.renameBuildStudioProject(id, newName, false) },
                    onDeleteProject = { id -> viewModel.deleteBuildStudioProject(id) },
                    onStartLocalhostInApp = { viewModel.startLocalhostForActiveWebsite(openInChrome = false) },
                    shellManager = viewModel.persistentShellManager,
                    getActiveWorkspaceDir = { viewModel.getActiveWorkspaceDirectory() }
                )

                AppScreen.BuildStudioProjectsSection -> BuildStudioProjectsScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onOpenProject = { viewModel.openBuildStudioProject(it) },
                    onRenameProject = { id, newName, allowOverwrite ->
                        viewModel.renameBuildStudioProject(id, newName, allowOverwrite)
                    },
                    onDuplicateProject = { viewModel.duplicateBuildStudioProject(it) },
                    onDeleteProject = { viewModel.deleteBuildStudioProject(it) },
                    onToggleFavorite = { viewModel.toggleBuildStudioProjectFavorite(it) },
                    onUpdateFolderTags = { id, folder, tags ->
                        viewModel.updateBuildStudioProjectMeta(id, folder, tags)
                    },
                    onInspectIntelligence = { id -> viewModel.inspectProjectIntelligence(id) },
                    onSaveIntelligenceNotes = { id, purpose, pendingCsv ->
                        viewModel.updateProjectIntelligenceNotes(id, purpose, pendingCsv)
                    },
                    onClearIntelligence = { id -> viewModel.clearProjectIntelligenceMemory(id) },
                    onCreateProject = { name, type, folder ->
                        viewModel.createEmptyBuildStudioProject(name, type, folder)
                    },
                    onGetProjectFiles = { id -> viewModel.getBuildStudioProjectFiles(id) },
                    onSaveProjectFile = { id, path, content ->
                        viewModel.saveProjectFileInExplorer(id, path, content)
                    },
                    onDeleteProjectFile = { id, path ->
                        viewModel.deleteProjectFileInExplorer(id, path)
                    },
                    onRenameProjectFile = { id, oldPath, newPath ->
                        viewModel.renameProjectFileInExplorer(id, oldPath, newPath)
                    }
                )

                AppScreen.BuildStudioDeploySection -> BuildStudioDeployScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onSelectProvider = { provider -> viewModel.selectDeployProvider(provider) },
                    onSaveAndVerifyUrl = { projectId, provider, siteUrl, customDomain ->
                        viewModel.saveAndVerifyHostingUrl(projectId, provider, siteUrl, customDomain)
                    }
                )

                AppScreen.BuildStudioBackupSection -> BuildStudioBackupScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onCreateBackup = { password, sections ->
                        viewModel.createEncryptedBackup(password, sections)
                    },
                    onSetSchedule = { freq -> viewModel.setBackupScheduleFrequency(freq) },
                    onPreviewFromBytes = { bytes, password ->
                        viewModel.previewEncryptedBackup(bytes, password)
                    },
                    onPreviewHistoryFile = { fileName, password ->
                        viewModel.previewBackupHistoryItem(fileName, password)
                    },
                    onExecuteRestore = { sections ->
                        viewModel.executeRestoreFromPreview(sections)
                    },
                    onDeleteBackup = { id -> viewModel.deleteBackupHistoryEntry(id) },
                    onGetBackupBytes = { fileName -> viewModel.getBackupBytesForExport(fileName) },
                    onExportDownloads = { fileName, bytes ->
                        viewModel.exportBytesToDownloads(fileName, "application/zip", bytes)
                    },
                    onCreateShareIntent = { fileName, bytes ->
                        viewModel.createProjectShareIntent(fileName, "application/zip", bytes)
                    },
                    onOpenPlansLicense = { viewModel.navigateTo(AppScreen.PlansLicenseSection) },
                    onOpenBuyPlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) }
                )

                AppScreen.BuildStudioWebsiteBuilderSection -> BuildStudioWebsiteBuilderScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onStartGeneration = { name, prompt -> viewModel.startWebsiteGeneration(name, prompt) },
                    onCancelGeneration = { viewModel.cancelWebsiteGeneration() },
                    onRetryGeneration = { name -> viewModel.retryWebsiteGeneration(name) },
                    onApplyAiPatch = { instruction, element ->
                        viewModel.applyAiWebsitePatch(instruction, element)
                    },
                    onUndo = { viewModel.undoWebsiteEdit() },
                    onRedo = { viewModel.redoWebsiteEdit() },
                    onRestoreVersion = { ver -> viewModel.restoreWebsiteVersion(ver) },
                    onExportDownloads = { fileName, bytes ->
                        viewModel.exportBytesToDownloads(fileName, "text/html", bytes)
                    },
                    onExportSafUri = { uri, bytes ->
                        viewModel.exportBytesToSafUri(uri, bytes)
                    },
                    onOpenChromeIntent = { html -> viewModel.openWebsiteInChrome(html) },
                    onCreateShareIntent = { fileName, bytes ->
                        viewModel.createProjectShareIntent(fileName, "text/html", bytes)
                    },
                    onResolveFallbackPrompt = { approved -> viewModel.resolvePendingFallbackSwitch(approved) },
                    onOpenPlansLicense = { viewModel.navigateTo(AppScreen.PlansLicenseSection) },
                    onOpenBuyPlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) },
                    onRunLocalhost = { openChrome -> viewModel.startLocalhostForActiveWebsite(openChrome) },
                    onStopLocalhost = { viewModel.stopLocalhostServer() },
                    onRefreshLocalhost = { viewModel.restartLocalhostServer() },
                    onToggleAutoRunWebsite = { enabled -> viewModel.toggleAutoRunWebsite(enabled) }
                )

                AppScreen.BuildStudioAndroidBuilderSection -> BuildStudioAndroidBuilderScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onStartGeneration = { name, prompt -> viewModel.startAndroidZipGeneration(name, prompt) },
                    onCancelGeneration = { viewModel.cancelAndroidZipGeneration() },
                    onRetryGeneration = { name -> viewModel.retryAndroidZipGeneration(name) },
                    onExportDownloads = { fileName, bytes ->
                        viewModel.exportBytesToDownloads(fileName, "application/zip", bytes)
                    },
                    onExportSafUri = { uri, bytes ->
                        viewModel.exportBytesToSafUri(uri, bytes)
                    },
                    onCreateShareIntent = { fileName, bytes ->
                        viewModel.createProjectShareIntent(fileName, "application/zip", bytes)
                    },
                    onResolveFallbackPrompt = { approved -> viewModel.resolvePendingFallbackSwitch(approved) },
                    onOpenPlansLicense = { viewModel.navigateTo(AppScreen.PlansLicenseSection) },
                    onOpenBuyPlan = { viewModel.navigateTo(AppScreen.BuyPlanSection) }
                )

                AppScreen.UltraBatterySaverSection -> UltraBatterySaverScreen(
                    uiState = uiState,
                    onBack = { viewModel.navigateBack() },
                    onUpdateConfig = { viewModel.updateUltraBatterySaverConfig(it) },
                    onFeedback = { viewModel.showSnackbar(it) }
                )

                AppScreen.BuildStudioAiProvidersSection -> BuildStudioAiProvidersScreen(
                    uiState = uiState,
                    loadSecrets = { target, provider -> viewModel.loadBuildStudioProviderSecrets(target, provider) },
                    onBack = { viewModel.navigateBack() },
                    onSelectTarget = { viewModel.selectBuildStudioTarget(it) },
                    onSelectProvider = { viewModel.selectBuildStudioEditingProvider(it) },
                    onSaveConfig = { slot, key, headers, setPrimary ->
                        viewModel.saveBuildStudioProviderConfig(slot, key, headers, setPrimary)
                    },
                    onFetchModels = { slot, key, headers ->
                        viewModel.fetchBuildStudioProviderModels(slot, key, headers)
                    },
                    onTestConnection = { slot, key, headers ->
                        viewModel.testBuildStudioProviderConnection(slot, key, headers)
                    },
                    onApplyModel = { target, provider, modelId, alias ->
                        viewModel.applyBuildStudioProviderModel(target, provider, modelId, alias)
                    },
                    onSetPrimary = { target, provider ->
                        viewModel.setBuildStudioPrimaryProvider(target, provider)
                    },
                    onUpdateTargetSettings = { target, msg, fn ->
                        viewModel.updateBuildStudioTargetSettings(target, msg, fn)
                    },
                    onMovePriority = { target, provider, moveUp ->
                        viewModel.moveBuildStudioPriority(target, provider, moveUp)
                    },
                    onRunInferenceTest = { target, prompt ->
                        viewModel.runBuildStudioInferenceTest(target, prompt)
                    },
                    onResolveFallbackPrompt = { approved ->
                        viewModel.resolvePendingFallbackSwitch(approved)
                    }
                )

                AppScreen.Main -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Crossfade(targetState = uiState.activeTab, label = "tabTransition") { tab ->
                            when (tab) {
                                MainTab.HOME -> HomeScreen(
                                    uiState = uiState,
                                    onOpenMenu = { viewModel.selectTab(MainTab.MODULES) },
                                    onOpenSettings = { viewModel.navigateTo(AppScreen.SettingsHub) },
                                    onOpenOwnerVoiceId = { viewModel.navigateTo(AppScreen.OwnerVoiceIdSection) },
                                    onOrbTap = { requestMicAndToggle() },
                                    onToggleMute = { viewModel.toggleMute() },
                                    onMinimizeApp = { (context as? Activity)?.moveTaskToBack(true) },
                                    onDismissError = { viewModel.dismissErrorBanner() },
                                    onDismissAnnouncement = { viewModel.dismissAnnouncement(it) },
                                    onAnnouncementViewed = { viewModel.markAnnouncementViewed(it) },
                                    onToggleCamera = { requestCameraAndToggle() },
                                    onFlipCameraLens = { viewModel.flipLiveCameraLens() },
                                    onCameraFrameCaptured = { viewModel.onCameraFrameCaptured(it) }
                                )

                                MainTab.CHAT -> ChatScreen(
                                    uiState = uiState,
                                    onOpenMenu = { viewModel.selectTab(MainTab.MODULES) },
                                    onOpenSettings = { viewModel.navigateTo(AppScreen.SettingsHub) },
                                    onOpenVisionSettings = { viewModel.navigateTo(AppScreen.ChatVisionSection) },
                                    onSendText = { viewModel.sendLiveText(it) },
                                    onSendTextWithAttachments = { txt, atts -> viewModel.sendLiveText(txt, atts) },
                                    onRequestClearChat = { viewModel.requestClearChat() },
                                    onStartMic = { requestMicAndToggle() },
                                    onDismissError = { viewModel.dismissErrorBanner() },
                                    onCopiedFeedback = { viewModel.showSnackbar("Transcript copied to clipboard.") }
                                )

                                MainTab.MEMORIES -> MemoriesSectionScreen(
                                    uiState = uiState,
                                    onBack = null,
                                    onAddMemory = { txt, cat -> viewModel.addManualMemory(txt, cat) },
                                    onDeleteMemory = { viewModel.deleteMemory(it) },
                                    onEditMemory = { id, txt, cat -> viewModel.editMemory(id, txt, cat) },
                                    onToggleMemoryPaused = { viewModel.toggleMemoryPaused(it) },
                                    extraBottomPadding = 112.dp
                                )

                                MainTab.MODULES -> MenuHubScreen(
                                    uiState = uiState,
                                    onBack = null,
                                    onNavigateSection = { viewModel.navigateTo(it) },
                                    onOpenChat = { viewModel.selectTab(MainTab.CHAT) },
                                    extraBottomPadding = 112.dp
                                )
                            }
                        }

                        VenomBottomBar(
                            activeTab = uiState.activeTab,
                            connectionState = uiState.connectionState,
                            onSelectTab = { viewModel.selectTab(it) },
                            onMicClick = { requestMicAndToggle() },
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
