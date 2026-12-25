package com.venomai.free.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.venomai.free.R
import com.venomai.free.taskagent.MasterPromptAnswer
import com.venomai.free.taskagent.MasterPromptBuilderEngine
import com.venomai.free.taskagent.MasterPromptDraft
import com.venomai.free.taskagent.MasterPromptResult
import com.venomai.free.taskagent.PromptComplexity
import com.venomai.free.taskagent.TaskAgentRuntimeBridge
import com.venomai.free.ui.theme.VenomColors

/**
 * Adaptive Master Prompt Builder Pop-Up Interview Dialog:
 * - Step 0: Enter idea & name (auto-scales Simple 10 Qs / Standard 15 Qs / Full-Stack 22 Qs)
 * - Interview: Strictly unique Qs, progress meter, Back, Skip, Add More Questions,
 *   option chips + custom free-text + Venom Live voice readout (ZERO local Android TTS)
 * - Wrapped in statusBarsPadding() + navigationBarsPadding() + imePadding()
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MasterPromptBuilderDialog(
    initialIdea: String = "",
    onDismiss: () -> Unit,
    onCompleted: (fileName: String, markdown: String, answeredCount: Int, includesBackend: Boolean) -> Unit
) {
    var draft by remember { mutableStateOf<MasterPromptDraft?>(null) }
    var projectNameInput by remember { mutableStateOf("") }
    var ideaInput by remember { mutableStateOf(initialIdea) }
    var complexityOverride by remember { mutableStateOf<PromptComplexity?>(null) }
    var voiceAssistEnabled by remember { mutableStateOf(false) }

    val detectedComplexity = remember(ideaInput) { MasterPromptBuilderEngine.detectComplexity(ideaInput) }
    val activeComplexity = complexityOverride ?: detectedComplexity

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (VenomColors.isDarkMode) 0.72f else 0.45f))
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(ClayColors.SurfaceWhite)
                    .border(1.dp, VenomColors.GlassBorder, RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(VenomColors.VioletAccent.copy(alpha = 0.16f))
                                .border(1.dp, VenomColors.VioletAccent.copy(alpha = 0.42f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_spark),
                                contentDescription = null,
                                tint = VenomColors.VioletAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Master Prompt Builder",
                                style = MaterialTheme.typography.titleMedium,
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = draft?.let { "Q${it.currentIndex + 1} / ${it.questions.size}" }
                                    ?: "Adaptive interview • Zero duplicate Qs",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.CyanAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Venom Live Voice Readout toggle (ZERO local Android TTS)
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (voiceAssistEnabled) VenomColors.EmeraldAccent.copy(alpha = 0.18f) else ClayColors.SurfaceSoft)
                                .border(1.dp, if (voiceAssistEnabled) VenomColors.EmeraldAccent.copy(alpha = 0.5f) else VenomColors.GlassBorderSubtle, CircleShape)
                                .clickable { voiceAssistEnabled = !voiceAssistEnabled },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_mic),
                                contentDescription = "Toggle Venom Live Voice Readout",
                                tint = if (voiceAssistEnabled) VenomColors.EmeraldAccent else VenomColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(ClayColors.SurfaceSoft)
                                .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = VenomColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = VenomColors.GlassBorderSubtle)

                val curDraft = draft
                if (curDraft == null) {
                    // Step 0: Idea + Name + Auto-Scaled Complexity
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = projectNameInput,
                            onValueChange = { projectNameInput = it },
                            label = { Text("App or Website Name") },
                            placeholder = { Text("e.g. Nova Studio") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = promptFieldColors()
                        )
                        OutlinedTextField(
                            value = ideaInput,
                            onValueChange = { ideaInput = it },
                            label = { Text("What are we building?") },
                            placeholder = { Text("Describe features, goals, or say if it needs backend/auth...") },
                            minLines = 3,
                            maxLines = 5,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = promptFieldColors()
                        )
                        Text(
                            text = "Interview Depth (Auto-detected)",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextMuted,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PromptComplexity.entries.forEach { mode ->
                                val selected = activeComplexity == mode
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) VenomColors.CyanAccent else VenomColors.TextSecondary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (selected) VenomColors.CyanAccent.copy(alpha = 0.16f) else ClayColors.SurfaceSoft)
                                        .border(1.dp, if (selected) VenomColors.CyanAccent.copy(alpha = 0.55f) else VenomColors.GlassBorderSubtle, CircleShape)
                                        .clickable { complexityOverride = mode }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                        Text(
                            text = if (voiceAssistEnabled) {
                                "Venom Live voice readout ON — questions will be spoken via Gemini Live when active."
                            } else {
                                "Tip: Tap the mic icon above to read questions naturally via Venom Live."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextMuted
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = {
                                draft = MasterPromptBuilderEngine.createDraft(
                                    projectName = projectNameInput,
                                    idea = ideaInput,
                                    overrideComplexity = activeComplexity
                                )
                            },
                            enabled = ideaInput.isNotBlank() || projectNameInput.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VenomColors.CyanAccent.copy(alpha = 0.2f),
                                contentColor = VenomColors.TextPrimary
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) {
                            Text("Start Interview (${activeComplexity.initialQuestionCount} Qs)", fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    // Active Interview Step
                    val q = curDraft.questions.getOrNull(curDraft.currentIndex) ?: return@Column
                    val existing = curDraft.answers[q.topicKey]
                    val selectedList = remember(q.topicKey) {
                        mutableStateListOf<String>().apply { existing?.selectedOptions?.let { addAll(it) } }
                    }
                    var customText by remember(q.topicKey) { mutableStateOf(existing?.customText.orEmpty()) }
                    val progress = ((curDraft.currentIndex + 1).toFloat() / curDraft.questions.size.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                    val remainingExtra = MasterPromptBuilderEngine.remainingUniqueQuestionCount(curDraft)

                    LaunchedEffect(q.topicKey, voiceAssistEnabled) {
                        if (voiceAssistEnabled) {
                            val spoken = MasterPromptBuilderEngine.formatQuestionForVoice(
                                q = q,
                                stepNumber = curDraft.currentIndex + 1,
                                totalSteps = curDraft.questions.size
                            )
                            TaskAgentRuntimeBridge.orchestrator?.speakViaVenomLiveIfActive(spoken)
                        }
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                        color = VenomColors.CyanAccent,
                        trackColor = ClayColors.SurfaceSoft
                    )

                    AnimatedContent(
                        targetState = q,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "promptQuestionAnim"
                    ) { curQ ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = curQ.category.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = VenomColors.VioletAccent,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(VenomColors.VioletAccent.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                                if (curQ.multiSelect) {
                                    Text(
                                        text = "Multi-select",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = VenomColors.TextMuted
                                    )
                                }
                            }
                            Text(
                                text = curQ.question,
                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp, lineHeight = 22.sp),
                                color = VenomColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                curQ.options.forEach { opt ->
                                    val isSel = opt in selectedList
                                    Text(
                                        text = opt,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSel) VenomColors.CyanAccent else VenomColors.TextPrimary,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (isSel) VenomColors.CyanAccent.copy(alpha = 0.16f) else ClayColors.SurfaceSoft)
                                            .border(1.dp, if (isSel) VenomColors.CyanAccent.copy(alpha = 0.58f) else VenomColors.GlassBorderSubtle, RoundedCornerShape(14.dp))
                                            .clickable {
                                                if (curQ.multiSelect) {
                                                    if (isSel) selectedList.remove(opt) else selectedList.add(opt)
                                                } else {
                                                    selectedList.clear()
                                                    selectedList.add(opt)
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = customText,
                                onValueChange = { customText = it },
                                label = { Text("Custom answer (optional)") },
                                placeholder = { Text("Type your own preference...") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                                colors = promptFieldColors()
                            )
                        }
                    }

                    // Dynamic "Add More Questions" expansion button
                    if (remainingExtra > 0) {
                        TextButton(
                            onClick = { draft = MasterPromptBuilderEngine.appendMoreQuestions(curDraft, count = 5) },
                            modifier = Modifier.align(Alignment.Start)
                        ) {
                            Text(
                                text = "+ Add More Questions ($remainingExtra available)",
                                color = VenomColors.VioletAccent,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    // Navigation Controls: Back | Skip | Next / Generate
                    val isLast = curDraft.currentIndex >= curDraft.questions.lastIndex
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (curDraft.currentIndex > 0) {
                                    draft = curDraft.copy(currentIndex = curDraft.currentIndex - 1)
                                } else {
                                    draft = null
                                }
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Back", color = VenomColors.TextSecondary)
                        }
                        TextButton(
                            onClick = {
                                val nextAnswers = curDraft.answers + (q.topicKey to MasterPromptAnswer(q.topicKey, q.question, skipped = true))
                                val updated = curDraft.copy(answers = nextAnswers)
                                if (isLast) {
                                    val md = MasterPromptBuilderEngine.generateMasterPromptMarkdown(updated)
                                    val fn = MasterPromptBuilderEngine.buildPromptFileName(updated.projectName, updated.idea)
                                    val answered = updated.answers.values.count { !it.skipped && it.effectiveAnswer.isNotBlank() }
                                    onCompleted(fn, md, answered, MasterPromptBuilderEngine.requiresBackend(updated))
                                } else {
                                    draft = updated.copy(currentIndex = curDraft.currentIndex + 1)
                                }
                            }
                        ) {
                            Text("Skip", color = VenomColors.TextMuted)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Button(
                            onClick = {
                                val ans = MasterPromptAnswer(
                                    topicKey = q.topicKey,
                                    question = q.question,
                                    selectedOptions = selectedList.toList(),
                                    customText = customText.trim(),
                                    skipped = false
                                )
                                val nextAnswers = curDraft.answers + (q.topicKey to ans)
                                val updated = curDraft.copy(answers = nextAnswers)
                                if (isLast) {
                                    val md = MasterPromptBuilderEngine.generateMasterPromptMarkdown(updated)
                                    val fn = MasterPromptBuilderEngine.buildPromptFileName(updated.projectName, updated.idea)
                                    val answered = updated.answers.values.count { !it.skipped && it.effectiveAnswer.isNotBlank() }
                                    onCompleted(fn, md, answered, MasterPromptBuilderEngine.requiresBackend(updated))
                                } else {
                                    draft = updated.copy(currentIndex = curDraft.currentIndex + 1)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VenomColors.CyanAccent.copy(alpha = 0.22f),
                                contentColor = VenomColors.TextPrimary
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.dp, VenomColors.CyanAccent.copy(alpha = 0.6f))
                        ) {
                            Text(if (isLast) "Generate Prompt" else "Next", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sleek Venom Glass CardView for delivering generated `<name>-master-prompt.md` files in chat,
 * with Gemini-style 1-tap actions: Preview, Export, Copy, Share, Edit, Run with Agy.
 */
