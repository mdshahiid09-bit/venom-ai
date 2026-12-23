package com.venomai.free.games

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.database.FirebaseDatabase
import com.venomai.free.R
import com.venomai.free.games.tictactoe.TicTacToeEngine
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

private val GAMES_CYAN = Color(0xFF00E5FF)
private val GAMES_VIOLET = Color(0xFF9D4EDD)
private val GAMES_GOLD = Color(0xFFFFD54F)

private fun venomPoseDrawable(pose: VenomMoodPose): Int = when (pose) {
    VenomMoodPose.IDLE -> R.drawable.venom_idle
    VenomMoodPose.THINKING -> R.drawable.venom_thinking
    VenomMoodPose.HAPPY_WIN -> R.drawable.venom_happy_win
    VenomMoodPose.USER_WON -> R.drawable.venom_user_won
    VenomMoodPose.DRAW -> R.drawable.venom_draw
    VenomMoodPose.NAKHRA -> R.drawable.venom_nakhra
    VenomMoodPose.SHOCKED -> R.drawable.venom_shocked
    VenomMoodPose.LISTENING -> R.drawable.venom_listening
}

private fun isInternetAvailable(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val net = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}.getOrDefault(false)

private fun fetchGamesRemoteConfigAsync(onResult: (VenomGamesRemoteConfig) -> Unit) {
    runCatching {
        FirebaseDatabase.getInstance().reference.child("public").get()
            .addOnSuccessListener { snap ->
                val flag = snap.child("feature_flags").child("venom_games_enabled").getValue(Boolean::class.java) ?: true
                val cfg = snap.child("venom_games_config")
                val hubEnabled = cfg.child("enabled").getValue(Boolean::class.java) ?: true
                val disabledMode = cfg.child("disabled_mode").getValue(String::class.java) ?: "maintenance"
                val maintMsg = cfg.child("maintenance_message").getValue(String::class.java)
                    ?.takeIf { it.isNotBlank() } ?: "Venom Games is temporarily paused by Admin."
                val defaults = VenomGamesRemoteConfig()
                val games = defaults.games.mapValues { (id, def) ->
                    val g = cfg.child("games").child(id)
                    if (!g.exists()) def
                    else RemoteGameEntryConfig(
                        enabled = g.child("enabled").getValue(Boolean::class.java) ?: def.enabled,
                        visible = g.child("visible").getValue(Boolean::class.java) ?: def.visible,
                        minPlan = g.child("min_plan").getValue(String::class.java) ?: def.minPlan,
                        maintenanceMessage = g.child("maintenance_message").getValue(String::class.java).orEmpty()
                    )
                }
                onResult(VenomGamesRemoteConfig(flag, hubEnabled, disabledMode, maintMsg, games))
            }
            .addOnFailureListener { onResult(VenomGamesRemoteConfig()) }
    }.onFailure { onResult(VenomGamesRemoteConfig()) }
}

