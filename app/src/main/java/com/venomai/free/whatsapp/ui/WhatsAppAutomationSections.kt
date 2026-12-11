package com.venomai.free.whatsapp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import com.venomai.free.whatsapp.WhatsAppAccount
import com.venomai.free.whatsapp.WhatsAppContactMemory
import com.venomai.free.whatsapp.WhatsAppFiltersConfig
import com.venomai.free.whatsapp.WhatsAppHandoverConfig
import com.venomai.free.whatsapp.WhatsAppPersonaConfig
import com.venomai.free.whatsapp.WhatsAppScheduleJob
import com.venomai.free.whatsapp.WhatsAppSmartRule
import com.venomai.free.whatsapp.WhatsAppToggles

@Composable
private fun sectionTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = VenomColors.CyanAccent,
    unfocusedBorderColor = VenomColors.GlassBorder,
    focusedTextColor = VenomColors.TextPrimary,
    unfocusedTextColor = VenomColors.TextPrimary,
    focusedLabelColor = VenomColors.CyanAccent,
    unfocusedLabelColor = VenomColors.TextSecondary
)

@Composable
private fun FeatureToggleHeader(
    title: String,
    subtitle: String,
    checked: Boolean,
    adminAllowed: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = if (adminAllowed) subtitle else "Disabled globally by Owner Admin",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (adminAllowed) VenomColors.TextSecondary else VenomColors.CrimsonAccent
                )
            }
            Switch(
                checked = adminAllowed && checked,
                enabled = adminAllowed,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = VenomColors.EmeraldAccent
                )
            )
        }
    }
}

@Composable
private fun SmallChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) VenomColors.CyanAccent.copy(alpha = 0.22f) else VenomColors.GlassFill,
        border = BorderStroke(1.dp, if (selected) VenomColors.CyanAccent else VenomColors.GlassBorder),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) VenomColors.CyanAccent else VenomColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

