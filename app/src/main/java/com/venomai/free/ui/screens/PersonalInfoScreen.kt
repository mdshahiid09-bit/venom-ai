package com.venomai.free.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.R
import com.venomai.free.auth.VenomAuthUser
import com.venomai.free.data.model.UserPersonalProfile
import com.venomai.free.data.model.VenomUiState
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.components.GlassConfirmationDialog
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonalInfoScreen(
    uiState: VenomUiState,
    authUser: VenomAuthUser? = null,
    chatSessionsCount: Int = 0,
    onBack: () -> Unit,
    onSaveProfile: (UserPersonalProfile) -> Unit,
    onClearAllProfile: () -> Unit,
    onSignOut: () -> Unit = {},
    onOpenPlans: () -> Unit = {},
    onOpenAdminCenter: () -> Unit = {}
) {
    val saved = uiState.userProfile
    val license = uiState.licenseState
    var name by remember(saved) { mutableStateOf(saved.name) }
    var nickname by remember(saved) { mutableStateOf(saved.nickname) }
    var gender by remember(saved) { mutableStateOf(saved.gender) }
    var dob by remember(saved) { mutableStateOf(saved.dateOfBirth) }
    var religion by remember(saved) { mutableStateOf(saved.religion) }
    var occupation by remember(saved) { mutableStateOf(saved.occupation) }
    var preferredLanguage by remember(saved) { mutableStateOf(saved.preferredLanguage) }
    var preferredTone by remember(saved) { mutableStateOf(saved.preferredTone) }
    var emergencyContact by remember(saved) { mutableStateOf(saved.emergencyContact) }
    var additionalInfo by remember(saved) { mutableStateOf(saved.additionalInfo) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }

    val dobTrimmed = dob.trim()
    val isDobError = dobTrimmed.isNotEmpty() && !UserPersonalProfile.isValidDob(dobTrimmed)
    val previewAge = remember(dobTrimmed) {
        if (dobTrimmed.isNotEmpty() && !isDobError) {
            UserPersonalProfile(dateOfBirth = dobTrimmed).calculateAgeYears()
        } else {
            null
        }
    }

    val draft = UserPersonalProfile(
        name = name,
        nickname = nickname,
        gender = gender,
        dateOfBirth = dobTrimmed,
        religion = religion,
        occupation = occupation,
        preferredLanguage = preferredLanguage,
        preferredTone = preferredTone,
        emergencyContact = emergencyContact,
        additionalInfo = additionalInfo
    )
    val hasChanges = draft.sanitized() != saved.sanitized() ||
        (dobTrimmed.isNotEmpty() && dobTrimmed != saved.dateOfBirth)

    com.venomai.free.ui.components.VenomUnsavedChangesBackGuard(
        hasUnsavedChanges = hasChanges,
        hasOpenOverlay = showClearAllDialog || showSignOutDialog,
        onCloseOverlay = {
            showClearAllDialog = false
            showSignOutDialog = false
        },
        onSaveAndBack = {
            if (!isDobError) {
                onSaveProfile(draft.sanitized())
            }
            onBack()
        },
        onDiscardAndBack = onBack,
        title = "Save Profile Changes?",
        message = "You have unsaved personal info changes. Save before going back?"
    )

    SectionScaffold(
        title = "Personal Information",
        subtitle = "Google account identity & private local profile",
        onBack = onBack
    ) {
        // 1. Google Account Profile Card
        if (authUser != null) {
            val isMasterAdmin = com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(authUser)
            GoogleAccountProfileCard(
                authUser = authUser,
                planTitle = if (isMasterAdmin && license.isAdminLicense()) "CREATOR ADMIN • LIFETIME" else license.formattedPlanTitle(),
                hasPaidAccess = license.hasActivePaidOrEvalAccess() || license.isAdminLicense(),
                isMasterAdmin = isMasterAdmin,
                onOpenAdminCenter = onOpenAdminCenter,
                onSignOutClick = { showSignOutDialog = true }
            )
        }

        // 2. Quick Account Stats Card
        QuickAccountStatsCard(
            planTitle = license.formattedPlanTitle(),
            licensePreview = if (license.licenseKeyId.isNotBlank()) license.maskedKeyPreview() else "Free Tier",
            hasPaidAccess = license.hasActivePaidOrEvalAccess() || license.isAdminLicense(),
            memoriesCount = uiState.memories.size,
            chatSessionsCount = chatSessionsCount,
            onOpenPlans = onOpenPlans
        )

        // 3. Privacy & Local Storage Notice Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent.copy(alpha = 0.5f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Local Private Profile",
                    style = MaterialTheme.typography.titleMedium,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(VenomColors.EmeraldAccent.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${saved.savedFieldCount()} / ${UserPersonalProfile.TOTAL_PROFILE_FIELDS} SAVED",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.EmeraldAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Stored 100% locally on your phone (encrypted on-device, never uploaded to cloud). Only your Google Account and Plan/License stay synced. Deleted fields are immediately removed from AI context.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextSecondary
            )
        }

        // 4. Core Identity Fields
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            ProfileFieldWithClear(
                label = "Name (Optional)",
                value = name,
                placeholder = "Your full or first name",
                onValueChange = { if (it.length <= UserPersonalProfile.MAX_NAME_LENGTH) name = it },
                onClear = { name = "" }
            )

            Spacer(modifier = Modifier.height(12.dp))

            ProfileFieldWithClear(
                label = "Nickname (Optional)",
                value = nickname,
                placeholder = "What Venom AI should call you",
                onValueChange = { if (it.length <= UserPersonalProfile.MAX_NICKNAME_LENGTH) nickname = it },
                onClear = { nickname = "" }
            )

            Spacer(modifier = Modifier.height(12.dp))

            ProfileFieldWithClear(
                label = "Date of Birth — YYYY-MM-DD (Optional)",
                value = dob,
                placeholder = "e.g. 2001-05-14",
                isError = isDobError,
                supportingText = when {
                    isDobError -> "Enter a valid past date in YYYY-MM-DD format."
                    previewAge != null -> "Calculated age: $previewAge years (always computed dynamically)"
                    else -> "Age is calculated dynamically from DOB — never stored stale."
                },
                onValueChange = { if (it.length <= 10) dob = it },
                onClear = { dob = "" }
            )

            Spacer(modifier = Modifier.height(12.dp))

            ProfileFieldWithClear(
                label = "Occupation (Optional)",
                value = occupation,
                placeholder = "e.g. Student, Android developer",
                onValueChange = { if (it.length <= UserPersonalProfile.MAX_OCCUPATION_LENGTH) occupation = it },
                onClear = { occupation = "" }
            )
        }

        // 5. Preferred Language, AI Tone & Emergency / Quick Contact
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CyanAccent.copy(alpha = 0.45f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Preferred Language (Optional)",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                if (preferredLanguage.isNotBlank()) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { preferredLanguage = "" }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UserPersonalProfile.LANGUAGE_PREF_OPTIONS.forEach { option ->
                    SelectableProfileChip(
                        label = option,
                        selected = preferredLanguage.equals(option, ignoreCase = true),
                        accentColor = VenomColors.CyanAccent,
                        onClick = {
                            preferredLanguage = if (preferredLanguage.equals(option, ignoreCase = true)) "" else option
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Preferred AI Tone (Optional)",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                if (preferredTone.isNotBlank()) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { preferredTone = "" }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UserPersonalProfile.TONE_PREF_OPTIONS.forEach { option ->
                    SelectableProfileChip(
                        label = option,
                        selected = preferredTone.equals(option, ignoreCase = true),
                        accentColor = VenomColors.CyanAccent,
                        onClick = {
                            preferredTone = if (preferredTone.equals(option, ignoreCase = true)) "" else option
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            ProfileFieldWithClear(
                label = "Emergency / Quick Contact (Optional)",
                value = emergencyContact,
                placeholder = "e.g. Mom - 98XXXXXXXX",
                supportingText = "Saved locally on-device for quick AI recall when needed.",
                onValueChange = { if (it.length <= UserPersonalProfile.MAX_EMERGENCY_CONTACT_LENGTH) emergencyContact = it },
                onClear = { emergencyContact = "" }
            )
        }

        // 6. Gender & Optional Religion Selectors
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Gender (Optional)",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                if (gender.isNotBlank()) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { gender = "" }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UserPersonalProfile.GENDER_OPTIONS.forEach { option ->
                    SelectableProfileChip(
                        label = option,
                        selected = gender.equals(option, ignoreCase = true),
                        onClick = { gender = if (gender.equals(option, ignoreCase = true)) "" else option }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Religion (Optional Preference)",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                if (religion.isNotBlank()) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { religion = "" }
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Optional preference only; does not override your language setting.",
                style = MaterialTheme.typography.bodySmall,
                color = VenomColors.TextMuted
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UserPersonalProfile.RELIGION_OPTIONS.forEach { option ->
                    SelectableProfileChip(
                        label = option,
                        selected = religion.equals(option, ignoreCase = true),
                        onClick = { religion = if (religion.equals(option, ignoreCase = true)) "" else option }
                    )
                }
            }
        }

        // 7. Additional Personal Information
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Additional Personal Info (Optional)",
                    style = MaterialTheme.typography.titleSmall,
                    color = VenomColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${additionalInfo.length}/${UserPersonalProfile.MAX_ADDITIONAL_INFO_LENGTH}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextMuted
                    )
                    if (additionalInfo.isNotBlank()) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelSmall,
                            color = VenomColors.CrimsonAccent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { additionalInfo = "" }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = additionalInfo,
                onValueChange = { if (it.length <= UserPersonalProfile.MAX_ADDITIONAL_INFO_LENGTH) additionalInfo = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 5,
                placeholder = { Text("Interests, goals, city, or anything helpful for Venom AI...") },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VenomColors.CyanAccent,
                    unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                    focusedTextColor = VenomColors.TextPrimary,
                    unfocusedTextColor = VenomColors.TextPrimary
                )
            )
        }

        // Save & Clear All Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { onSaveProfile(draft.sanitized()) },
                enabled = !isDobError && hasChanges,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VenomColors.VioletAccent,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (hasChanges) "Save Profile" else "Saved",
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedButton(
                onClick = { showClearAllDialog = true },
                enabled = saved.hasAnyData() || draft.hasAnyData(),
                modifier = Modifier.height(50.dp),
                border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "Clear All",
                    color = VenomColors.CrimsonAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (showClearAllDialog) {
        GlassConfirmationDialog(
            iconRes = R.drawable.ic_trash,
            title = "Clear All Personal Info?",
            message = "This will erase all saved fields from your local profile and immediately remove them from future Venom AI context.",
            confirmText = "Clear All",
            accentColor = VenomColors.CrimsonAccent,
            onConfirm = {
                showClearAllDialog = false
                name = ""
                nickname = ""
                gender = ""
                dob = ""
                religion = ""
                occupation = ""
                preferredLanguage = ""
                preferredTone = ""
                emergencyContact = ""
                additionalInfo = ""
                onClearAllProfile()
            },
            onDismiss = { showClearAllDialog = false }
        )
    }

    if (showSignOutDialog) {
        GlassConfirmationDialog(
            iconRes = R.drawable.ic_venom_notif,
            title = "Sign Out or Switch Account?",
            message = "You will return to the Google Sign-In screen to pick another Google account. Your local private profile stays safe on this device.",
            confirmText = "Sign Out",
            accentColor = VenomColors.CrimsonAccent,
            onConfirm = {
                showSignOutDialog = false
                onSignOut()
            },
            onDismiss = { showSignOutDialog = false }
        )
    }
}

