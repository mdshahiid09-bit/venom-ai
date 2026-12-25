package com.venomai.free.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.venomai.free.R
import com.venomai.free.taskagent.AgyWebsiteBuilderEngine
import com.venomai.free.taskagent.WebsiteBuilderHelper
import com.venomai.free.taskagent.WebsiteProjectExporter
import com.venomai.free.taskagent.WebsiteTechStack
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.launch
import java.io.File

/**
 * Sleek theme-native Live Preview Card in chat with:
 * - Tech stack badge + verified quality status pill
 * - One-tap Fullscreen In-App WebView Preview
 * - Download / Share complete project ZIP
 * - View Source / Code diff
 * - Save as Deploy-Ready package (GitHub Pages / Netlify / Vercel guide)
 * - Copy Link / Open External / Stop localhost server
 */
@Composable
fun WebsiteLivePreviewCard(
    previewUrl: String,
    projectDirPath: String?,
    onOpenFullscreenPreview: (urlOrFileUri: String, title: String) -> Unit,
    onViewSource: (indexFilePath: String) -> Unit,
    onFeedback: (String) -> Unit,
    onStopServer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val projectDir = remember(projectDirPath) {
        projectDirPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.isDirectory }
    }
    val hasPkgJson = remember(projectDir) { projectDir != null && File(projectDir, "package.json").exists() }
    val techStack = if (hasPkgJson) WebsiteTechStack.REACT_VITE_TAILWIND else WebsiteTechStack.STATIC_HTML
    val qualityReport = remember(projectDir) {
        projectDir?.let { AgyWebsiteBuilderEngine.validateWebsiteProject(it) }
    }
    val verifiedRoot = remember(projectDir) {
        projectDir?.let { WebsiteBuilderHelper.resolveVerifiedPreviewRoot(it) }
    }
    val indexFile = remember(verifiedRoot) {
        verifiedRoot?.let { File(it, "index.html") }?.takeIf { it.exists() }
    }
    val resolvedPreviewUri = previewUrl.ifBlank {
        indexFile?.let { "file://${it.absolutePath}" }.orEmpty()
    }
    val titleLabel = projectDir?.name?.ifBlank { "Website Preview" } ?: "Website Preview"
    var showDeployGuide by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(VenomColors.MidnightSurface)
            .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(VenomColors.EmeraldAccent)
                )
                Text(
                    text = if (previewUrl.isNotBlank()) "LIVE PREVIEW" else "WEBSITE READY",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.EmeraldAccent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = techStack.badge,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = VenomColors.CyanAccent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
            if (qualityReport != null) {
                val badgeColor = if (qualityReport.passed) VenomColors.EmeraldAccent else VenomColors.AmberAccent
                Text(
                    text = if (qualityReport.passed) "Checked ✓" else "${qualityReport.issues.count { it.severity == "ERROR" }} issue(s)",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = badgeColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (resolvedPreviewUri.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(VenomColors.GlassFillStrong)
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Text(
                    text = previewUrl.ifBlank { projectDir?.absolutePath.orEmpty() },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = VenomColors.CyanAccent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Primary action row: Preview (In-App WebView), View Source, Share ZIP, Deploy Kit
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (resolvedPreviewUri.isNotBlank()) {
                PreviewChipButton(
                    label = "Preview",
                    bg = VenomColors.CyanAccent,
                    fg = VenomColors.onAccent(VenomColors.CyanAccent),
                    onClick = { onOpenFullscreenPreview(resolvedPreviewUri, titleLabel) }
                )
            }
            if (indexFile != null) {
                PreviewChipButton(
                    label = "View Source",
                    bg = VenomColors.GlassFillStrong,
                    fg = VenomColors.TextPrimary,
                    onClick = { onViewSource(indexFile.absolutePath) }
                )
            }
            if (projectDir != null) {
                PreviewChipButton(
                    label = "ZIP / Share",
                    bg = VenomColors.VioletAccent.copy(alpha = 0.20f),
                    fg = VenomColors.TextPrimary,
                    onClick = {
                        scope.launch {
                            WebsiteProjectExporter.exportProjectZip(ctx, projectDir, includeDeployGuide = false)
                                .onSuccess { zip ->
                                    WebsiteProjectExporter.shareZip(ctx, zip)
                                        .onFailure { onFeedback("Share failed: ${it.message}") }
                                }
                                .onFailure { onFeedback("ZIP export failed: ${it.message}") }
                        }
                    }
                )
                PreviewChipButton(
                    label = "Deploy Kit",
                    bg = VenomColors.EmeraldAccent.copy(alpha = 0.18f),
                    fg = VenomColors.EmeraldAccent,
                    onClick = {
                        scope.launch {
                            WebsiteProjectExporter.exportProjectZip(ctx, projectDir, includeDeployGuide = true)
                                .onSuccess { zip ->
                                    WebsiteProjectExporter.saveZipToDownloads(ctx, zip)
                                        .onSuccess { savedPath ->
                                            onFeedback("Saved deploy-ready ZIP: $savedPath")
                                            showDeployGuide = true
                                        }
                                        .onFailure { onFeedback("Save failed: ${it.message}") }
                                }
                                .onFailure { onFeedback("Deploy ZIP failed: ${it.message}") }
                        }
                    }
                )
            }
            if (previewUrl.isNotBlank()) {
                PreviewChipButton(
                    label = "Copy Link",
                    bg = VenomColors.GlassFillStrong,
                    fg = VenomColors.TextSecondary,
                    onClick = {
                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("Localhost URL", previewUrl))
                        onFeedback("Link copied.")
                    }
                )
                if (onStopServer != null) {
                    PreviewChipButton(
                        label = "Stop",
                        bg = VenomColors.CrimsonAccent.copy(alpha = 0.18f),
                        fg = VenomColors.CrimsonAccent,
                        onClick = onStopServer
                    )
                }
            }
        }
    }

    if (showDeployGuide) {
        val guideText = remember(titleLabel, techStack) {
            AgyWebsiteBuilderEngine.buildDeployGuideMarkdown(titleLabel, techStack)
        }
        AlertDialog(
            onDismissRequest = { showDeployGuide = false },
            containerColor = VenomColors.MidnightSurface,
            title = {
                Text("Deploy-Ready Package Saved", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = guideText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp),
                        color = VenomColors.TextSecondary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showDeployGuide = false }) {
                    Text("Done", color = VenomColors.CyanAccent, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun PreviewChipButton(
    label: String,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Clean Fullscreen In-App WebView Preview wrapped in systemBarsPadding()
 * (no status bar / navigation bar overlap or clipping!).
 * Includes real JS console error capture via WebChromeClient + Back to Chat button.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FullscreenWebsiteWebViewDialog(
    urlOrFileUri: String,
    title: String,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var jsErrorCount by remember { mutableIntStateOf(0) }
    val jsErrors = remember { mutableStateListOf<String>() }
    var showErrorsDialog by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VenomColors.DeepSpace)
                .systemBarsPadding()
        ) {
            // Minimal Safe-Area Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VenomColors.MidnightSurface)
                    .border(0.6.dp, VenomColors.GlassBorderSubtle)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(VenomColors.GlassFillStrong)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_arrow_back),
                        contentDescription = "Back to Chat",
                        tint = VenomColors.TextPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Back to Chat",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (jsErrorCount > 0) {
                    Text(
                        text = "$jsErrorCount err",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(VenomColors.CrimsonAccent.copy(alpha = 0.14f))
                            .clickable { showErrorsDialog = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(VenomColors.GlassFillStrong)
                        .clickable {
                            jsErrorCount = 0
                            jsErrors.clear()
                            webViewRef?.reload()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_refresh),
                        contentDescription = "Reload",
                        tint = VenomColors.TextPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }

                if (urlOrFileUri.startsWith("http")) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(VenomColors.GlassFillStrong)
                            .clickable {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(urlOrFileUri))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_external_link),
                            contentDescription = "Open in browser",
                            tint = VenomColors.CyanAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = urlOrFileUri.startsWith("file://")
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        webViewClient = WebViewClient()
                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(msg: ConsoleMessage?): Boolean {
                                if (msg != null && msg.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                    jsErrorCount++
                                    if (jsErrors.size < 20) {
                                        jsErrors.add("[L${msg.lineNumber()}] ${msg.message()}")
                                    }
                                }
                                return true
                            }
                        }
                        loadUrl(urlOrFileUri)
                        webViewRef = this
                    }
                },
                onRelease = { view ->
                    runCatching {
                        view.stopLoading()
                        view.destroy()
                    }
                }
            )
        }
    }

    if (showErrorsDialog) {
        AlertDialog(
            onDismissRequest = { showErrorsDialog = false },
            containerColor = VenomColors.MidnightSurface,
            title = { Text("JS Console Errors", color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = jsErrors.joinToString("\n").ifBlank { "No JS errors recorded." },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        color = VenomColors.CrimsonAccent
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showErrorsDialog = false }) {
                    Text("Close", color = VenomColors.CyanAccent)
                }
            }
        )
    }
}
