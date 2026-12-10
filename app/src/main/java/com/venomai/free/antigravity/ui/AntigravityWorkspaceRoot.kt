package com.venomai.free.antigravity.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.venomai.free.R
import com.venomai.free.antigravity.AntigravityAuthMode
import com.venomai.free.antigravity.AntigravityModelCatalog
import com.venomai.free.antigravity.AntigravityRoute
import com.venomai.free.antigravity.AntigravityViewModel
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.launch

@Composable
fun AntigravityWorkspaceRoot(
    onBackToVenomHome: () -> Unit,
    agViewModel: AntigravityViewModel = viewModel()
) {
    val state by agViewModel.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showModelPicker by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusBanner) {
        val msg = state.statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        agViewModel.consumeBanner()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = VenomColors.DeepSpace,
                drawerContentColor = VenomColors.TextPrimary,
                modifier = Modifier.width(300.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    // Drawer Account & Quota Summary Header
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(VenomColors.GlassFillStrong)
                            .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .clickable {
                                scope.launch { drawerState.close() }
                                agViewModel.navigate(AntigravityRoute.ACCOUNT_QUOTA)
                            }
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "ANTIGRAVITY CLI",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = VenomColors.CyanAccent,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (state.account.hasValidCredential()) state.account.authMode.label else "SIGN IN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (state.account.hasValidCredential()) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = state.account.googleName.ifBlank {
                                    state.account.googleEmail.ifBlank { "Developer Workspace" }
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = VenomColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Today: ${state.usage.totalRequestsToday} req • ${state.usage.totalTokensToday} tok",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextSecondary,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = {
                            scope.launch { drawerState.close() }
                            agViewModel.createNewSession()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.CyanAccent,
                            contentColor = VenomColors.onAccent(VenomColors.CyanAccent)
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("+ New Coding Chat", fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "WORKSPACE SECTIONS",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextMuted,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )

                    AntigravityRoute.entries.forEach { route ->
                        val selected = state.currentRoute == route
                        val badgeText = when (route) {
                            AntigravityRoute.HISTORY -> "${state.sessions.size}"
                            AntigravityRoute.PROJECTS -> "${state.projects.size}"
                            AntigravityRoute.FILES -> "${state.projectFiles.count { !it.isDirectory }}"
                            AntigravityRoute.PREVIEW -> if (state.isPreviewRunning) "LIVE" else ""
                            AntigravityRoute.ACCOUNT_QUOTA -> if (state.account.hasValidCredential()) "ON" else "!"
                            else -> ""
                        }
                        NavigationDrawerItem(
                            label = {
                                Text(
                                    text = route.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            badge = {
                                if (badgeText.isNotEmpty()) {
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (selected) VenomColors.CyanAccent else VenomColors.TextSecondary
                                    )
                                }
                            },
                            selected = selected,
                            onClick = {
                                scope.launch { drawerState.close() }
                                agViewModel.navigate(route)
                            },
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = VenomColors.CyanAccent.copy(alpha = 0.16f),
                                selectedTextColor = VenomColors.CyanAccent,
                                unselectedContainerColor = Color.Transparent,
                                unselectedTextColor = VenomColors.TextPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = VenomColors.GlassBorder)
                    Spacer(modifier = Modifier.height(10.dp))

                    TextButton(
                        onClick = {
                            scope.launch { drawerState.close() }
                            onBackToVenomHome()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("← Exit to Venom Ai", color = VenomColors.TextSecondary)
                    }
                }
            }
        }
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(VenomColors.DeepSpace.copy(alpha = 0.92f))
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_layers),
                                contentDescription = "Open Drawer",
                                tint = VenomColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(onClick = {
                            if (state.currentRoute != AntigravityRoute.CHAT) {
                                agViewModel.navigate(AntigravityRoute.CHAT)
                            } else {
                                onBackToVenomHome()
                            }
                        }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = "Back",
                                tint = VenomColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.currentRoute.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${state.activeProject?.name ?: "No Project"} • ${state.selectedModelId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.CyanAccent,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Selected Model Picker Pill
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(VenomColors.GlassFillStrong)
                                .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                                .clickable { showModelPicker = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = state.selectedModelId.removePrefix("gemini-"),
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.CyanAccent,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Auth / Account Status Pill
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    if (state.account.hasValidCredential()) VenomColors.EmeraldAccent.copy(alpha = 0.2f)
                                    else VenomColors.AmberAccent.copy(alpha = 0.2f)
                                )
                                .border(
                                    1.dp,
                                    if (state.account.hasValidCredential()) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                                    CircleShape
                                )
                                .clickable { agViewModel.navigate(AntigravityRoute.ACCOUNT_QUOTA) },
                            contentAlignment = Alignment.Center
                        ) {
                            val initial = state.account.googleName.firstOrNull()?.uppercaseChar()?.toString()
                                ?: if (state.account.authMode == AntigravityAuthMode.FREE_API_KEY) "K" else "!"
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (state.account.hasValidCredential()) VenomColors.EmeraldAccent else VenomColors.AmberAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding()
            ) {
                when (state.currentRoute) {
                    AntigravityRoute.CHAT -> AntigravityChatScreen(state = state, viewModel = agViewModel)
                    AntigravityRoute.HISTORY -> AntigravityHistoryScreen(state = state, viewModel = agViewModel)
                    AntigravityRoute.PROJECTS -> AntigravityProjectsScreen(state = state, viewModel = agViewModel)
                    AntigravityRoute.TERMINAL -> AntigravityTerminalScreen(state = state, viewModel = agViewModel)
                    AntigravityRoute.FILES -> AntigravityFilesEditorScreen(state = state, viewModel = agViewModel)
                    AntigravityRoute.PREVIEW -> AntigravityPreviewScreen(state = state, viewModel = agViewModel)
                    AntigravityRoute.ACCOUNT_QUOTA -> AntigravityAccountQuotaScreen(state = state, viewModel = agViewModel)
                    AntigravityRoute.PERMISSIONS_CONFIG -> AntigravityPermissionsConfigScreen(state = state, viewModel = agViewModel)
                }
            }
        }
    }

    if (showModelPicker) {
        AlertDialog(
            onDismissRequest = { showModelPicker = false },
            containerColor = VenomColors.DeepSpace,
            title = {
                Text(
                    "Select Free Antigravity Model",
                    color = VenomColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AntigravityModelCatalog.models.forEach { m ->
                        val selected = m.id == state.selectedModelId
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) VenomColors.CyanAccent.copy(alpha = 0.16f) else VenomColors.GlassFillStrong)
                                .border(
                                    1.dp,
                                    if (selected) VenomColors.CyanAccent else VenomColors.GlassBorder,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    agViewModel.selectModel(m.id)
                                    showModelPicker = false
                                }
                                .padding(10.dp)
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = m.displayName,
                                        color = VenomColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = m.providerLabel,
                                        color = VenomColors.EmeraldAccent,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                Text(
                                    text = m.freeQuotaNote,
                                    color = VenomColors.TextSecondary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModelPicker = false }) {
                    Text("Close", color = VenomColors.CyanAccent)
                }
            }
        )
    }
}
