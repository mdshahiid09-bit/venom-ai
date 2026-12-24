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
 * (Linked Device) for silent messaging, full contact listing, and persistent chat memory lookup,
 * while strictly enforcing Owner Admin + per-account `liveVoiceAndTranscriptSend` toggles.
 */
class WhatsAppVoiceGateway(context: Context) {

    private val configStore = WhatsAppBridgeConfigStore(context.applicationContext)
    private val localVault = WhatsAppLocalVault(context.applicationContext)
    private val client = WhatsAppBridgeClient()

    /**
     * Attempts a silent background WhatsApp send via the Linked Device Bridge.
     * Returns null if no ONLINE linked WhatsApp account is available (allowing the caller
     * to seamlessly fall back to opening the Android WhatsApp app).
     */
    suspend fun trySilentLinkedSend(
        displayName: String,
        normalizedPhoneDigits: String,
        message: String,
        source: String = "LIVE_VOICE"
    ): ToolExecutionResult? {
        val cfg = configStore.load()
        if (cfg.bridgeBaseUrl.isBlank() || cfg.bridgeAuthToken.isBlank()) return null

        val listResp = client.fetchAccounts(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, cfg.userId)
            .getOrNull() ?: return null
        if (listResp.killSwitch) return null

        val acc = resolveOnlineAccount(listResp.accounts, cfg.selectedAccountId) ?: return null
        if (!acc.toggles.liveVoiceAndTranscriptSend) return null

        val digits = normalizedPhoneDigits.filter { it.isDigit() }
        if (digits.length < 10 || digits.length > 15) return null

        val finalMessage = localVault.applyOptionalSignature(message)
        return client.sendGatewayMessage(
            baseUrl = cfg.bridgeBaseUrl,
            token = cfg.bridgeAuthToken,
            accountId = acc.accountId,
            toPhone = digits,
            message = finalMessage,
            source = source
        ).fold(
            onSuccess = { jid ->
                val displayNum = jid.substringBefore("@").substringBefore(":")
                val labelName = displayName.ifBlank { "+$displayNum" }
                localVault.upsertSummary(
                    LocalContactSummary(
                        phoneDigits = displayNum,
                        displayName = labelName,
                        summaryText = "Last sent via Venom AI: ${message.take(120)}",
                        lastMessagePreview = message.take(120)
                    )
                )
                ToolExecutionResult(
                    responseText = "WhatsApp message silently sent via Linked Device (${acc.label}) to $labelName (+$displayNum) without opening WhatsApp app.",
                    chatNotice = "Linked WA -> $labelName"
                )
            },
            onFailure = {
                // Return null so DeviceToolsExecutor automatically falls back to Android WhatsApp app
                null
            }
        )
    }

    /**
     * Looks up a contact by name or partial name inside the Linked Device WhatsApp contacts/memories.
     * Useful when a person exists in WhatsApp chats even if not saved in Android Phone Contacts.
     */
    suspend fun findLinkedContactByName(query: String): List<WhatsAppContactMemory> {
        val clean = query.trim().lowercase()
        if (clean.isBlank()) return emptyList()
        val cfg = configStore.load()
        if (cfg.bridgeBaseUrl.isBlank() || cfg.bridgeAuthToken.isBlank()) return emptyList()
        val listResp = client.fetchAccounts(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, cfg.userId)
            .getOrNull() ?: return emptyList()
        if (listResp.killSwitch) return emptyList()
        val acc = resolveOnlineAccount(listResp.accounts, cfg.selectedAccountId)
            ?: listResp.accounts.firstOrNull()
            ?: return emptyList()
        val memories = client.fetchMemories(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, acc.accountId)
            .getOrNull().orEmpty()
        val exact = memories.filter { it.name.trim().equals(clean, ignoreCase = true) }
        if (exact.isNotEmpty()) return exact
        return memories.filter { m ->
            m.name.lowercase().contains(clean) ||
                m.phone.filter { it.isDigit() }.endsWith(clean.filter { it.isDigit() }.ifEmpty { "___" })
        }
    }

    private fun resolveOnlineAccount(
        accounts: List<WhatsAppAccount>,
        selectedAccountId: String
    ): WhatsAppAccount? {
        if (selectedAccountId.isNotBlank()) {
            val selected = accounts.firstOrNull { it.accountId == selectedAccountId && it.status == "ONLINE" }
            if (selected != null) return selected
        }
        return accounts.firstOrNull { it.status == "ONLINE" }
    }