@Composable
fun MasterPromptResultCard(
    result: MasterPromptResult,
    onPreview: () -> Unit,
    onExport: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onRunWithAgy: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(ClayColors.SurfaceWhite)
            .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.42f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(VenomColors.VioletAccent.copy(alpha = 0.16f))
                    .border(1.dp, VenomColors.VioletAccent.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_document),
                    contentDescription = null,
                    tint = VenomColors.VioletAccent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = result.fileName,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Saved • ${result.questionCountAnswered} answers • " +
                        (if (result.includesBackendSection) "Full-Stack spec" else "Frontend spec"),
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.EmeraldAccent
                )
            }
        }

        Text(
            text = result.savedPath,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
            color = VenomColors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            PromptCardActionChip("Preview", VenomColors.CyanAccent, onPreview)
            PromptCardActionChip("Export", VenomColors.EmeraldAccent, onExport)
            PromptCardActionChip("Copy", VenomColors.TextSecondary, onCopy)
            PromptCardActionChip("Share", VenomColors.TextSecondary, onShare)
            PromptCardActionChip("Edit", VenomColors.AmberAccent, onEdit)
            PromptCardActionChip("Run with Agy", VenomColors.VioletAccent, onRunWithAgy)
        }
    }
}

@Composable
private fun PromptCardActionChip(label: String, accent: Color, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = accent,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.38f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    )
}

