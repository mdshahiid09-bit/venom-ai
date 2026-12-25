package com.venomai.free.ui.components

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.chat.ChatAttachment
import com.venomai.free.taskagent.AgyWebSearchMode
import com.venomai.free.terminal.TerminalFormatters
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object VenomCodeAttachmentValidator {
    const val MAX_ATTACHMENTS = 4
    const val MAX_IMAGE_BYTES = 12L * 1024L * 1024L
    const val MAX_DOC_BYTES = 16L * 1024L * 1024L

    private val codeExtensions = setOf(
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "json", "xml",
        "html", "htm", "css", "scss", "md", "txt", "yml", "yaml", "toml",
        "sh", "bash", "sql", "gradle", "properties", "c", "cpp", "h", "hpp",
        "go", "rs", "swift", "dart", "php", "rb", "csv", "log", "env", "diff", "patch"
    )

    private val blockedExtensions = setOf(
        "exe", "dll", "so", "bin", "iso", "dmg", "msi", "apk"
    )

    val codePickerMimeTypes: Array<String> = arrayOf(
        "text/*",
        "application/json",
        "application/xml",
        "application/javascript",
        "application/x-sh",
        "application/x-python-code"
    )

    fun extensionOf(displayName: String): String =
        displayName.substringAfterLast('.', "").lowercase()

    fun isCodeFile(displayName: String, mimeType: String): Boolean {
        val ext = extensionOf(displayName)
        if (ext in codeExtensions) return true
        return mimeType.startsWith("text/") ||
            mimeType.contains("json") ||
            mimeType.contains("xml") ||
            mimeType.contains("javascript")
    }

    fun isPdfFile(displayName: String, mimeType: String): Boolean =
        extensionOf(displayName) == "pdf" || mimeType.equals("application/pdf", ignoreCase = true)

    fun validate(displayName: String, mimeType: String, sizeBytes: Long, isImage: Boolean): String? {
        if (sizeBytes <= 0L) return "Selected file \"$displayName\" is empty."
        val ext = extensionOf(displayName)
        if (!isImage && ext in blockedExtensions) {
            return "Unsupported binary type (.$ext). Attach images, PDFs, code, or text files."
        }
        if (isImage && sizeBytes > MAX_IMAGE_BYTES) {
            return "Image \"$displayName\" is too large (max 12 MB)."
        }
        if (!isImage && sizeBytes > MAX_DOC_BYTES) {
            return "File \"$displayName\" is too large (max 16 MB)."
        }
        return null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VenomCodeAttachmentBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    onPickImage: () -> Unit,
    onPickGallery: () -> Unit,
    onPickCamera: () -> Unit,
    onPickPdf: () -> Unit,
    onPickCodeFile: () -> Unit,
    onPickAnyFile: () -> Unit,
    onOpenMacros: () -> Unit,
    webSearchMode: AgyWebSearchMode = AgyWebSearchMode.AUTO,
    onCycleWebSearch: (() -> Unit)? = null
) {
    if (!visible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cyan = VenomColors.CyanAccent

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
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Attach to Venom Code",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Up to ${VenomCodeAttachmentValidator.MAX_ATTACHMENTS} items per prompt",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextMuted
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(VenomColors.GlassFillStrong)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = VenomColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SheetAttachTile(
                    iconRes = R.drawable.ic_camera,
                    label = "Camera",
                    subtitle = "Capture photo",
                    accent = VenomColors.AmberAccent,
                    modifier = Modifier.weight(1f)
                ) { onDismiss(); onPickCamera() }
                SheetAttachTile(
                    iconRes = R.drawable.ic_image,
                    label = "Gallery",
                    subtitle = "Pick photos",
                    accent = cyan,
                    modifier = Modifier.weight(1f)
                ) { onDismiss(); onPickGallery() }
                SheetAttachTile(
                    iconRes = R.drawable.ic_image,
                    label = "Image",
                    subtitle = "From storage",
                    accent = VenomColors.VioletAccent,
                    modifier = Modifier.weight(1f)
                ) { onDismiss(); onPickImage() }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SheetAttachTile(
                    iconRes = R.drawable.ic_document,
                    label = "PDF",
                    subtitle = "Documents",
                    accent = VenomColors.CrimsonAccent,
                    modifier = Modifier.weight(1f)
                ) { onDismiss(); onPickPdf() }
                SheetAttachTile(
                    iconRes = R.drawable.ic_layers,
                    label = "Code",
                    subtitle = "Source & text",
                    accent = VenomColors.EmeraldAccent,
                    modifier = Modifier.weight(1f)
                ) { onDismiss(); onPickCodeFile() }
                SheetAttachTile(
                    iconRes = R.drawable.ic_attach_file,
                    label = "Files",
                    subtitle = "Any file",
                    accent = cyan,
                    modifier = Modifier.weight(1f)
                ) { onDismiss(); onPickAnyFile() }
            }

            HorizontalDivider(color = VenomColors.GlassBorderSubtle)

            if (onCycleWebSearch != null) {
                val webActive = webSearchMode != AgyWebSearchMode.OFF
                val webAccent = when (webSearchMode) {
                    AgyWebSearchMode.ON -> VenomColors.EmeraldAccent
                    AgyWebSearchMode.AUTO -> VenomColors.CyanAccent
                    AgyWebSearchMode.OFF -> VenomColors.TextMuted
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(VenomColors.GlassFillStrong)
                        .border(
                            width = 1.dp,
                            color = if (webActive) webAccent.copy(alpha = 0.4f) else VenomColors.GlassBorderSubtle,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable { onCycleWebSearch() }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(webAccent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_globe_web),
                            contentDescription = "Web Search",
                            tint = webAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Web Search",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Tap to cycle Auto / On / Off",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextMuted
                        )
                    }
                    Text(
                        text = webSearchMode.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = webAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(webAccent.copy(alpha = 0.14f))
                            .border(1.dp, webAccent.copy(alpha = 0.35f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VenomColors.GlassFillStrong)
                    .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
                    .clickable {
                        onDismiss()
                        onOpenMacros()
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(VenomColors.VioletAccent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_bolt),
                        contentDescription = null,
                        tint = VenomColors.VioletAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quick Macros",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Run saved automation & scan prompts",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextMuted
                    )
                }
                Icon(
                    painter = painterResource(id = R.drawable.ic_arc_chevron_right),
                    contentDescription = null,
                    tint = VenomColors.TextMuted,
                    modifier = Modifier.size(14.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SheetAttachTile(
    @DrawableRes iconRes: Int,
    label: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(VenomColors.GlassFillStrong)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.15f))
                .border(1.dp, accent.copy(alpha = 0.34f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(19.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = VenomColors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Real pending attachment preview strip:
 * - Decodes actual scaled bitmap thumbnails off the Main thread (never fake/placeholder thumbnails)
 * - Shows real filename, file extension/size, and remove button
 * - Handles loading & error notice cleanly
 */
@Composable
fun VenomCodePendingAttachmentsStrip(
    attachments: List<ChatAttachment>,
    isProcessing: Boolean,
    errorNotice: String?,
    onDismissError: () -> Unit,
    onRemove: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (isProcessing) {
            Row(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(VenomColors.GlassFillStrong)
                    .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    color = VenomColors.CyanAccent,
                    strokeWidth = 1.8.dp,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "Preparing attachment...",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )
            }
        }

        if (!errorNotice.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(VenomColors.CrimsonAccent.copy(alpha = 0.12f))
                    .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_circle_alert),
                    contentDescription = null,
                    tint = VenomColors.CrimsonAccent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = errorNotice,
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.CrimsonAccent,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "Dismiss error",
                    tint = VenomColors.TextMuted,
                    modifier = Modifier
                        .size(14.dp)
                        .clickable(onClick = onDismissError)
                )
            }
        }

        if (attachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                attachments.forEachIndexed { idx, att ->
                    PendingAttachmentPreviewCard(
                        attachment = att,
                        onRemove = { onRemove(idx) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingAttachmentPreviewCard(
    attachment: ChatAttachment,
    onRemove: () -> Unit
) {
    val localPath = attachment.localFilePath.orEmpty()
    val fileSizeBytes = rememberFileSize(localPath)
    val ext = VenomCodeAttachmentValidator.extensionOf(attachment.displayName)
        .ifBlank { if (attachment.isImage) "IMG" else "FILE" }
        .uppercase()
        .take(5)
    val isPdf = VenomCodeAttachmentValidator.isPdfFile(attachment.displayName, attachment.mimeType)
    val isCode = !attachment.isImage && !isPdf &&
        VenomCodeAttachmentValidator.isCodeFile(attachment.displayName, attachment.mimeType)

    val thumbnail by produceState<ImageBitmap?>(initialValue = null, localPath, attachment.isImage) {
        value = if (attachment.isImage && localPath.isNotBlank()) {
            withContext(Dispatchers.IO) { decodeScaledThumbnail(localPath, targetPx = 144) }
        } else {
            null
        }
    }

    val badgeColor = when {
        attachment.isImage -> VenomColors.CyanAccent
        isPdf -> VenomColors.CrimsonAccent
        isCode -> VenomColors.EmeraldAccent
        else -> VenomColors.VioletAccent
    }

    Row(
        modifier = Modifier
            .widthIn(min = 136.dp, max = 220.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(VenomColors.GlassFillStrong)
            .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(16.dp))
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (attachment.isImage && thumbnail != null) {
            Image(
                bitmap = thumbnail!!,
                contentDescription = attachment.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(11.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(badgeColor.copy(alpha = 0.14f))
                    .border(1.dp, badgeColor.copy(alpha = 0.34f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (attachment.isImage) {
                    CircularProgressIndicator(
                        color = badgeColor,
                        strokeWidth = 1.6.dp,
                        modifier = Modifier.size(14.dp)
                    )
                } else {
                    Text(
                        text = ext,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.5.sp
                        ),
                        color = badgeColor,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = attachment.displayName,
                style = MaterialTheme.typography.labelSmall,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = buildString {
                append(if (attachment.isImage) "Image" else if (isPdf) "PDF" else if (isCode) "Code" else ext)
                if (fileSizeBytes > 0L) {
                    append(" • ")
                    append(TerminalFormatters.formatBytes(fileSizeBytes))
                }
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = VenomColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(VenomColors.DeepSpace.copy(alpha = 0.65f))
                .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_close),
                contentDescription = "Remove ${attachment.displayName}",
                tint = VenomColors.TextSecondary,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

@Composable
private fun rememberFileSize(path: String): Long {
    val size by produceState(initialValue = 0L, path) {
        value = if (path.isBlank()) 0L else withContext(Dispatchers.IO) {
            runCatching { File(path).length() }.getOrDefault(0L)
        }
    }
    return size
}

private fun decodeScaledThumbnail(path: String, targetPx: Int): ImageBitmap? {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > targetPx * 2 || bounds.outHeight / sample > targetPx * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
    }.getOrNull()
}
