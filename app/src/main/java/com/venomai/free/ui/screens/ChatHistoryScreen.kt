package com.venomai.free.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.data.chat.LocalChatSession
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatHistoryScreen(
    sessions: List<LocalChatSession>,
    activeSessionId: String,
    onBack: () -> Unit,
    onStartNewSession: () -> Unit,
    onResumeSession: (String) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onDeleteSession: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<LocalChatSession?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<LocalChatSession?>(null) }

    val filtered = remember(sessions, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            sessions
        } else {
            sessions.filter { session ->
                session.title.contains(q, ignoreCase = true) ||
                    session.messages.any { it.text.contains(q, ignoreCase = true) }
            }
        }
    }

    val dateFormatter = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    SectionScaffold(
        title = "Chat History",
        subtitle = "100% local phone storage • ${sessions.size} saved session${if (sessions.size == 1) "" else "s"}",
        onBack = onBack
    ) {
        // New Session CTA + Search Bar
        GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.CyanAccent) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onStartNewSession,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.CyanAccent,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Start New Chat Session", fontWeight = FontWeight.Bold)
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search sessions or messages...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CyanAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
            }
        }

        if (filtered.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = VenomColors.GlassBorderSubtle) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_history),
                        contentDescription = null,
                        tint = VenomColors.TextSecondary,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = if (searchQuery.isBlank()) "Abhi koi saved chat session nahi hai" else "Koi matching session nahi mila",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.TextPrimary
                    )
                    Text(
                        text = "Jaise hi aap Chat/Transcript mein baat karenge, har session aapke phone mein locally save hota jayega.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
            }
        } else {
            filtered.forEach { session ->
                val isActive = session.id == activeSessionId
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onResumeSession(session.id) },
                    borderAccent = if (isActive) VenomColors.EmeraldAccent else VenomColors.GlassBorderSubtle
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = session.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = VenomColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isActive) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(VenomColors.EmeraldAccent.copy(alpha = 0.2f))
                                                .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "ACTIVE",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = VenomColors.EmeraldAccent
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${session.messages.size} msgs • ${dateFormatter.format(Date(session.updatedAtMs))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.CyanAccent
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(
                                    onClick = {
                                        renameTarget = session
                                        renameDraft = session.title
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, VenomColors.GlassBorderSubtle)
                                ) {
                                    Text("Rename", style = MaterialTheme.typography.labelSmall, color = VenomColors.TextPrimary)
                                }
                                IconButton(onClick = { deleteTarget = session }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_trash),
                                        contentDescription = "Delete Session",
                                        tint = VenomColors.CrimsonAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = session.previewSnippet(),
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Chat Session") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text("Session Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (renameDraft.isNotBlank()) {
                            onRenameSession(target.id, renameDraft.trim())
                        }
                        renameTarget = null
                    }
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Session?") },
            text = { Text("\"${target.title}\" ko phone ki local history se permanently delete karein?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSession(target.id)
                        deleteTarget = null
                    }
                ) {
                    Text("Delete", color = VenomColors.CrimsonAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
