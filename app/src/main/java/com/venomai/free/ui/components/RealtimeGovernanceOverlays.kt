package com.venomai.free.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.venomai.free.data.remote.RemoteSupportLinks
import com.venomai.free.data.remote.RemoteUrgentTicker
import com.venomai.free.data.remote.RemoteUserGovernanceState
import com.venomai.free.ui.theme.VenomColors

@Composable
fun UserBanLockScreen(
    governance: RemoteUserGovernanceState,
    supportLinks: RemoteSupportLinks,
    onRefreshStatus: () -> Unit
) {
    val context = LocalContext.current
    val contactUrl = governance.supportUrl.ifBlank {
        supportLinks.telegramUrl.ifBlank { supportLinks.effectiveSalesBotUrl() }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060A17))
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF141C30),
            border = BorderStroke(1.5.dp, VenomColors.CrimsonAccent.copy(alpha = 0.75f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = "Account Access Restricted",
                    color = VenomColors.CrimsonAccent,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = governance.banReason.ifBlank {
                        "Your account or device has been restricted by Venom AI administration."
                    },
                    color = Color(0xFFF1F5FF),
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onRefreshStatus,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
                    ) {
                        Text("Check Again", color = Color(0xFF060A17), fontWeight = FontWeight.Bold)
                    }
                    if (contactUrl.startsWith("https://")) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(contactUrl)))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Contact Support", color = Color(0xFFF1F5FF))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UserGovernanceNoticeDialog(
    governance: RemoteUserGovernanceState,
    onDismiss: () -> Unit
) {
    val isPush = governance.directPushMessage.isNotBlank()
    val title = if (isPush) {
        governance.directPushTitle.ifBlank { "Message from Venom AI Admin" }
    } else {
        "Account Notice"
    }
    val body = if (isPush) governance.directPushMessage else governance.warningMessage

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141C30),
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = title,
                color = if (isPush) VenomColors.CyanAccent else VenomColors.AmberAccent,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Text(
                text = body,
                color = Color(0xFFF1F5FF),
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = VenomColors.CyanAccent)
            ) {
                Text("Got It", color = Color(0xFF060A17), fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun UrgentTopTickerBar(
    ticker: RemoteUrgentTicker,
    modifier: Modifier = Modifier
) {
    if (!ticker.enabled || ticker.text.isBlank()) return
    val context = LocalContext.current
    val accent = when (ticker.severity) {
        "critical", "danger" -> VenomColors.CrimsonAccent
        "warning" -> VenomColors.AmberAccent
        else -> VenomColors.CyanAccent
    }
    val clickableMod = if (ticker.actionUrl.startsWith("https://")) {
        modifier.clickable {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ticker.actionUrl)))
            }
        }
    } else {
        modifier
    }

    Surface(
        modifier = clickableMod
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xEE141C30),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.7f))
    ) {
        Text(
            text = ticker.text,
            color = Color(0xFFF1F5FF),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 17.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}
