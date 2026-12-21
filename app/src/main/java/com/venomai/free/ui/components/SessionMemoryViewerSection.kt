package com.venomai.free.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import com.google.firebase.auth.FirebaseAuth
import com.venomai.free.R
import com.venomai.free.data.memory.PersistentSessionRecord
import com.venomai.free.data.memory.SessionMemoryPolicy
import com.venomai.free.data.memory.SessionMemoryStore
import com.venomai.free.data.memory.SessionMode
import com.venomai.free.data.model.PlanTier
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ObsidianSurface = Color(0xEB070C17)
private val ObsidianDeep = Color(0xFF0A1224)
private val NeonCyan = Color(0xFF00E5FF)
private val NeonViolet = Color(0xFF7C3AED)
private val DangerRose = Color(0xFFFF5C7A)
private val TextLight = Color(0xFFF5F9FF)
private val TextMutedSlate = Color(0xFF9FB2CC)

/**
 * Smoked Obsidian Glass viewer for Persistent Session Memory v2.
 * Lives cleanly inside the existing Smart Memories / Brain screen.
 * - Strict account isolation & encrypted local storage
 * - Free retention badge vs Unlimited (PRO/MAX/Admin)
 * - Instant keyword search across titles, summaries, facts, and transcripts
 * - Pin/Unpin sessions & core facts
 * - Strictly confirm-gated Delete Session & Clear All History
 */