@Composable
fun VenomGamesHubScreen(
    userPlanName: String,
    isAdmin: Boolean,
    onOpenUpgrade: () -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    isLiveConnected: Boolean = false,
    isLiveMicMuted: Boolean = true,
    onStartLiveVoice: () -> Unit = {},
    onToggleLiveMic: () -> Unit = {},
    onSendLivePrompt: (String) -> Unit = {},
    liveOutputPreview: String = "",
    isVenomSpeaking: Boolean = false
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var route by remember { mutableStateOf(GamesHubRoute.ENTRY_TRANSITION) }
    var settingsReturnRoute by remember { mutableStateOf(GamesHubRoute.SETUP) }
    var teasingTone by remember { mutableStateOf(true) }
    var pvpRefereeEnabled by remember { mutableStateOf(false) }
    var showNakhraOverlay by remember { mutableStateOf(false) }
    var pendingLivePrompt by remember { mutableStateOf<String?>(null) }
    var lastPromptSentAtMs by remember { mutableStateOf(0L) }
    LaunchedEffect(isLiveConnected, pendingLivePrompt) {
        val queued = pendingLivePrompt
        if (isLiveConnected && !queued.isNullOrBlank()) {
            delay(350)
            onSendLivePrompt(queued)
            lastPromptSentAtMs = System.currentTimeMillis()
            pendingLivePrompt = null
        }
    }

    var isLoadingConfig by remember { mutableStateOf(true) }
    var remoteConfig by remember { mutableStateOf(VenomGamesRemoteConfig()) }
    var settings by remember { mutableStateOf(VenomGamesStore.loadSettings(context)) }
    var stats by remember { mutableStateOf(VenomGamesStore.loadStats(context)) }
    var hasInternet by remember { mutableStateOf(isInternetAvailable(context)) }
    LaunchedEffect(route, settings.mode, hasInternet) {
        if (route == GamesHubRoute.PLAYING && settings.mode == GameMode.PLAYER_VS_VENOM && hasInternet && !isLiveConnected) {
            onStartLiveVoice()
        }
    }

    var board by remember { mutableStateOf(TicTacToeEngine.emptyBoard()) }
    var winningLine by remember { mutableStateOf<List<Int>>(emptyList()) }
    var currentTurnIsP1 by remember { mutableStateOf(true) }
    var isVenomThinking by remember { mutableStateOf(false) }
    var roundOutcome by remember { mutableStateOf(MatchOutcome.ONGOING) }
    var roundP1Wins by remember { mutableIntStateOf(0) }
    var roundP2Wins by remember { mutableIntStateOf(0) }
    var roundDraws by remember { mutableIntStateOf(0) }
    var currentPose by remember { mutableStateOf(VenomMoodPose.IDLE) }
    var statusPillText by remember { mutableStateOf("") }
    var showExitConfirm by remember { mutableStateOf(false) }
    var showResetStatsConfirm by remember { mutableStateOf(false) }

    fun emitLiveEvent(
        event: VenomGamesVoiceDirector.EventType,
        actorName: String = "Player",
        moveCellOneBased: Int? = null
    ) {
        val online = isInternetAvailable(context)
        if (!online) return
        if (settings.mode == GameMode.PLAYER_VS_PLAYER && !pvpRefereeEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastPromptSentAtMs < 900L && event != VenomGamesVoiceDirector.EventType.VENOM_WIN && event != VenomGamesVoiceDirector.EventType.USER_WIN && event != VenomGamesVoiceDirector.EventType.FORCE_START) {
            return
        }
        if (!isLiveConnected) {
            pendingLivePrompt = VenomGamesVoiceDirector.buildPrompt(
                event = event,
                teasingMode = teasingTone,
                difficultyLabel = settings.difficulty.label,
                actorName = actorName,
                moveCellOneBased = moveCellOneBased,
                userScore = roundP1Wins,
                venomScore = roundP2Wins,
                streak = stats.currentStreak
            )
            onStartLiveVoice()
            return
        }
        lastPromptSentAtMs = now
        val prompt = VenomGamesVoiceDirector.buildPrompt(
            event = event,
            teasingMode = teasingTone,
            difficultyLabel = settings.difficulty.label,
            actorName = actorName,
            moveCellOneBased = moveCellOneBased,
            userScore = roundP1Wins,
            venomScore = roundP2Wins,
            streak = stats.currentStreak
        )
        onSendLivePrompt(prompt)
    }

    val p1Mark = settings.playerSymbol
    val p2Mark = settings.playerSymbol.opposite()
    val p1Label = if (settings.mode == GameMode.PLAYER_VS_PLAYER) settings.safePlayer1Name() else "You"
    val p2Label = if (settings.mode == GameMode.PLAYER_VS_PLAYER) settings.safePlayer2Name() else "Venom"

    fun startFreshRound(resetSeries: Boolean) {
        if (resetSeries) { roundP1Wins = 0; roundP2Wins = 0; roundDraws = 0 }
        board = TicTacToeEngine.emptyBoard()
        winningLine = emptyList()
        roundOutcome = MatchOutcome.ONGOING
        currentTurnIsP1 = when (settings.firstTurn) {
            FirstTurnOption.YOU -> true
            FirstTurnOption.VENOM -> false
            FirstTurnOption.RANDOM -> kotlin.random.Random.nextBoolean()
        }
        isVenomThinking = false
        currentPose = if (currentTurnIsP1) VenomMoodPose.IDLE else VenomMoodPose.THINKING
        statusPillText = if (settings.mode == GameMode.PLAYER_VS_PLAYER) {
            "${if (currentTurnIsP1) p1Label else p2Label}'s Turn"
        } else {
            if (currentTurnIsP1) "Your turn — make a move!" else "Venom is thinking..."
        }
    }

    fun finishRound(outcome: MatchOutcome, line: List<Int>) {
        winningLine = line
        roundOutcome = outcome
        isVenomThinking = false
        when (outcome) {
            MatchOutcome.PLAYER_1_WIN -> {
                roundP1Wins += 1
                currentPose = if (settings.mode == GameMode.PLAYER_VS_VENOM) VenomMoodPose.USER_WON else VenomMoodPose.HAPPY_WIN
                statusPillText = if (settings.mode == GameMode.PLAYER_VS_VENOM) "Well played! Ready for another round?" else "$p1Label wins this round!"
                VenomGamesSfxEngine.playWin(settings)
            }
            MatchOutcome.PLAYER_2_OR_VENOM_WIN -> {
                roundP2Wins += 1
                currentPose = VenomMoodPose.HAPPY_WIN
                statusPillText = if (settings.mode == GameMode.PLAYER_VS_VENOM) "Venom takes it! Rematch?" else "$p2Label wins this round!"
                VenomGamesSfxEngine.playLoss(settings)
            }
            MatchOutcome.DRAW -> {
                roundDraws += 1
                currentPose = VenomMoodPose.DRAW
                statusPillText = "Draw! That was close."
                VenomGamesSfxEngine.playDraw(settings)
            }
            MatchOutcome.ONGOING -> Unit
        }
        if (settings.mode == GameMode.PLAYER_VS_VENOM) {
            stats = VenomGamesStore.recordMatchResult(context, settings.mode, settings.difficulty, outcome, "$roundP1Wins - $roundP2Wins")
            when (outcome) {
                MatchOutcome.PLAYER_2_OR_VENOM_WIN -> emitLiveEvent(VenomGamesVoiceDirector.EventType.VENOM_WIN, p1Label)
                MatchOutcome.PLAYER_1_WIN -> emitLiveEvent(VenomGamesVoiceDirector.EventType.USER_WIN, p1Label)
                MatchOutcome.DRAW -> emitLiveEvent(VenomGamesVoiceDirector.EventType.DRAW, p1Label)
                else -> Unit
            }
        } else {
            when (outcome) {
                MatchOutcome.PLAYER_1_WIN -> emitLiveEvent(VenomGamesVoiceDirector.EventType.PVP_REFEREE_WIN, p1Label)
                MatchOutcome.PLAYER_2_OR_VENOM_WIN -> emitLiveEvent(VenomGamesVoiceDirector.EventType.PVP_REFEREE_WIN, p2Label)
                MatchOutcome.DRAW -> emitLiveEvent(VenomGamesVoiceDirector.EventType.PVP_REFEREE_DRAW, p1Label)
                else -> Unit
            }
        }
    }

    LaunchedEffect(route, currentTurnIsP1, roundOutcome) {
        if (route == GamesHubRoute.PLAYING && settings.mode == GameMode.PLAYER_VS_VENOM &&
            !currentTurnIsP1 && roundOutcome == MatchOutcome.ONGOING && !isVenomThinking
        ) {
            isVenomThinking = true
            currentPose = if (TicTacToeEngine.createsThreat(board, p1Mark)) VenomMoodPose.SHOCKED else VenomMoodPose.THINKING
            statusPillText = if (currentPose == VenomMoodPose.SHOCKED) "Careful there..." else "Venom is thinking..."
            if (currentPose == VenomMoodPose.SHOCKED) {
                emitLiveEvent(VenomGamesVoiceDirector.EventType.THREAT_SHOCKED, p1Label)
            }
            val waitMs = TicTacToeEngine.computeHumanThinkingDelayMs(board, p2Mark)
            scope.launch {
                delay(waitMs)
                if (roundOutcome != MatchOutcome.ONGOING || route != GamesHubRoute.PLAYING) { isVenomThinking = false; return@launch }
                val idx = TicTacToeEngine.chooseVenomMove(board, p2Mark, settings.difficulty)
                val next = TicTacToeEngine.applyMove(board, idx, p2Mark)
                board = next
                VenomGamesSfxEngine.playTapO(settings)
                VenomGamesSfxEngine.hapticTap(view, settings)
                val eval = TicTacToeEngine.evaluate(next, p1Mark)
                isVenomThinking = false
                if (eval.outcome != MatchOutcome.ONGOING) finishRound(eval.outcome, eval.winningLine)
                else {
                    currentTurnIsP1 = true
                    currentPose = if (TicTacToeEngine.createsThreat(next, p2Mark)) VenomMoodPose.HAPPY_WIN else VenomMoodPose.IDLE
                    statusPillText = "Your turn!"
                    emitLiveEvent(VenomGamesVoiceDirector.EventType.VENOM_MOVE, p1Label, idx + 1)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        VenomGamesSfxEngine.playEntryChime(settings)
        fetchGamesRemoteConfigAsync { cfg -> remoteConfig = cfg; isLoadingConfig = false }
        delay(1800L)
        if (route == GamesHubRoute.ENTRY_TRANSITION) route = GamesHubRoute.LOBBY
    }

    BackHandler {
        when (route) {
            GamesHubRoute.PLAYING -> if (roundOutcome == MatchOutcome.ONGOING && board.any { it != GameMark.NONE }) showExitConfirm = true else route = GamesHubRoute.SETUP
            GamesHubRoute.SETTINGS -> route = settingsReturnRoute
            GamesHubRoute.SETUP -> route = GamesHubRoute.LOBBY
            GamesHubRoute.LOBBY, GamesHubRoute.ENTRY_TRANSITION -> onBack()
        }
    }

    val bgBrush = if (VenomColors.isDarkMode) Brush.verticalGradient(listOf(Color(0xFF070A12), Color(0xFF0B1020), Color(0xFF090D1A)))
    else Brush.verticalGradient(listOf(Color(0xFFF3F6FF), Color(0xFFEAF0FF), Color(0xFFF5F8FF)))

    val tttCfg = remoteConfig.entryFor("tic_tac_toe")
    val isPlanAllowed = remoteConfig.isPlanAllowed(tttCfg.minPlan, userPlanName, isAdmin)

    Box(modifier = Modifier.fillMaxSize().background(bgBrush)) {
        when {
            route == GamesHubRoute.ENTRY_TRANSITION -> CinematicGamesEntryOverlay()
            isLoadingConfig -> CenteredGamesStateCard("Loading Venom Games", "Syncing live config & local stats...", showLoader = true, primaryLabel = null, onPrimary = {})
            remoteConfig.isHubCompletelyHidden() && !isAdmin -> CenteredGamesStateCard("Venom Games Unavailable", "This section is currently hidden by Admin.", primaryLabel = "Go Back", onPrimary = onBack)
            remoteConfig.isHubInMaintenance() && !isAdmin -> CenteredGamesStateCard("Under Maintenance", remoteConfig.maintenanceMessage, primaryLabel = "Go Back", onPrimary = onBack)
            !isPlanAllowed -> CenteredGamesStateCard("Premium Feature", "Upgrade to ${tttCfg.minPlan} or MAX to unlock Venom Games Hub.", badge = "${tttCfg.minPlan} / MAX", badgeColor = GAMES_GOLD, primaryLabel = "View Plans", onPrimary = onOpenUpgrade, secondaryLabel = "Go Back", onSecondary = onBack)
            route == GamesHubRoute.LOBBY -> GamesLobbyView(
                stats = stats,
                remoteConfig = remoteConfig,
                onBack = onBack,
                onOpenTicTacToe = { hasInternet = isInternetAvailable(context); route = GamesHubRoute.SETUP },
                onQuickPlayVenom = {
                    hasInternet = isInternetAvailable(context)
                    val m = settings.copy(mode = GameMode.PLAYER_VS_VENOM)
                    settings = m; VenomGamesStore.saveSettings(context, m)
                    if (!hasInternet) {
                        onShowMessage("No internet — connect to play Venom Live or use 1v1 Offline.")
                    } else if (VenomGamesVoiceDirector.shouldTriggerPlayfulNakhra(isOnline = true)) {
                        currentPose = VenomMoodPose.NAKHRA
                        showNakhraOverlay = true
                        emitLiveEvent(VenomGamesVoiceDirector.EventType.NAKHRA_REJECT, p1Label)
                    } else {
                        startFreshRound(true); route = GamesHubRoute.PLAYING
                        if (!isLiveConnected) onStartLiveVoice()
                        emitLiveEvent(VenomGamesVoiceDirector.EventType.MATCH_START, p1Label)
                    }
                },
                onQuickPlayOffline = {
                    val m = settings.copy(mode = GameMode.PLAYER_VS_PLAYER)
                    settings = m; VenomGamesStore.saveSettings(context, m)
                    startFreshRound(true); route = GamesHubRoute.PLAYING
                },
                onOpenSettings = { settingsReturnRoute = GamesHubRoute.LOBBY; route = GamesHubRoute.SETTINGS }
            )
            route == GamesHubRoute.SETUP -> TicTacToeSetupView(
                settings, hasInternet, { hasInternet = isInternetAvailable(context) },
                { settings = it; VenomGamesStore.saveSettings(context, it) },
                { route = GamesHubRoute.LOBBY }, { settingsReturnRoute = route; route = GamesHubRoute.SETTINGS },
                {
                    hasInternet = isInternetAvailable(context)
                    if (settings.mode == GameMode.PLAYER_VS_VENOM && !hasInternet) onShowMessage("No internet — switch to 1v1 Offline or connect to play Venom Live.")
                    else {
                        if (settings.mode == GameMode.PLAYER_VS_VENOM &&
                            VenomGamesVoiceDirector.shouldTriggerPlayfulNakhra(isOnline = hasInternet, enabled = true)
                        ) {
                            currentPose = VenomMoodPose.NAKHRA
                            showNakhraOverlay = true
                            emitLiveEvent(VenomGamesVoiceDirector.EventType.NAKHRA_REJECT, p1Label)
                        } else {
                            startFreshRound(true)
                            route = GamesHubRoute.PLAYING
                            if (settings.mode == GameMode.PLAYER_VS_VENOM && hasInternet) {
                                if (!isLiveConnected) onStartLiveVoice()
                                emitLiveEvent(VenomGamesVoiceDirector.EventType.MATCH_START, p1Label)
                            }
                        }
                    }
                },
                { val pvp = settings.copy(mode = GameMode.PLAYER_VS_PLAYER); settings = pvp; VenomGamesStore.saveSettings(context, pvp); startFreshRound(true); route = GamesHubRoute.PLAYING }
            )
            route == GamesHubRoute.PLAYING -> TicTacToePlayView(
                settings, board, winningLine, p1Label, p2Label, roundP1Wins, roundP2Wins, roundDraws,
                currentTurnIsP1, isVenomThinking, roundOutcome, currentPose, if (liveOutputPreview.isNotBlank() && isLiveConnected) liveOutputPreview.trim() else statusPillText,
                { if (roundOutcome == MatchOutcome.ONGOING && board.any { it != GameMark.NONE }) showExitConfirm = true else route = GamesHubRoute.SETUP },
                { settingsReturnRoute = route; route = GamesHubRoute.SETTINGS },
                { idx ->
                    if (roundOutcome != MatchOutcome.ONGOING || isVenomThinking) return@TicTacToePlayView
                    if (settings.mode == GameMode.PLAYER_VS_VENOM && !currentTurnIsP1) return@TicTacToePlayView
                    if (!TicTacToeEngine.isLegalMove(board, idx)) return@TicTacToePlayView
                    val mark = if (currentTurnIsP1) p1Mark else p2Mark
                    val next = TicTacToeEngine.applyMove(board, idx, mark)
                    board = next
                    if (mark == GameMark.X) VenomGamesSfxEngine.playTapX(settings) else VenomGamesSfxEngine.playTapO(settings)
                    VenomGamesSfxEngine.hapticConfirm(view, settings)
                    val eval = TicTacToeEngine.evaluate(next, p1Mark)
                    if (eval.outcome != MatchOutcome.ONGOING) finishRound(eval.outcome, eval.winningLine)
                    else {
                        currentTurnIsP1 = !currentTurnIsP1
                        if (settings.mode == GameMode.PLAYER_VS_PLAYER) {
                            statusPillText = "${if (currentTurnIsP1) p1Label else p2Label}'s Turn"
                            currentPose = VenomMoodPose.IDLE
                            emitLiveEvent(VenomGamesVoiceDirector.EventType.PVP_REFEREE_MOVE, if (!currentTurnIsP1) p1Label else p2Label, idx + 1)
                        } else {
                            emitLiveEvent(VenomGamesVoiceDirector.EventType.PLAYER_MOVE, p1Label, idx + 1)
                        }
                    }
                },
                { startFreshRound(roundP1Wins >= settings.format.winsNeeded || roundP2Wins >= settings.format.winsNeeded || settings.format == MatchFormat.SINGLE) },
                { route = GamesHubRoute.LOBBY }
            )
            route == GamesHubRoute.SETTINGS -> TicTacToeSettingsView(
                settings, stats,
                { settings = it; VenomGamesStore.saveSettings(context, it) },
                { showResetStatsConfirm = true }, { route = settingsReturnRoute }
            )
        }
        if (showExitConfirm) {
            GamesModalDialog("Leave Match?", "Your current round progress will be lost. Resume playing or quit to lobby?", "Resume", { showExitConfirm = false }, "Quit Match", { showExitConfirm = false; route = GamesHubRoute.LOBBY })

        }
        if (showNakhraOverlay) {
            GamesModalDialog(
                "Venom is acting pricey!",
                "She's throwing a tiny playful nakhra. Tap Force Start to pull her straight into the match!",
                "Force Start",
                {
                    showNakhraOverlay = false
                    startFreshRound(true)
                    route = GamesHubRoute.PLAYING
                    emitLiveEvent(VenomGamesVoiceDirector.EventType.FORCE_START, p1Label)
                },
                "Maybe Later",
                { showNakhraOverlay = false; currentPose = VenomMoodPose.IDLE }
            )
        }
        if (route == GamesHubRoute.PLAYING) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xD90E1624))
                    .border(1.dp, GAMES_CYAN.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isLiveMicMuted) Color(0x33FFFFFF) else GAMES_CYAN.copy(alpha = 0.25f))
                        .clickable {
                            if (!isLiveConnected) onStartLiveVoice() else onToggleLiveMic()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (!isLiveConnected) "CONNECT" else if (isVenomSpeaking) "SPEAKING..." else if (isLiveMicMuted) "MIC MUTED" else "MIC LIVE",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (!isLiveMicMuted && isLiveConnected) GAMES_CYAN else VenomColors.TextPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (teasingTone) GAMES_VIOLET.copy(alpha = 0.28f) else Color(0x2200E676))
                        .clickable { teasingTone = !teasingTone }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (teasingTone) "TONE: TEASING" else "TONE: FRIENDLY",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.TextPrimary
                    )
                }
                if (settings.mode == GameMode.PLAYER_VS_PLAYER) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (pvpRefereeEnabled) GAMES_GOLD.copy(alpha = 0.26f) else Color(0x22FFFFFF))
                            .clickable { pvpRefereeEnabled = !pvpRefereeEnabled }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (pvpRefereeEnabled) "REF: ON" else "REF: OFF",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (pvpRefereeEnabled) GAMES_GOLD else VenomColors.TextSecondary
                        )
                    }
                }
            }
        }
        if (showResetStatsConfirm) {
            GamesModalDialog("Reset Local Stats?", "Clear saved Wins, Losses, Draws, Streak & last 15 matches?", "Reset", { stats = VenomGamesStore.resetStats(context); showResetStatsConfirm = false; onShowMessage("Local stats reset.") }, "Cancel", { showResetStatsConfirm = false })
        }
    }
}