/**
 * Full-screen safe-inset Markdown preview & optional editor for generated Master Prompts.
 */
@Composable
fun MasterPromptPreviewDialog(
    result: MasterPromptResult,
    startInEditMode: Boolean = false,
    onSaveEdit: (String) -> Unit,
    onRunWithAgy: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var editing by remember(startInEditMode) { mutableStateOf(startInEditMode) }
    var draftText by remember(result.markdown) { mutableStateOf(result.markdown) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VenomColors.DeepSpace)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = result.fileName,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PromptCardActionChip(if (editing) "Preview" else "Edit", VenomColors.AmberAccent) {
                        editing = !editing
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(ClayColors.SurfaceSoft)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_close),
                            contentDescription = "Close",
                            tint = VenomColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = VenomColors.GlassBorderSubtle)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                if (editing) {
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                        colors = promptFieldColors()
                    )
                } else {
                    RichAgyMarkdownRenderer(markdown = draftText)
                }
            }
            HorizontalDivider(color = VenomColors.GlassBorderSubtle)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (editing) {
                    OutlinedButton(
                        onClick = { onSaveEdit(draftText); editing = false },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Save .md", color = VenomColors.EmeraldAccent, fontWeight = FontWeight.Bold)
                    }
                }
                Button(
                    onClick = {
                        onSaveEdit(draftText)
                        onDismiss()
                        onRunWithAgy(draftText)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VenomColors.VioletAccent.copy(alpha = 0.22f),
                        contentColor = VenomColors.TextPrimary
                    ),
                    border = androidx.compose.foundation.BorderStroke(1.dp, VenomColors.VioletAccent.copy(alpha = 0.6f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Run with Agy", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun promptFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = ClayColors.SurfaceSoft,
    unfocusedContainerColor = ClayColors.SurfaceSoft,
    focusedTextColor = VenomColors.TextPrimary,
    unfocusedTextColor = VenomColors.TextPrimary,
    focusedBorderColor = VenomColors.CyanAccent,
    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
    cursorColor = VenomColors.CyanAccent
)
