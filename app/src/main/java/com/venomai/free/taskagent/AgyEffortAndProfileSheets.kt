package com.venomai.free.taskagent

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.ui.screens.AgyProfileAvatar
import com.venomai.free.ui.components.ClayColors
import com.venomai.free.ui.theme.VenomColors

/**
 * Compact composer pill for switching real `agy --effort` levels (`none|low|medium|high|xhigh|max`).
 * Opens a clean Material 3 ModalBottomSheet with 1-tap selection & active indicator.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgyEffortSwitcherPill(
    currentModel: String,
    currentEffort: String,
    availableModels: List<String>,
    onSelectEffort: (resolvedModel: String, resolvedEffort: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSheet by remember { mutableStateOf(false) }
    val activeEffort = remember(currentModel, currentEffort) {
        AgySelectionAndDedupeHelpers.effectiveDisplayedEffort(currentModel, currentEffort)
    }
    val effortAccent = effortAccentColor(activeEffort)

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(ClayColors.SurfaceSoft)
            .border(1.dp, VenomColors.GlassBorderSubtle, CircleShape)
            .clickable { showSheet = true }
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(effortAccent)
        )
        Text(
            text = AgySelectionAndDedupeHelpers.formatEffortShort(activeEffort),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = VenomColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }

    if (showSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val embedded = AgySelectionAndDedupeHelpers.modelHasEmbeddedEffort(currentModel)
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState,
            containerColor = ClayColors.SurfaceWhite,
            contentColor = VenomColors.TextPrimary,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .size(width = 38.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(VenomColors.GlassBorderSubtle)
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Reasoning Effort",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "agy --effort",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextMuted
                    )
                }

                if (embedded) {
                    Text(
                        text = "Matching model variants switch automatically when available.",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextSecondary
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(ClayColors.SurfaceSoft)
                        .border(1.dp, VenomColors.GlassBorderSubtle, RoundedCornerShape(20.dp))
                ) {
                    AgySelectionAndDedupeHelpers.SUPPORTED_EFFORT_OPTIONS.forEachIndexed { idx, opt ->
                        val isSelected = activeEffort.equals(opt.id, ignoreCase = true)
                        val accent = effortAccentColor(opt.id)
                        val (nextModel, nextEff) = AgySelectionAndDedupeHelpers.resolveModelForEffort(
                            currentModel = currentModel,
                            targetEffort = opt.id,
                            availableModels = availableModels
                        )
                        val switchesSibling = embedded && !nextModel.equals(
                            AgySelectionAndDedupeHelpers.sanitizeModelId(currentModel),
                            ignoreCase = true
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) accent.copy(alpha = 0.10f) else Color.Transparent)
                                .clickable {
                                    showSheet = false
                                    onSelectEffort(nextModel, nextEff)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VenomColors.TextPrimary,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                    if (switchesSibling) {
                                        Text(
                                            text = "Model variant",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                            color = VenomColors.CyanAccent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                Text(
                                    text = opt.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = "Selected",
                                    tint = accent,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Spacer(modifier = Modifier.size(16.dp))
                            }
                        }
                        if (idx < AgySelectionAndDedupeHelpers.SUPPORTED_EFFORT_OPTIONS.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .height(1.dp)
                                    .background(VenomColors.GlassBorderSubtle)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

private fun effortAccentColor(effortId: String): Color = when (effortId.lowercase()) {
    "max" -> VenomColors.AmberAccent
    "xhigh" -> VenomColors.VioletAccent
    "high" -> VenomColors.CyanAccent
    "medium" -> VenomColors.EmeraldAccent
    "low" -> VenomColors.TextSecondary
    else -> VenomColors.TextMuted
}

/**
 * Clean Material 3 Account Profile bottom sheet showing strictly REAL account details
 * (real avatar, name, email, plan). Never displays fake `"Google Account"` placeholders.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgyAccountProfileSheet(
    profile: AgyProfileInfo,
    authenticated: Boolean,
    agyOnline: Boolean,
    onDismiss: () -> Unit,
    onManageSignIn: () -> Unit,
    onRefreshStatus: () -> Unit,
    onSignOut: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ClayColors.SurfaceWhite,
        contentColor = VenomColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(VenomColors.GlassBorderSubtle)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AgyProfileAvatar(
                    pictureUrl = profile.pictureUrl,
                    displayName = profile.bestDisplayName,
                    email = profile.email,
                    authenticated = authenticated,
                    size = 48.dp
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val primaryName = profile.bestDisplayName.ifBlank {
                        if (authenticated) profile.email else "Not signed in"
                    }
                    Text(
                        text = primaryName,
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (profile.email.isNotBlank() && profile.email != primaryName) {
                        Text(
                            text = profile.email,
                            style = MaterialTheme.typography.bodySmall,
                            color = VenomColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        agyOnline && authenticated -> VenomColors.EmeraldAccent
                                        agyOnline -> VenomColors.AmberAccent
                                        else -> VenomColors.CrimsonAccent
                                    }
                                )
                        )
                        val statusText = buildString {
                            append(if (agyOnline) "CLI online" else "CLI offline")
                            if (profile.plan.isNotBlank()) {
                                append(" • ")
                                append(profile.plan)
                            }
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.TextMuted
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VenomColors.CyanAccent.copy(alpha = 0.14f))
                        .border(1.dp, VenomColors.CyanAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .clickable {
                            onDismiss()
                            if (authenticated) onRefreshStatus() else onManageSignIn()
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (authenticated) "Refresh Account" else "Sign In",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.CyanAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (authenticated) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(VenomColors.CrimsonAccent.copy(alpha = 0.12f))
                            .border(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .clickable {
                                onDismiss()
                                onSignOut()
                            }
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Sign Out",
                            style = MaterialTheme.typography.labelMedium,
                            color = VenomColors.CrimsonAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