@Composable
private fun CinematicGamesEntryOverlay() {
    val scale = remember { Animatable(0.72f) }
    val alpha = remember { Animatable(0f) }
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { alpha.animateTo(1f, tween(450)) }
        launch { scale.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow)) }
        launch { p.animateTo(1f, tween(1750, easing = FastOutSlowInEasing)) }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF060911)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f; val cy = size.height / 2f
            for (i in 0 until 24) {
                val a = (i * 15.0) * Math.PI / 180.0
                val r = 90f + 260f * p.value + (i % 3) * 38f
                drawCircle(
                    color = (if (i % 2 == 0) GAMES_CYAN else GAMES_VIOLET).copy(alpha = 1f - p.value * 0.65f),
                    radius = 3f + (i % 3) * 2f,
                    center = Offset(cx + (cos(a) * r).toFloat(), cy + (sin(a) * r).toFloat())
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.scale(scale.value).alpha(alpha.value).clip(RoundedCornerShape(32.dp))
                .background(Color(0xFF0E162B).copy(alpha = 0.90f))
                .border(1.5.dp, Brush.linearGradient(listOf(GAMES_CYAN, GAMES_VIOLET)), RoundedCornerShape(32.dp))
                .padding(horizontal = 42.dp, vertical = 34.dp)
        ) {
            Text("VENOM", fontSize = 36.sp, fontWeight = FontWeight.Black, letterSpacing = 5.sp, color = Color.White)
            Text("GAMES", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 6.sp, color = GAMES_CYAN)
        }
    }
}

