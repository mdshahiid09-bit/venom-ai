package com.venomai.free.media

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.venomai.free.R
import com.venomai.free.ui.components.GlassCard
import com.venomai.free.ui.screens.SectionScreenScaffold
import com.venomai.free.ui.theme.VenomColors
import kotlinx.coroutines.launch

@Composable
fun MusicYouTubeScreen(
    config: MusicYouTubeConfig,
    onBack: () -> Unit,
    onSaveConfig: (MusicYouTubeConfig) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedApp by remember(config) { mutableStateOf(config.defaultMusicApp) }
    var favSong by remember(config) { mutableStateOf(config.favouriteSong) }
    var ytHandle by remember(config) { mutableStateOf(config.youtubeChannelHandle) }
    var ytApiKey by remember(config) { mutableStateOf(config.youtubeDataApiKey) }

    var musicStatus by remember { mutableStateOf<String?>(null) }
    var isVerifyingYt by remember { mutableStateOf(false) }
    var ytStats by remember { mutableStateOf<YouTubeChannelStats?>(null) }
    var ytError by remember { mutableStateOf<String?>(null) }
    var savedStatus by remember { mutableStateOf<String?>(null) }

    SectionScreenScaffold(
        title = "Music & YouTube",
        subtitle = "Default music player, favourite song & your YouTube channel",
        onBack = onBack
    ) {
        // Music Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.EmeraldAccent
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Music — Ismein Bajao (Choose One)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                Text(
                    text = "Jo app music ke liye choose hoga, Venom usi app par gaana chalayegi.",
                    style = MaterialTheme.typography.labelSmall,
                    color = VenomColors.TextSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DefaultMusicApp.entries.forEach { app ->
                        val active = selectedApp == app
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) VenomColors.EmeraldAccent.copy(alpha = 0.18f) else VenomColors.GlassFill)
                                .border(
                                    1.dp,
                                    if (active) VenomColors.EmeraldAccent else VenomColors.GlassBorderSubtle,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { selectedApp = app }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) VenomColors.EmeraldAccent else VenomColors.TextPrimary
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = favSong,
                    onValueChange = { favSong = it },
                    label = { Text("Favourite Song") },
                    placeholder = { Text("Example: Pal Pal - Talwiinder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.EmeraldAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )

                OutlinedButton(
                    onClick = {
                        val res = MusicPlayerLauncher.playSong(context, favSong, selectedApp)
                        musicStatus = res.fold(
                            onSuccess = { it },
                            onFailure = { it.localizedMessage ?: "Unable to launch player." }
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.6f))
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_speaker),
                        contentDescription = null,
                        tint = VenomColors.EmeraldAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Test Play Favourite Song on ${selectedApp.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.EmeraldAccent
                    )
                }

                musicStatus?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CyanAccent
                    )
                }
            }
        }

        // YouTube Channel Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderAccent = VenomColors.CrimsonAccent
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "YouTube (Tumhara Channel)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = VenomColors.TextPrimary
                )
                OutlinedTextField(
                    value = ytHandle,
                    onValueChange = { ytHandle = it },
                    label = { Text("Channel Handle") },
                    placeholder = { Text("@yourchannel") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CrimsonAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )
                OutlinedTextField(
                    value = ytApiKey,
                    onValueChange = { ytApiKey = it },
                    label = { Text("YouTube Data API Key") },
                    placeholder = { Text("AIzaSy...") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VenomColors.CrimsonAccent,
                        unfocusedBorderColor = VenomColors.GlassBorderSubtle,
                        focusedTextColor = VenomColors.TextPrimary,
                        unfocusedTextColor = VenomColors.TextPrimary
                    )
                )

                OutlinedButton(
                    onClick = {
                        isVerifyingYt = true
                        ytError = null
                        scope.launch {
                            val res = YouTubeDataApiClient.fetchChannelStats(ytHandle, ytApiKey)
                            isVerifyingYt = false
                            res.onSuccess { ytStats = it }
                                .onFailure { ytError = it.localizedMessage ?: "Verification failed" }
                        }
                    },
                    enabled = !isVerifyingYt,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VenomColors.CrimsonAccent.copy(alpha = 0.6f))
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_video),
                        contentDescription = null,
                        tint = VenomColors.CrimsonAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isVerifyingYt) "Verifying YouTube Channel..." else "Verify YouTube Channel",
                        style = MaterialTheme.typography.labelMedium,
                        color = VenomColors.CrimsonAccent
                    )
                }

                ytError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = VenomColors.CrimsonAccent
                    )
                }

                ytStats?.let { st ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(VenomColors.EmeraldAccent.copy(alpha = 0.10f))
                            .border(1.dp, VenomColors.EmeraldAccent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${st.title} (${st.handle})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = VenomColors.EmeraldAccent
                            )
                            Text(
                                text = "Subscribers: ${st.subscriberCount} • Views: ${st.viewCount} • Videos: ${st.videoCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VenomColors.TextPrimary
                            )
                            st.latestVideoTitle?.let { vid ->
                                Text(
                                    text = "Latest: $vid",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VenomColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Save & Apply Button
        Button(
            onClick = {
                onSaveConfig(
                    MusicYouTubeConfig(
                        defaultMusicApp = selectedApp,
                        favouriteSong = favSong.trim(),
                        youtubeChannelHandle = ytHandle.trim(),
                        youtubeDataApiKey = ytApiKey.trim()
                    )
                )
                savedStatus = "Saved & Applied ✓ (${selectedApp.label})"
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = VenomColors.CyanAccent,
                contentColor = Color.Black
            )
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Save & Apply",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        savedStatus?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.labelMedium,
                color = VenomColors.EmeraldAccent
            )
        }
    }
}