@Composable
private fun GoogleAccountProfileCard(
    authUser: VenomAuthUser,
    planTitle: String,
    hasPaidAccess: Boolean,
    isMasterAdmin: Boolean = false,
    onOpenAdminCenter: () -> Unit = {},
    onSignOutClick: () -> Unit
) {
    val avatarBitmap by rememberGoogleAvatarBitmap(authUser.photoUrl)
    val initials = remember(authUser.displayName, authUser.email) {
        val parts = authUser.bestDisplayName().trim().split(" ").filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
            parts.isNotEmpty() -> parts[0].take(2).uppercase()
            else -> "V"
        }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderAccent = VenomColors.CyanAccent.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Circular Google Profile Photo with Initials Fallback
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                VenomColors.CyanAccent.copy(alpha = 0.28f),
                                VenomColors.VioletAccent.copy(alpha = 0.28f)
                            )
                        )
                    )
                    .border(1.5.dp, VenomColors.CyanAccent.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                val bmp = avatarBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = "Google Profile Photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = initials,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = VenomColors.TextPrimary
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = authUser.bestDisplayName(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = VenomColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(VenomColors.EmeraldAccent.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (isMasterAdmin) "CREATOR • ADMIN" else "VERIFIED",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isMasterAdmin) Color(0xFFF59E0B) else VenomColors.EmeraldAccent
                        )
                    }
                }

                if (authUser.email.isNotBlank()) {
                    Text(
                        text = authUser.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = VenomColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                (if (hasPaidAccess) VenomColors.VioletAccent else VenomColors.CyanAccent)
                                    .copy(alpha = 0.18f)
                            )
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = planTitle,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hasPaidAccess) VenomColors.VioletAccent else VenomColors.CyanAccent
                        )
                    }

                    Text(
                        text = "UID: ${authUser.shortUid()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.TextMuted
                    )
                }
            }
        }

        if (isMasterAdmin) {
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onOpenAdminCenter,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFF59E0B),
                    contentColor = Color(0xFF111827)
                )
            ) {
                Text(
                    text = "Open Admin Command Center →",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedButton(
            onClick = onSignOutClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, VenomColors.GlassBorderSubtle)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_google_logo),
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Sign Out / Switch Google Account",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = VenomColors.TextPrimary
            )
        }
    }
}

