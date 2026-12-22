package com.venomai.free.automation

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.venomai.free.R
import com.venomai.free.data.tools.VenomAccessibilityService
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HumanAccessibilityControlDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val config by HumanAccessibilityControlStore.config.collectAsState()
    val safetyLog by HumanAccessibilityControlStore.safetyLog.collectAsState()
    var serviceEnabled by remember { mutableStateOf(VenomAccessibilityService.isServiceEnabled(context)) }
    var customPkgInput by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        HumanAccessibilityControlStore.ensureLoaded(context)
        serviceEnabled = VenomAccessibilityService.isServiceEnabled(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceEnabled = VenomAccessibilityService.isServiceEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cyan = Color(0xFF00E5FF)
    val emerald = Color(0xFF10B981)
    val amber = Color(0xFFFFB300)
    val red = Color(0xFFEF4444)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF070B12))
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_arrow_back),
                        contentDescription = "Back",
                        tint = VenomColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Human Screen Control",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Live Eyes, smooth gestures & safety guardrails",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(emerald.copy(alpha = 0.16f))
                        .border(1.dp, emerald.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "ALL USERS",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = emerald
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Master status card
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background((if (serviceEnabled) emerald else amber).copy(alpha = 0.16f))
                                .border(1.dp, (if (serviceEnabled) emerald else amber).copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = if (serviceEnabled) R.drawable.ic_eye else R.drawable.ic_eye_off),
                                contentDescription = null,
                                tint = if (serviceEnabled) emerald else amber,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (serviceEnabled) "Accessibility Service Active" else "Accessibility Service Disabled",
                                style = MaterialTheme.typography.titleSmall,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (serviceEnabled) {
                                    "Live Eyes and smooth gestures are ready. Voice confirmation protects sensitive actions."
                                } else {
                                    "Enable Venom Accessibility Service to allow human-like taps, scrolls, and safety checks."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (serviceEnabled) Color(0xFF1E293B) else cyan,
                            contentColor = if (serviceEnabled) VenomColors.TextPrimary else Color(0xFF041016)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_settings),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (serviceEnabled) "Open Accessibility Settings" else "Enable Accessibility Service",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Speed mode selector
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_bolt),
                            contentDescription = null,
                            tint = cyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Gesture Speed Mode",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = config.speedMode.shortHint + " (scroll ${config.speedMode.scrollDurationMs}ms, tap ${config.speedMode.tapMs}ms)",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GestureSpeedMode.values().forEach { mode ->
                            val selected = config.speedMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) cyan.copy(alpha = 0.2f) else Color(0xFF111827))
                                    .border(
                                        1.dp,
                                        if (selected) cyan else Color(0xFF263244),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { HumanAccessibilityControlStore.setSpeedMode(context, mode) }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) cyan else VenomColors.TextSecondary
                                )
                            }
                        }
                    }
                }

                // 4 Safety Guardrails
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_shield),
                            contentDescription = null,
                            tint = emerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Safety Guardrails (Voice Confirmation)",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Guarded actions ask by voice before running. Say Cancel or Ruko anytime to abort.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    DangerCategory.values().forEach { category ->
                        val enabled = config.isCategoryEnabled(category)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = category.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VenomColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (category.hardBlock) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "HARD BLOCK",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = red
                                        )
                                    }
                                }
                                Text(
                                    text = category.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VenomColors.TextSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = enabled,
                                onCheckedChange = {
                                    HumanAccessibilityControlStore.setCategoryEnabled(context, category, it)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF07131A),
                                    checkedTrackColor = if (category.hardBlock) red else emerald
                                )
                            )
                        }
                    }
                }

                // Per-App Control List
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_warning),
                            contentDescription = null,
                            tint = amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Per-App Control List",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))

                    val presetPackages = remember {
                        AccessibilityControlPolicy.PRESET_CONTROLLED_APPS.map { it.packageName }.toSet()
                    }
                    val extraPackages = config.customAppRules.keys.filterNot { it in presetPackages }.sorted()

                    AccessibilityControlPolicy.PRESET_CONTROLLED_APPS.forEach { preset ->
                        val activeRule = AccessibilityControlPolicy.resolveAppRule(preset.packageName, config)
                        AppRuleRow(
                            title = preset.displayName,
                            subtitle = "${preset.groupLabel} • ${preset.packageName}",
                            activeRule = activeRule,
                            onSelectRule = { rule ->
                                HumanAccessibilityControlStore.setAppRule(context, preset.packageName, rule)
                            }
                        )
                    }

                    extraPackages.forEach { pkg ->
                        val activeRule = AccessibilityControlPolicy.resolveAppRule(pkg, config)
                        AppRuleRow(
                            title = pkg,
                            subtitle = "Custom package rule",
                            activeRule = activeRule,
                            onSelectRule = { rule ->
                                HumanAccessibilityControlStore.setAppRule(context, pkg, rule)
                            },
                            onRemove = {
                                HumanAccessibilityControlStore.removeAppRule(context, pkg)
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = customPkgInput,
                            onValueChange = { customPkgInput = it },
                            placeholder = { Text("com.example.app", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = VenomColors.TextPrimary,
                                unfocusedTextColor = VenomColors.TextPrimary,
                                focusedBorderColor = cyan,
                                unfocusedBorderColor = Color(0xFF263244)
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val pkg = customPkgInput.trim()
                                if (pkg.contains(".")) {
                                    HumanAccessibilityControlStore.setAppRule(context, pkg, AppControlRule.ASK)
                                    customPkgInput = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = cyan, contentColor = Color(0xFF041016)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Add", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Live Safety Event Log
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_history),
                            contentDescription = null,
                            tint = cyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Safety Event Log (${safetyLog.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = VenomColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (safetyLog.isNotEmpty()) {
                            TextButton(onClick = { HumanAccessibilityControlStore.clearLog(context) }) {
                                Text("Clear", color = amber, fontSize = 12.sp)
                            }
                        }
                    }
                    if (safetyLog.isEmpty()) {
                        Text(
                            text = "No blocked or confirmation events recorded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    } else {
                        val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                        safetyLog.take(20).forEach { entry ->
                            val badgeColor = when (entry.decision.uppercase(Locale.ROOT)) {
                                "BLOCK" -> red
                                "NEEDS_VOICE_CONFIRMATION", "ASK" -> amber
                                "CONFIRMED" -> emerald
                                else -> cyan
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0D1420))
                                    .padding(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = entry.decision,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = badgeColor
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${entry.action} • ${entry.targetLabel.ifBlank { "screen" }}",
                                        fontSize = 11.sp,
                                        color = VenomColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = fmt.format(Date(entry.timestampMs)),
                                        fontSize = 10.sp,
                                        color = VenomColors.TextSecondary
                                    )
                                }
                                if (entry.reason.isNotBlank()) {
                                    Text(
                                        text = entry.reason,
                                        fontSize = 10.sp,
                                        color = VenomColors.TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun AppRuleRow(
    title: String,
    subtitle: String,
    activeRule: AppControlRule,
    onSelectRule: (AppControlRule) -> Unit,
    onRemove: (() -> Unit)? = null
) {
    val emerald = Color(0xFF10B981)
    val amber = Color(0xFFFFB300)
    val red = Color(0xFFEF4444)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 10.sp,
                    color = VenomColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onRemove != null) {
                IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_trash),
                        contentDescription = "Remove",
                        tint = VenomColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppControlRule.values().forEach { rule ->
                val selected = activeRule == rule
                val accent = when (rule) {
                    AppControlRule.ALLOW -> emerald
                    AppControlRule.ASK -> amber
                    AppControlRule.BLOCK -> red
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) accent.copy(alpha = 0.2f) else Color(0xFF0E1522))
                        .border(1.dp, if (selected) accent else Color(0xFF233043), RoundedCornerShape(8.dp))
                        .clickable { onSelectRule(rule) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = rule.label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) accent else VenomColors.TextSecondary
                    )
                }
            }
        }
    }
}
