package com.venomai.free.data.contacts

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class FavoriteContact(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val phoneNumber: String,
    val whatsappNumber: String = "",
    val photoUri: String = "",
    val relationship: String = "",
    val nickname: String = "",
    val customLabels: List<String> = emptyList(),
    val aiInstructions: String = "",
    val aiRules: String = "",
    val preferWhatsApp: Boolean = false,
    val requireCallConfirmation: Boolean = true,
    val requireWhatsAppConfirmation: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun effectiveWhatsAppNumber(): String = whatsappNumber.ifBlank { phoneNumber }

    fun displayBadge(): String = nickname.ifBlank { relationship.ifBlank { customLabels.firstOrNull().orEmpty() } }
}

@Serializable
data class FavoriteContactsSettings(
    val moduleEnabled: Boolean = true,
    val aiAutoContextEnabled: Boolean = true,
    val voiceCommandsEnabled: Boolean = true,
    val confirmBeforeCall: Boolean = true,
    val confirmBeforeWhatsApp: Boolean = true,
    val autoSyncPhonePhotos: Boolean = true,
    val showActionNotifications: Boolean = true,
    val defaultCountryCode: String = "+91",
    val preferredChannel: String = "ASK" // ASK, CALL, WHATSAPP
)

sealed class FavoriteContactMutationResult {
    data class Success(val contact: FavoriteContact, val message: String) : FavoriteContactMutationResult()
    data class Failure(val error: String) : FavoriteContactMutationResult()
}
