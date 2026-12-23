package com.venomai.free.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.shortcuts.SectionTarget
import com.venomai.free.shortcuts.ShortcutIconKey
import com.venomai.free.shortcuts.ShortcutItem
import com.venomai.free.shortcuts.ShortcutKind
import com.venomai.free.shortcuts.ShortcutsCatalog
import com.venomai.free.shortcuts.ShortcutsStore
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.components.claySurface

@Composable
fun ShortcutsHubScreen(
    onOpenSection: (String) -> Unit,
    onRunVoiceCommand: (String, String) -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val store = remember(context) { ShortcutsStore(context) }
    var shortcuts by remember { mutableStateOf(store.load()) }
    var searchQuery by remember { mutableStateOf("") }
    var isEditMode by remember { mutableStateOf(false) }
    var showAddOrEditDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ShortcutItem?>(null) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val filteredPinned = remember(shortcuts, searchQuery) {
        ShortcutsCatalog.filterShortcuts(shortcuts, searchQuery)
    }
    val filteredSections = remember(searchQuery) {
        if (searchQuery.isBlank()) emptyList() else ShortcutsCatalog.filterSectionTargets(searchQuery)
    }

    fun persist(updated: List<ShortcutItem>) {
        shortcuts = updated
        store.save(updated)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        ClayColors.BgTop,
                        ClayColors.BgBottom
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            // Top Header Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ClayCircleIconButton(
                    iconRes = R.drawable.ic_arrow_back,
                    contentDescription = "Back",
                    tint = ClayColors.TextDark,
                    onClick = onBack
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SHORTCUTS",
                        style = MaterialTheme.typography.titleMedium,
                        color = ClayColors.TextDark,
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${shortcuts.size} pinned • Quick-enter any section or command",
                        style = MaterialTheme.typography.labelSmall,
                        color = ClayColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .claySurface(
                            color = if (isEditMode) ClayColors.UserBubbleSky else ClayColors.SurfaceWhite,
                            cornerRadius = 20.dp,
                            depth = 5.dp
                        )
                        .clickable { isEditMode = !isEditMode }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isEditMode) "Done" else "Edit",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isEditMode) ClayColors.AccentBlue else ClayColors.TextDark,
                        fontWeight = FontWeight.Bold
                    )
                }

                ClayCircleIconButton(
                    iconRes = R.drawable.ic_add,
                    contentDescription = "Add Custom Shortcut",
                    tint = ClayColors.AccentBlue,
                    color = ClayColors.UserBubbleSky,
                    onClick = {
                        editingItem = null
                        showAddOrEditDialog = true
                    }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Live Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                placeholder = {
                    Text(
                        text = "Search shortcuts or jump to any section...",
                        color = ClayColors.TextMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable { searchQuery = "" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_close),
                                contentDescription = "Clear search",
                                tint = ClayColors.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ClayColors.SurfaceWhite,
                    unfocusedContainerColor = ClayColors.SurfaceWhite,
                    focusedBorderColor = ClayColors.AccentBlue,
                    unfocusedBorderColor = ClayColors.UserBubbleSky,
                    focusedTextColor = ClayColors.TextDark,
                    unfocusedTextColor = ClayColors.TextDark
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (searchQuery.isBlank()) "PINNED SHORTCUTS" else "MATCHING SHORTCUTS",
                            style = MaterialTheme.typography.labelSmall,
                            color = ClayColors.TextMuted,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        )
                        if (isEditMode) {
                            Text(
                                text = "Reset Defaults",
                                style = MaterialTheme.typography.labelSmall,
                                color = ClayColors.AccentBlue,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { showResetConfirm = true }
                            )
                        }
                    }
                }

                if (filteredPinned.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 5.dp)
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (searchQuery.isBlank()) "No shortcuts pinned yet" else "No pinned shortcut matched",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ClayColors.TextDark,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Tap + to pin any app section or custom voice command.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ClayColors.TextMuted
                                )
                            }
                        }
                    }
                } else {
                    val rows = filteredPinned.chunked(2)
                    items(rows, key = { pair -> pair.joinToString("_") { it.id } }) { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { item ->
                                ShortcutTileCard(
                                    item = item,
                                    isEditMode = isEditMode,
                                    canMoveUp = shortcuts.indexOfFirst { it.id == item.id } > 0,
                                    canMoveDown = shortcuts.indexOfFirst { it.id == item.id } in 0 until shortcuts.lastIndex,
                                    onClick = {
                                        if (isEditMode) {
                                            editingItem = item
                                            showAddOrEditDialog = true
                                        } else if (item.kind == ShortcutKind.APP_SECTION) {
                                            onOpenSection(item.targetKey)
                                        } else {
                                            onRunVoiceCommand(item.label, item.targetKey)
                                        }
                                    },
                                    onMoveUp = { persist(ShortcutsCatalog.moveShortcut(shortcuts, item.id, -1)) },
                                    onMoveDown = { persist(ShortcutsCatalog.moveShortcut(shortcuts, item.id, +1)) },
                                    onEdit = {
                                        editingItem = item
                                        showAddOrEditDialog = true
                                    },
                                    onDelete = {
                                        persist(ShortcutsCatalog.removeShortcut(shortcuts, item.id))
                                        onShowMessage("Removed '${item.label}'")
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Quick-Jump All Sections (appears automatically while searching)
                if (filteredSections.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "QUICK-ENTER ANY SECTION (${filteredSections.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = ClayColors.TextMuted,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        )
                    }
                    items(filteredSections, key = { it.key }) { target ->
                        val alreadyPinned = shortcuts.any {
                            it.kind == ShortcutKind.APP_SECTION && it.targetKey == target.key
                        }
                        QuickSectionRow(
                            target = target,
                            alreadyPinned = alreadyPinned,
                            onOpen = { onOpenSection(target.key) },
                            onPin = {
                                val next = ShortcutsCatalog.addShortcut(
                                    shortcuts,
                                    ShortcutItem(
                                        id = "sec_${target.key}_${System.currentTimeMillis()}",
                                        label = target.label,
                                        subtitle = target.category,
                                        kind = ShortcutKind.APP_SECTION,
                                        targetKey = target.key,
                                        iconKey = target.iconKey
                                    )
                                )
                                persist(next)
                                onShowMessage("Pinned '${target.label}'")
                            }
                        )
                    }
                }

                // Add Custom Shortcut CTA Banner
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .claySurface(color = ClayColors.UserBubbleSky, cornerRadius = 22.dp, depth = 5.dp)
                            .clickable {
                                editingItem = null
                                showAddOrEditDialog = true
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(ClayColors.SurfaceWhite),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_add),
                                contentDescription = null,
                                tint = ClayColors.AccentBlue,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Add Custom Shortcut",
                                style = MaterialTheme.typography.titleSmall,
                                color = ClayColors.TextDark,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Pin any of ${ShortcutsCatalog.ALL_SECTION_TARGETS.size} app sections or a 1-tap voice command",
                                style = MaterialTheme.typography.bodySmall,
                                color = ClayColors.TextMuted
                            )
                        }
                        Icon(
                            painter = painterResource(id = R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = ClayColors.AccentBlue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    if (showAddOrEditDialog) {
        AddOrEditShortcutDialog(
            initial = editingItem,
            existingPinnedSectionKeys = shortcuts
                .filter { it.kind == ShortcutKind.APP_SECTION }
                .map { it.targetKey }
                .toSet(),
            onDismiss = {
                showAddOrEditDialog = false
                editingItem = null
            },
            onSave = { item ->
                val updated = if (editingItem == null) {
                    ShortcutsCatalog.addShortcut(shortcuts, item)
                } else {
                    ShortcutsCatalog.updateShortcut(shortcuts, item)
                }
                persist(updated)
                onShowMessage(if (editingItem == null) "Shortcut '${item.label}' added" else "Shortcut '${item.label}' updated")
                showAddOrEditDialog = false
                editingItem = null
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = ClayColors.SurfaceWhite,
            title = { Text("Reset Shortcuts?", color = ClayColors.TextDark, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This restores the 4 default shortcuts (Voice Studio, Girlfriend Mode, Venom Lab, Venom Notes).",
                    color = ClayColors.TextMuted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        shortcuts = store.resetToDefaults()
                        isEditMode = false
                        showResetConfirm = false
                        onShowMessage("Shortcuts reset to defaults")
                    }
                ) {
                    Text("Reset", color = ClayColors.AccentBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel", color = ClayColors.TextMuted)
                }
            }
        )
    }
}

@Composable
private fun ShortcutTileCard(
    item: ShortcutItem,
    isEditMode: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isVoiceCmd = item.kind == ShortcutKind.VOICE_COMMAND
    Column(
        modifier = modifier
            .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 22.dp, depth = 6.dp)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isVoiceCmd) Color(0xFFE0F2FE) else ClayColors.UserBubbleSky),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = shortcutIconDrawable(item.iconKey)),
                    contentDescription = item.label,
                    tint = if (isVoiceCmd) Color(0xFF0284C7) else ClayColors.AccentBlue,
                    modifier = Modifier.size(20.dp)
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isVoiceCmd) Color(0xFFDCFCE7) else Color(0xFFEFF6FF))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (isVoiceCmd) "VOICE" else "OPEN",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    color = if (isVoiceCmd) Color(0xFF059669) else ClayColors.AccentBlue,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Text(
            text = item.label,
            style = MaterialTheme.typography.titleSmall,
            color = ClayColors.TextDark,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = item.subtitle.ifBlank { if (isVoiceCmd) item.targetKey else "Quick Section" },
            style = MaterialTheme.typography.labelSmall,
            color = ClayColors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (isEditMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Prev",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (canMoveUp) ClayColors.AccentBlue else ClayColors.TextMuted.copy(alpha = 0.4f),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(enabled = canMoveUp, onClick = onMoveUp)
                    )
                    Text(
                        text = "Next",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (canMoveDown) ClayColors.AccentBlue else ClayColors.TextMuted.copy(alpha = 0.4f),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(enabled = canMoveDown, onClick = onMoveDown)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Edit",
                        style = MaterialTheme.typography.labelSmall,
                        color = ClayColors.TextDark,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onEdit)
                    )
                    Icon(
                        painter = painterResource(id = R.drawable.ic_trash),
                        contentDescription = "Delete",
                        tint = Color(0xFFDC2626),
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onDelete)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickSectionRow(
    target: SectionTarget,
    alreadyPinned: Boolean,
    onOpen: () -> Unit,
    onPin: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .claySurface(color = ClayColors.SurfaceWhite, cornerRadius = 18.dp, depth = 4.dp)
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ClayColors.UserBubbleSky),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = shortcutIconDrawable(target.iconKey)),
                contentDescription = null,
                tint = ClayColors.AccentBlue,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = target.label,
                style = MaterialTheme.typography.bodyMedium,
                color = ClayColors.TextDark,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = target.category,
                style = MaterialTheme.typography.labelSmall,
                color = ClayColors.TextMuted
            )
        }
        if (alreadyPinned) {
            Text(
                text = "Pinned",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF059669),
                fontWeight = FontWeight.Bold
            )
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(ClayColors.UserBubbleSky)
                    .clickable(onClick = onPin)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "+ Pin",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.AccentBlue,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun AddOrEditShortcutDialog(
    initial: ShortcutItem?,
    existingPinnedSectionKeys: Set<String>,
    onDismiss: () -> Unit,
    onSave: (ShortcutItem) -> Unit
) {
    var selectedKind by remember { mutableStateOf(initial?.kind ?: ShortcutKind.APP_SECTION) }
    var sectionSearch by remember { mutableStateOf("") }
    var selectedSectionKey by remember {
        mutableStateOf(
            if (initial?.kind == ShortcutKind.APP_SECTION) initial.targetKey
            else ShortcutsCatalog.ALL_SECTION_TARGETS.firstOrNull { it.key !in existingPinnedSectionKeys }?.key
                ?: ShortcutsCatalog.ALL_SECTION_TARGETS.first().key
        )
    }
    var customLabel by remember { mutableStateOf(initial?.label ?: "") }
    var voiceCommandText by remember {
        mutableStateOf(if (initial?.kind == ShortcutKind.VOICE_COMMAND) initial.targetKey else "")
    }
    var selectedIcon by remember { mutableStateOf(initial?.iconKey ?: ShortcutIconKey.GRID) }

    val matchingSections = remember(sectionSearch) {
        ShortcutsCatalog.filterSectionTargets(sectionSearch)
    }
    val activeSection = remember(selectedSectionKey) {
        ShortcutsCatalog.findSectionTarget(selectedSectionKey)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ClayColors.SurfaceWhite,
        title = {
            Text(
                text = if (initial == null) "Add Custom Shortcut" else "Edit Shortcut",
                color = ClayColors.TextDark,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Type Switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        ShortcutKind.APP_SECTION to "App Section",
                        ShortcutKind.VOICE_COMMAND to "Voice Command"
                    ).forEach { (kind, title) ->
                        val active = selectedKind == kind
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) ClayColors.AccentBlue else ClayColors.UserBubbleSky)
                                .clickable {
                                    selectedKind = kind
                                    if (kind == ShortcutKind.VOICE_COMMAND && selectedIcon == ShortcutIconKey.GRID) {
                                        selectedIcon = ShortcutIconKey.MIC
                                    }
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) Color.White else ClayColors.TextDark,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (selectedKind == ShortcutKind.APP_SECTION) {
                    OutlinedTextField(
                        value = sectionSearch,
                        onValueChange = { sectionSearch = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        placeholder = { Text("Search any app section...", style = MaterialTheme.typography.bodySmall) }
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 175.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(matchingSections, key = { it.key }) { sec ->
                            val isSelected = sec.key == selectedSectionKey
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) ClayColors.UserBubbleSky else Color(0xFFF8FAFC))
                                    .clickable {
                                        selectedSectionKey = sec.key
                                        selectedIcon = sec.iconKey
                                        if (customLabel.isBlank() || initial == null) {
                                            customLabel = sec.label
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = shortcutIconDrawable(sec.iconKey)),
                                    contentDescription = null,
                                    tint = ClayColors.AccentBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sec.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ClayColors.TextDark,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                    Text(
                                        text = sec.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp,
                                        color = ClayColors.TextMuted
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_check),
                                        contentDescription = null,
                                        tint = ClayColors.AccentBlue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = customLabel,
                        onValueChange = { customLabel = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        label = { Text("Shortcut Label") },
                        placeholder = { Text(activeSection?.label ?: "Custom name") }
                    )
                } else {
                    OutlinedTextField(
                        value = customLabel,
                        onValueChange = { customLabel = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        label = { Text("Shortcut Name") },
                        placeholder = { Text("e.g. Morning Briefing") }
                    )
                    OutlinedTextField(
                        value = voiceCommandText,
                        onValueChange = { voiceCommandText = it },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        label = { Text("Voice Command / Prompt") },
                        placeholder = { Text("e.g. Aaj ka mausam aur calendar briefing sunao") }
                    )
                }

                // Icon Picker Row
                Text(
                    text = "Icon",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClayColors.TextMuted,
                    fontWeight = FontWeight.Bold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ShortcutIconKey.entries) { iconKey ->
                        val active = selectedIcon == iconKey
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) ClayColors.AccentBlue else ClayColors.UserBubbleSky)
                                .clickable { selectedIcon = iconKey },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = shortcutIconDrawable(iconKey)),
                                contentDescription = iconKey.label,
                                tint = if (active) Color.White else ClayColors.AccentBlue,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            val canSave = if (selectedKind == ShortcutKind.APP_SECTION) {
                selectedSectionKey.isNotBlank()
            } else {
                customLabel.trim().isNotEmpty() && voiceCommandText.trim().isNotEmpty()
            }
            TextButton(
                enabled = canSave,
                onClick = {
                    val finalLabel = if (selectedKind == ShortcutKind.APP_SECTION) {
                        customLabel.trim().ifEmpty { activeSection?.label ?: "Shortcut" }
                    } else {
                        customLabel.trim()
                    }
                    val finalSubtitle = if (selectedKind == ShortcutKind.APP_SECTION) {
                        activeSection?.category ?: "App Section"
                    } else {
                        voiceCommandText.trim().take(40)
                    }
                    val finalTarget = if (selectedKind == ShortcutKind.APP_SECTION) {
                        selectedSectionKey
                    } else {
                        voiceCommandText.trim()
                    }
                    onSave(
                        ShortcutItem(
                            id = initial?.id ?: "custom_${System.currentTimeMillis()}",
                            label = finalLabel,
                            subtitle = finalSubtitle,
                            kind = selectedKind,
                            targetKey = finalTarget,
                            iconKey = selectedIcon
                        )
                    )
                }
            ) {
                Text("Save", color = ClayColors.AccentBlue, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ClayColors.TextMuted)
            }
        }
    )
}

private fun shortcutIconDrawable(key: ShortcutIconKey): Int = when (key) {
    ShortcutIconKey.GRID -> R.drawable.ic_shortcuts_grid
    ShortcutIconKey.MIC -> R.drawable.ic_mic
    ShortcutIconKey.SPARK -> R.drawable.ic_spark
    ShortcutIconKey.LAB -> R.drawable.ic_layers
    ShortcutIconKey.NOTES -> R.drawable.ic_document
    ShortcutIconKey.SETTINGS -> R.drawable.ic_settings
    ShortcutIconKey.SHIELD -> R.drawable.ic_shield
    ShortcutIconKey.BOLT -> R.drawable.ic_bolt
    ShortcutIconKey.CHAT -> R.drawable.ic_chat
    ShortcutIconKey.EYE -> R.drawable.ic_eye
    ShortcutIconKey.CAMERA -> R.drawable.ic_camera
    ShortcutIconKey.KEY -> R.drawable.ic_key
}
