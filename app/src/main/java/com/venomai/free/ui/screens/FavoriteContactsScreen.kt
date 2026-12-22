package com.venomai.free.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import com.venomai.free.R
import com.venomai.free.data.contacts.FavoriteContact
import com.venomai.free.data.contacts.FavoriteContactMutationResult
import com.venomai.free.data.contacts.FavoriteContactsActions
import com.venomai.free.data.contacts.FavoriteContactsSettings
import com.venomai.free.ui.theme.VenomColors

private val VenomBg = VenomColors.DeepSpace
private val VenomCard = VenomColors.MidnightSurface
private val VenomSurface = VenomColors.MidnightSurface
private val VenomCyan = VenomColors.CyanAccent
private val VenomEmerald = VenomColors.EmeraldAccent
private val VenomPurple = VenomColors.VioletAccent
private val VenomRed = VenomColors.CrimsonAccent
private val VenomTextPrimary = VenomColors.TextPrimary
private val VenomTextSecondary = VenomColors.TextSecondary

@Composable
fun FavoriteContactsScreen(
    contacts: List<FavoriteContact>,
    settings: FavoriteContactsSettings,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddContact: (FavoriteContact) -> FavoriteContactMutationResult,
    onUpdateContact: (FavoriteContact) -> FavoriteContactMutationResult,
    onDeleteContact: (String) -> Unit,
    onCallContact: (FavoriteContact) -> Unit,
    onOpenWhatsApp: (FavoriteContact, String) -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var detailContact by remember { mutableStateOf<FavoriteContact?>(null) }
    var editingContact by remember { mutableStateOf<FavoriteContact?>(null) }
    var showAddEditDialog by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<FavoriteContact?>(null) }
    var confirmCallCandidate by remember { mutableStateOf<FavoriteContact?>(null) }
    var formPrefillName by remember { mutableStateOf("") }
    var formPrefillPhone by remember { mutableStateOf("") }
    var formPrefillPhoto by remember { mutableStateOf("") }
    var pickerNotice by remember { mutableStateOf<String?>(null) }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri: Uri? ->
        if (uri != null) {
            val picked = FavoriteContactsActions.extractFromPickedUri(context, uri)
            if (picked != null && picked.phoneNumber.isNotBlank()) {
                editingContact = null
                formPrefillName = picked.name
                formPrefillPhone = picked.phoneNumber
                formPrefillPhoto = if (settings.autoSyncPhonePhotos) picked.photoUri else ""
                pickerNotice = null
                showAddEditDialog = true
            } else {
                pickerNotice = "Could not read phone number from selected contact. Ensure Contacts permission is granted or enter manually."
            }
        }
    }

    val readContactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            contactPickerLauncher.launch(null)
        } else {
            pickerNotice = "Contacts permission denied. You can still add favorite contacts manually below."
        }
    }

    val filterOptions = listOf("All", "Family", "Friends", "Work", "VIP")
    val filteredContacts = remember(contacts, searchQuery, selectedFilter) {
        contacts.filter { c ->
            val matchesFilter = when (selectedFilter) {
                "All" -> true
                "Family" -> c.relationship.contains("mother", true) ||
                    c.relationship.contains("father", true) ||
                    c.relationship.contains("mummy", true) ||
                    c.relationship.contains("papa", true) ||
                    c.relationship.contains("family", true) ||
                    c.relationship.contains("brother", true) ||
                    c.relationship.contains("sister", true)
                "Friends" -> c.relationship.contains("friend", true) || c.relationship.contains("bestie", true)
                "Work" -> c.relationship.contains("work", true) || c.relationship.contains("colleague", true) || c.relationship.contains("boss", true)
                "VIP" -> c.customLabels.any { it.equals("VIP", true) }
                else -> true
            }
            val q = searchQuery.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                c.name.lowercase().contains(q) ||
                c.nickname.lowercase().contains(q) ||
                c.relationship.lowercase().contains(q) ||
                c.phoneNumber.contains(q) ||
                c.customLabels.any { it.lowercase().contains(q) }
            matchesFilter && matchesQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VenomBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = "Back",
                    tint = VenomTextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Favorite Contacts",
                    style = MaterialTheme.typography.titleLarge,
                    color = VenomTextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (settings.moduleEnabled) "${contacts.size} saved • AI Voice & Rules Active" else "Module Paused in Settings",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (settings.moduleEnabled) VenomEmerald else Color(0xFFFFB74D)
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(
                    painter = painterResource(R.drawable.ic_settings),
                    contentDescription = "Favorite Contacts Settings",
                    tint = VenomCyan
                )
            }
            Button(
                onClick = {
                    editingContact = null
                    formPrefillName = ""
                    formPrefillPhone = ""
                    formPrefillPhoto = ""
                    showAddEditDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = VenomCyan, contentColor = VenomBg),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("+ Add", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
            }
        }

        pickerNotice?.takeIf { it.isNotBlank() }?.let { notice ->
            Surface(
                color = Color(0xFF2D1E14),
                border = BorderStroke(1.dp, Color(0xFFFFB74D).copy(alpha = 0.5f)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFD180),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { pickerNotice = null }) {
                        Text("OK", color = VenomCyan)
                    }
                }
            }
        }

        // Search & Quick Pick Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search name, nickname, relation...", color = VenomTextSecondary) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomCyan,
                    unfocusedBorderColor = VenomTextSecondary.copy(alpha = 0.3f),
                    focusedTextColor = VenomTextPrimary,
                    unfocusedTextColor = VenomTextPrimary
                )
            )
            OutlinedButton(
                onClick = {
                    if (FavoriteContactsActions.hasReadContactsPermission(context)) {
                        contactPickerLauncher.launch(null)
                    } else {
                        readContactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    }
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, VenomCyan.copy(alpha = 0.5f))
            ) {
                Text("Pick", color = VenomCyan, fontWeight = FontWeight.SemiBold)
            }
        }

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filterOptions.forEach { filter ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    label = { Text(filter) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = VenomCyan.copy(alpha = 0.18f),
                        selectedLabelColor = VenomCyan
                    )
                )
            }
        }

        if (filteredContacts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = VenomCard),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, VenomCyan.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (contacts.isEmpty()) "No Favorite Contacts Yet" else "No Matching Contacts",
                            style = MaterialTheme.typography.titleMedium,
                            color = VenomTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Add family, friends, or VIP contacts with nicknames & custom AI instructions so Venom AI can call, open WhatsApp, and follow your personal rules.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomTextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (FavoriteContactsActions.hasReadContactsPermission(context)) {
                                        contactPickerLauncher.launch(null)
                                    } else {
                                        readContactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    }
                                }
                            ) {
                                Text("Phone Picker", color = VenomCyan)
                            }
                            Button(
                                onClick = {
                                    editingContact = null
                                    formPrefillName = ""
                                    formPrefillPhone = ""
                                    formPrefillPhoto = ""
                                    showAddEditDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = VenomCyan, contentColor = VenomBg)
                            ) {
                                Text("Add Manually", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredContacts, key = { it.id }) { contact ->
                    FavoriteContactCard(
                        contact = contact,
                        onOpenDetails = { detailContact = contact },
                        onCall = {
                            if (contact.requireCallConfirmation || settings.confirmBeforeCall) {
                                confirmCallCandidate = contact
                            } else {
                                onCallContact(contact)
                            }
                        },
                        onWhatsApp = { onOpenWhatsApp(contact, "") }
                    )
                }
            }
        }
    }

    // Contact Details Dialog
    detailContact?.let { contact ->
        FavoriteContactDetailsDialog(
            contact = contact,
            onDismiss = { detailContact = null },
            onCall = {
                detailContact = null
                if (contact.requireCallConfirmation || settings.confirmBeforeCall) {
                    confirmCallCandidate = contact
                } else {
                    onCallContact(contact)
                }
            },
            onWhatsApp = {
                detailContact = null
                onOpenWhatsApp(contact, "")
            },
            onSms = {
                detailContact = null
                FavoriteContactsActions.launchSms(context, contact.phoneNumber)
            },
            onEdit = {
                detailContact = null
                editingContact = contact
                showAddEditDialog = true
            },
            onDelete = {
                detailContact = null
                deleteCandidate = contact
            }
        )
    }

    // Add / Edit Contact Dialog
    if (showAddEditDialog) {
        FavoriteContactEditorDialog(
            existing = editingContact,
            prefillName = formPrefillName,
            prefillPhone = formPrefillPhone,
            prefillPhoto = formPrefillPhoto,
            onPickPhoneContact = {
                if (FavoriteContactsActions.hasReadContactsPermission(context)) {
                    contactPickerLauncher.launch(null)
                } else {
                    readContactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                }
            },
            onDismiss = {
                showAddEditDialog = false
                editingContact = null
            },
            onSave = { candidate ->
                val res = if (editingContact == null) onAddContact(candidate) else onUpdateContact(candidate)
                if (res is FavoriteContactMutationResult.Success) {
                    showAddEditDialog = false
                    editingContact = null
                }
                res
            }
        )
    }

    // Delete Confirmation Dialog
    deleteCandidate?.let { contact ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = VenomSurface,
            title = { Text("Remove ${contact.name}?", color = VenomTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This removes ${contact.name}, their nickname, and custom AI rules from Favorite Contacts.",
                    color = VenomTextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteContact(contact.id)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VenomRed)
                ) {
                    Text("Delete", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("Cancel", color = VenomTextSecondary)
                }
            }
        )
    }

    // Call Confirmation Dialog
    confirmCallCandidate?.let { contact ->
        AlertDialog(
            onDismissRequest = { confirmCallCandidate = null },
            containerColor = VenomSurface,
            title = { Text("Call ${contact.name}?", color = VenomTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Number: ${contact.phoneNumber}", color = VenomTextSecondary)
                    if (contact.aiRules.isNotBlank()) {
                        Text("Rule: ${contact.aiRules}", color = VenomCyan, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmCallCandidate = null
                        onCallContact(contact)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VenomEmerald, contentColor = VenomBg)
                ) {
                    Text("Call Now", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCallCandidate = null }) {
                    Text("Cancel", color = VenomTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun FavoriteContactCard(
    contact: FavoriteContact,
    onOpenDetails: () -> Unit,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = VenomCard),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, VenomCyan.copy(alpha = 0.2f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetails)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(VenomCyan, VenomPurple))),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = contact.name.take(1).uppercase(),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = contact.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (contact.nickname.isNotBlank()) {
                        Surface(
                            color = VenomCyan.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = contact.nickname,
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomCyan,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = listOfNotNull(
                        contact.relationship.takeIf { it.isNotBlank() },
                        contact.phoneNumber
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = VenomTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (contact.aiInstructions.isNotBlank() || contact.aiRules.isNotBlank()) {
                    Text(
                        text = "AI Rule: ${contact.aiRules.ifBlank { contact.aiInstructions }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = VenomEmerald.copy(alpha = 0.16f),
                    modifier = Modifier.clickable(onClick = onCall)
                ) {
                    Text(
                        text = "Call",
                        color = VenomEmerald,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = VenomCyan.copy(alpha = 0.16f),
                    modifier = Modifier.clickable(onClick = onWhatsApp)
                ) {
                    Text(
                        text = "WA",
                        color = VenomCyan,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteContactDetailsDialog(
    contact: FavoriteContact,
    onDismiss: () -> Unit,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onSms: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VenomSurface,
        title = {
            Column {
                Text(contact.name, color = VenomTextPrimary, fontWeight = FontWeight.Bold)
                val sub = listOfNotNull(
                    contact.nickname.takeIf { it.isNotBlank() }?.let { "Nickname: $it" },
                    contact.relationship.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                if (sub.isNotBlank()) {
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = VenomCyan)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Phone: ${contact.phoneNumber}", color = VenomTextPrimary, style = MaterialTheme.typography.bodyMedium)
                Text("WhatsApp: ${contact.effectiveWhatsAppNumber()}", color = VenomTextSecondary, style = MaterialTheme.typography.bodyMedium)
                if (contact.customLabels.isNotEmpty()) {
                    Text("Labels: ${contact.customLabels.joinToString(", ")}", color = VenomTextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider(color = VenomTextSecondary.copy(alpha = 0.2f))
                Text("Custom AI Instructions", color = VenomCyan, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = contact.aiInstructions.ifBlank { "No custom instructions set." },
                    color = VenomTextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Contact AI Rules", color = VenomEmerald, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = contact.aiRules.ifBlank { "No specific rules set." },
                    color = VenomTextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onCall,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = VenomEmerald, contentColor = VenomBg)
                    ) { Text("Call", fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = onWhatsApp,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = VenomCyan, contentColor = VenomBg)
                    ) { Text("WhatsApp", fontWeight = FontWeight.Bold) }
                }
                OutlinedButton(onClick = onSms, modifier = Modifier.fillMaxWidth()) {
                    Text("Send SMS", color = VenomTextPrimary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onEdit) {
                Text("Edit", color = VenomCyan, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) {
                    Text("Delete", color = VenomRed)
                }
                TextButton(onClick = onDismiss) {
                    Text("Close", color = VenomTextSecondary)
                }
            }
        }
    )
}

@Composable
private fun FavoriteContactEditorDialog(
    existing: FavoriteContact?,
    prefillName: String,
    prefillPhone: String,
    prefillPhoto: String,
    onPickPhoneContact: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (FavoriteContact) -> FavoriteContactMutationResult
) {
    var name by remember(existing, prefillName) { mutableStateOf(existing?.name ?: prefillName) }
    var phone by remember(existing, prefillPhone) { mutableStateOf(existing?.phoneNumber ?: prefillPhone) }
    var whatsapp by remember(existing) { mutableStateOf(existing?.whatsappNumber ?: "") }
    var relationship by remember(existing) { mutableStateOf(existing?.relationship ?: "") }
    var nickname by remember(existing) { mutableStateOf(existing?.nickname ?: "") }
    var labels by remember(existing) { mutableStateOf(existing?.customLabels?.joinToString(", ") ?: "") }
    var aiInstructions by remember(existing) { mutableStateOf(existing?.aiInstructions ?: "") }
    var aiRules by remember(existing) { mutableStateOf(existing?.aiRules ?: "") }
    var preferWhatsApp by remember(existing) { mutableStateOf(existing?.preferWhatsApp ?: false) }
    var confirmCall by remember(existing) { mutableStateOf(existing?.requireCallConfirmation ?: true) }
    var confirmWa by remember(existing) { mutableStateOf(existing?.requireWhatsAppConfirmation ?: true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VenomSurface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existing == null) "Add Favorite Contact" else "Edit ${existing.name}",
                    color = VenomTextPrimary,
                    fontWeight = FontWeight.Bold
                )
                if (existing == null) {
                    TextButton(onClick = onPickPhoneContact) {
                        Text("Pick Contact", color = VenomCyan)
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg!!, color = VenomRed, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = whatsapp, onValueChange = { whatsapp = it }, label = { Text("WhatsApp Number (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = nickname, onValueChange = { nickname = it }, label = { Text("Nickname (e.g. Mummy, Bestie)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = relationship, onValueChange = { relationship = it }, label = { Text("Relationship (e.g. Mother, Friend)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = labels, onValueChange = { labels = it }, label = { Text("Custom Labels (comma separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = aiInstructions, onValueChange = { aiInstructions = it }, label = { Text("Custom AI Instructions") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = aiRules, onValueChange = { aiRules = it }, label = { Text("Contact Rules (e.g. Always reply in Hinglish)") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Prefer WhatsApp", color = VenomTextPrimary, style = MaterialTheme.typography.bodySmall)
                    Switch(checked = preferWhatsApp, onCheckedChange = { preferWhatsApp = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Confirm Before Call", color = VenomTextPrimary, style = MaterialTheme.typography.bodySmall)
                    Switch(checked = confirmCall, onCheckedChange = { confirmCall = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Confirm Before WhatsApp", color = VenomTextPrimary, style = MaterialTheme.typography.bodySmall)
                    Switch(checked = confirmWa, onCheckedChange = { confirmWa = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val candidate = (existing ?: FavoriteContact(name = name, phoneNumber = phone)).copy(
                        name = name,
                        phoneNumber = phone,
                        whatsappNumber = whatsapp,
                        photoUri = existing?.photoUri ?: prefillPhoto,
                        relationship = relationship,
                        nickname = nickname,
                        customLabels = labels.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                        aiInstructions = aiInstructions,
                        aiRules = aiRules,
                        preferWhatsApp = preferWhatsApp,
                        requireCallConfirmation = confirmCall,
                        requireWhatsAppConfirmation = confirmWa
                    )
                    when (val res = onSave(candidate)) {
                        is FavoriteContactMutationResult.Success -> errorMsg = null
                        is FavoriteContactMutationResult.Failure -> errorMsg = res.error
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = VenomCyan, contentColor = VenomBg)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = VenomTextSecondary)
            }
        }
    )
}

@Composable
fun FavoriteContactsSettingsScreen(
    settings: FavoriteContactsSettings,
    onBack: () -> Unit,
    onUpdateSettings: ((FavoriteContactsSettings) -> FavoriteContactsSettings) -> Unit
) {
    val context = LocalContext.current
    var hasContactsPerm by remember { mutableStateOf(FavoriteContactsActions.hasReadContactsPermission(context)) }
    var hasCallPerm by remember { mutableStateOf(FavoriteContactsActions.hasCallPhonePermission(context)) }

    val contactsPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasContactsPerm = FavoriteContactsActions.hasReadContactsPermission(context)
    }
    val callPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCallPerm = FavoriteContactsActions.hasCallPhonePermission(context)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VenomBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = "Back", tint = VenomTextPrimary)
            }
            Spacer(Modifier.width(4.dp))
            Column {
                Text("Favorite Contacts Settings", style = MaterialTheme.typography.titleLarge, color = VenomTextPrimary, fontWeight = FontWeight.Bold)
                Text("Toggles, AI Context, Permissions & Preferences", style = MaterialTheme.typography.labelSmall, color = VenomTextSecondary)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsToggleCard(
                title = "Favorite Contacts Module",
                subtitle = "Master switch for Favorite Contacts lookup & quick actions",
                checked = settings.moduleEnabled,
                onCheckedChange = { v -> onUpdateSettings { it.copy(moduleEnabled = v) } }
            )
            SettingsToggleCard(
                title = "AI Context & Memory Sync",
                subtitle = "Venom AI remembers nicknames, relationships & per-contact rules",
                checked = settings.aiAutoContextEnabled,
                onCheckedChange = { v -> onUpdateSettings { it.copy(aiAutoContextEnabled = v) } }
            )
            SettingsToggleCard(
                title = "Gemini Live Voice Commands",
                subtitle = "Allow voice commands like 'Mummy ko call karo' & 'Rahul ka WhatsApp kholo'",
                checked = settings.voiceCommandsEnabled,
                onCheckedChange = { v -> onUpdateSettings { it.copy(voiceCommandsEnabled = v) } }
            )
            SettingsToggleCard(
                title = "Confirm Before Calling",
                subtitle = "Require explicit confirmation before placing a phone call",
                checked = settings.confirmBeforeCall,
                onCheckedChange = { v -> onUpdateSettings { it.copy(confirmBeforeCall = v) } }
            )
            SettingsToggleCard(
                title = "Confirm Before WhatsApp Message",
                subtitle = "Require confirmation before sending automated WhatsApp messages",
                checked = settings.confirmBeforeWhatsApp,
                onCheckedChange = { v -> onUpdateSettings { it.copy(confirmBeforeWhatsApp = v) } }
            )
            SettingsToggleCard(
                title = "Action Notifications & Status",
                subtitle = "Show confirmation & action status notices in Venom AI",
                checked = settings.showActionNotifications,
                onCheckedChange = { v -> onUpdateSettings { it.copy(showActionNotifications = v) } }
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = VenomCard),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Default Country Code", color = VenomTextPrimary, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("+91", "+1", "+44", "+971").forEach { code ->
                            FilterChip(
                                selected = settings.defaultCountryCode == code,
                                onClick = { onUpdateSettings { it.copy(defaultCountryCode = code) } },
                                label = { Text(code) }
                            )
                        }
                    }
                    Text("Preferred Channel", color = VenomTextPrimary, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("ASK", "CALL", "WHATSAPP").forEach { ch ->
                            FilterChip(
                                selected = settings.preferredChannel == ch,
                                onClick = { onUpdateSettings { it.copy(preferredChannel = ch) } },
                                label = { Text(ch) }
                            )
                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = VenomCard),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Minimum Necessary Permissions", color = VenomTextPrimary, fontWeight = FontWeight.Bold)
                    Text(
                        "Contacts permission is only used when picking a phone contact; Phone permission is optional (Dialer opens safely if denied).",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomTextSecondary
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Contacts (READ_CONTACTS)", color = VenomTextPrimary, style = MaterialTheme.typography.bodySmall)
                        if (hasContactsPerm) {
                            Text("Granted", color = VenomEmerald, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        } else {
                            OutlinedButton(onClick = { contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS) }) {
                                Text("Grant", color = VenomCyan)
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Direct Call (CALL_PHONE)", color = VenomTextPrimary, style = MaterialTheme.typography.bodySmall)
                        if (hasCallPerm) {
                            Text("Granted", color = VenomEmerald, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        } else {
                            OutlinedButton(onClick = { callPermLauncher.launch(Manifest.permission.CALL_PHONE) }) {
                                Text("Grant", color = VenomCyan)
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    ) {
                        Text("Open App Permissions in Android Settings", color = VenomCyan)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = VenomCard),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, color = VenomTextPrimary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Text(subtitle, color = VenomTextSecondary, style = MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(checkedThumbColor = VenomBg, checkedTrackColor = VenomCyan)
            )
        }
    }
}
