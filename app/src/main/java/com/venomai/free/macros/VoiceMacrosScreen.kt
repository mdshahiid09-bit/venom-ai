package com.venomai.free.macros

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScaffold
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceMacrosScreen(
    onExecuteStepTool: suspend (String, JsonObject) -> Pair<Boolean, String>,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { MacroStore(context) }

    var macros by remember { mutableStateOf<List<VoiceMacro>>(emptyList()) }
    var runningMacroId by remember { mutableStateOf<String?>(null) }
    var lastReport by remember { mutableStateOf<MacroExecutionReport?>(null) }

    var showCreator by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newTrigger by remember { mutableStateOf("") }
    val selectedSteps = remember { mutableStateListOf<MacroStep>() }

    LaunchedEffect(store) {
        macros = withContext(Dispatchers.IO) { store.listAll() }
    }

    SectionScaffold(
        title = "Voice Macros Studio",
        subtitle = "1-tap & voice-phrase multi-step device routines (policy-gated)",
        onBack = onBack,
        extraBottomPadding = 104.dp
    ) {
        // Header Action Card
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.VioletAccent.copy(alpha = 0.65f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showCreator = !showCreator },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CyanAccent,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(
                        painter = painterResource(if (showCreator) R.drawable.ic_close else R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (showCreator) "Close Builder" else "New Routine",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            macros = withContext(Dispatchers.IO) { store.resetPresets() }
                            onShowMessage("Starter routines restored.")
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VenomColors.GlassBorder)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh),
                        contentDescription = "Reset presets",
                        tint = VenomColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Honest Execution Report Banner
        lastReport?.let { rep ->
            val accent = if (rep.allSucceeded) VenomColors.EmeraldAccent else VenomColors.AmberAccent
            GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = accent.copy(alpha = 0.7f)) {
                Text(
                    text = rep.summaryText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    rep.results.forEach { r ->
                        Text(
                            text = "${if (r.success) "✓" else "✕"} ${r.stepLabel}: ${r.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // New Routine Builder
        if (showCreator) {
            GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent.copy(alpha = 0.6f)) {
                Text(
                    text = "Create Routine",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Routine Name (e.g. Gym Mode)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = newTrigger,
                    onValueChange = { newTrigger = it },
                    label = { Text("Voice Trigger (e.g. gym mode chalu karo)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Tap actions to add (${selectedSteps.size} selected):",
                    style = MaterialTheme.typography.labelMedium,
                    color = VenomColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MacroCatalog.SUPPORTED_ACTIONS.forEach { tpl ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(VenomColors.GlassFill)
                                .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedSteps.add(
                                        MacroStep(
                                            id = UUID.randomUUID().toString(),
                                            toolName = tpl.toolName,
                                            label = tpl.label,
                                            argsJson = tpl.argsJson
                                        )
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "+ ${tpl.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                if (selectedSteps.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Order: " + selectedSteps.joinToString(" → ") { it.label },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.CyanAccent
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        val cleanName = newName.trim()
                        if (cleanName.isBlank() || selectedSteps.isEmpty()) {
                            onShowMessage("Enter a name and select at least 1 step.")
                            return@Button
                        }
                        val macro = VoiceMacro(
                            id = "m_" + UUID.randomUUID().toString().take(8),
                            name = cleanName,
                            triggerPhrase = newTrigger.trim(),
                            enabled = true,
                            steps = selectedSteps.toList(),
                            createdAtMs = System.currentTimeMillis()
                        )
                        scope.launch {
                            macros = withContext(Dispatchers.IO) { store.upsert(macro) }
                            newName = ""
                            newTrigger = ""
                            selectedSteps.clear()
                            showCreator = false
                            onShowMessage("Routine '${macro.name}' saved.")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.EmeraldAccent,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save Routine", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Saved Routines List
        macros.forEach { macro ->
            val isRunning = runningMacroId == macro.id
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderAccent = if (macro.enabled) VenomColors.CyanAccent.copy(alpha = 0.5f) else VenomColors.GlassBorderSubtle
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = macro.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(VenomColors.VioletAccent.copy(alpha = 0.16f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${macro.steps.size} STEPS",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = VenomColors.VioletAccent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        if (macro.triggerPhrase.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "\"${macro.triggerPhrase}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.CyanAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = macro.steps.joinToString(" → ") { it.label },
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = macro.enabled,
                        onCheckedChange = { on ->
                            scope.launch {
                                macros = withContext(Dispatchers.IO) { store.toggleEnabled(macro.id, on) }
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VenomColors.EmeraldAccent
                        )
                    )
                }
                if (macro.lastRunSummary.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Last: ${macro.lastRunSummary}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (runningMacroId != null) return@Button
                            runningMacroId = macro.id
                            scope.launch {
                                val report = withContext(Dispatchers.IO) {
                                    MacroExecutor.run(macro, onExecuteStepTool)
                                }
                                lastReport = report
                                macros = withContext(Dispatchers.IO) {
                                    store.recordRun(macro.id, report.summaryText)
                                }
                                runningMacroId = null
                                onShowMessage(report.summaryText)
                            }
                        },
                        enabled = runningMacroId == null,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VenomColors.EmeraldAccent,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_bolt),
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isRunning) "Running..." else "Run Now",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                macros = withContext(Dispatchers.IO) { store.delete(macro.id) }
                                onShowMessage("Deleted '${macro.name}'.")
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.5f))
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_trash),
                            contentDescription = "Delete",
                            tint = VenomColors.CrimsonAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