@Composable
private fun QuickAccountStatsCard(
    planTitle: String,
    licensePreview: String,
    hasPaidAccess: Boolean,
    memoriesCount: Int,
    chatSessionsCount: Int,
    onOpenPlans: () -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Account Overview",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = VenomColors.TextPrimary
            )
            Text(
                text = "Plans & License →",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = VenomColors.CyanAccent,
                modifier = Modifier.clickable(onClick = onOpenPlans)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AccountStatTile(
                label = "Active Plan",
                value = planTitle,
                accent = if (hasPaidAccess) VenomColors.VioletAccent else VenomColors.CyanAccent,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenPlans)
            )
            AccountStatTile(
                label = "License Key",
                value = licensePreview,
                accent = if (hasPaidAccess) VenomColors.EmeraldAccent else VenomColors.TextSecondary,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenPlans)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AccountStatTile(
                label = "Saved Memories",
                value = "$memoriesCount",
                accent = VenomColors.EmeraldAccent,
                modifier = Modifier.weight(1f)
            )
            AccountStatTile(
                label = "Local Chats",
                value = "$chatSessionsCount",
                accent = VenomColors.CyanAccent,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun AccountStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x16475569))
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = VenomColors.TextMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun rememberGoogleAvatarBitmap(photoUrl: String): androidx.compose.runtime.State<ImageBitmap?> {
    return produceState<ImageBitmap?>(initialValue = null, key1 = photoUrl) {
        value = if (photoUrl.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val conn = (URL(photoUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                        instanceFollowRedirects = true
                    }
                    try {
                        conn.inputStream.use { stream ->
                            BitmapFactory.decodeStream(stream)?.asImageBitmap()
                        }
                    } finally {
                        conn.disconnect()
                    }
                }.getOrNull()
            }
        }
    }
}

@Composable
private fun ProfileFieldWithClear(
    label: String,
    value: String,
    placeholder: String,
    isError: Boolean = false,
    supportingText: String? = null,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            if (value.isNotEmpty()) {
                Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.CrimsonAccent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onClear)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = isError,
            placeholder = { Text(placeholder) },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = VenomColors.CyanAccent,
                unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                focusedTextColor = VenomColors.TextPrimary,
                unfocusedTextColor = VenomColors.TextPrimary
            )
        )
        if (!supportingText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) VenomColors.CrimsonAccent else VenomColors.TextMuted
            )
        }
    }
}

@Composable
private fun SelectableProfileChip(
    label: String,
    selected: Boolean,
    accentColor: Color = VenomColors.VioletAccent,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) accentColor.copy(alpha = 0.18f)
                else Color(0x12475569)
            )
            .border(
                width = 1.dp,
                color = if (selected) accentColor else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) accentColor else VenomColors.TextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
