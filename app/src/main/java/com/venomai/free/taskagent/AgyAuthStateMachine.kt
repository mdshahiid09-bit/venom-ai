package com.venomai.free.taskagent

/**
 * Pure-Kotlin state machine & validation helpers for the Antigravity CLI
 * Google OAuth authorization card inside Chat -> Task Tab.
 *
 * ZERO Android framework coupling, ZERO clipboard auto-read, ZERO fake auth success.
 */
enum class AgyAuthCardPhase {
    EMPTY,
    AWAITING_CODE,
    VERIFYING,
    INVALID_OR_EXPIRED,
    OFFLINE_OR_TIMEOUT,
    CANCELLED,
    SUCCESS
}

data class AgyAuthCardState(
    val phase: AgyAuthCardPhase = AgyAuthCardPhase.EMPTY,
    val codeInput: String = "",
    val errorMessage: String? = null,
    val authUrl: String = "",
    val isManualSubmitVisible: Boolean = false,
    val retryCount: Int = 0
)

object AgyAuthStateMachine {
    const val MIN_AUTH_CODE_LENGTH = 16
    const val PASTE_BURST_DELTA = 10

    private val validCodeRegex = Regex("^[A-Za-z0-9._~:/\\-+=%]{16,512}$")
    private val callbackCodeParamRegex = Regex("[?&]code=([^&\\s#]+)")

    /**
     * Cleans whitespace/quotes and extracts the `code` query parameter if the user pasted
     * a full localhost OAuth callback URL instead of just the raw authorization code.
     */
    fun extractAuthorizeCode(raw: String): String {
        val cleaned = raw.trim().trim('"', '\'')
        if (cleaned.isEmpty()) return ""
        val match = callbackCodeParamRegex.find(cleaned)
        if (match != null) {
            return match.groupValues[1].trim()
        }
        return cleaned
    }

    /**
     * Strict format validation so random short text never triggers auto-verification.
     */
    fun isValidLookingAuthCode(raw: String): Boolean {
        val code = extractAuthorizeCode(raw)
        if (code.length < MIN_AUTH_CODE_LENGTH || code.length > 512) return false
        if (code.any { it.isWhitespace() }) return false
        return validCodeRegex.matches(code)
    }

    /**
     * Detects a manual paste event (without ever reading the clipboard automatically).
     * True only when >= PASTE_BURST_DELTA chars arrive in one onValueChange callback
     * AND the resulting value looks like a real authorization code.
     */
    fun detectPasteBurst(previousText: String, nextText: String): Boolean {
        if (nextText.isBlank()) return false
        val delta = nextText.length - previousText.length
        return delta >= PASTE_BURST_DELTA && isValidLookingAuthCode(nextText)
    }

    /**
     * Distinguishes offline/timeout failures from invalid/expired code failures honestly.
     */
    fun classifyAuthFailure(errorMessage: String?): AgyAuthCardPhase {
        val lower = errorMessage.orEmpty().lowercase()
        val isOffline = lower.contains("timeout") ||
            lower.contains("timed out") ||
            lower.contains("no internet") ||
            lower.contains("offline") ||
            lower.contains("unable to resolve host") ||
            lower.contains("unknownhost") ||
            lower.contains("connection refused") ||
            lower.contains("failed to connect") ||
            lower.contains("unreachable") ||
            lower.contains("network") ||
            lower.contains("socket") ||
            lower.contains("reset by peer")
        return if (isOffline) {
            AgyAuthCardPhase.OFFLINE_OR_TIMEOUT
        } else {
            AgyAuthCardPhase.INVALID_OR_EXPIRED
        }
    }

    fun onBrowserOpened(state: AgyAuthCardState, authUrl: String): AgyAuthCardState {
        return state.copy(
            phase = AgyAuthCardPhase.AWAITING_CODE,
            authUrl = authUrl.ifBlank { state.authUrl },
            errorMessage = null
        )
    }

    /**
     * Processes a user edit to the Authorize code field.
     * Returns the next state and a flag indicating whether auto-verification should fire.
     */
    fun onCodeChanged(state: AgyAuthCardState, newText: String): Pair<AgyAuthCardState, Boolean> {
        val shouldAutoVerify = detectPasteBurst(state.codeInput, newText) &&
            state.phase != AgyAuthCardPhase.VERIFYING &&
            state.phase != AgyAuthCardPhase.SUCCESS
        val normalizedInput = newText
        val hasTypedValue = normalizedInput.trim().isNotEmpty()
        val nextPhase = when {
            shouldAutoVerify -> AgyAuthCardPhase.VERIFYING
            state.phase == AgyAuthCardPhase.SUCCESS -> AgyAuthCardPhase.SUCCESS
            hasTypedValue -> AgyAuthCardPhase.AWAITING_CODE
            state.authUrl.isNotBlank() -> AgyAuthCardPhase.AWAITING_CODE
            else -> AgyAuthCardPhase.EMPTY
        }
        return state.copy(
            phase = nextPhase,
            codeInput = normalizedInput,
            errorMessage = if (shouldAutoVerify || nextPhase == AgyAuthCardPhase.AWAITING_CODE) null else state.errorMessage,
            isManualSubmitVisible = !shouldAutoVerify && hasTypedValue
        ) to shouldAutoVerify
    }

    fun onVerifyStarted(state: AgyAuthCardState): AgyAuthCardState {
        return state.copy(
            phase = AgyAuthCardPhase.VERIFYING,
            errorMessage = null,
            isManualSubmitVisible = false
        )
    }

    fun onVerifyCancelled(state: AgyAuthCardState): AgyAuthCardState {
        return state.copy(
            phase = AgyAuthCardPhase.CANCELLED,
            errorMessage = "Verification cancelled. You can retry or paste a fresh Authorize code.",
            isManualSubmitVisible = state.codeInput.trim().isNotEmpty()
        )
    }

    fun onVerifySucceeded(state: AgyAuthCardState): AgyAuthCardState {
        return state.copy(
            phase = AgyAuthCardPhase.SUCCESS,
            codeInput = "",
            errorMessage = null,
            isManualSubmitVisible = false
        )
    }

    fun onVerifyFailed(state: AgyAuthCardState, errorMsg: String?): AgyAuthCardState {
        val classified = classifyAuthFailure(errorMsg)
        val fallback = if (classified == AgyAuthCardPhase.OFFLINE_OR_TIMEOUT) {
            "No internet connection or request timed out. Check Wi-Fi/mobile data and retry."
        } else {
            "Invalid or expired Authorize code. Re-open Google Sign-In to generate a fresh code."
        }
        return state.copy(
            phase = classified,
            errorMessage = errorMsg?.trim()?.takeIf { it.isNotEmpty() } ?: fallback,
            isManualSubmitVisible = state.codeInput.trim().isNotEmpty(),
            retryCount = state.retryCount + 1
        )
    }

    fun onRetry(state: AgyAuthCardState): AgyAuthCardState {
        return state.copy(
            phase = if (state.authUrl.isNotBlank()) AgyAuthCardPhase.AWAITING_CODE else AgyAuthCardPhase.EMPTY,
            errorMessage = null,
            isManualSubmitVisible = state.codeInput.trim().isNotEmpty()
        )
    }
}
