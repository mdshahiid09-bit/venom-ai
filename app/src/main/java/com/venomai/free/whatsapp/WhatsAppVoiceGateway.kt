package com.venomai.free.whatsapp

import android.content.Context
import com.venomai.free.data.tools.ToolExecutionResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Part 4: Live Voice & Transcript WhatsApp Automation Gateway.
 * Routes voice/chat commands to the user's verified 24/7 Venom Cloud WhatsApp Bridge
 * while strictly enforcing Owner Admin + per-account `liveVoiceAndTranscriptSend` toggles.
 */
class WhatsAppVoiceGateway(context: Context) {

    private val configStore = WhatsAppBridgeConfigStore(context.applicationContext)
    private val client = WhatsAppBridgeClient()

    suspend fun execute(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val cfg = configStore.load()
        if (cfg.bridgeBaseUrl.isBlank() || cfg.bridgeAuthToken.isBlank()) {
            return ToolExecutionResult(
                responseText = "WhatsApp Automation cloud bridge is not connected yet. Open Settings -> Automations and Management -> WhatsApp Automation first.",
                chatNotice = "WhatsApp Bridge not ready",
                isError = true
            )
        }

        val accountsResult = client.fetchAccounts(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, cfg.userId)
        val listResp = accountsResult.getOrElse { err ->
            return ToolExecutionResult(
                responseText = "Could not reach WhatsApp Automation bridge: ${err.message}",
                chatNotice = "Bridge unreachable",
                isError = true
            )
        }

        if (listResp.killSwitch) {
            return ToolExecutionResult(
                responseText = "WhatsApp Automation is currently paused by the Owner Admin global Kill-Switch.",
                chatNotice = "Paused by Admin Kill-Switch",
                isError = true
            )
        }

        val requestedAccountId = args["account_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val targetAccount = when {
            requestedAccountId.isNotBlank() -> listResp.accounts.firstOrNull { it.accountId == requestedAccountId }
            cfg.selectedAccountId.isNotBlank() -> listResp.accounts.firstOrNull { it.accountId == cfg.selectedAccountId }
                ?: listResp.accounts.firstOrNull { it.status == "ONLINE" }
                ?: listResp.accounts.firstOrNull()
            else -> listResp.accounts.firstOrNull { it.status == "ONLINE" } ?: listResp.accounts.firstOrNull()
        }

        return when (action) {
            "list_accounts", "status" -> {
                if (listResp.accounts.isEmpty()) {
                    ToolExecutionResult(
                        responseText = "No WhatsApp accounts are linked yet. Open Settings -> Automations and Management -> WhatsApp Automation to pair with an 8-digit code.",
                        chatNotice = "0 WhatsApp accounts linked"
                    )
                } else {
                    val summary = listResp.accounts.joinToString("; ") { acc ->
                        "${acc.label} (+${acc.phoneNumber}): ${acc.status}, auto-replies=${acc.totalAutoReplies}, sent=${acc.totalManualSends}, liveVoiceSend=${if (acc.toggles.liveVoiceAndTranscriptSend) "ON" else "OFF"}"
                    }
                    ToolExecutionResult(
                        responseText = "Linked WhatsApp accounts (${listResp.accounts.size}): $summary",
                        chatNotice = "${listResp.accounts.size} WhatsApp account(s)"
                    )
                }
            }

            "send_message", "send" -> {
                val acc = targetAccount ?: return ToolExecutionResult(
                    responseText = "No linked WhatsApp account found. Please pair your WhatsApp in Settings -> WhatsApp Automation.",
                    chatNotice = "No WhatsApp linked",
                    isError = true
                )
                if (acc.status != "ONLINE") {
                    return ToolExecutionResult(
                        responseText = "WhatsApp account ${acc.label} is currently ${acc.status}. Please make sure it is ONLINE first.",
                        chatNotice = "WhatsApp ${acc.status}",
                        isError = true
                    )
                }
                if (!acc.toggles.liveVoiceAndTranscriptSend) {
                    return ToolExecutionResult(
                        responseText = "Live Voice & Transcript WhatsApp Send is turned OFF for ${acc.label}. Enable it in Settings -> WhatsApp Automation -> AI Persona.",
                        chatNotice = "Voice Send toggle OFF",
                        isError = true
                    )
                }
                val toRaw = args["to"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val message = args["message"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val source = args["source"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase()
                    ?.takeIf { it == "LIVE_VOICE" || it == "LIVE_TRANSCRIPT" } ?: "LIVE_VOICE"
                val digits = toRaw.filter { it.isDigit() }
                if (digits.length < 11 || digits.length > 15) {
                    return ToolExecutionResult(
                        responseText = "Please provide the recipient's WhatsApp number with country code (e.g. 919876543210).",
                        chatNotice = "Country code required",
                        isError = true
                    )
                }
                if (message.isBlank()) {
                    return ToolExecutionResult(
                        responseText = "Message text cannot be empty.",
                        chatNotice = "Empty message",
                        isError = true
                    )
                }
                client.sendGatewayMessage(
                    baseUrl = cfg.bridgeBaseUrl,
                    token = cfg.bridgeAuthToken,
                    accountId = acc.accountId,
                    toPhone = digits,
                    message = message,
                    source = source
                ).fold(
                    onSuccess = { jid ->
                        val display = jid.substringBefore("@").substringBefore(":")
                        ToolExecutionResult(
                            responseText = "WhatsApp message sent via ${acc.label} to +$display.",
                            chatNotice = "Sent to +$display"
                        )
                    },
                    onFailure = { err ->
                        ToolExecutionResult(
                            responseText = "WhatsApp send failed: ${err.message}",
                            chatNotice = "WhatsApp send failed",
                            isError = true
                        )
                    }
                )
            }

            "recent_chats", "read_chats" -> {
                val acc = targetAccount ?: return ToolExecutionResult(
                    responseText = "No linked WhatsApp account found.",
                    chatNotice = "No WhatsApp linked",
                    isError = true
                )
                val limit = (args["limit"]?.jsonPrimitive?.intOrNull ?: 8).coerceIn(1, 20)
                client.fetchRecentChats(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, acc.accountId, limit).fold(
                    onSuccess = { chats ->
                        if (chats.isEmpty()) {
                            ToolExecutionResult(
                                responseText = "No recent WhatsApp chats recorded yet for ${acc.label}.",
                                chatNotice = "0 recent chats"
                            )
                        } else {
                            ToolExecutionResult(
                                responseText = "Recent WhatsApp chats for ${acc.label}: ${chats.joinToString(" | ")}",
                                chatNotice = "${chats.size} recent chat(s)"
                            )
                        }
                    },
                    onFailure = { err ->
                        ToolExecutionResult(
                            responseText = "Could not load recent WhatsApp chats: ${err.message}",
                            chatNotice = "Chat fetch failed",
                            isError = true
                        )
                    }
                )
            }

            "toggle_automation", "pause", "resume" -> {
                val acc = targetAccount ?: return ToolExecutionResult(
                    responseText = "No linked WhatsApp account found.",
                    chatNotice = "No WhatsApp linked",
                    isError = true
                )
                val pause = when (action) {
                    "pause" -> true
                    "resume" -> false
                    else -> !(args["enabled"]?.jsonPrimitive?.booleanOrNull ?: true)
                }
                client.setAccountPaused(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, acc.accountId, pause).fold(
                    onSuccess = {
                        val stateWord = if (pause) "paused" else "resumed"
                        ToolExecutionResult(
                            responseText = "WhatsApp automation for ${acc.label} has been $stateWord.",
                            chatNotice = "WhatsApp $stateWord"
                        )
                    },
                    onFailure = { err ->
                        ToolExecutionResult(
                            responseText = "Could not update WhatsApp automation state: ${err.message}",
                            chatNotice = "Toggle failed",
                            isError = true
                        )
                    }
                )
            }

            else -> ToolExecutionResult(
                responseText = "Unknown whatsapp_automation_gateway action: '$action'. Use send_message, list_accounts, recent_chats, or toggle_automation.",
                chatNotice = "Invalid action",
                isError = true
            )
        }
    }
}
