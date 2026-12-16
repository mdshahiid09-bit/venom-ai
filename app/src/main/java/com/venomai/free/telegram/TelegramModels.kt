package com.venomai.free.telegram

import com.venomai.free.data.model.PlanEntitlements
import com.venomai.free.data.model.PlanTier
import kotlinx.serialization.Serializable

@Serializable
data class TelegramSavedChat(
    val chatId: String,
    val alias: String,
    val title: String = "",
    val chatType: String = "private", // private, group, supergroup, channel
    val username: String = ""
)

@Serializable
data class TelegramBotUpdate(
    val updateId: Long,
    val chatId: String,
    val senderName: String,
    val chatTitle: String,
    val text: String,
    val timestampSec: Long
)

@Serializable
data class TelegramAutomationConfig(
    val enabled: Boolean = false,
    val botApiEnabled: Boolean = true,
    val hybridNotificationEnabled: Boolean = true,
    val confirmBeforeSend: Boolean = false,
    val botUsername: String = "",
    val botDisplayName: String = "",
    val savedChats: List<TelegramSavedChat> = emptyList(),
    val lastUpdateOffset: Long = 0L,
    val lastVerifiedAtMs: Long = 0L
)

data class TelegramRuntimeUiState(
    val config: TelegramAutomationConfig = TelegramAutomationConfig(),
    val hasBotToken: Boolean = false,
    val maskedTokenPreview: String = "",
    val recentUpdates: List<TelegramBotUpdate> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String = ""
)

object TelegramAutomationEngine {

    val BOTFATHER_SETUP_STEPS: List<String> = listOf(
        "1. Telegram app kholo aur @BotFather search karo (ya niche 'Open @BotFather' button dabao).",
        "2. @BotFather ko /newbot bhejo, apne bot ka Name (e.g. Venom Assistant) aur Username (aakhir mein 'bot' hona zaroori hai, e.g. shahid_venom_bot) set karo.",
        "3. @BotFather tumhe ek HTTP API Token dega (123456789:AAH...) — use copy karke niche Token box mein paste karo.",
        "4. Apne naye bot ko Telegram mein khol kar /start bhejo. Group/Channel automate karne ke liye bot ko us Group/Channel mein Admin add karo aur ek test message bhejo.",
        "5. Ab 'Save, Verify & Discover Chats' tap karo — Venom bot verify karke tumhare saare chats/groups/channels auto-save kar lega!"
    )

    fun isPaidUnlocked(entitlements: PlanEntitlements): Boolean {
        return entitlements.isAdminUnlimited ||
            entitlements.effectivePlan == PlanTier.PRO ||
            entitlements.effectivePlan == PlanTier.MAX
    }

    fun maskBotToken(rawToken: String): String {
        val clean = rawToken.trim()
        if (clean.isEmpty()) return ""
        if (clean.length <= 10) return "••••••••"
        return "${clean.take(6)}••••••${clean.takeLast(4)}"
    }

    fun isPlausibleBotToken(rawToken: String): Boolean {
        val clean = rawToken.trim()
        val colon = clean.indexOf(':')
        if (colon < 4 || colon >= clean.length - 10) return false
        val idPart = clean.substring(0, colon)
        return idPart.all { it.isDigit() }
    }

    fun resolveSavedChat(query: String, savedChats: List<TelegramSavedChat>): TelegramSavedChat? {
        val q = query.trim()
        if (q.isEmpty()) return null
        // 1. Direct numeric chatId or @username match
        savedChats.firstOrNull {
            it.chatId.equals(q, ignoreCase = true) ||
                (it.username.isNotBlank() && it.username.trimStart('@').equals(q.trimStart('@'), ignoreCase = true))
        }?.let { return it }

        // 2. Exact alias or title match
        savedChats.firstOrNull {
            it.alias.equals(q, ignoreCase = true) || it.title.equals(q, ignoreCase = true)
        }?.let { return it }

        // 3. Partial contains match
        val qLower = q.lowercase()
        return savedChats.firstOrNull {
            it.alias.lowercase().contains(qLower) ||
                it.title.lowercase().contains(qLower) ||
                qLower.contains(it.alias.lowercase())
        }
    }

    fun mergeDiscoveredChats(
        existing: List<TelegramSavedChat>,
        discovered: List<TelegramSavedChat>
    ): List<TelegramSavedChat> {
        val byId = LinkedHashMap<String, TelegramSavedChat>()
        existing.forEach { byId[it.chatId] = it }
        discovered.forEach { fresh ->
            val prev = byId[fresh.chatId]
            if (prev == null) {
                byId[fresh.chatId] = fresh
            } else {
                byId[fresh.chatId] = prev.copy(
                    title = fresh.title.ifBlank { prev.title },
                    chatType = fresh.chatType.ifBlank { prev.chatType },
                    username = fresh.username.ifBlank { prev.username }
                )
            }
        }
        return byId.values.toList()
    }
}
