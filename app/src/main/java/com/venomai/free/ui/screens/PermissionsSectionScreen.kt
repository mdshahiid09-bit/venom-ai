package com.venomai.free.ui.screens

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.venomai.free.R
import com.venomai.free.data.storage.AppStoragePermissions
import com.venomai.free.data.tools.VenomAccessibilityService
import com.venomai.free.data.tools.VenomNotificationListenerService
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

private data class PermissionItemStatus(
    val title: String,
    val description: String,
    @DrawableRes val iconRes: Int,
    val isGranted: Boolean,
    val actionLabel: String,
    val onAction: () -> Unit
)

@Composable
fun PermissionsSectionScreen(
    onBack: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val singlePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshTick++
        onFeedback(if (granted) "Permission granted." else "Permission denied. You can enable it in App Info.")
    }

    val multiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        refreshTick++
        onFeedback("Runtime permissions updated.")
    }

    val micGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    val cameraGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }

    val locationGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    val notificationsGranted = remember(refreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    val contactsGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
    }

    val callPhoneGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
    }

    val phoneStateGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
    }

    val smsGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED
    }

    val calendarGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
    }

    val bluetoothGranted = remember(refreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    val writeSettingsGranted = remember(refreshTick) {
        Settings.System.canWrite(context)
    }

    val overlayGranted = remember(refreshTick) {
        Settings.canDrawOverlays(context)
    }

    val dndPolicyGranted = remember(refreshTick) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.isNotificationPolicyAccessGranted == true
    }

    val installPackagesGranted = remember(refreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    val accessibilityGranted = remember(refreshTick) {
        VenomAccessibilityService.isServiceEnabled(context)
    }

    val notificationAccessGranted = remember(refreshTick) {
        VenomNotificationListenerService.isNotificationAccessEnabled(context)
    }

    val storageState = remember(refreshTick) {
        AppStoragePermissions.inspect(context)
    }

    fun openAppDetails(ctx: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${ctx.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        try { ctx.startActivity(intent) } catch (_: Exception) {}
    }

    fun openOverlayPermission(ctx: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${ctx.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        try { ctx.startActivity(intent) } catch (_: Exception) {}
    }

    fun openWriteSettings(ctx: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${ctx.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        try { ctx.startActivity(intent) } catch (_: Exception) {}
    }

    fun openDndAccess(ctx: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { ctx.startActivity(intent) } catch (_: Exception) {}
    }

    fun openInstallUnknownApps(ctx: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${ctx.packageName}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }
        try { ctx.startActivity(intent) } catch (_: Exception) {}
    }

    fun openNotificationAccess(ctx: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { ctx.startActivity(intent) } catch (_: Exception) {}
    }

    fun openAccessibilitySettings(ctx: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { ctx.startActivity(intent) } catch (_: Exception) {}
    }

    val items = listOf(
        PermissionItemStatus(
            title = "Microphone Access",
            description = "Required for real-time Gemini Live voice conversations, voice memos, and reactive clay orb audio.",
            iconRes = R.drawable.ic_mic,
            isGranted = micGranted,
            actionLabel = if (micGranted) "Manage" else "Grant",
            onAction = {
                if (micGranted) openAppDetails(context)
                else singlePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        ),
        PermissionItemStatus(
            title = "Camera (Live Vision & QR/OCR)",
            description = "Powers Live Camera Vision PiP, real-time object analysis, and on-device ML Kit QR/Document OCR scanning.",
            iconRes = R.drawable.ic_spark,
            isGranted = cameraGranted,
            actionLabel = if (cameraGranted) "Manage" else "Grant",
            onAction = {
                if (cameraGranted) openAppDetails(context)
                else singlePermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        ),
        PermissionItemStatus(
            title = "Location (Wi-Fi SSID, Weather, SOS & Parking)",
            description = "Reads Wi-Fi network name, live Weather/AQI, Nearby Places, Parking Spot GPS, and Emergency SOS location.",
            iconRes = R.drawable.ic_bolt,
            isGranted = locationGranted,
            actionLabel = if (locationGranted) "Manage" else "Grant",
            onAction = {
                if (locationGranted) openAppDetails(context)
                else multiPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        ),
        PermissionItemStatus(
            title = "Notifications",
            description = "Shows active live session indicator, scheduled WorkManager reminders, and OTA update download progress.",
            iconRes = R.drawable.ic_info,
            isGranted = notificationsGranted,
            actionLabel = if (notificationsGranted) "Manage" else "Allow",
            onAction = {
                if (!notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    singlePermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    openAppDetails(context)
                }
            }
        ),
        PermissionItemStatus(
            title = "Contacts Access (Read & Write)",
            description = "Lets Venom Ai search contacts, save new contacts by voice, call by name, and send WhatsApp messages.",
            iconRes = R.drawable.ic_chat,
            isGranted = contactsGranted,
            actionLabel = if (contactsGranted) "Manage" else "Grant",
            onAction = {
                if (contactsGranted) openAppDetails(context)
                else multiPermissionLauncher.launch(
                    arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
                )
            }
        ),
        PermissionItemStatus(
            title = "Phone Calls",
            description = "Allows direct calling via call_contact and Emergency SOS after your explicit voice confirmation.",
            iconRes = R.drawable.ic_speaker,
            isGranted = callPhoneGranted,
            actionLabel = if (callPhoneGranted) "Manage" else "Grant",
            onAction = {
                if (callPhoneGranted) openAppDetails(context)
                else singlePermissionLauncher.launch(Manifest.permission.CALL_PHONE)
            }
        ),
        PermissionItemStatus(
            title = "Phone State (Call & Network Info)",
            description = "Allows Venom Ai to read cellular network type, SIM status, and call state safely.",
            iconRes = R.drawable.ic_shield,
            isGranted = phoneStateGranted,
            actionLabel = if (phoneStateGranted) "Manage" else "Grant",
            onAction = {
                if (phoneStateGranted) openAppDetails(context)
                else singlePermissionLauncher.launch(Manifest.permission.READ_PHONE_STATE)
            }
        ),
        PermissionItemStatus(
            title = "SMS Messaging & SOS Alerts",
            description = "Allows sending SMS messages and Emergency SOS GPS alerts directly when you command it.",
            iconRes = R.drawable.ic_chat,
            isGranted = smsGranted,
            actionLabel = if (smsGranted) "Manage" else "Grant",
            onAction = {
                if (smsGranted) openAppDetails(context)
                else singlePermissionLauncher.launch(Manifest.permission.SEND_SMS)
            }
        ),
        PermissionItemStatus(
            title = "Calendar Events (Read & Write)",
            description = "Lets Venom Ai schedule meetings and create calendar events directly from voice commands.",
            iconRes = R.drawable.ic_info,
            isGranted = calendarGranted,
            actionLabel = if (calendarGranted) "Manage" else "Grant",
            onAction = {
                if (calendarGranted) openAppDetails(context)
                else multiPermissionLauncher.launch(
                    arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                )
            }
        ),
        PermissionItemStatus(
            title = "Nearby Devices (Bluetooth)",
            description = "Required on Android 12+ to check connected Bluetooth devices and toggle Bluetooth.",
            iconRes = R.drawable.ic_waveform,
            isGranted = bluetoothGranted,
            actionLabel = if (bluetoothGranted) "Manage" else "Grant",
            onAction = {
                if (!bluetoothGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    singlePermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                } else {
                    openAppDetails(context)
                }
            }
        ),
        PermissionItemStatus(
            title = "Modify System Settings",
            description = "Allows Venom Ai to adjust screen brightness (set_brightness) and lock/unlock screen orientation (lock_orientation_mode_tool).",
            iconRes = R.drawable.ic_spark,
            isGranted = writeSettingsGranted,
            actionLabel = if (writeSettingsGranted) "Enabled" else "Enable",
            onAction = { openWriteSettings(context) }
        ),
        PermissionItemStatus(
            title = "Do Not Disturb Access",
            description = "Required for Do Not Disturb, Phone Mute/Unmute, and Vibrate Mode tools (set_dnd, mute_on_off_tool, vibrate_mode_tool).",
            iconRes = R.drawable.ic_shield,
            isGranted = dndPolicyGranted,
            actionLabel = if (dndPolicyGranted) "Enabled" else "Enable",
            onAction = { openDndAccess(context) }
        ),
        PermissionItemStatus(
            title = "Display Over Other Apps",
            description = "Backup permission for launching apps from background on Android 10–15 even when Accessibility is OFF.",
            iconRes = R.drawable.ic_layers,
            isGranted = overlayGranted,
            actionLabel = if (overlayGranted) "Enabled" else "Enable",
            onAction = { openOverlayPermission(context) }
        ),
        PermissionItemStatus(
            title = "Install Unknown Apps",
            description = "Required for Venom Ai's in-app forced update system to install new GitHub APK releases.",
            iconRes = R.drawable.ic_install,
            isGranted = installPackagesGranted,
            actionLabel = if (installPackagesGranted) "Enabled" else "Enable",
            onAction = { openInstallUnknownApps(context) }
        ),
        PermissionItemStatus(
            title = if (storageState.isAllFilesAccessRequired) "All Files Access (Build Studio)" else "Storage Access (Build Studio)",
            description = storageState.explanationText,
            iconRes = R.drawable.ic_layers,
            isGranted = storageState.hasDirectExternalAccess,
            actionLabel = if (storageState.hasDirectExternalAccess) "Granted" else "Allow",
            onAction = {
                if (storageState.isAllFilesAccessRequired) {
                    try {
                        context.startActivity(AppStoragePermissions.createAllFilesAccessIntent(context))
                    } catch (_: Exception) {
                        openAppDetails(context)
                    }
                } else {
                    val perms = AppStoragePermissions.legacyRuntimePermissions()
                    if (perms.isNotEmpty() && !storageState.hasDirectExternalAccess) {
                        multiPermissionLauncher.launch(perms)
                    } else {
                        openAppDetails(context)
                    }
                }
            }
        ),
        PermissionItemStatus(
            title = "Notification Access (Listener)",
            description = "Allows Venom Ai to read and dismiss your recent notifications when you ask (RAM only).",
            iconRes = R.drawable.ic_info,
            isGranted = notificationAccessGranted,
            actionLabel = if (notificationAccessGranted) "Enabled" else "Enable",
            onAction = { openNotificationAccess(context) }
        ),
        PermissionItemStatus(
            title = "Automation Service (Accessibility)",
            description = "Enables Screen Vision (read/tap screen), WhatsApp Send, YouTube auto-play, Screenshot Capture, and Lock Screen tools.",
            iconRes = R.drawable.ic_bolt,
            isGranted = accessibilityGranted,
            actionLabel = if (accessibilityGranted) "Enabled" else "Enable",
            onAction = { openAccessibilitySettings(context) }
        )
    )

    val grantedCount = items.count { it.isGranted }
    val progress = grantedCount.toFloat() / items.size.toFloat()

    SectionScaffold(
        title = "Permission Manager",
        subtitle = "Full control over all device & automation permissions",
        onBack = onBack
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = if (grantedCount == items.size) VenomColors.EmeraldAccent else VenomColors.CyanAccent
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "System Readiness",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "$grantedCount / ${items.size} READY",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (grantedCount == items.size) VenomColors.EmeraldAccent else VenomColors.CyanAccent,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(9.dp)
                    .clip(CircleShape)
                    .background(Color(0x306B7CA8))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceAtLeast(0.05f))
                        .height(9.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(VenomColors.CyanAccent, VenomColors.EmeraldAccent)
                            )
                        )
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val runtimePerms = mutableListOf(
                            Manifest.permission.RECORD_AUDIO,
                            Manifest.permission.CAMERA,
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                            Manifest.permission.READ_CONTACTS,
                            Manifest.permission.WRITE_CONTACTS,
                            Manifest.permission.CALL_PHONE,
                            Manifest.permission.READ_PHONE_STATE,
                            Manifest.permission.SEND_SMS,
                            Manifest.permission.READ_CALENDAR,
                            Manifest.permission.WRITE_CALENDAR
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            runtimePerms.add(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runtimePerms.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        multiPermissionLauncher.launch(runtimePerms.toTypedArray())
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CyanAccent,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Grant All Runtime", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = { openAppDetails(context) },
                    border = BorderStroke(1.dp, VenomColors.GlassBorder),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("App Info", color = VenomColors.TextPrimary)
                }
            }
        }

        items.forEach { item ->
            val accent = if (item.isGranted) VenomColors.EmeraldAccent else VenomColors.AmberAccent
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = accent.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent.copy(alpha = 0.16f))
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = item.iconRes),
                            contentDescription = item.title,
                            tint = accent,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = VenomColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (item.isGranted) "GRANTED" else "ACTION REQUIRED",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = item.onAction,
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.75f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = item.actionLabel,
                            color = VenomColors.TextPrimary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextSecondary
                )
            }
        }
    }
}
