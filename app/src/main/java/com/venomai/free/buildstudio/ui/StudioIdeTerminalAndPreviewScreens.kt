package com.venomai.free.buildstudio.ui

import android.annotation.SuppressLint
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.venomai.free.buildstudio.terminal.PersistentTerminalSessionUi
import com.venomai.free.buildstudio.web.LocalServerState
import com.venomai.free.ui.theme.BuildStudioPalette
import com.venomai.free.ui.theme.VenomColors

/**
 * F. Dedicated Multi-Session Persistent Shell Terminal Screen.
 */
@Composable
fun StudioPersistentTerminalScreen(
    sessions: List<PersistentTerminalSessionUi>,
    activeSessionId: String?,
    palette: BuildStudioPalette,
    onCreateSession: () -> Unit,
    onSelectSession: (String) -> Unit,
    onCloseSession: (String) -> Unit,
    onRunCommand: (sessionId: String, cmd: String) -> Unit,
    onStopProcess: (sessionId: String) -> Unit,
    onRestartSession: (sessionId: String) -> Unit,
    onClearSession: (sessionId: String) -> Unit
) {
    val active = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
    var cmdInput by remember(active?.id) { mutableStateOf("") }
    var historyCursor by remember(active?.id, active?.commandHistory?.size) { mutableIntStateOf(-1) }
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    LaunchedEffect(active?.lines?.size) {
        val count = active?.lines?.size ?: 0
        if (count > 0) {
            listState.animateScrollToItem(count - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Session Tabs Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            sessions.forEach { sess ->
                val isSel = sess.id == active?.id
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSel) palette.primary.copy(alpha = 0.2f) else palette.surfaceElevated,
                    border = BorderStroke(1.dp, if (isSel) palette.primary else palette.border),
                    modifier = Modifier.clickable { onSelectSession(sess.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (sess.isAlive) "●" else "○",
                            fontSize = 10.sp,
                            color = if (sess.isAlive) Color(0xFF34D399) else Color(0xFF94A3B8)
                        )
                        Text(
                            text = sess.title,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSel) palette.primary else palette.textPrimary
                        )
                        if (sessions.size > 1) {
                            Text(
                                text = "×",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                modifier = Modifier.clickable { onCloseSession(sess.id) }
                            )
                        }
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.primary.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.45f)),
                modifier = Modifier.clickable { onCreateSession() }
            ) {
                Text(
                    "+ Session",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // Control Bar (Working Dir + Exit Code + Stop / Restart / Copy / Clear)
        if (active != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF161B22),
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Text(
                        text = "cwd: ${active.workingDirPath.substringAfterLast('/')}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = Color(0xFF79C0FF),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
                active.lastExitCode?.let { code ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (code == 0) Color(0x2634D399) else Color(0x26FB7185)
                    ) {
                        Text(
                            text = "exit $code",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = if (code == 0) Color(0xFF34D399) else Color(0xFFFB7185),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable { onStopProcess(active.id) }
                ) {
                    Text("Stop", style = MaterialTheme.typography.labelSmall, color = palette.danger, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable { onRestartSession(active.id) }
                ) {
                    Text("Restart", style = MaterialTheme.typography.labelSmall, color = palette.warning, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable {
                        val dump = active.lines.joinToString("\n") { it.text }
                        clipboard.setText(AnnotatedString(dump))
                    }
                ) {
                    Text("Copy", style = MaterialTheme.typography.labelSmall, color = palette.secondary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable { onClearSession(active.id) }
                ) {
                    Text("Clear", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                }
            }

            // Live Console Stream
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0A0E14),
                border = BorderStroke(1.dp, palette.border)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(active.lines, key = { it.id }) { line ->
                        Text(
                            text = line.text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontWeight = if (line.isCommand) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                line.isCommand -> Color(0xFF34D399)
                                line.isError -> Color(0xFFFB7185)
                                line.isSystem -> Color(0xFF79C0FF)
                                else -> Color(0xFFE6EDF3)
                            }
                        )
                    }
                }
            }

            // Quick commands + History arrows
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("ls -la", "tree", "pwd", "help").forEach { q ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF161B22),
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.clickable { onRunCommand(active.id, q) }
                    ) {
                        Text("$ $q", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFF93C5FD), modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                    }
                }
                if (active.commandHistory.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.clickable {
                            val hist = active.commandHistory
                            val nextIdx = if (historyCursor < 0) hist.lastIndex else (historyCursor - 1).coerceAtLeast(0)
                            historyCursor = nextIdx
                            cmdInput = hist[nextIdx]
                        }
                    ) {
                        Text("↑ Hist", style = MaterialTheme.typography.labelSmall, color = palette.textPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                    }
                }
            }

            // Interactive Prompt Bar
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF0D1117),
                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("$", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Color(0xFF34D399))
                    Box(modifier = Modifier.weight(1f)) {
                        if (cmdInput.isEmpty()) {
                            Text(
                                text = "Run shell command (ls, cat, mv, node -v, npm ...)...",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = Color(0xFF6E7681),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = cmdInput,
                            onValueChange = { cmdInput = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                color = Color(0xFFE6EDF3)
                            ),
                            cursorBrush = SolidColor(Color(0xFF34D399)),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Button(
                        onClick = {
                            val clean = cmdInput.trim()
                            if (clean.isNotEmpty()) {
                                onRunCommand(active.id, clean)
                                cmdInput = ""
                                historyCursor = -1
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VenomColors.onAccent(palette.primary)
                        )
                    ) {
                        Text("Run", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

private enum class PreviewViewport(val label: String) {
    MOBILE("Mobile"),
    TABLET("Tablet"),
    DESKTOP("Desktop")
}

/**
 * G. Dedicated Real Live Preview Screen connected directly to LocalWebsiteServer (127.0.0.1:<port>)
 * with real JS runtime console error capture, responsive viewport switcher, and 1-tap AI Fix.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StudioLivePreviewIdeScreen(
    projectName: String?,
    hasIndexHtml: Boolean,
    serverState: LocalServerState,
    palette: BuildStudioPalette,
    onStartServer: () -> Unit,
    onRestartServer: () -> Unit,
    onStopServer: () -> Unit,
    onOpenChrome: (String) -> Unit,
    onAskAiToFixError: (String) -> Unit,
    onAskAiToBuildReact: () -> Unit
) {
    var viewport by remember { mutableStateOf(PreviewViewport.MOBILE) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val runtimeErrors = remember { mutableStateListOf<String>() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Server Control & Viewport Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (serverState.isRunning) palette.success.copy(alpha = 0.16f) else palette.surfaceElevated,
                border = BorderStroke(1.dp, if (serverState.isRunning) palette.success else palette.border)
            ) {
                Text(
                    text = if (serverState.isRunning) "● ${serverState.url}" else "○ Server Stopped",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = if (serverState.isRunning) palette.success else palette.textSecondary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
            if (!serverState.isRunning) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.success,
                    modifier = Modifier.clickable { onStartServer() }
                ) {
                    Text("▶ Start Server", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = VenomColors.onAccent(palette.success), modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable {
                        runtimeErrors.clear()
                        reloadNonce++
                    }
                ) {
                    Text("↻ Reload", style = MaterialTheme.typography.labelSmall, color = palette.textPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable { onRestartServer() }
                ) {
                    Text("Restart", style = MaterialTheme.typography.labelSmall, color = palette.warning, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable { onStopServer() }
                ) {
                    Text("Stop", style = MaterialTheme.typography.labelSmall, color = palette.danger, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.primary,
                    modifier = Modifier.clickable { onOpenChrome(serverState.url) }
                ) {
                    Text("Chrome", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = VenomColors.onAccent(palette.primary), modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
            }
        }

        // Responsive Viewport Switcher
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PreviewViewport.entries.forEach { vp ->
                val sel = viewport == vp
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (sel) palette.primary.copy(alpha = 0.2f) else palette.surfaceElevated,
                    border = BorderStroke(1.dp, if (sel) palette.primary else palette.border),
                    modifier = Modifier.clickable { viewport = vp }
                ) {
                    Text(
                        vp.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (sel) palette.primary else palette.textSecondary,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Main Preview Canvas (Never shows a fake preview when server isn't running!)
        if (!hasIndexHtml) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("No Runnable Web/React Entry Found", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "The active workspace '${projectName ?: "None"}' does not contain an index.html file yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onAskAiToBuildReact,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VenomColors.onAccent(palette.primary))
                    ) { Text("Build React App with AI") }
                }
            }
        } else if (!serverState.isRunning || serverState.url.isBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Development Server Not Running", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        serverState.errorMessage ?: "Start the real localhost HTTP server (127.0.0.1) to render '${projectName ?: "workspace"}' live.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onStartServer,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.success, contentColor = VenomColors.onAccent(palette.success))
                    ) { Text("▶ Start Localhost Server") }
                }
            }
        } else {
            val previewFraction = when (viewport) {
                PreviewViewport.MOBILE -> 1f
                PreviewViewport.TABLET -> 0.92f
                PreviewViewport.DESKTOP -> 1f
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(previewFraction)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.databaseEnabled = true
                                settings.allowFileAccess = true
                                settings.allowContentAccess = true
                                settings.javaScriptCanOpenWindowsAutomatically = true
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                webViewClient = object : WebViewClient() {
                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        val msg = "Load error: ${error?.description} (${request?.url})"
                                        if (runtimeErrors.lastOrNull() != msg) runtimeErrors.add(msg)
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                                        if (cm != null && cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                            val err = "${cm.sourceId()?.substringAfterLast('/')}:${cm.lineNumber()} — ${cm.message()}"
                                            if (runtimeErrors.lastOrNull() != err) runtimeErrors.add(err)
                                        }
                                        return super.onConsoleMessage(cm)
                                    }
                                }
                            }
                        },
                        update = { webView ->
                            val desktopUa = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                            webView.settings.userAgentString = if (viewport == PreviewViewport.DESKTOP) desktopUa else null
                            val key = "${serverState.url}_${viewport.name}_$reloadNonce"
                            if (webView.tag != key) {
                                webView.tag = key
                                runtimeErrors.clear()
                                webView.loadUrl(serverState.url)
                            }
                        }
                    )
                }
            }
        }

        // Real Runtime Error Reporting Panel
        if (runtimeErrors.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF1F0D14),
                border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "⚠ Runtime Errors (${runtimeErrors.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.danger,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Ask AI to Fix",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    onAskAiToFixError(runtimeErrors.takeLast(5).joinToString("\n"))
                                }
                            )
                            Text(
                                "Clear",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                modifier = Modifier.clickable { runtimeErrors.clear() }
                            )
                        }
                    }
                    runtimeErrors.takeLast(3).forEach { err ->
                        Text(err, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFFFDA4AF), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