// ============================================================
// SCREEN 2: AI INSTRUCTIONS & PERSONA STUDIO (ZERO HARDCODED MODELS)
// ============================================================
@Composable
fun AiPersonaStudioSection(
    account: WhatsAppAccount,
    adminAllowed: Boolean,
    adminVoiceAllowed: Boolean,
    fetchedModels: List<String>,
    isFetchingModels: Boolean,
    onUpdateToggles: (WhatsAppToggles) -> Unit,
    onFetchModels: (provider: String, apiKey: String) -> Unit,
    onSave: (provider: String, model: String, apiKey: String, persona: WhatsAppPersonaConfig) -> Unit
) {
    var provider by remember(account.accountId) { mutableStateOf(account.aiConfig.provider.ifBlank { "groq" }) }
    var model by remember(account.accountId) { mutableStateOf(account.aiConfig.model) }
    var apiKeyInput by remember(account.accountId) { mutableStateOf("") }
    var systemPrompt by remember(account.accountId) { mutableStateOf(account.persona.systemPrompt) }
    var tone by remember(account.accountId) { mutableStateOf(account.persona.tone) }
    var language by remember(account.accountId) { mutableStateOf(account.persona.language) }
    var cooldown by remember(account.accountId) { mutableStateOf(account.persona.cooldownSeconds.toString()) }
    var workingHoursEnabled by remember(account.accountId) { mutableStateOf(account.persona.workingHoursEnabled) }
    var startHour by remember(account.accountId) { mutableStateOf(account.persona.workingHoursStart) }
    var endHour by remember(account.accountId) { mutableStateOf(account.persona.workingHoursEnd) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FeatureToggleHeader(
            title = "AI Auto-Reply Engine",
            subtitle = "Replies using your own free Groq, Gemini, or OpenRouter key",
            checked = account.toggles.aiAutoReply,
            adminAllowed = adminAllowed,
            onCheckedChange = { onUpdateToggles(account.toggles.copy(aiAutoReply = it)) }
        )

        FeatureToggleHeader(
            title = "Live Voice & Transcript Send",
            subtitle = "Allow Venom Live Voice and Transcript chat to send/read WhatsApp messages",
            checked = account.toggles.liveVoiceAndTranscriptSend,
            adminAllowed = adminVoiceAllowed,
            onCheckedChange = { onUpdateToggles(account.toggles.copy(liveVoiceAndTranscriptSend = it)) }
        )

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "AI Provider & Live Model (Zero Hardcoded Models)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("groq", "gemini", "openrouter").forEach { p ->
                        SmallChoiceChip(
                            label = p.uppercase(),
                            selected = provider.equals(p, ignoreCase = true),
                            onClick = {
                                provider = p
                                model = ""
                            }
                        )
                    }
                }
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text(if (account.aiConfig.hasApiKey) "API Key (Saved on Bridge — enter to update)" else "Your Free ${provider.uppercase()} API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = sectionTextFieldColors()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onFetchModels(provider, apiKeyInput) },
                        enabled = !isFetchingModels && apiKeyInput.trim().isNotBlank()
                    ) {
                        if (isFetchingModels) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Fetch Live Models")
                    }
                }
                if (fetchedModels.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        fetchedModels.take(15).forEach { m ->
                            SmallChoiceChip(
                                label = m,
                                selected = model == m,
                                onClick = { model = m }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Selected Live Model ID") },
                    placeholder = { Text("Fetch live models and pick one") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = sectionTextFieldColors()
                )
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Persona Instructions & Working Hours",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it },
                    label = { Text("System Instructions / Business Prompt") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                    colors = sectionTextFieldColors()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tone,
                        onValueChange = { tone = it },
                        label = { Text("Tone") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = sectionTextFieldColors()
                    )
                    OutlinedTextField(
                        value = language,
                        onValueChange = { language = it },
                        label = { Text("Language") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = sectionTextFieldColors()
                    )
                }
                OutlinedTextField(
                    value = cooldown,
                    onValueChange = { cooldown = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Per-Contact Cooldown (seconds)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = sectionTextFieldColors()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Enforce Working Hours (Away rule outside hours)",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = workingHoursEnabled,
                        onCheckedChange = { workingHoursEnabled = it }
                    )
                }
                if (workingHoursEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startHour,
                            onValueChange = { startHour = it },
                            label = { Text("Start (HH:MM)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = sectionTextFieldColors()
                        )
                        OutlinedTextField(
                            value = endHour,
                            onValueChange = { endHour = it },
                            label = { Text("End (HH:MM)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = sectionTextFieldColors()
                        )
                    }
                }
                Button(
                    onClick = {
                        onSave(
                            provider,
                            model.trim(),
                            apiKeyInput.trim(),
                            WhatsAppPersonaConfig(
                                systemPrompt = systemPrompt.trim(),
                                tone = tone.trim(),
                                language = language.trim(),
                                cooldownSeconds = cooldown.toIntOrNull()?.coerceIn(3, 3600) ?: 15,
                                workingHoursEnabled = workingHoursEnabled,
                                workingHoursStart = startHour.trim().ifBlank { "09:00" },
                                workingHoursEnd = endHour.trim().ifBlank { "21:00" },
                                timezone = account.persona.timezone
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save AI & Persona Settings", color = Color.White)
                }
            }
        }
    }
}

// ============================================================
// SCREEN 3: SMART RULES ENGINE
// ============================================================
@Composable
fun SmartRulesSection(
    account: WhatsAppAccount,
    adminAllowed: Boolean,
    rules: List<WhatsAppSmartRule>,
    onUpdateToggles: (WhatsAppToggles) -> Unit,
    onAddRule: (name: String, type: String, pattern: String, replyText: String) -> Unit,
    onToggleRule: (ruleId: String, enabled: Boolean) -> Unit,
    onDeleteRule: (ruleId: String) -> Unit
) {
    var ruleName by remember { mutableStateOf("") }
    var ruleType by remember { mutableStateOf("keyword") }
    var rulePattern by remember { mutableStateOf("") }
    var ruleReply by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FeatureToggleHeader(
            title = "Smart Rules Engine",
            subtitle = "Instant replies for Keyword, Exact Match, Regex, Welcome, and Away",
            checked = account.toggles.smartRules,
            adminAllowed = adminAllowed,
            onCheckedChange = { onUpdateToggles(account.toggles.copy(smartRules = it)) }
        )

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Create Smart Rule",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("keyword", "exact", "regex", "welcome", "away").forEach { t ->
                        SmallChoiceChip(
                            label = t.uppercase(),
                            selected = ruleType == t,
                            onClick = { ruleType = t }
                        )
                    }
                }
                OutlinedTextField(
                    value = ruleName,
                    onValueChange = { ruleName = it },
                    label = { Text("Rule Name") },
                    placeholder = { Text("e.g. Price Inquiry") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = sectionTextFieldColors()
                )
                if (ruleType != "welcome" && ruleType != "away") {
                    OutlinedTextField(
                        value = rulePattern,
                        onValueChange = { rulePattern = it },
                        label = {
                            Text(
                                when (ruleType) {
                                    "keyword" -> "Keywords (comma separated)"
                                    "exact" -> "Exact Message Text"
                                    else -> "Regex Pattern"
                                }
                            )
                        },
                        placeholder = { Text("price, rate, cost") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = sectionTextFieldColors()
                    )
                }
                OutlinedTextField(
                    value = ruleReply,
                    onValueChange = { ruleReply = it },
                    label = { Text("Auto-Reply Message") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                    colors = sectionTextFieldColors()
                )
                Button(
                    onClick = {
                        onAddRule(ruleName, ruleType, rulePattern, ruleReply)
                        ruleName = ""
                        rulePattern = ""
                        ruleReply = ""
                    },
                    enabled = ruleReply.trim().isNotBlank() && (ruleType == "welcome" || ruleType == "away" || rulePattern.trim().isNotBlank()),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Add Smart Rule", color = Color.White)
                }
            }
        }

        if (rules.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "No smart rules created yet. Add a Keyword, Welcome, or Away rule above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            rules.forEach { rule ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${rule.name} [${rule.type.uppercase()}]",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = VenomColors.TextPrimary
                                )
                                Text(
                                    text = "Hits: ${rule.hitCount}" + if (rule.pattern.isNotBlank()) " • Match: ${rule.pattern}" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.CyanAccent
                                )
                            }
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { onToggleRule(rule.ruleId, it) }
                            )
                            IconButton(onClick = { onDeleteRule(rule.ruleId) }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_trash),
                                    contentDescription = "Delete rule",
                                    tint = VenomColors.CrimsonAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = rule.replyText,
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

// ============================================================
// SCREEN 4: LONG-TERM CONTACT MEMORY MANAGER
// ============================================================
@Composable
fun ContactMemorySection(
    account: WhatsAppAccount,
    adminAllowed: Boolean,
    memories: List<WhatsAppContactMemory>,
    onUpdateToggles: (WhatsAppToggles) -> Unit,
    onAddPinnedNote: (jid: String, existingNotes: List<String>, newNote: String) -> Unit,
    onDeleteMemory: (jid: String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FeatureToggleHeader(
            title = "Long-Term Contact Memory",
            subtitle = "Auto-remembers each contact's details & pinned notes in MongoDB Atlas",
            checked = account.toggles.contactMemory,
            adminAllowed = adminAllowed,
            onCheckedChange = { onUpdateToggles(account.toggles.copy(contactMemory = it)) }
        )

        if (memories.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "No contact memories recorded yet. As contacts message this WhatsApp number, their memories appear here automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            memories.forEach { mem ->
                var noteDraft by remember(mem.jid) { mutableStateOf("") }
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mem.name.ifBlank { "+${mem.phone}" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = VenomColors.TextPrimary
                                )
                                Text(
                                    text = "+${mem.phone} • Facts: ${mem.facts.size} • Pinned: ${mem.pinnedNotes.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.CyanAccent
                                )
                            }
                            IconButton(onClick = { onDeleteMemory(mem.jid) }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_trash),
                                    contentDescription = "Delete memory",
                                    tint = VenomColors.CrimsonAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (mem.pinnedNotes.isNotEmpty()) {
                            Text(
                                text = "Pinned: ${mem.pinnedNotes.joinToString(" | ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.EmeraldAccent
                            )
                        }
                        if (mem.facts.isNotEmpty()) {
                            Text(
                                text = "Learned: ${mem.facts.takeLast(5).joinToString(" • ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = noteDraft,
                                onValueChange = { noteDraft = it },
                                label = { Text("Add pinned note") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = sectionTextFieldColors()
                            )
                            OutlinedButton(
                                onClick = {
                                    if (noteDraft.trim().isNotBlank()) {
                                        onAddPinnedNote(mem.jid, mem.pinnedNotes, noteDraft.trim())
                                        noteDraft = ""
                                    }
                                }
                            ) {
                                Text("Pin")
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================
// SCREEN 5: SCHEDULER & SAFE BULK BROADCAST
// ============================================================
@Composable
fun SchedulerBroadcastSection(
    account: WhatsAppAccount,
    adminAllowed: Boolean,
    schedules: List<WhatsAppScheduleJob>,
    onUpdateToggles: (WhatsAppToggles) -> Unit,
    onCreateSchedule: (recipientsRaw: String, message: String, minDelay: Int, maxDelay: Int) -> Unit,
    onDeleteSchedule: (scheduleId: String) -> Unit
) {
    var recipientsRaw by remember { mutableStateOf("") }
    var messageText by remember { mutableStateOf("") }
    var minDelay by remember { mutableStateOf("15") }
    var maxDelay by remember { mutableStateOf("30") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FeatureToggleHeader(
            title = "Scheduler & Safe Broadcast",
            subtitle = "Sends sequentially with randomized anti-ban delays between contacts",
            checked = account.toggles.schedulerEnabled,
            adminAllowed = adminAllowed,
            onCheckedChange = { onUpdateToggles(account.toggles.copy(schedulerEnabled = it)) }
        )

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "New Scheduled / Safe Broadcast",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                OutlinedTextField(
                    value = recipientsRaw,
                    onValueChange = { recipientsRaw = it },
                    label = { Text("Recipients (comma or newline separated, with country code)") },
                    placeholder = { Text("919876543210, 919811122233") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                    colors = sectionTextFieldColors()
                )
                OutlinedTextField(
                    value = messageText,
                    onValueChange = { messageText = it },
                    label = { Text("Message Text") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                    colors = sectionTextFieldColors()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minDelay,
                        onValueChange = { minDelay = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Min Delay (sec >= 10)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = sectionTextFieldColors()
                    )
                    OutlinedTextField(
                        value = maxDelay,
                        onValueChange = { maxDelay = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Max Delay (sec)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = sectionTextFieldColors()
                    )
                }
                Button(
                    onClick = {
                        onCreateSchedule(
                            recipientsRaw,
                            messageText,
                            minDelay.toIntOrNull()?.coerceAtLeast(10) ?: 15,
                            maxDelay.toIntOrNull()?.coerceAtLeast(15) ?: 30
                        )
                        recipientsRaw = ""
                        messageText = ""
                    },
                    enabled = adminAllowed && recipientsRaw.isNotBlank() && messageText.trim().isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Queue Safe Broadcast", color = Color.White)
                }
            }
        }

        if (schedules.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "No scheduled broadcasts in queue.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            schedules.forEach { job ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${job.status} • Sent ${job.sentCount}/${job.recipients.size} (Failed: ${job.failedCount})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (job.status == "COMPLETED") VenomColors.EmeraldAccent else VenomColors.CyanAccent
                            )
                            Text(
                                text = job.message.take(120),
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                        IconButton(onClick = { onDeleteSchedule(job.scheduleId) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_trash),
                                contentDescription = "Delete schedule",
                                tint = VenomColors.CrimsonAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================
// SCREEN 6: SMART HUMAN HANDOVER
// ============================================================
@Composable
fun HumanHandoverSection(
    account: WhatsAppAccount,
    adminAllowed: Boolean,
    onUpdateToggles: (WhatsAppToggles) -> Unit,
    onSaveHandover: (WhatsAppHandoverConfig) -> Unit
) {
    var pauseMin by remember(account.accountId) { mutableStateOf(account.handoverConfig.pauseMinutes.toString()) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FeatureToggleHeader(
            title = "Smart Human Handover",
            subtitle = "Automatically pauses AI for a chat whenever you reply manually from your phone",
            checked = account.toggles.humanHandover,
            adminAllowed = adminAllowed,
            onCheckedChange = {
                onUpdateToggles(account.toggles.copy(humanHandover = it))
                onSaveHandover(account.handoverConfig.copy(enabled = it))
            }
        )

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Auto-Pause Duration After Manual Reply",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60, 120).forEach { mins ->
                        SmallChoiceChip(
                            label = "${mins}m",
                            selected = pauseMin == mins.toString(),
                            onClick = { pauseMin = mins.toString() }
                        )
                    }
                }
                OutlinedTextField(
                    value = pauseMin,
                    onValueChange = { pauseMin = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Pause AI Duration (minutes)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = sectionTextFieldColors()
                )
                Button(
                    onClick = {
                        onSaveHandover(
                            WhatsAppHandoverConfig(
                                enabled = account.toggles.humanHandover,
                                pauseMinutes = pauseMin.toIntOrNull()?.coerceIn(1, 1440) ?: 30
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Handover Settings", color = Color.White)
                }
            }
        }
    }
}

// ============================================================
// SCREEN 7: CONTACT WHITELIST / BLACKLIST & GROUP FILTER
// ============================================================
@Composable
fun FiltersSection(
    account: WhatsAppAccount,
    onSaveFilters: (WhatsAppFiltersConfig) -> Unit
) {
    var mode by remember(account.accountId) { mutableStateOf(account.filters.mode) }
    var whitelistText by remember(account.accountId) { mutableStateOf(account.filters.whitelist.joinToString(", ")) }
    var blacklistText by remember(account.accountId) { mutableStateOf(account.filters.blacklist.joinToString(", ")) }
    var replyInGroups by remember(account.accountId) { mutableStateOf(account.filters.replyInGroups) }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Contact Whitelist / Blacklist & Group Filter",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = VenomColors.TextPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all", "blacklist", "whitelist").forEach { m ->
                    SmallChoiceChip(
                        label = m.uppercase(),
                        selected = mode == m,
                        onClick = { mode = m }
                    )
                }
            }
            if (mode == "whitelist") {
                OutlinedTextField(
                    value = whitelistText,
                    onValueChange = { whitelistText = it },
                    label = { Text("Whitelisted Numbers (comma separated)") },
                    placeholder = { Text("919876543210, 919811122233") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                    colors = sectionTextFieldColors()
                )
            }
            if (mode == "blacklist") {
                OutlinedTextField(
                    value = blacklistText,
                    onValueChange = { blacklistText = it },
                    label = { Text("Blacklisted Numbers (comma separated)") },
                    placeholder = { Text("919876543210") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                    colors = sectionTextFieldColors()
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Allow Auto-Reply in WhatsApp Groups",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = replyInGroups,
                    onCheckedChange = { replyInGroups = it }
                )
            }
            Button(
                onClick = {
                    val wl = whitelistText.split(",", "\n").map { it.filter { c -> c.isDigit() } }.filter { it.length >= 10 }
                    val bl = blacklistText.split(",", "\n").map { it.filter { c -> c.isDigit() } }.filter { it.length >= 10 }
                    onSaveFilters(
                        account.filters.copy(
                            mode = mode,
                            whitelist = wl,
                            blacklist = bl,
                            replyInGroups = replyInGroups
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Contact & Group Filters", color = Color.White)
            }
        }
    }
}

// ============================================================
// SCREEN 8: LEAD / ORDER CRM & AUTO FOLLOW-UP TRACKER
// ============================================================
@Composable
fun LeadCrmSection(
    account: WhatsAppAccount,
    adminAllowed: Boolean,
    memories: List<WhatsAppContactMemory>,
    onUpdateToggles: (WhatsAppToggles) -> Unit,
    onUpdateLead: (jid: String, stage: String, value: String) -> Unit
) {
    val stages = listOf("NEW", "QUALIFIED", "PROPOSAL", "WON", "LOST")

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FeatureToggleHeader(
            title = "Lead / Order CRM Tracker",
            subtitle = "Track WhatsApp leads by stage (New, Qualified, Proposal, Won, Lost)",
            checked = account.toggles.crmTracking,
            adminAllowed = adminAllowed,
            onCheckedChange = { onUpdateToggles(account.toggles.copy(crmTracking = it)) }
        )

        if (memories.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "No CRM leads yet. Incoming WhatsApp contacts automatically appear here for stage tracking.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomColors.TextSecondary,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            memories.forEach { lead ->
                var valueDraft by remember(lead.jid, lead.leadValue) { mutableStateOf(lead.leadValue) }
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${lead.name.ifBlank { "+${lead.phone}" }} • Stage: ${lead.leadStage}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = VenomColors.TextPrimary
                        )
                        if (lead.lastMessageText.isNotBlank()) {
                            Text(
                                text = "Last msg: ${lead.lastMessageText.take(100)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = VenomColors.TextSecondary
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            stages.forEach { st ->
                                SmallChoiceChip(
                                    label = st,
                                    selected = lead.leadStage.equals(st, ignoreCase = true),
                                    onClick = { onUpdateLead(lead.jid, st, valueDraft.trim()) }
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = valueDraft,
                                onValueChange = { valueDraft = it },
                                label = { Text("Deal / Order Value") },
                                placeholder = { Text("e.g. INR 4,500") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = sectionTextFieldColors()
                            )
                            OutlinedButton(
                                onClick = { onUpdateLead(lead.jid, lead.leadStage, valueDraft.trim()) }
                            ) {
                                Text("Save")
                            }
                        }
                    }
                }
            }
        }
    }
}
