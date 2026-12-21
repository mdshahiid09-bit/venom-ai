package com.venomai.free.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.data.model.UserGenderOption
import com.venomai.free.data.model.VenomGenderOption
import com.venomai.free.data.model.VenomLanguageCatalog
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.theme.VenomColors

/**
 * Dedicated Identity & Language Studio:
 * - User's Gender (Male, Female, Boy, Girl, Other)
 * - Venom's Gender (Male / Female) + Auto-Switch Matching Voice toggle
 * - 108+ Languages searchable catalog + Auto-Understand toggle + Default Hinglish
 * - Explicit Choose & Apply button with instant Live Voice session refresh
 * 100% FREE across all plans (FREE / PRO / MAX).
 */
@Composable
fun IdentityLanguageStudioScreen(
    uiState: VenomUiState,
    onBack: () -> Unit,
    onApply: (
        userGender: String,
        venomGenderId: String,
        autoMatchVoice: Boolean,
        languageId: String,
        understandAllLanguages: Boolean
    ) -> Unit,
    onApplyMultiLanguage: ((
        userGender: String,
        venomGenderId: String,
        autoMatchVoice: Boolean,
        languageId: String,
        allowedLanguageIds: Set<String>,
        understandAllLanguages: Boolean
    ) -> Unit)? = null
) {
    var selectedUserGender by remember(uiState.userProfile.gender) {
        mutableStateOf(uiState.userProfile.gender)
    }
    var selectedVenomGender by remember(uiState.settings.venomGender) {
        mutableStateOf(VenomGenderOption.fromId(uiState.settings.venomGender).id)
    }
    var autoMatchVoice by remember(uiState.settings.autoMatchVoiceToVenomGender) {
        mutableStateOf(uiState.settings.autoMatchVoiceToVenomGender)
    }
    var selectedLanguageId by remember(uiState.settings.preferredLanguageId) {
        mutableStateOf(VenomLanguageCatalog.getOrDefault(uiState.settings.preferredLanguageId).id)
    }
    var selectedLanguageIds by remember(uiState.settings.allowedLanguageIds, uiState.settings.preferredLanguageId) {
        mutableStateOf(uiState.settings.effectiveAllowedLanguageIds())
    }
    var understandAll by remember(uiState.settings.understandAllLanguages) {
        mutableStateOf(uiState.settings.understandAllLanguages)
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedRegion by remember { mutableStateOf("All") }

    val selectedLangObj = remember(selectedLanguageId) {
        VenomLanguageCatalog.getOrDefault(selectedLanguageId)
    }
    val filteredLanguages = remember(searchQuery, selectedRegion) {
        val q = searchQuery.trim().lowercase()
        VenomLanguageCatalog.allLanguages.filter { lang ->
            val regionMatch = selectedRegion == "All" || lang.region.equals(selectedRegion, ignoreCase = true)
            val queryMatch = q.isEmpty() ||
                lang.name.lowercase().contains(q) ||
                lang.nativeName.lowercase().contains(q) ||
                lang.bcp47Code.lowercase().contains(q)
            regionMatch && queryMatch
        }
    }

    SectionScaffold(
        title = "Identity & Language Studio",
        subtitle = "User Gender, Venom Gender & 108+ Languages (Default: Hinglish)",
        onBack = onBack
    ) {
        // 0. Header Status Banner
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.6f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Personal Identity & Multilingual Core",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "User: ${selectedUserGender.ifBlank { "Not set" }} • Venom: ${VenomGenderOption.fromId(selectedVenomGender).label} • ${selectedLangObj.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(VenomColors.EmeraldAccent.copy(alpha = 0.18f))
                        .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "100% FREE",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.EmeraldAccent
                    )
                }
            }
        }

        // 1. User's Gender Section (Male, Female, Boy, Girl, Other)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.5f)
        ) {
            Text(
                text = "User's Gender",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Helps Venom A.I. address you with accurate pronouns and Hindi/Hinglish grammar.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))

            val userRows = UserGenderOption.entries.chunked(3)
            userRows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { option ->
                        val isSel = selectedUserGender.equals(option.id, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSel) VenomColors.CyanAccent.copy(alpha = 0.22f) else VenomColors.GlassFill
                                )
                                .border(
                                    width = if (isSel) 1.5.dp else 1.dp,
                                    color = if (isSel) VenomColors.CyanAccent else VenomColors.GlassBorderSubtle,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { selectedUserGender = option.id }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isSel) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_check),
                                        contentDescription = null,
                                        tint = VenomColors.CyanAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                                Text(
                                    text = option.label,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSel) VenomColors.CyanAccent else VenomColors.TextPrimary
                                )
                            }
                        }
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        // 2. Venom's Gender Section (Male / Female + Auto Voice Toggle)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.VioletAccent.copy(alpha = 0.55f)
        ) {
            Text(
                text = "Venom's Gender",
                style = MaterialTheme.typography.titleMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Choose whether Venom A.I. speaks as Male ('kar raha hoon') or Female ('kar rahi hoon').",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VenomGenderOption.entries.forEach { option ->
                    val isSel = selectedVenomGender.equals(option.id, ignoreCase = true)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSel) VenomColors.VioletAccent.copy(alpha = 0.22f) else VenomColors.GlassFill
                            )
                            .border(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = if (isSel) VenomColors.VioletAccent else VenomColors.GlassBorderSubtle,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { selectedVenomGender = option.id }
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${option.label} Venom",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSel) VenomColors.TextPrimary else VenomColors.TextSecondary
                            )
                            if (isSel) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_check),
                                    contentDescription = "Selected",
                                    tint = VenomColors.EmeraldAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = option.subtitle,
                            fontSize = 11.sp,
                            color = VenomColors.TextSecondary,
                            lineHeight = 14.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-Switch Matching Male/Female Voice",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Turn OFF to keep your manual Voice Studio selection and change grammar only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = autoMatchVoice,
                    onCheckedChange = { autoMatchVoice = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.VioletAccent
                    )
                )
            }
        }

        // 3. 108+ Languages Section (Default: Hinglish)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.5f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Languages (${VenomLanguageCatalog.allLanguages.size} Supported)",
                        style = MaterialTheme.typography.titleMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Primary: ${selectedLangObj.name} • Selected: ${selectedLanguageIds.size} language${if (selectedLanguageIds.size > 1) "s" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.EmeraldAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Allow Unselected Languages (Auto-Switch)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VenomColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (understandAll) {
                            "ON: Venom may reply in any of the 108+ catalog languages."
                        } else {
                            "OFF (Strict Lock): Venom replies ONLY in your selected language(s)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary
                    )
                }
                Switch(
                    checked = understandAll,
                    onCheckedChange = { understandAll = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VenomColors.EmeraldAccent
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search 108+ languages (Hinglish, Hindi, Urdu, Japanese...)") },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.EmeraldAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VenomLanguageCatalog.regions.forEach { region ->
                    val isReg = selectedRegion == region
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isReg) VenomColors.EmeraldAccent.copy(alpha = 0.22f) else VenomColors.GlassFill)
                            .border(
                                1.dp,
                                if (isReg) VenomColors.EmeraldAccent else VenomColors.GlassBorderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { selectedRegion = region }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = region,
                            fontSize = 11.sp,
                            fontWeight = if (isReg) FontWeight.Bold else FontWeight.Medium,
                            color = if (isReg) VenomColors.EmeraldAccent else VenomColors.TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            val displayed = filteredLanguages.take(36)
            displayed.forEach { lang ->
                val isPrimary = selectedLanguageId == lang.id
                val isSel = selectedLanguageIds.contains(lang.id) || isPrimary
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSel) VenomColors.EmeraldAccent.copy(alpha = if (isPrimary) 0.22f else 0.12f) else VenomColors.GlassFill)
                        .border(
                            if (isPrimary) 1.5.dp else 1.dp,
                            if (isSel) VenomColors.EmeraldAccent else VenomColors.GlassBorderSubtle,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            if (isSel) {
                                if (selectedLanguageIds.size > 1) {
                                    val nextSet = selectedLanguageIds - lang.id
                                    selectedLanguageIds = nextSet
                                    if (isPrimary) {
                                        selectedLanguageId = nextSet.first()
                                    }
                                }
                            } else {
                                selectedLanguageIds = selectedLanguageIds + lang.id
                                selectedLanguageId = lang.id
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isPrimary) "${lang.name} • PRIMARY" else lang.name,
                            fontSize = 13.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                            color = VenomColors.TextPrimary
                        )
                        Text(
                            text = "${lang.nativeName} • ${lang.region} (${lang.bcp47Code})",
                            fontSize = 11.sp,
                            color = VenomColors.TextSecondary
                        )
                    }
                    if (isSel) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_check),
                            contentDescription = "Selected",
                            tint = VenomColors.EmeraldAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (filteredLanguages.size > displayed.size) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Showing ${displayed.size} of ${filteredLanguages.size} languages — use Search above to find any language instantly.",
                    fontSize = 11.sp,
                    color = VenomColors.TextSecondary
                )
            }
        }

        // 4. Choose & Apply Action Button
        Button(
            onClick = {
                val safeSet = if (selectedLanguageIds.isEmpty()) setOf(selectedLanguageId) else (selectedLanguageIds + selectedLanguageId)
                if (onApplyMultiLanguage != null) {
                    onApplyMultiLanguage(
                        selectedUserGender,
                        selectedVenomGender,
                        autoMatchVoice,
                        selectedLanguageId,
                        safeSet,
                        understandAll
                    )
                } else {
                    onApply(
                        selectedUserGender,
                        selectedVenomGender,
                        autoMatchVoice,
                        selectedLanguageId,
                        understandAll
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = VenomColors.EmeraldAccent),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_check),
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Choose & Apply Changes",
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}