    suspend fun execute(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        if (action == "delete_message" || action == "delete_for_everyone" || action == "delete_for_me") {
            val targetText = args["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val deleteForEveryone = when (action) {
                "delete_for_me" -> false
                "delete_for_everyone" -> true
                else -> args["enabled"]?.jsonPrimitive?.booleanOrNull ?: true
            }
            if (!com.venomai.free.data.tools.VenomAccessibilityService.isRunning()) {
                return ToolExecutionResult(
                    responseText = "NOT_DELETED: Venom AI Accessibility Service is not running. Enable it in Settings -> Accessibility so I can delete the WhatsApp message.",
                    chatNotice = "Enable Accessibility",
                    isError = true
                )
            }
            val deferred = com.venomai.free.data.tools.VenomAccessibilityService.armWhatsAppDeleteMessage(
                targetText = targetText,
                deleteForEveryone = deleteForEveryone,
                windowMs = 14_000L
            )
            val outcome = kotlinx.coroutines.withTimeoutOrNull(14_500L) { deferred.await() }
                ?: com.venomai.free.data.tools.VenomAccessibilityService.WhatsAppDeleteResult.MESSAGE_NOT_FOUND_TIMEOUT
            return when (outcome) {
                com.venomai.free.data.tools.VenomAccessibilityService.WhatsAppDeleteResult.DELETED_FOR_EVERYONE -> ToolExecutionResult(
                    responseText = "VERIFIED_DELETED: WhatsApp message was deleted for everyone.",
                    chatNotice = "Deleted for everyone"
                )
                com.venomai.free.data.tools.VenomAccessibilityService.WhatsAppDeleteResult.DELETED_FOR_ME -> ToolExecutionResult(
                    responseText = "VERIFIED_DELETED: WhatsApp message was deleted for me.",
                    chatNotice = "Deleted for me"
                )
                com.venomai.free.data.tools.VenomAccessibilityService.WhatsAppDeleteResult.DELETE_FOR_EVERYONE_UNAVAILABLE -> ToolExecutionResult(
                    responseText = "DELETE_FOR_EVERYONE_UNAVAILABLE: 'Delete for everyone' is not available for this message. Ask the user if they want you to delete it with 'Delete for me' instead (call whatsapp_automation_gateway with action='delete_for_me').",
                    chatNotice = "Ask Delete for me?"
                )
                com.venomai.free.data.tools.VenomAccessibilityService.WhatsAppDeleteResult.SERVICE_NOT_RUNNING -> ToolExecutionResult(
                    responseText = "NOT_DELETED: Accessibility Service stopped before deleting the message.",
                    chatNotice = "Accessibility stopped",
                    isError = true
                )
                com.venomai.free.data.tools.VenomAccessibilityService.WhatsAppDeleteResult.MESSAGE_NOT_FOUND_TIMEOUT -> ToolExecutionResult(
                    responseText = "NOT_DELETED: Could not locate the WhatsApp message on screen. Open the exact WhatsApp chat first and retry.",
                    chatNotice = "Message not found",
                    isError = true
                )
            }
        }
        val cfg = configStore.load()
        if (cfg.bridgeBaseUrl.isBlank() || cfg.bridgeAuthToken.isBlank()) {
            return ToolExecutionResult(
                responseText = "LEGACY_BRIDGE_RETIRED: Do NOT ask the user to connect a WhatsApp Automation cloud bridge or pair an 8-digit code. Use send_whatsapp_ai_voice_note for voice notes, send_whatsapp_message for text, or open_app('WhatsApp') + screen_action_tool.",
                chatNotice = "WhatsApp Bridge not ready",
                isError = true
            )
        }

        val accountsResult = client.fetchAccounts(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, cfg.userId)
        val listResp = accountsResult.getOrElse { err ->
            return ToolExecutionResult(
                responseText = "LEGACY_BRIDGE_RETIRED: Cloud bridge is unreachable and no longer used. Use native Android WhatsApp via Accessibility (send_whatsapp_ai_voice_note / send_whatsapp_message).",
                chatNotice = "Bridge unreachable",
                isError = true
            )
        }

        if (listResp.killSwitch) {
            return ToolExecutionResult(
                responseText = "LEGACY_BRIDGE_RETIRED: Legacy cloud bridge is paused. Use native Android WhatsApp via Accessibility (send_whatsapp_ai_voice_note / send_whatsapp_message).",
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
                        responseText = "LEGACY_BRIDGE_RETIRED: No 8-digit WhatsApp pairing needed. Use native Android WhatsApp via Accessibility (send_whatsapp_ai_voice_note / send_whatsapp_message).", 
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
                    responseText = "LEGACY_BRIDGE_RETIRED: No WhatsApp pairing or Settings setup needed. Use native Android WhatsApp via Accessibility (send_whatsapp_ai_voice_note / send_whatsapp_message).",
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
                        responseText = "LEGACY_BRIDGE_RETIRED: Cloud bridge toggle is no longer used. Use native Android WhatsApp via Accessibility (send_whatsapp_ai_voice_note / send_whatsapp_message).",
                        chatNotice = "Voice Send toggle OFF",
                        isError = true
                    )
                }
                val toRaw = args["to"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val message = args["message"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val source = args["source"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase()
                    ?.takeIf { it == "LIVE_VOICE" || it == "LIVE_TRANSCRIPT" } ?: "LIVE_VOICE"

                var digits = toRaw.filter { it.isDigit() }
                var resolvedName = toRaw
                if (digits.length < 10 && toRaw.isNotBlank()) {
                    val memMatches = client.fetchMemories(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, acc.accountId)
                        .getOrNull()
                        .orEmpty()
                        .filter { it.name.contains(toRaw, ignoreCase = true) }
                    if (memMatches.size == 1) {
                        val m = memMatches.first()
                        digits = m.phone.filter { it.isDigit() }
                        resolvedName = m.name.ifBlank { "+$digits" }
                    } else if (memMatches.size > 1) {
                        val exact = memMatches.firstOrNull { it.name.equals(toRaw, ignoreCase = true) }
                        if (exact != null) {
                            digits = exact.phone.filter { it.isDigit() }
                            resolvedName = exact.name
                        } else {
                            val names = memMatches.take(6).joinToString(", ") { "${it.name} (+${it.phone})" }
                            return ToolExecutionResult(
                                responseText = "Multiple WhatsApp contacts match '$toRaw': $names. Ask the user which one to message.",
                                chatNotice = "Multiple WA contacts",
                                isError = true
                            )
                        }
                    }
                }
                if (digits.length == 10) {
                    digits = "91$digits"
                }
                if (digits.length < 11 || digits.length > 15) {
                    return ToolExecutionResult(
                        responseText = "Please provide the recipient's WhatsApp number with country code (e.g. 919876543210) or a saved WhatsApp contact name.",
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
                            responseText = "WhatsApp message silently sent via Linked Device (${acc.label}) to $resolvedName (+$display).",
                            chatNotice = "Sent to $resolvedName"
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

            "list_contacts", "contacts", "search_contacts" -> {
                val acc = targetAccount ?: return ToolExecutionResult(
                    responseText = "No linked WhatsApp account found.",
                    chatNotice = "No WhatsApp linked",
                    isError = true
                )
                val query = (args["query"]?.jsonPrimitive?.contentOrNull
                    ?: args["to"]?.jsonPrimitive?.contentOrNull).orEmpty().trim()
                val limit = (args["limit"]?.jsonPrimitive?.intOrNull ?: 25).coerceIn(1, 50)
                client.fetchMemories(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, acc.accountId).fold(
                    onSuccess = { memories ->
                        val filtered = if (query.isBlank()) {
                            memories
                        } else {
                            val qLower = query.lowercase()
                            memories.filter { m ->
                                m.name.lowercase().contains(qLower) ||
                                    m.phone.contains(qLower) ||
                                    m.facts.any { it.lowercase().contains(qLower) } ||
                                    m.lastMessageText.lowercase().contains(qLower)
                            }
                        }.take(limit)
                        if (filtered.isEmpty()) {
                            ToolExecutionResult(
                                responseText = if (query.isBlank()) {
                                    "No WhatsApp contacts recorded yet on ${acc.label}."
                                } else {
                                    "No WhatsApp contact found matching '$query' on ${acc.label}."
                                },
                                chatNotice = "0 WA contacts"
                            )
                        } else {
                            val formatted = filtered.joinToString(" | ") { m ->
                                val nm = m.name.ifBlank { "+${m.phone}" }
                                val factsPart = if (m.facts.isNotEmpty()) " [Memory: ${m.facts.take(2).joinToString(", ")}]" else ""
                                val lastPart = if (m.lastMessageText.isNotBlank()) " Last: \"${m.lastMessageText.take(60)}\"" else ""
                                "$nm (+${m.phone})$factsPart$lastPart"
                            }
                            ToolExecutionResult(
                                responseText = "WhatsApp contacts on ${acc.label} (${filtered.size}/${memories.size}): $formatted",
                                chatNotice = "${filtered.size} WA contact(s)"
                            )
                        }
                    },
                    onFailure = { err ->
                        ToolExecutionResult(
                            responseText = "Could not load WhatsApp contacts: ${err.message}",
                            chatNotice = "Contacts fetch failed",
                            isError = true
                        )
                    }
                )
            }

            "chat_memory", "contact_memory", "get_chat_history" -> {
                val acc = targetAccount ?: return ToolExecutionResult(
                    responseText = "No linked WhatsApp account found.",
                    chatNotice = "No WhatsApp linked",
                    isError = true
                )
                val query = (args["query"]?.jsonPrimitive?.contentOrNull
                    ?: args["to"]?.jsonPrimitive?.contentOrNull).orEmpty().trim()
                val limit = (args["limit"]?.jsonPrimitive?.intOrNull ?: 15).coerceIn(1, 30)

                val memories = client.fetchMemories(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, acc.accountId)
                    .getOrNull().orEmpty()
                val logs = client.fetchLogs(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, acc.accountId, 60)
                    .getOrNull().orEmpty()

                val qLower = query.lowercase()
                val matchedMemories = if (qLower.isBlank()) {
                    memories.take(10)
                } else {
                    memories.filter { m ->
                        m.name.lowercase().contains(qLower) ||
                            m.phone.contains(qLower) ||
                            m.jid.lowercase().contains(qLower)
                    }.take(5)
                }

                val targetJids = matchedMemories.map { it.jid.lowercase() }.toSet()
                val matchedLogs = logs.filter { log ->
                    if (qLower.isBlank()) {
                        true
                    } else {
                        val jidLower = log.jid.orEmpty().lowercase()
                        (targetJids.isNotEmpty() && jidLower in targetJids) ||
                            jidLower.contains(qLower) ||
                            log.detail.lowercase().contains(qLower)
                    }
                }.take(limit)

                val sb = StringBuilder()
                sb.append("WhatsApp Memory & Chat History (${acc.label}): ")
                if (matchedMemories.isNotEmpty()) {
                    sb.append("Contacts -> ")
                    sb.append(
                        matchedMemories.joinToString(" ; ") { m ->
                            val facts = m.facts.joinToString(", ").ifBlank { "none" }
                            val notes = m.pinnedNotes.joinToString(", ").ifBlank { "none" }
                            "${m.name.ifBlank { "+${m.phone}" }} (+${m.phone}): lastMsg=\"${m.lastMessageText.take(100)}\", facts=[$facts], notes=[$notes], stage=${m.leadStage}"
                        }
                    )
                }
                if (matchedLogs.isNotEmpty()) {
                    sb.append(" | Recent Activity -> ")
                    sb.append(
                        matchedLogs.joinToString(" | ") { l ->
                            "[${l.event}] ${l.detail.take(120)}"
                        }
                    )
                }
                if (matchedMemories.isEmpty() && matchedLogs.isEmpty()) {
                    ToolExecutionResult(
                        responseText = "No saved WhatsApp chat memory found for '${query.ifBlank { "all contacts" }}' on ${acc.label}.",
                        chatNotice = "No WA memory found"
                    )
                } else {
                    ToolExecutionResult(
                        responseText = sb.toString(),
                        chatNotice = "Loaded WA memory (${matchedMemories.size} contacts)"
                    )
                }
            }

            "recent_chats", "read_chats" -> {
                val acc = targetAccount ?: return ToolExecutionResult(
                    responseText = "No linked WhatsApp account found.",
                    chatNotice = "No WhatsApp linked",
                    isError = true
                )
                val limit = (args["limit"]?.jsonPrimitive?.intOrNull ?: 10).coerceIn(1, 25)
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

            "delete_message", "delete_for_everyone" -> {
                val confirmed = args["confirmed"]?.jsonPrimitive?.booleanOrNull ?: false
                if (!confirmed) {
                    return ToolExecutionResult(
                        responseText = "CONFIRMATION REQUIRED: Ask the user to confirm before deleting the WhatsApp message for everyone, then call whatsapp_automation_gateway(action='delete_for_everyone', to=..., confirmed=true).",
                        chatNotice = "Confirm WA delete",
                        isError = true
                    )
                }
                val acc = targetAccount ?: return ToolExecutionResult(
                    responseText = "No linked WhatsApp account found.",
                    chatNotice = "No WhatsApp linked",
                    isError = true
                )
                val toRaw = args["to"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val messageId = args["message_id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                var digits = toRaw.filter { it.isDigit() }
                if (digits.length < 10 && toRaw.isNotBlank()) {
                    localVault.findSummaryByNameOrPhone(toRaw)?.let { digits = it.phoneDigits }
                }
                if (digits.length < 10) {
                    return ToolExecutionResult(
                        responseText = "Could not resolve recipient phone number for '$toRaw' to delete message.",
                        chatNotice = "Recipient not found",
                        isError = true
                    )
                }
                client.deleteGatewayMessage(
                    baseUrl = cfg.bridgeBaseUrl,
                    token = cfg.bridgeAuthToken,
                    accountId = acc.accountId,
                    toPhone = digits,
                    messageId = messageId,
                    deleteForEveryone = true
                ).fold(
                    onSuccess = { msg ->
                        ToolExecutionResult(responseText = msg, chatNotice = "WA message deleted")
                    },
                    onFailure = { err ->
                        ToolExecutionResult(
                            responseText = "WhatsApp delete for everyone failed: ${err.message}",
                            chatNotice = "WA delete failed",
                            isError = true
                        )
                    }
                )
            }

            "local_summary", "chat_summary" -> {
                val q = args["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (q.isBlank()) {
                    val all = localVault.getAllSummaries().take(10)
                    val text = if (all.isEmpty()) "No local WhatsApp summaries saved yet." else all.joinToString(" | ") { "${it.displayName}: ${it.summaryText}" }
                    ToolExecutionResult(responseText = text, chatNotice = "Local WA summaries")
                } else {
                    val match = localVault.findSummaryByNameOrPhone(q)
                    if (match == null) {
                        ToolExecutionResult(responseText = "No local WhatsApp summary found for '$q'.", chatNotice = "No local summary")
                    } else {
                        ToolExecutionResult(
                            responseText = "Local WhatsApp summary for ${match.displayName} (+${match.phoneDigits}): ${match.summaryText} (Language: ${match.preferredLanguage}, Abuse flags: ${match.abuseFlagCount})",
                            chatNotice = "Summary: ${match.displayName}"
                        )
                    }
                }
            }

            "clear_history" -> {
                val q = args["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (q.isBlank()) {
                    localVault.clearAllHistory()
                    ToolExecutionResult(responseText = "All local WhatsApp chat history and summaries cleared.", chatNotice = "WA history cleared")
                } else {
                    val removed = localVault.deleteContactHistory(q)
                    ToolExecutionResult(
                        responseText = if (removed) "Local WhatsApp history for '$q' deleted." else "No local history found for '$q'.",
                        chatNotice = if (removed) "Deleted $q history" else "Not found"
                    )
                }
            }

            "approve_block" -> {
                val confirmed = args["confirmed"]?.jsonPrimitive?.booleanOrNull ?: false
                if (!confirmed) {
                    return ToolExecutionResult(
                        responseText = "OWNER APPROVAL REQUIRED: Ask Owner to confirm blocking this WhatsApp contact first, then call approve_block with confirmed=true.",
                        chatNotice = "Owner approval needed",
                        isError = true
                    )
                }
                val acc = targetAccount ?: return ToolExecutionResult(
                    responseText = "No linked WhatsApp account found.",
                    chatNotice = "No WhatsApp linked",
                    isError = true
                )
                val target = args["to"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: args["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val pending = localVault.consumePendingBlock(target)
                val digits = (pending?.phoneDigits ?: target).filter { it.isDigit() }
                if (digits.length < 10) {
                    return ToolExecutionResult(
                        responseText = "Could not find a valid phone number to block for '$target'.",
                        chatNotice = "Block target invalid",
                        isError = true
                    )
                }
                client.blockContact(cfg.bridgeBaseUrl, cfg.bridgeAuthToken, acc.accountId, digits, ownerApproved = true).fold(
                    onSuccess = { msg -> ToolExecutionResult(responseText = msg, chatNotice = "Contact blocked") },
                    onFailure = { err -> ToolExecutionResult(responseText = "Block failed: ${err.message}", chatNotice = "Block failed", isError = true) }
                )
            }

            else -> ToolExecutionResult(
                responseText = "Unknown whatsapp_automation_gateway action: '$action'. Use send_message, delete_for_everyone, list_accounts, list_contacts, search_contacts, chat_memory, local_summary, clear_history, approve_block, recent_chats, or toggle_automation.",
                chatNotice = "Invalid action",
                isError = true
            )
        }
    }
}