@Composable
fun SessionMemoryViewerSection(
    accountUid: String?,
    planTier: PlanTier,
    isAdminUnlimited: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val store = remember(context) { SessionMemoryStore.getInstance(context) }
    val resolvedUid = accountUid ?: remember { runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull() }
    val accountKey = remember(resolvedUid) { SessionMemoryStore.resolveAccountKey(resolvedUid) }

    val allSessions by store.sessionsFlow.collectAsState()
    val allPinnedFacts by store.pinnedFactsFlow.collectAsState()

    val accountSessions = remember(allSessions, accountKey) {
        SessionMemoryPolicy.filterByAccount(allSessions, accountKey)
    }
    val accountPinnedFacts = remember(allPinnedFacts, accountKey) {
        SessionMemoryPolicy.filterFactsByAccount(allPinnedFacts, accountKey)
    }

    var searchQuery by remember { mutableStateOf("") }
    var expandedSessionId by remember { mutableStateOf<String?>(null) }
    var expandedTranscriptIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleteCandidate by remember { mutableStateOf<PersistentSessionRecord?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }

    val retentionBadge = remember(planTier, isAdminUnlimited) {
        SessionMemoryPolicy.retentionLabel(planTier, isAdminUnlimited)
    }
    val isUnlimited = SessionMemoryPolicy.isUnlimitedHistory(planTier, isAdminUnlimited)

    val filteredSessions = remember(accountSessions, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) accountSessions
        else {
            val matchedIds = SessionMemoryPolicy.searchSessions(
                sessions = accountSessions,
                accountKey = accountKey,
                query = q,
                maxMatches = 50
            ).map { it.sessionId }.toSet()
            accountSessions.filter { it.sessionId in matchedIds }
        }
    }

    val borderBrush = remember {
        Brush.linearGradient(listOf(NeonCyan.copy(alpha = 0.65f), NeonViolet.copy(alpha = 0.65f)))
    }
    val dateFmt = remember { SimpleDateFormat("d MMM yyyy, h:mm a", Locale.ENGLISH) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Retention & Clear Header Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ObsidianSurface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, borderBrush)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_shield),
                            contentDescription = null,
                            tint = NeonCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Encrypted Session Vault",
                                color = TextLight,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "${accountSessions.size} saved • ${accountPinnedFacts.size} pinned facts",
                                color = TextMutedSlate,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (isUnlimited) NeonCyan.copy(alpha = 0.16f) else NeonViolet.copy(alpha = 0.22f))
                            .border(1.dp, if (isUnlimited) NeonCyan.copy(alpha = 0.55f) else NeonViolet.copy(alpha = 0.6f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = retentionBadge,
                            color = if (isUnlimited) NeonCyan else TextLight,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                if (accountSessions.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        OutlinedButton(
                            onClick = { showClearAllConfirm = true },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DangerRose.copy(alpha = 0.6f))
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_trash),
                                contentDescription = "Clear history",
                                tint = DangerRose,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear All History", color = DangerRose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Pinned Core Facts strip
        if (accountPinnedFacts.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_pin),
                            contentDescription = null,
                            tint = NeonCyan,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "PINNED CORE FACTS",
                            color = NeonCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    accountPinnedFacts.forEach { pf ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(ObsidianDeep)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = pf.text,
                                color = TextLight,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { store.deletePinnedCoreFact(accountKey, pf.id) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_close),
                                    contentDescription = "Unpin fact",
                                    tint = TextMutedSlate,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Instant Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            placeholder = {
                Text(
                    "Search titles, summaries, facts, transcripts...",
                    color = TextMutedSlate,
                    fontSize = 12.sp
                )
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = ObsidianSurface,
                unfocusedContainerColor = ObsidianSurface,
                focusedBorderColor = NeonCyan,
                unfocusedBorderColor = NeonViolet.copy(alpha = 0.45f),
                focusedTextColor = TextLight,
                unfocusedTextColor = TextLight
            )
        )

        // Session List
        if (filteredSessions.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, TextMutedSlate.copy(alpha = 0.25f))
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (accountSessions.isEmpty()) "No Sessions Recorded Yet" else "No Matching Sessions",
                        color = TextLight,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = if (accountSessions.isEmpty()) {
                            "Start a Live Voice, Wake Word, or Chat session — Venom automatically encrypts, redacts secrets, summarizes, and remembers it here."
                        } else {
                            "Try another keyword or clear your search query."
                        },
                        color = TextMutedSlate,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            filteredSessions.forEach { session ->
                val isExpanded = expandedSessionId == session.sessionId
                val showTranscript = session.sessionId in expandedTranscriptIds
                val modeColor = when (session.mode) {
                    SessionMode.LIVE_VOICE -> NeonCyan
                    SessionMode.WAKE_WORD -> NeonViolet
                    SessionMode.CHAT -> Color(0xFF34D399)
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedSessionId = if (isExpanded) null else session.sessionId },
                    color = ObsidianSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(
                        1.dp,
                        if (session.isPinned) NeonCyan.copy(alpha = 0.7f) else NeonViolet.copy(alpha = 0.35f)
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(modeColor.copy(alpha = 0.16f))
                                        .border(1.dp, modeColor.copy(alpha = 0.55f), CircleShape)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = session.mode.badgeLabel.uppercase(),
                                        color = modeColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "${session.turns.size} turns",
                                    color = TextMutedSlate,
                                    fontSize = 11.sp
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { store.togglePinSession(session.sessionId, accountKey) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_pin),
                                        contentDescription = if (session.isPinned) "Unpin session" else "Pin session",
                                        tint = if (session.isPinned) NeonCyan else TextMutedSlate,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { deleteCandidate = session },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_trash),
                                        contentDescription = "Delete session",
                                        tint = DangerRose.copy(alpha = 0.85f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = session.title,
                            color = TextLight,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = if (isExpanded) 3 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = dateFmt.format(Date(session.effectiveEndMs())),
                            color = TextMutedSlate,
                            fontSize = 11.sp
                        )
                        Text(
                            text = session.previewSummary(),
                            color = Color(0xFFC8D8EE),
                            fontSize = 12.sp,
                            maxLines = if (isExpanded) 8 else 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        AnimatedVisibility(visible = isExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (session.rollingSummary.isNotBlank()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(ObsidianDeep)
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text("FULL SUMMARY", color = NeonCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        Text(session.rollingSummary, color = TextLight, fontSize = 12.sp)
                                    }
                                }

                                if (session.keyFacts.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(ObsidianDeep)
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("KEY FACTS", color = NeonViolet, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        session.keyFacts.forEach { fact ->
                                            val isPinnedFact = accountPinnedFacts.any { it.text.equals(fact, ignoreCase = true) }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "- $fact",
                                                    color = TextLight,
                                                    fontSize = 12.sp,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                IconButton(
                                                    onClick = { store.togglePinCoreFact(accountKey, fact) },
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    Icon(
                                                        painter = painterResource(id = R.drawable.ic_pin),
                                                        contentDescription = if (isPinnedFact) "Unpin fact" else "Pin to core facts",
                                                        tint = if (isPinnedFact) NeonCyan else TextMutedSlate,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        expandedTranscriptIds = if (showTranscript) {
                                            expandedTranscriptIds - session.sessionId
                                        } else {
                                            expandedTranscriptIds + session.sessionId
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (showTranscript) "Hide Transcript" else "Show Transcript (${session.turns.size} turns)",
                                        color = NeonCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                AnimatedVisibility(visible = showTranscript) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF04070E))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        session.turns.forEach { turn ->
                                            val isUser = turn.role == "USER"
                                            Column {
                                                Text(
                                                    text = if (isUser) "YOU" else "VENOM",
                                                    color = if (isUser) NeonCyan else NeonViolet,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = turn.text,
                                                    color = TextLight,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Confirm-gated Delete Single Session Dialog
    deleteCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = ObsidianDeep,
            title = { Text("Delete Session?", color = TextLight, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Permanently delete \"${candidate.title}\" (${candidate.turns.size} turns) from encrypted local history?",
                    color = Color(0xFFC8D8EE)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        store.deleteSession(candidate.sessionId, accountKey)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRose, contentColor = Color.White)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("Cancel", color = TextMutedSlate)
                }
            }
        )
    }

    // Confirm-gated Clear All History Dialog
    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            containerColor = ObsidianDeep,
            title = { Text("Clear All Session History?", color = TextLight, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This will permanently delete all ${accountSessions.size} saved session(s) for this account. Pinned core facts stay safe.",
                    color = Color(0xFFC8D8EE)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        store.clearAllForAccount(accountKey)
                        showClearAllConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRose, contentColor = Color.White)
                ) {
                    Text("Clear All", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirm = false }) {
                    Text("Cancel", color = TextMutedSlate)
                }
            }
        )
    }
}
