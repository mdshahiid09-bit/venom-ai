package com.venomai.free.jarvishud

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.storage.AppStoragePermissions
import com.venomai.free.data.tools.DeviceDiagnosticsAnalyzer
import com.venomai.free.data.tools.VenomNotificationListenerService

/**
 * Dedicated Smoked-Obsidian Holographic Studio inside Venom Lab for the JARVIS HUD V3.
 * Features:
 * - True full-bleed #02060F cyan-violet obsidian cockpit matching the live floating HUD.
 * - Built-in real Web Image Search tester (verifies real Wikipedia/publisher images instantly).
 * - 3-Tab Switcher: Live Grid (2x3 real data) | Spotlight (launch any HUD panel) | Controls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JarvisHudStudioScreen(
    isPaidPlan: Boolean,
    onShowMessage: (String) -> Unit,
    onOpenUpgrade: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        JarvisHudRepository.init(context)
        JarvisHudOverlayController.setPaidPlan(isPaidPlan)
        JarvisHudOverlayController.refreshLiveData(context, includeLocationAndWeather = true)
    }

    val config by JarvisHudRepository.configFlow.collectAsState()
    val webIntel by JarvisHudRepository.webIntelFlow.collectAsState()
    val weather by JarvisHudRepository.weatherFlow.collectAsState()
    val location by JarvisHudRepository.locationFlow.collectAsState()
    val telemetry by JarvisHudRepository.telemetryFlow.collectAsState()
    val comm by JarvisHudRepository.commFlow.collectAsState()
    val missionSteps by JarvisHudRepository.missionStepsFlow.collectAsState()
    val phase by JarvisHudRepository.assistantPhaseFlow.collectAsState()
    val theme = config.resolvedTheme(isPaidPlan)
    val primary = Color(theme.primaryHex)
    val secondary = Color(theme.secondaryHex)
    val accent = Color(theme.accentHex)
    val glassColor = Color(theme.glassHex)

    val canOverlay = JarvisHudOverlayController.canDrawOverlay(context)
    val hasLocation = JarvisHudLiveDataEngine.hasLocationPermission(context)
    val hasNotifAccess = VenomNotificationListenerService.isNotificationAccessEnabled(context)
    val hasAllFiles = DeviceDiagnosticsAnalyzer.hasExternalScanPermission(context)

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Live Grid, 1 = Spotlight, 2 = Controls
    var testQuery by remember { mutableStateOf("") }
    var isSearchingTest by remember { mutableStateOf(false) }

    val inf = rememberInfiniteTransition(label = "jarvis_studio_v3")
    val reactorAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Restart),
        label = "studio_angle"
    )
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "studio_pulse"
    )

    val runWebPreview: (Boolean) -> Unit = { launchFull ->
        val q = testQuery.trim()
        if (q.length < 2) {
            onShowMessage("Type a topic like \"Narendra Modi\" or \"SpaceX Starship\".")
        } else {
            isSearchingTest = true
            JarvisHudOverlayController.triggerLiveWebSearchPreview(
                context = context,
                query = q,
                launchFullOverlay = launchFull
            ) { _, msg ->
                isSearchingTest = false
                onShowMessage(msg)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF01040B), Color(0xFF040D1E), Color(0xFF02060F))
                )
            )
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(listOf(primary.copy(alpha = 0.14f), Color.Transparent)),
                    radius = size.width * 0.78f,
                    center = Offset(size.width * 0.15f, size.height * 0.12f)
                )
                drawCircle(
                    Brush.radialGradient(listOf(secondary.copy(alpha = 0.14f), Color.Transparent)),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.88f, size.height * 0.68f)
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Custom Smoked-Obsidian Cockpit Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0x8807162B))
                        .border(1.dp, primary.copy(alpha = 0.48f), CircleShape)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_arrow_back), "Back", tint = Color(0xFFF4F9FF), modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "JARVIS HUD STUDIO",
                        color = Color(0xFFF4F9FF),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.2.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "MARK III // HOLOGRAPHIC CORE",
                        color = accent,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp,
                        maxLines = 1
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x77051326))
                        .border(0.9.dp, (if (config.hudEnabled && canOverlay) Color(0xFF10F5A0) else Color(0xFFFFB300)).copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (config.hudEnabled && canOverlay) Color(0xFF10F5A0) else Color(0xFFFFB300))
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (config.hudEnabled && canOverlay) "ONLINE" else "STANDBY",
                        color = Color(0xFFF4F9FF),
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Hero Master Control Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, 0.90f, cutCornerDp = 16.dp, drawBrackets = true)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArcReactorVEmblemCore(
                        size = 62.dp,
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        rotationAngleDeg = if (config.hudEnabled) reactorAngle else 0f,
                        pulse = pulse,
                        showAzimuthDials = false,
                        showParticles = false
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Holographic Projection",
                            color = Color(0xFFF4F9FF),
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                !config.hudEnabled -> "OFF — floating overlay disabled"
                                !canOverlay -> "Tap Allow Overlay to project HUD"
                                else -> "${config.displayMode.label} • ${theme.label}"
                            },
                            color = if (config.hudEnabled && canOverlay) accent else Color(0xFFFFB300),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = config.hudEnabled,
                        onCheckedChange = { enabled ->
                            JarvisHudRepository.setEnabled(enabled)
                            onShowMessage(if (enabled) "JARVIS Holographic HUD enabled." else "JARVIS Holographic HUD turned off.")
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF02060F),
                            checkedTrackColor = primary,
                            uncheckedTrackColor = Color(0xFF142238)
                        )
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (!canOverlay) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                                onShowMessage("Enable 'Display over other apps' to project the HUD.")
                            } else {
                                JarvisHudRepository.setEnabled(true)
                                JarvisHudOverlayController.launchFullScreenHud(context, spotlight = null)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = Color(0xFF02060F)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(painterResource(R.drawable.ic_layers), null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (canOverlay) "Launch Full HUD" else "Allow Overlay", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            JarvisHudOverlayController.dismiss("studio_hide")
                            JarvisHudOverlayController.refreshLiveData(context, includeLocationAndWeather = true)
                            onShowMessage("Live sensors & telemetry refreshed.")
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(painterResource(R.drawable.ic_refresh), null, tint = accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sync", color = Color(0xFFF4F9FF), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }

            // Built-In Real Web Image Search Tester
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .jarvisGlassFrame(primary, secondary, accent, glassColor, 0.88f, cutCornerDp = 14.dp, drawBrackets = false)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "LIVE WEB IMAGE TESTER",
                    color = accent,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                OutlinedTextField(
                    value = testQuery,
                    onValueChange = { testQuery = it },
                    placeholder = { Text("e.g. Prime Minister of India, Taj Mahal, Starship", color = Color(0xFF6B88A6), fontSize = 12.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runWebPreview(false) }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color(0xFFF4F9FF),
                        unfocusedTextColor = Color(0xFFDCECFB),
                        focusedBorderColor = primary,
                        unfocusedBorderColor = primary.copy(alpha = 0.35f),
                        cursorColor = primary,
                        focusedContainerColor = Color(0x88041022),
                        unfocusedContainerColor = Color(0x66041022)
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { runWebPreview(false) },
                        enabled = !isSearchingTest,
                        colors = ButtonDefaults.buttonColors(containerColor = secondary.copy(alpha = 0.9f), contentColor = Color(0xFFF4F9FF)),
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(painterResource(R.drawable.ic_image), null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (isSearchingTest) "Fetching..." else "Fetch Real Image", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { runWebPreview(true) },
                        enabled = !isSearchingTest && canOverlay,
                        shape = RoundedCornerShape(9.dp)
                    ) {
                        Icon(painterResource(R.drawable.ic_spark), null, tint = accent, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Project", color = Color(0xFFF4F9FF), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }

            // 3-Tab Holographic Switcher: Live Grid | Spotlight | Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xAA051224))
                    .border(1.dp, primary.copy(alpha = 0.32f), RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Live Grid", "Spotlight", "Controls").forEachIndexed { idx, label ->
                    val active = selectedTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                if (active) Brush.horizontalGradient(listOf(primary.copy(alpha = 0.32f), secondary.copy(alpha = 0.34f)))
                                else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                            )
                            .border(
                                width = if (active) 1.dp else 0.dp,
                                color = if (active) primary.copy(alpha = 0.85f) else Color.Transparent,
                                shape = RoundedCornerShape(9.dp)
                            )
                            .clickable { selectedTab = idx }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label.uppercase(),
                            color = if (active) Color(0xFFF4F9FF) else Color(0xFF7B98B7),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.8.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            when (selectedTab) {
                0 -> {
                    // Live 2x3 Holographic Component Grid (real data + real thumbnails)
                    JarvisComponentGridContent(
                        theme = theme,
                        glassOpacity = config.glassOpacity.coerceAtLeast(0.88f),
                        webIntel = webIntel,
                        weather = weather,
                        location = location,
                        telemetry = telemetry,
                        comm = comm,
                        missionSteps = missionSteps,
                        voiceLevelProvider = {
                            val live = JarvisHudOverlayController.getCurrentVoiceLevel()
                            if (phase != JarvisAssistantPhase.IDLE) live else {
                                val t = (System.currentTimeMillis() % 2400L) / 2400.0
                                (0.20f + 0.14f * kotlin.math.abs(kotlin.math.sin(t * Math.PI * 2.0)).toFloat())
                            }
                        },
                        onOpenUrl = { url ->
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    )

                    // Obsidian Live Sensor Connections Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .jarvisGlassFrame(primary, secondary, accent, glassColor, 0.90f, cutCornerDp = 14.dp, drawBrackets = false)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("SENSOR & PERMISSION LINKS", color = accent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
                        SensorStatusRow("Draw Over Other Apps", canOverlay) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                        SensorStatusRow("GPS Location & Live Weather", hasLocation) {
                            onShowMessage("Grant Location in Permission Manager to unlock live GPS & weather.")
                        }
                        SensorStatusRow("Notification Access (Comm HUD)", hasNotifAccess) {
                            runCatching {
                                context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                        SensorStatusRow("All Files Access (Full Storage Scan)", hasAllFiles) {
                            runCatching { context.startActivity(AppStoragePermissions.createAllFilesAccessIntent(context)) }
                                .onFailure { onShowMessage("Open Permission Manager to grant Storage Access.") }
                        }
                    }
                }

                1 -> {
                    // Quick Spotlight Launcher Deck
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .jarvisGlassFrame(primary, secondary, accent, glassColor, 0.90f, cutCornerDp = 14.dp, drawBrackets = true)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Text("SPOTLIGHT PROJECTION DECK", color = accent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
                        Text("Tap any mode below to launch the full-screen HUD straight into that holographic panel.", color = Color(0xFFA7C2DC), fontSize = 11.5.sp)
                        val modes = listOf(
                            Triple(null, "CORE REACTOR", "Full 244dp V-Reactor & horizon telemetry"),
                            Triple(JarvisHudCardType.WEB_SEARCH, "WEB INTELLIGENCE", "16:9 real photo hero + verified sources"),
                            Triple(JarvisHudCardType.LOCATION, "LOCATION RADAR", "188dp dot-matrix globe + GPS leader line"),
                            Triple(JarvisHudCardType.SYSTEM_INFO, "SYSTEM & THERMAL", "Battery, temp, RAM, storage GB & ping"),
                            Triple(JarvisHudCardType.WEATHER, "ATMOSPHERIC WX", "Night-aware glyph & 4-hour forecast")
                        )
                        modes.forEach { (spotType, title, desc) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x66071A32))
                                    .border(0.9.dp, primary.copy(alpha = 0.42f), RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (!canOverlay) {
                                            onShowMessage("Enable 'Display over other apps' first.")
                                        } else {
                                            JarvisHudRepository.setEnabled(true)
                                            if (spotType == null) JarvisHudRepository.setSpotlightOverride(null)
                                            JarvisHudOverlayController.launchFullScreenHud(context, spotlight = spotType)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, color = Color(0xFFF4F9FF), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                                    Text(desc, color = Color(0xFF9EB8D4), fontSize = 10.5.sp)
                                }
                                Icon(painterResource(R.drawable.ic_chevron_right), null, tint = accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    // Live Inline Preview of latest fetched Web Intelligence card
                    WebIntelSpotlightPanel(
                        card = webIntel,
                        primary = primary,
                        secondary = secondary,
                        accent = accent,
                        glassColor = glassColor,
                        glassOpacity = 0.90f,
                        pulse = pulse,
                        sweep = -1f,
                        onOpenUrl = { url ->
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    )
                }

                else -> {
                    // Display Mode Selector
                    ObsidianPanel(primary, secondary, accent, glassColor, "DISPLAY MODE") {
                        JarvisHudDisplayMode.entries.forEach { mode ->
                            val selected = config.displayMode == mode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) primary.copy(alpha = 0.16f) else Color(0x44061528))
                                    .border(1.dp, if (selected) primary else primary.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                                    .clickable { JarvisHudRepository.updateConfig { it.copy(displayMode = mode) } }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mode.label, color = Color(0xFFF4F9FF), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Text(mode.subtitle, color = Color(0xFF9EB8D4), fontSize = 10.5.sp)
                                }
                                if (selected) {
                                    Icon(painterResource(R.drawable.ic_check), null, tint = primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    // Lighting Palette Selector
                    ObsidianPanel(primary, secondary, accent, glassColor, "LIGHTING PALETTE") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            JarvisHudThemePreset.entries.forEach { preset ->
                                val locked = preset.isPaid && !isPaidPlan
                                val selected = theme.id == preset.id
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (selected) Color(preset.primaryHex).copy(alpha = 0.24f) else Color(0x66061528))
                                        .border(1.dp, if (selected) Color(preset.primaryHex) else Color(preset.primaryHex).copy(alpha = 0.30f), RoundedCornerShape(999.dp))
                                        .clickable {
                                            if (locked) {
                                                onShowMessage("${preset.label} requires an active PRO or MAX plan.")
                                                onOpenUpgrade()
                                            } else {
                                                JarvisHudRepository.updateConfig { it.copy(themeId = preset.id) }
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(preset.primaryHex), Color(preset.secondaryHex)))))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (locked) "${preset.label} (PRO)" else preset.label,
                                        color = Color(0xFFF4F9FF),
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Auto-Display Voice Modules
                    ObsidianPanel(primary, secondary, accent, glassColor, "AUTO-DISPLAY MODULES") {
                        HudToggleRow("Show Over Other Apps", "Project HUD when Venom runs in background", config.showOverOtherApps, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(showOverOtherApps = v) }
                        }
                        HudToggleRow("AI Voice Responses", "Auto-display live assistant replies", config.showAiResponses, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(showAiResponses = v) }
                        }
                        HudToggleRow("Web Search Intel", "Grounded results, real images & sources", config.showWebSearchCards, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(showWebSearchCards = v) }
                        }
                        HudToggleRow("Weather Live HUD", "Real GPS temperature & 4-hour forecast", config.showWeatherCards, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(showWeatherCards = v) }
                        }
                        HudToggleRow("Location Radar Globe", "3D dot-matrix Earth & GPS coordinates", config.showLocationCards, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(showLocationCards = v) }
                        }
                        HudToggleRow("System & Thermal Gauges", "Battery, temp, RAM, storage & ping", config.showSystemCards, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(showSystemCards = v) }
                        }
                        HudToggleRow("Communication HUD", "Safe incoming notification preview", config.showCommCards, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(showCommCards = v) }
                        }
                        HudToggleRow("Mission Execution Steps", "Live DONE / ACTIVE step tracker", config.showMissionCards, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(showMissionCards = v) }
                        }
                    }

                    // Optical Glass & FX
                    ObsidianPanel(primary, secondary, accent, glassColor, "OPTICAL GLASS & 3D FX") {
                        Text("Glass Opacity: ${(config.glassOpacity * 100).toInt()}%", color = Color(0xFFC7DAED), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        Slider(
                            value = config.glassOpacity,
                            onValueChange = { v -> JarvisHudRepository.updateConfig { it.copy(glassOpacity = v) } },
                            valueRange = 0.65f..0.96f,
                            colors = SliderDefaults.colors(thumbColor = primary, activeTrackColor = primary)
                        )
                        Text("Card Scale: ${(config.cardScale * 100).toInt()}%", color = Color(0xFFC7DAED), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        Slider(
                            value = config.cardScale,
                            onValueChange = { v -> JarvisHudRepository.updateConfig { it.copy(cardScale = v) } },
                            valueRange = 0.85f..1.15f,
                            colors = SliderDefaults.colors(thumbColor = secondary, activeTrackColor = secondary)
                        )
                        Text(
                            text = if (config.autoFadeSeconds <= 0) "Auto-Fade: Stay Open (Manual Close)" else "Auto-Fade Delay: ${config.autoFadeSeconds}s",
                            color = Color(0xFFC7DAED),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Slider(
                            value = config.autoFadeSeconds.toFloat(),
                            onValueChange = { v -> JarvisHudRepository.updateConfig { it.copy(autoFadeSeconds = if (v < 3.5f) 0 else v.toInt()) } },
                            valueRange = 0f..20f,
                            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                        )
                        HudToggleRow("3D Arc Reactor FX", "Multi-ring V emblem & rotating ticks", config.arcReactorFxEnabled, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(arcReactorFxEnabled = v) }
                        }
                        HudToggleRow("Floating Micro-Particles", "Ambient cyan/violet particle emitters", config.particlesEnabled, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(particlesEnabled = v) }
                        }
                        HudToggleRow("Scanline & L-Brackets", "Chamfered HUD brackets & sweep sheen", config.scanlineAndBracketsEnabled, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(scanlineAndBracketsEnabled = v) }
                        }
                        HudToggleRow("Voice-Synced Glow", "React border & rings to live audio level", config.voiceSyncedGlowEnabled, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(voiceSyncedGlowEnabled = v) }
                        }
                        HudToggleRow("Pause on Thermal Warning", "Auto-hide HUD if device gets too warm", config.pauseOnThermalWarning, primary) { v ->
                            JarvisHudRepository.updateConfig { it.copy(pauseOnThermalWarning = v) }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            JarvisHudRepository.resetDefaults()
                            onShowMessage("JARVIS HUD settings reset to defaults.")
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Reset HUD Defaults", color = Color(0xFFF4F9FF), fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun ObsidianPanel(
    primary: Color,
    secondary: Color,
    accent: Color,
    glassColor: Color,
    header: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .jarvisGlassFrame(primary, secondary, accent, glassColor, 0.90f, cutCornerDp = 14.dp, drawBrackets = false)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = header,
            color = accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.sp
        )
        content()
    }
}

@Composable
private fun HudToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    primary: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color(0xFFF4F9FF), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Color(0xFF9EB8D4), fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF02060F),
                checkedTrackColor = primary,
                uncheckedTrackColor = Color(0xFF142238)
            )
        )
    }
}

@Composable
private fun SensorStatusRow(
    label: String,
    granted: Boolean,
    onTap: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x44061528))
            .clickable { onTap() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (granted) Color(0xFF10F5A0) else Color(0xFFFFB300))
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = Color(0xFFF4F9FF),
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (granted) "GRANTED" else "ENABLE",
            color = if (granted) Color(0xFF10F5A0) else Color(0xFFFFB300),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace
        )
    }
}
