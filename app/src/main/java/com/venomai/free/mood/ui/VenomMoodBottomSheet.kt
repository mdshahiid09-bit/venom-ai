package com.venomai.free.mood.ui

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.venomai.free.mood.MoodCategory
import com.venomai.free.mood.ResolvedMood
import com.venomai.free.mood.VenomMoodCatalog
import com.venomai.free.mood.VenomMoodEngine
import com.venomai.free.mood.VenomMoodState

@Composable
fun HomeMoodShortcutChip(
    activeMood: ResolvedMood,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(activeMood.accentColorHex)
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.horizontalGradient(
                listOf(accent.copy(alpha = 0.78f), accent.copy(alpha = 0.35f))
            )
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = "${activeMood.emoji} ${activeMood.name}",
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "▾",
                fontSize = 11.sp,
                color = accent.copy(alpha = 0.8f)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VenomMoodPickerBottomSheet(
    moodState: VenomMoodState,
    isPaidUnlocked: Boolean,
    onDismiss: () -> Unit,
    onSelectMood: (String) -> Unit,
    onResetToNormal: () -> Unit,
    onOpenFullStudio: () -> Unit,
    onUpgradeRequired: (ResolvedMood) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<MoodCategory?>(null) }

    val allMoods = remember(moodState.customMoods) { VenomMoodEngine.allAvailableMoods(moodState) }
    val activeMood = remember(moodState, isPaidUnlocked) {
        VenomMoodEngine.resolveActiveMood(moodState, isPaidUnlocked)
    }
    val recentMoods = remember(moodState.recentMoodIds, allMoods) {
        moodState.recentMoodIds.mapNotNull { id -> allMoods.firstOrNull { it.id == id } }
    }

    val filteredMoods = remember(allMoods, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        allMoods.filter { mood ->
            val catOk = selectedCategory == null || mood.category == selectedCategory
            val queryOk = q.isEmpty() ||
                mood.name.lowercase().contains(q) ||
                mood.id.lowercase().contains(q) ||
                (VenomMoodCatalog.findBuiltInById(mood.id)?.aliases?.any { it.lowercase().contains(q) } == true)
            catOk && queryOk
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF0C1222)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Venom Mood",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFFF8FAFC),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Active: ${activeMood.emoji} ${activeMood.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(activeMood.accentColorHex)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (activeMood.id != VenomMoodCatalog.DEFAULT_MOOD_ID) {
                        TextButton(onClick = {
                            onResetToNormal()
                            onDismiss()
                        }) {
                            Text("Reset", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        }
                    }
                    TextButton(onClick = {
                        onDismiss()
                        onOpenFullStudio()
                    }) {
                        Text("Studio →", color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search mood (Happy, Sad, Khush, Study...)", fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (recentMoods.isNotEmpty() && searchQuery.isBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "RECENT",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8),
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    recentMoods.forEach { mood ->
                        val locked = !mood.isFree && !isPaidUnlocked
                        val accent = Color(mood.accentColorHex)
                        Surface(
                            shape = CircleShape,
                            color = if (mood.id == activeMood.id) accent.copy(alpha = 0.24f) else Color(0xFF162036),
                            border = BorderStroke(1.dp, accent.copy(alpha = if (mood.id == activeMood.id) 0.9f else 0.35f)),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    if (locked) {
                                        onUpgradeRequired(mood)
                                    } else {
                                        onSelectMood(mood.id)
                                        onDismiss()
                                    }
                                }
                        ) {
                            Text(
                                text = "${mood.emoji} ${mood.name}${if (locked) " 🔒" else ""}",
                                color = Color(0xFFF8FAFC),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Category filter pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val categories: List<Pair<String, MoodCategory?>> = listOf(
                    "All" to null,
                    "Positive" to MoodCategory.POSITIVE,
                    "Low" to MoodCategory.LOW,
                    "Tense" to MoodCategory.TENSE,
                    "Activity" to MoodCategory.ACTIVITY,
                    "Custom" to MoodCategory.CUSTOM
                )
                categories.forEach { (label, cat) ->
                    val selected = selectedCategory == cat
                    Surface(
                        shape = CircleShape,
                        color = if (selected) Color(0xFF38BDF8).copy(alpha = 0.22f) else Color(0xFF162036),
                        border = BorderStroke(1.dp, if (selected) Color(0xFF38BDF8) else Color(0xFF26344F)),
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

            Spacer(modifier = Modifier.height(12.dp))

            // 2-Column Mood Grid
            val rows = filteredMoods.chunked(2)
            if (rows.isEmpty()) {
                Text(
                    text = "No matching moods found.",
                    color = Color(0xFF94A3B8),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            } else {
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { mood ->
                            val isSelected = mood.id == activeMood.id
                            val isLocked = !mood.isFree && !isPaidUnlocked
                            val accent = Color(mood.accentColorHex)
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isSelected) accent.copy(alpha = 0.20f) else Color(0xFF131C31)
                                    )
                                    .border(
                                        width = if (isSelected) 1.4.dp else 1.dp,
                                        color = if (isSelected) accent else Color(0xFF22304C),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        if (isLocked) {
                                            onUpgradeRequired(mood)
                                        } else {
                                            onSelectMood(mood.id)
                                            onDismiss()
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = mood.emoji, fontSize = 18.sp)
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
                                        text = if (isLocked) "PRO / MAX 🔒" else mood.category.label,
                                        color = if (isLocked) Color(0xFFF59E0B) else accent.copy(alpha = 0.85f),
                                        fontSize = 10.sp,
                                        maxLines = 1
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
        }
    }
}
