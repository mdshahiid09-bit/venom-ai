package com.venomai.free.cursor

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.venomai.free.R
import com.venomai.free.data.tools.VenomAccessibilityService
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val CURSOR_GOLD = Color(0xFFFFD54F)

@Composable
fun LiveCursorSettingsDialog(
    isPaidPlan: Boolean,
    isAdmin: Boolean,
    onDismiss: () -> Unit,
    onOpenUpgrade: () -> Unit = {}
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF070B14))) {
            LiveCursorSettingsScreen(
                isPaidPlan = isPaidPlan,
                isAdmin = isAdmin,
                onBack = onDismiss,
                onOpenUpgrade = onOpenUpgrade
            )
        }
    }
}

@Composable
fun LiveCursorSettingsScreen(
    isPaidPlan: Boolean,
    isAdmin: Boolean,
    onBack: () -> Unit,
    onOpenUpgrade: () -> Unit = {}
) {
    val context = LocalContext.current
    val hasAccess = CursorPathPlanner.canAccessCursor(isPaidPlan, isAdmin)
    val settings by CursorSettingsStore.settingsFlow.collectAsState()
    var hasOverlay by remember { mutableStateOf(false) }
    var hasA11y by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            CursorSettingsStore.init(context)
            val ov = LiveCursorOverlayController.canDrawOverlay(context)
            val ax = VenomAccessibilityService.isRunning()
            withContext(Dispatchers.Main) {
                hasOverlay = ov
                hasA11y = ax
            }
        }
    }

    SectionScaffold(
        title = "Live Visual AI Cursor",
        subtitle = "Click-through neon pointer synced with Screen Vision",
        onBack = onBack
    ) {
        // Golden Plan Status / Gate Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (hasAccess) VenomColors.CyanAccent.copy(alpha = 0.7f) else CURSOR_GOLD.copy(alpha = 0.8f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (hasAccess) "PRO / MAX UNLOCKED" else "PRO / MAX EXCLUSIVE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (hasAccess) VenomColors.EmeraldAccent else CURSOR_GOLD
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (hasAccess) {
                            "Smooth Bezier glide, tap ripple, emergency 'Ruko'/'Stop' pause & banking guard ready."
                        } else {
                            "Upgrade to PRO / MAX to unlock Live Visual AI Cursor automation."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                if (!hasAccess) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onOpenUpgrade,
                        colors = ButtonDefaults.buttonColors(containerColor = CURSOR_GOLD, contentColor = Color(0xFF141008))
                    ) {
                        Text("Upgrade", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Master Toggle
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (settings.masterEnabled) VenomColors.EmeraldAccent.copy(alpha = 0.65f) else VenomColors.TextSecondary.copy(alpha = 0.25f)
        ) {
            CursorToggleRow(
                title = "Cursor Master Toggle",
                subtitle = if (settings.masterEnabled) {
                    "ON — appears automatically when Screen Vision is active"
                } else {
                    "OFF — zero overlay & zero background overhead"
                },
                checked = settings.masterEnabled,
                enabled = hasAccess,
                onCheckedChange = { enabled ->
                    CursorSettingsStore.update(context) { it.copy(masterEnabled = enabled) }
                    if (!enabled) {
                        LiveCursorOverlayController.release()
                    }
                }
            )
        }

        // Idle Visibility + Speed Presets
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent.copy(alpha = 0.45f)) {
            Text("Idle Visibility", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CursorIdleVisibility.entries.forEach { option ->
                    val selected = settings.idleVisibility == option
                    CursorChipButton(
                        label = option.label,
                        selected = selected,
                        enabled = hasAccess,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            CursorSettingsStore.update(context) { it.copy(idleVisibility = option) }
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text("Cursor Glide Speed", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CursorSpeedPreset.entries.forEach { preset ->
                    val selected = settings.speedPreset == preset
                    CursorChipButton(
                        label = preset.label.substringBefore(" "),
                        selected = selected,
                        enabled = hasAccess,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            CursorSettingsStore.update(context) { it.copy(speedPreset = preset) }
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Selected: ${settings.speedPreset.label}",
                fontSize = 11.sp,
                color = VenomColors.TextSecondary
            )
        }

        // Visual FX Toggles
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.VioletAccent.copy(alpha = 0.45f)) {
            Text("Visual FX", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            CursorToggleRow(
                title = "Soft Motion Trail",
                subtitle = "Glowing fading tail behind cursor glides",
                checked = settings.motionTrailEnabled,
                enabled = hasAccess,
                onCheckedChange = { v -> CursorSettingsStore.update(context) { it.copy(motionTrailEnabled = v) } }
            )
            CursorToggleRow(
                title = "Neon Tap Ripple",
                subtitle = "Expanding ripple ring on tap actions",
                checked = settings.tapRippleEnabled,
                enabled = hasAccess,
                onCheckedChange = { v -> CursorSettingsStore.update(context) { it.copy(tapRippleEnabled = v) } }
            )
            CursorToggleRow(
                title = "Status Pill (Optional)",
                subtitle = "OFF by default for pure clean neon arrow",
                checked = settings.statusPillEnabled && !settings.pureArrowOnly,
                enabled = hasAccess,
                onCheckedChange = { v ->
                    CursorSettingsStore.update(context) {
                        it.copy(statusPillEnabled = v, pureArrowOnly = !v)
                    }
                }
            )
        }

        // Safety Controls
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.AmberAccent.copy(alpha = 0.55f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_shield),
                    contentDescription = null,
                    tint = VenomColors.AmberAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Safety & Emergency Guards", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            CursorToggleRow(
                title = "Manual Touch Auto-Pause",
                subtitle = "Voice 'Ruko'/'Stop' or manual touch pauses instantly",
                checked = settings.manualTouchAutoPause,
                enabled = hasAccess,
                onCheckedChange = { v -> CursorSettingsStore.update(context) { it.copy(manualTouchAutoPause = v) } }
            )
            LockedSafetyRow(
                title = "Banking / UPI / OTP Guard",
                subtitle = "Locked ON — amber/red arrow glow + pauses gestures"
            )
            LockedSafetyRow(
                title = "Confirm Send / Pay / Delete / Uninstall",
                subtitle = "Locked ON — always requires voice/user confirmation"
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Loop caps: max ${CursorPathPlanner.MAX_STEPS} steps/task • max ${CursorPathPlanner.MAX_RETRIES_PER_STEP} retries/step",
                fontSize = 11.sp,
                color = VenomColors.TextSecondary
            )
        }

        // Live Permissions Card
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent.copy(alpha = 0.5f)) {
            Text("Live Permissions", style = MaterialTheme.typography.titleSmall, color = VenomColors.TextPrimary, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            PermissionStatusRow(
                title = "Display Over Apps (Overlay)",
                granted = hasOverlay,
                onOpenSettings = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            PermissionStatusRow(
                title = "Venom Accessibility Service",
                granted = hasA11y,
                onOpenSettings = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            )
        }

        // 1-Tap Preview
        Button(
            onClick = {
                if (!hasAccess) {
                    onOpenUpgrade()
                    return@Button
                }
                if (!LiveCursorOverlayController.canDrawOverlay(context)) {
                    Toast.makeText(context, "Grant Display Over Apps permission first.", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                LiveCursorOverlayController.testGlide(context)
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (hasAccess) VenomColors.CyanAccent else CURSOR_GOLD,
                contentColor = Color(0xFF07101C)
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(painter = painterResource(id = R.drawable.ic_bolt), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (hasAccess) "Test Cursor Glide" else "Unlock with PRO / MAX",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun CursorToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 11.sp, color = VenomColors.TextSecondary)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = VenomColors.CyanAccent.copy(alpha = 0.65f))
        )
    }
}

@Composable
private fun LockedSafetyRow(title: String, subtitle: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 11.sp, color = VenomColors.EmeraldAccent)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(VenomColors.EmeraldAccent.copy(alpha = 0.16f))
                .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text("LOCKED ON", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = VenomColors.EmeraldAccent)
        }
    }
}

@Composable
private fun CursorChipButton(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) VenomColors.CyanAccent.copy(alpha = 0.22f) else Color(0x22FFFFFF))
            .border(
                1.dp,
                if (selected) VenomColors.CyanAccent else Color(0x33FFFFFF),
                RoundedCornerShape(10.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) VenomColors.CyanAccent else VenomColors.TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    granted: Boolean,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (granted) VenomColors.EmeraldAccent else VenomColors.CrimsonAccent)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyMedium, color = VenomColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                Text(
                    text = if (granted) "GRANTED" else "MISSING — tap Open",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (granted) VenomColors.EmeraldAccent else VenomColors.CrimsonAccent
                )
            }
        }
        if (!granted) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(VenomColors.CyanAccent.copy(alpha = 0.16f))
                    .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text("Open", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = VenomColors.CyanAccent)
            }
        }
    }
}