@Composable
private fun GamesTopBar(title: String, onBack: () -> Unit, onSettings: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(VenomColors.GlassFill.copy(alpha = 0.8f)).border(1.dp, GAMES_CYAN.copy(alpha = 0.45f), CircleShape).clickable { onBack() }, contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_arrow_back), "Back", tint = VenomColors.TextPrimary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (onSettings != null) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(VenomColors.GlassFill.copy(alpha = 0.8f)).border(1.dp, GAMES_VIOLET.copy(alpha = 0.5f), CircleShape).clickable { onSettings() }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_settings), "Settings", tint = VenomColors.TextPrimary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun GamesLobbyView(
    stats: VenomGamesStats,
    remoteConfig: VenomGamesRemoteConfig,
    onBack: () -> Unit,
    onOpenTicTacToe: () -> Unit,
    onQuickPlayVenom: () -> Unit,
    onQuickPlayOffline: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Clean Top Bar
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF121826))
                    .border(1.dp, GAMES_CYAN.copy(alpha = 0.4f), CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Venom", color = GAMES_CYAN, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Games", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF121826))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    tint = VenomColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Option A Hero Showcase Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF10192B), Color(0xFF0B111E))
                    )
                )
                .border(
                    width = 1.4.dp,
                    brush = Brush.linearGradient(listOf(GAMES_CYAN.copy(alpha = 0.85f), GAMES_VIOLET.copy(alpha = 0.85f))),
                    shape = RoundedCornerShape(26.dp)
                )
                .padding(18.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1.1f)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(GAMES_CYAN.copy(alpha = 0.14f))
                                .border(1.dp, GAMES_CYAN.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text("● LIVE VENOM", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = GAMES_CYAN)
                        }
                        Spacer(modifier = Modifier.height(104.dp))
                        Text(
                            text = "Tic-Tac-Toe 1v1",
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Playful Live Voice • Minimax AI",
                            color = VenomColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                    Image(
                        painter = painterResource(id = R.drawable.venom_idle),
                        contentDescription = "Venom",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(168.dp)
                            .align(Alignment.CenterVertically)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.horizontalGradient(listOf(Color(0xFF00D4FF), Color(0xFF2CE8FF)))
                        )
                        .clickable(onClick = onOpenTicTacToe),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "PLAY NOW  ▸",
                        color = Color(0xFF04101B),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp
                    )
                }
            }
        }

        // 4-Column Real Stats Glass Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF0E1525))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                .padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OptionAStatTile("${stats.wins}", "WINS", GAMES_CYAN)
            OptionAStatTile("${stats.losses}", "LOSSES", Color(0xFFFF6B81))
            OptionAStatTile("${stats.draws}", "DRAWS", Color.White)
            OptionAStatTile("${stats.currentStreak}", "STREAK", GAMES_GOLD)
        }

        // Quick Modes Section
        Text(
            text = "QUICK MODES",
            color = VenomColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0E1525))
                    .border(1.dp, GAMES_CYAN.copy(alpha = 0.38f), RoundedCornerShape(18.dp))
                    .clickable(onClick = onQuickPlayVenom)
                    .padding(14.dp)
            ) {
                Column {
                    Text("vs Venom Live", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(3.dp))
                    Text("Real-time voice AI", color = GAMES_CYAN.copy(alpha = 0.9f), fontSize = 11.sp)
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0E1525))
                    .border(1.dp, GAMES_VIOLET.copy(alpha = 0.42f), RoundedCornerShape(18.dp))
                    .clickable(onClick = onQuickPlayOffline)
                    .padding(14.dp)
            ) {
                Column {
                    Text("1v1 Offline", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(3.dp))
                    Text("Pass & Play", color = GAMES_VIOLET.copy(alpha = 0.95f), fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun OptionAStatTile(value: String, label: String, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = accent, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, color = VenomColors.TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
    }
}

@Composable
private fun TicTacToeSetupView(
    settings: VenomGamesSettings, hasInternet: Boolean, onRefreshNetwork: () -> Unit,
    onUpdateSettings: (VenomGamesSettings) -> Unit, onBack: () -> Unit, onOpenSettings: () -> Unit,
    onStartMatch: () -> Unit, onSwitchToOfflinePvp: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 28.dp)) {
        GamesTopBar("Tic-Tac-Toe 1v1", onBack, onOpenSettings)
        Box(Modifier.fillMaxWidth().height(175.dp), contentAlignment = Alignment.BottomCenter) {
            Image(painterResource(R.drawable.venom_idle), "Venom Ready", contentScale = ContentScale.Fit, modifier = Modifier.height(175.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GameMode.entries.forEach { mode ->
                val sel = settings.mode == mode
                GlassGameCard(Brush.linearGradient(if (sel) listOf(GAMES_CYAN, GAMES_VIOLET) else listOf(VenomColors.GlassBorderSubtle, VenomColors.GlassBorderSubtle)), Modifier.weight(1f).clickable { onUpdateSettings(settings.copy(mode = mode)) }) {
                    Text(mode.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (sel) GAMES_CYAN else VenomColors.TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(mode.subtitle, fontSize = 11.sp, color = VenomColors.TextSecondary, lineHeight = 14.sp)
                }
            }
        }
        if (settings.mode == GameMode.PLAYER_VS_VENOM && !hasInternet) {
            GlassGameCard(Brush.linearGradient(listOf(GAMES_GOLD, VenomColors.CrimsonAccent)), Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("No Internet — Connect to Play Venom Live", style = MaterialTheme.typography.titleSmall, color = GAMES_GOLD, fontWeight = FontWeight.Bold)
                Text("Venom Live uses online voice. Switch to 1v1 Offline anytime.", style = MaterialTheme.typography.bodySmall, color = VenomColors.TextSecondary)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onRefreshNetwork) { Text("Retry", color = VenomColors.TextPrimary) }
                    Button(onClick = onSwitchToOfflinePvp, colors = ButtonDefaults.buttonColors(containerColor = GAMES_CYAN)) { Text("Switch to 1v1 Offline", color = Color(0xFF06101B), fontWeight = FontWeight.Bold) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (settings.mode == GameMode.PLAYER_VS_VENOM) {
            SelectorSection("Difficulty", TicTacToeDifficulty.entries.map { it.label }, TicTacToeDifficulty.entries.indexOf(settings.difficulty)) { onUpdateSettings(settings.copy(difficulty = TicTacToeDifficulty.entries[it])) }
        }
        SelectorSection("Format", MatchFormat.entries.map { it.label }, MatchFormat.entries.indexOf(settings.format)) { onUpdateSettings(settings.copy(format = MatchFormat.entries[it])) }
        SelectorSection("Your Symbol", listOf("X", "O"), if (settings.playerSymbol == GameMark.O) 1 else 0) { onUpdateSettings(settings.copy(playerSymbol = if (it == 1) GameMark.O else GameMark.X)) }
        Spacer(Modifier.height(18.dp))
        Button(onClick = onStartMatch, colors = ButtonDefaults.buttonColors(containerColor = GAMES_CYAN), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(54.dp)) {
            Text("Start Match", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF06101B))
        }
    }
}

@Composable
private fun TicTacToePlayView(
    settings: VenomGamesSettings, board: List<GameMark>, winningLine: List<Int>,
    p1Label: String, p2Label: String, p1Wins: Int, p2Wins: Int, draws: Int,
    currentTurnIsP1: Boolean, isVenomThinking: Boolean, roundOutcome: MatchOutcome,
    currentPose: VenomMoodPose, statusPillText: String,
    onBack: () -> Unit, onOpenSettings: () -> Unit, onCellTap: (Int) -> Unit,
    onNextRound: () -> Unit, onBackToLobby: () -> Unit
) {
    val topLabel = if (settings.mode == GameMode.PLAYER_VS_VENOM) "Venom" else "1v1 Pass & Play • Offline"
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            GamesTopBar(topLabel, onBack, onOpenSettings)
            GlassGameCard(Brush.linearGradient(listOf(GAMES_CYAN.copy(0.6f), GAMES_VIOLET.copy(0.6f))), Modifier.padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    ScoreColumn("$p1Label (${settings.playerSymbol.label})", p1Wins, GAMES_CYAN)
                    ScoreColumn("Draws", draws, VenomColors.TextPrimary)
                    ScoreColumn("$p2Label (${settings.playerSymbol.opposite().label})", p2Wins, GAMES_VIOLET)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (settings.mode == GameMode.PLAYER_VS_VENOM) {
                    Image(painterResource(venomPoseDrawable(currentPose)), "Venom", contentScale = ContentScale.Fit, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(VenomColors.GlassFill.copy(0.85f)).border(1.dp, (if (currentTurnIsP1) GAMES_CYAN else GAMES_VIOLET).copy(0.65f), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(statusPillText.ifBlank { if (currentTurnIsP1) "$p1Label's Turn" else "$p2Label's Turn" }, color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 2)
                }
            }
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().padding(horizontal = 22.dp).aspectRatio(1f).clip(RoundedCornerShape(24.dp)).background(VenomColors.GlassFill.copy(0.55f)).border(2.dp, Brush.linearGradient(listOf(GAMES_CYAN, GAMES_VIOLET)), RoundedCornerShape(24.dp)).padding(10.dp)) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in 0 until 3) {
                        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (c in 0 until 3) {
                                val idx = r * 3 + c
                                BoardCell(board[idx], idx in winningLine, roundOutcome == MatchOutcome.ONGOING && !isVenomThinking && board[idx] == GameMark.NONE, { onCellTap(idx) }, Modifier.weight(1f).fillMaxSize())
                            }
                        }
                    }
                }
                if (winningLine.size == 3) WinningStrikeLine(winningLine)
            }
            Spacer(Modifier.weight(1f))
            Text(if (settings.mode == GameMode.PLAYER_VS_VENOM) "Zero Undo • Real-time Gemini Live Voice" else "1v1 Pass & Play • Offline • Zero Undo", fontSize = 11.sp, color = VenomColors.TextMuted)
        }
        AnimatedVisibility(visible = roundOutcome != MatchOutcome.ONGOING, enter = fadeIn(tween(260)), exit = fadeOut(tween(180))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(0.62f)).padding(22.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(venomPoseDrawable(currentPose)), "Venom Result", contentScale = ContentScale.Fit, modifier = Modifier.size(165.dp))
                    GlassGameCard(Brush.linearGradient(listOf(GAMES_CYAN, GAMES_VIOLET)), Modifier.fillMaxWidth()) {
                        val headline = when (roundOutcome) {
                            MatchOutcome.PLAYER_1_WIN -> if (settings.mode == GameMode.PLAYER_VS_VENOM) "You Win!" else "$p1Label Wins!"
                            MatchOutcome.PLAYER_2_OR_VENOM_WIN -> if (settings.mode == GameMode.PLAYER_VS_VENOM) "Venom Wins!" else "$p2Label Wins!"
                            MatchOutcome.DRAW -> "Match Draw!"
                            MatchOutcome.ONGOING -> ""
                        }
                        Text(headline, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = GAMES_CYAN, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Text(statusPillText, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        Text("${settings.format.label}  •  $p1Label $p1Wins – $p2Wins $p2Label", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(16.dp))
                        val done = settings.format == MatchFormat.SINGLE || p1Wins >= settings.format.winsNeeded || p2Wins >= settings.format.winsNeeded
                        Button(onClick = onNextRound, colors = ButtonDefaults.buttonColors(containerColor = GAMES_CYAN), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Text(if (done) "Play Again" else "Next Round", color = Color(0xFF06101B), fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onBackToLobby, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().height(46.dp)) {
                            Text("Back to Lobby", color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardCell(mark: GameMark, isWinning: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val sc by animateFloatAsState(if (mark == GameMark.NONE) 0.6f else 1f, spring(0.55f, Spring.StiffnessMediumLow), label = "cellScale")
    Box(
        modifier = modifier.clip(RoundedCornerShape(16.dp))
            .background(if (isWinning) GAMES_CYAN.copy(0.22f) else VenomColors.MidnightSurface.copy(0.72f))
            .border(1.dp, if (isWinning) GAMES_CYAN else GAMES_CYAN.copy(0.28f), RoundedCornerShape(16.dp))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (mark != GameMark.NONE) {
            Text(mark.label, fontSize = 48.sp, fontWeight = FontWeight.Black, color = if (mark == GameMark.X) GAMES_CYAN else GAMES_VIOLET, modifier = Modifier.scale(sc))
        }
    }
}

@Composable
private fun WinningStrikeLine(line: List<Int>) {
    Canvas(Modifier.fillMaxSize()) {
        val cw = size.width / 3f; val ch = size.height / 3f
        val s = line.first(); val e = line.last()
        drawLine(Brush.linearGradient(listOf(GAMES_CYAN, GAMES_VIOLET)), Offset((s % 3 + 0.5f) * cw, (s / 3 + 0.5f) * ch), Offset((e % 3 + 0.5f) * cw, (e / 3 + 0.5f) * ch), 12f, StrokeCap.Round)
    }
}

@Composable
private fun TicTacToeSettingsView(settings: VenomGamesSettings, stats: VenomGamesStats, onUpdateSettings: (VenomGamesSettings) -> Unit, onRequestResetStats: () -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 32.dp)) {
        GamesTopBar("Game Settings", onBack)
        SelectorSection("Mode", GameMode.entries.map { it.title }, GameMode.entries.indexOf(settings.mode)) { onUpdateSettings(settings.copy(mode = GameMode.entries[it])) }
        SelectorSection("Difficulty", TicTacToeDifficulty.entries.map { it.label }, TicTacToeDifficulty.entries.indexOf(settings.difficulty)) { onUpdateSettings(settings.copy(difficulty = TicTacToeDifficulty.entries[it])) }
        SelectorSection("First Turn", FirstTurnOption.entries.map { it.label }, FirstTurnOption.entries.indexOf(settings.firstTurn)) { onUpdateSettings(settings.copy(firstTurn = FirstTurnOption.entries[it])) }
        SelectorSection("Format", MatchFormat.entries.map { it.label }, MatchFormat.entries.indexOf(settings.format)) { onUpdateSettings(settings.copy(format = MatchFormat.entries[it])) }
        SelectorSection("Venom Teasing Style", VenomTeasingMode.entries.map { it.label }, VenomTeasingMode.entries.indexOf(settings.teasingMode)) { onUpdateSettings(settings.copy(teasingMode = VenomTeasingMode.entries[it])) }
        GlassGameCard(Brush.linearGradient(listOf(GAMES_CYAN.copy(0.4f), GAMES_VIOLET.copy(0.4f))), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Custom PvP Names", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = VenomColors.TextPrimary)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(settings.player1Name, { onUpdateSettings(settings.copy(player1Name = it.take(18))) }, label = { Text("Player 1 Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(settings.player2Name, { onUpdateSettings(settings.copy(player2Name = it.take(18))) }, label = { Text("Player 2 Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        GlassGameCard(Brush.linearGradient(listOf(GAMES_CYAN.copy(0.4f), GAMES_VIOLET.copy(0.4f))), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SettingsToggleRow("Sound Effects (SFX)", settings.sfxEnabled) { onUpdateSettings(settings.copy(sfxEnabled = it)) }
            Text("SFX Volume: ${(settings.sfxVolume * 100).toInt()}%", fontSize = 12.sp, color = VenomColors.TextSecondary)
            Slider(settings.sfxVolume, { onUpdateSettings(settings.copy(sfxVolume = it)) }, colors = SliderDefaults.colors(thumbColor = GAMES_CYAN, activeTrackColor = GAMES_CYAN))
            SettingsToggleRow("Haptics", settings.hapticsEnabled) { onUpdateSettings(settings.copy(hapticsEnabled = it)) }
            SettingsToggleRow("Venom Live Voice (Phase 2)", settings.liveVoiceEnabled) { onUpdateSettings(settings.copy(liveVoiceEnabled = it)) }
            SettingsToggleRow("PvP Live Voice Referee (Phase 2)", settings.pvpRefereeEnabled) { onUpdateSettings(settings.copy(pvpRefereeEnabled = it)) }
        }
        GlassGameCard(Brush.linearGradient(listOf(VenomColors.CrimsonAccent.copy(0.55f), GAMES_VIOLET.copy(0.25f))), Modifier.padding(horizontal = 16.dp, vertical = 8.dp).clickable { onRequestResetStats() }) {
            Text("Reset Local Stats", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.Bold)
            Text("Current: ${stats.summaryLine()} • Best Streak ${stats.bestStreak}", fontSize = 12.sp, color = VenomColors.TextSecondary)
        }
    }
}

@Composable
private fun SelectorSection(title: String, options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    GlassGameCard(Brush.linearGradient(listOf(GAMES_CYAN.copy(0.35f), GAMES_VIOLET.copy(0.35f))), Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = VenomColors.TextPrimary)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { idx, label ->
                val sel = idx == selectedIndex
                Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (sel) GAMES_CYAN else VenomColors.GlassFillStrong.copy(0.7f)).clickable { onSelect(idx) }.padding(vertical = 9.dp, horizontal = 6.dp), contentAlignment = Alignment.Center) {
                    Text(label, fontSize = 12.sp, fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.Medium, color = if (sel) Color(0xFF06101B) else VenomColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary)
        Switch(checked, onCheckedChange, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = GAMES_CYAN))
    }
}

@Composable
private fun ScoreColumn(label: String, value: Int, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 11.sp, color = VenomColors.TextSecondary, maxLines = 1)
        Text(value.toString(), fontSize = 22.sp, fontWeight = FontWeight.Black, color = color)
    }
}

@Composable
private fun GlassGameCard(borderBrush: Brush, modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(VenomColors.GlassFill.copy(if (VenomColors.isDarkMode) 0.78f else 0.92f)).border(1.2.dp, borderBrush, RoundedCornerShape(22.dp)).padding(padding), content = content)
}

@Composable
private fun CenteredGamesStateCard(title: String, subtitle: String, badge: String? = null, badgeColor: Color = GAMES_CYAN, showLoader: Boolean = false, primaryLabel: String?, onPrimary: () -> Unit, secondaryLabel: String? = null, onSecondary: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        GlassGameCard(Brush.linearGradient(listOf(GAMES_CYAN, GAMES_VIOLET))) {
            if (showLoader) { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = GAMES_CYAN) }; Spacer(Modifier.height(14.dp)) }
            if (!badge.isNullOrBlank()) {
                Box(Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(8.dp)).background(badgeColor.copy(0.2f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text(badge, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = badgeColor)
                }; Spacer(Modifier.height(10.dp))
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = VenomColors.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            if (primaryLabel != null) {
                Spacer(Modifier.height(16.dp))
                Button(onClick = onPrimary, colors = ButtonDefaults.buttonColors(containerColor = GAMES_CYAN), modifier = Modifier.fillMaxWidth()) { Text(primaryLabel, color = Color(0xFF06101B), fontWeight = FontWeight.ExtraBold) }
            }
            if (secondaryLabel != null && onSecondary != null) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onSecondary, modifier = Modifier.fillMaxWidth()) { Text(secondaryLabel, color = VenomColors.TextPrimary) }
            }
        }
    }
}

@Composable
private fun GamesModalDialog(title: String, message: String, primaryLabel: String, onPrimary: () -> Unit, secondaryLabel: String, onSecondary: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(0.65f)).padding(28.dp), contentAlignment = Alignment.Center) {
        GlassGameCard(Brush.linearGradient(listOf(GAMES_CYAN, GAMES_VIOLET))) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = VenomColors.TextPrimary)
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextSecondary)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onSecondary, modifier = Modifier.weight(1f)) { Text(secondaryLabel, color = VenomColors.TextPrimary) }
                Button(onClick = onPrimary, colors = ButtonDefaults.buttonColors(containerColor = GAMES_CYAN), modifier = Modifier.weight(1f)) { Text(primaryLabel, color = Color(0xFF06101B), fontWeight = FontWeight.Bold) }
            }
        }
    }
}
