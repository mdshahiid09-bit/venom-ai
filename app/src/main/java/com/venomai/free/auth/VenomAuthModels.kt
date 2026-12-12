package com.venomai.free.auth

import kotlinx.serialization.Serializable

@Serializable
data class VenomAuthUser(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val signedInAtMs: Long = 0L
) {
    fun shortUid(): String = if (uid.length <= 10) uid else "${uid.take(6)}…${uid.takeLast(4)}"
    fun bestDisplayName(): String = displayName.ifBlank {
        email.substringBefore("@").ifBlank { "Venom User" }
    }
}

data class VenomAuthUiState(
    val isChecking: Boolean = true,
    val isSigningIn: Boolean = false,
    val user: VenomAuthUser? = null,
    val errorMessage: String? = null
)
