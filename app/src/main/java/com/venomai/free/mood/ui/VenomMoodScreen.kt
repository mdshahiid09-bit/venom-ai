package com.venomai.free.mood.ui

import com.venomai.free.R
import com.venomai.free.ui.components.VenomSectionHeroBanner
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.mood.CustomMood
import com.venomai.free.mood.MoodCategory
import com.venomai.free.mood.ResolvedMood
import com.venomai.free.mood.VenomMoodCatalog
import com.venomai.free.mood.VenomMoodEngine
import com.venomai.free.mood.VenomMoodState
import com.venomai.free.ui.screens.SectionScaffold

private val CUSTOM_ACCENT_SWATCHES = listOf(
    0xFF38BDF8L, 0xFFEC4899L, 0xFFFACC15L, 0xFF34D399L,
    0xFFA855F7L, 0xFFF97316L, 0xFFEF4444L, 0xFF6366F1L
)

private val QUICK_EMOJIS = listOf("✨", "🔥", "💖", "😎", "👑", "🧠", "🎯", "🌙", "🌸", "😂", "🎧", "⚡")

private val OPTIONAL_VOICES = listOf("", "Aoede", "Kore", "Leda", "Zephyr", "Achernar", "Despina", "Sulafat")

@Composable
fun VenomMoodScreen(
    moodState: VenomMoodState,
    isPaidUnlocked: Boolean,
    onBack: () -> Unit,
    onSelectMood: (String) -> Unit,
    onResetToNormal: () -> Unit,
    onUpdateToggles: ((VenomMoodState) -> VenomMoodState) -> Unit,
    onSaveCustomMood: (existingId: String?, name: String, emoji: String, stylePrompt: String, accentColorHex: Long, preferredVoiceId: String) -> Unit,
    onDeleteCustomMood: (String) -> Unit,
    onOpenUpgradePlan: () -> Unit
) {
    val activeMood = remember(moodState, isPaidUnlocked) {
        VenomMoodEngine.resolveActiveMood(moodState, isPaidUnlocked)
    }
    val accent = Color(activeMood.accentColorHex)

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<MoodCategory?>(null) }
    var showCustomDialog by remember { mutableStateOf(false) }
    var editingCustom by remember { mutableStateOf<CustomMood?>(null) }

    val builtIns = remember { VenomMoodCatalog.builtInMoods.map { VenomMoodEngine.toResolved(it) } }
    val filteredBuiltIns = remember(builtIns, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        builtIns.filter { mood ->
            val catOk = selectedCategory == null || mood.category == selectedCategory
            val qOk = q.isEmpty() ||
                mood.name.lowercase().contains(q) ||
                mood.id.lowercase().contains(q) ||
                (VenomMoodCatalog.findBuiltInById(mood.id)?.aliases?.any { it.lowercase().contains(q) } == true)
            catOk && qOk
        }
    }

    SectionScaffold(
        title = "Venom Mood",
        subtitle = "25 built-in moods, Custom Studio & zero-drop live tone sync",
        onBack = onBack
    ) {
        VenomSectionHeroBanner(
            imageRes = R.drawable.bg_mood_hero_banner,
            badgeText = "✨ 25+ MOODS",
            title = "Venom Mood Studio",
            subtitle = "Instant mid-call tone switching & Custom Mood Studio.",
            accentColor = Color(0xFFA855F7)
        )
        // 1. Active Mood + Glowing Orb Preview Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF0E1629),
            border = BorderStroke(1.2.dp, accent.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(accent.copy(alpha = 0.85f), accent.copy(alpha = 0.22f), Color(0xFF0B1120))
                            )
                        )
                        .border(1.5.dp, accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = activeMood.emoji, fontSize = 26.sp)
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${activeMood.name} Mood",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFFF8FAFC),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = activeMood.toneInstruction,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (activeMood.id != VenomMoodCatalog.DEFAULT_MOOD_ID) {
                            OutlinedButton(
                                onClick = onResetToNormal,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
                            ) {
                                Text("Reset to Normal", fontSize = 11.sp, color = accent)
                            }
                        }
                        if (!isPaidUnlocked) {
                            Button(
                                onClick = onOpenUpgradePlan,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B))
                            ) {
                                Text("Unlock All 25 + Custom", fontSize = 11.sp, color = Color(0xFF0B1120), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. 5 Persisted Toggles Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0E1629),
            border = BorderStroke(1.dp, Color(0xFF1E2D4A)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "MOOD CONTROLS",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF38BDF8),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                MoodToggleRow(
                    title = "Enable Venom Mood",
                    subtitle = "Apply selected mood tone across live voice & text chat",
                    checked = moodState.featureEnabled,
                    onCheckedChange = { v -> onUpdateToggles { it.copy(featureEnabled = v) } }
                )
                MoodToggleRow(
                    title = "Home Screen Mood Chip",
                    subtitle = "Show glowing quick-switch shortcut below Venom Orb",
                    checked = moodState.showHomeChip,
                    onCheckedChange = { v -> onUpdateToggles { it.copy(showHomeChip = v) } }
                )
                MoodToggleRow(
                    title = "Orb Color & Halo Sync",
                    subtitle = "Match subtle neon halo around Venom Orb to active mood",
                    checked = moodState.orbSyncEnabled,
                    onCheckedChange = { v -> onUpdateToggles { it.copy(orbSyncEnabled = v) } }
                )
                MoodToggleRow(
                    title = "Voice Switching (Next Call)",
                    subtitle = "Zero-drop live tone now; mood's voice applies from next session",
                    checked = moodState.voiceSwitchingEnabled,
                    onCheckedChange = { v -> onUpdateToggles { it.copy(voiceSwitchingEnabled = v) } }
                )
                MoodToggleRow(
                    title = "Midnight 12:00 AM Reset",
                    subtitle = "Auto-reset active mood to Normal at the start of each new day",
                    checked = moodState.midnightResetEnabled,
                    onCheckedChange = { v -> onUpdateToggles { it.copy(midnightResetEnabled = v) } }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3. Custom Mood Studio (Paid-Only, max 20)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0E1629),
            border = BorderStroke(1.dp, Color(0xFF2B224C)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CUSTOM MOOD STUDIO (${moodState.customMoods.size}/${VenomMoodCatalog.MAX_CUSTOM_MOODS})",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFA855F7),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isPaidUnlocked) "Create personalized moods with custom tone, color & voice" else "PRO / MAX feature — create up to 20 custom moods",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                    Button(
                        onClick = {
                            if (isPaidUnlocked) {
                                editingCustom = null
                                showCustomDialog = true
                            } else {
                                onOpenUpgradePlan()
                            }
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPaidUnlocked) Color(0xFFA855F7) else Color(0xFFF59E0B)
                        )
                    ) {
                        Text(
                            text = if (isPaidUnlocked) "+ New" else "Upgrade 🔒",
                            color = Color(0xFF0B1120),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (moodState.customMoods.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    moodState.customMoods.forEach { custom ->
                        val cAccent = Color(custom.accentColorHex)
                        val isSelected = activeMood.id == custom.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) cAccent.copy(alpha = 0.18f) else Color(0xFF141E36))
                                .border(
                                    1.dp,
                                    if (isSelected) cAccent else Color(0xFF253454),
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    if (isPaidUnlocked) onSelectMood(custom.id) else onOpenUpgradePlan()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = custom.emoji, fontSize = 20.sp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = custom.name,
                                    color = Color(0xFFF8FAFC),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = custom.stylePrompt,
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isPaidUnlocked) {
                                TextButton(onClick = {
                                    editingCustom = custom
                                    showCustomDialog = true
                                }) {
                                    Text("Edit", color = Color(0xFF38BDF8), fontSize = 11.sp)
                                }
                            }
                            TextButton(onClick = { onDeleteCustomMood(custom.id) }) {
                                Text("Delete", color = Color(0xFFF43F5E), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 4. Built-in 25 Moods Browser
        Text(
            text = "25 BUILT-IN MOODS (6 FREE • 19 PRO/MAX)",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF38BDF8),
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search built-in moods (Happy, Sad, Focus, Study...)", fontSize = 13.sp) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val cats: List<Pair<String, MoodCategory?>> = listOf(
                "All (25)" to null,
                "Positive" to MoodCategory.POSITIVE,
                "Low" to MoodCategory.LOW,
                "Tense" to MoodCategory.TENSE,
                "Activity" to MoodCategory.ACTIVITY
            )
            cats.forEach { (label, cat) ->
                val selected = selectedCategory == cat
                Surface(
                    shape = CircleShape,
                    color = if (selected) Color(0xFF38BDF8).copy(alpha = 0.22f) else Color(0xFF131C31),
                    border = BorderStroke(1.dp, if (selected) Color(0xFF38BDF8) else Color(0xFF233252)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { selectedCategory = cat }
                ) {
                    Text(
                        text = label,
                        color = if (selected) Color(0xFF38BDF8) else Color(0xFFCBD5E1),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        filteredBuiltIns.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { mood ->
                    val isSelected = mood.id == activeMood.id
                    val isLocked = !mood.isFree && !isPaidUnlocked
                    val mAccent = Color(mood.accentColorHex)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) mAccent.copy(alpha = 0.20f) else Color(0xFF10182C))
                            .border(
                                width = if (isSelected) 1.4.dp else 1.dp,
                                color = if (isSelected) mAccent else Color(0xFF1E2D4A),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                if (isLocked) onOpenUpgradePlan() else onSelectMood(mood.id)
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = mood.emoji, fontSize = 19.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mood.name,
                                color = Color(0xFFF8FAFC),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isLocked) "PRO / MAX 🔒" else if (mood.isFree) "FREE" else mood.category.label,
                                color = if (isLocked) Color(0xFFF59E0B) else mAccent,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }

    if (showCustomDialog) {
        CustomMoodEditorDialog(
            initial = editingCustom,
            onDismiss = { showCustomDialog = false },
            onSave = { name, emoji, prompt, colorHex, voiceId ->
                onSaveCustomMood(editingCustom?.id, name, emoji, prompt, colorHex, voiceId)
                showCustomDialog = false
            }
        )
    }
}

@Composable
private fun MoodToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color(0xFFF8FAFC),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = Color(0xFF94A3B8),
                fontSize = 11.sp
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CustomMoodEditorDialog(
    initial: CustomMood?,
    onDismiss: () -> Unit,
    onSave: (name: String, emoji: String, stylePrompt: String, accentColorHex: Long, preferredVoiceId: String) -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var emoji by remember(initial) { mutableStateOf(initial?.emoji ?: "✨") }
    var stylePrompt by remember(initial) { mutableStateOf(initial?.stylePrompt.orEmpty()) }
    var accentColorHex by remember(initial) { mutableLongStateOf(initial?.accentColorHex ?: 0xFF38BDF8L) }
    var preferredVoice by remember(initial) { mutableStateOf(initial?.preferredVoiceId.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E1629),
        title = {
            Text(
                text = if (initial == null) "Create Custom Mood" else "Edit Custom Mood",
                color = Color(0xFFF8FAFC),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(32) },
                    label = { Text("Mood Name (e.g. Chill Mode)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QUICK_EMOJIS.forEach { e ->
                        Surface(
                            shape = CircleShape,
                            color = if (emoji == e) Color(0xFF38BDF8).copy(alpha = 0.28f) else Color(0xFF162036),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { emoji = e }
                        ) {
                            Text(text = e, fontSize = 18.sp, modifier = Modifier.padding(8.dp))
                        }
                    }
                }
                OutlinedTextField(
                    value = stylePrompt,
                    onValueChange = { stylePrompt = it.take(320) },
                    label = { Text("Tone & Style Instructions") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Orb Accent Color", color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CUSTOM_ACCENT_SWATCHES.forEach { hex ->
                        val selected = accentColorHex == hex
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(if (selected) 2.5.dp else 1.dp, if (selected) Color.White else Color.Transparent, CircleShape)
                                .clickable { accentColorHex = hex }
                        )
                    }
                }
                Text("Optional Voice (Next Call)", color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OPTIONAL_VOICES.forEach { v ->
                        val label = v.ifBlank { "Default" }
                        val selected = preferredVoice == v
                        Surface(
                            shape = CircleShape,
                            color = if (selected) Color(0xFF38BDF8).copy(alpha = 0.25f) else Color(0xFF162036),
                            border = BorderStroke(1.dp, if (selected) Color(0xFF38BDF8) else Color(0xFF26344F)),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { preferredVoice = v }
                        ) {
                            Text(
                                text = label,
                                color = if (selected) Color(0xFF38BDF8) else Color(0xFFCBD5E1),
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.trim().isNotEmpty() && stylePrompt.trim().isNotEmpty()) {
                        onSave(name.trim(), emoji, stylePrompt.trim(), accentColorHex, preferredVoice)
                    }
                },
                enabled = name.trim().isNotEmpty() && stylePrompt.trim().isNotEmpty()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color(0xFF94A3B8))
            }
        }
    )
}
