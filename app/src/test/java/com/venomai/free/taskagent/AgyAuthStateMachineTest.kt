package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AgyAuthStateMachineTest {

    @Test
    fun extractAuthorizeCode_handlesRawQuotesAndCallbackUrl() {
        val raw = "4/0AY0e-g7SampleGoogleAuthCode_123456"
        assertEquals(raw, AgyAuthStateMachine.extractAuthorizeCode(raw))
        assertEquals(raw, AgyAuthStateMachine.extractAuthorizeCode("  \"$raw\"  "))
        assertEquals(
            raw,
            AgyAuthStateMachine.extractAuthorizeCode("http://127.0.0.1:8787/oauth/callback?state=xyz&code=$raw&scope=email")
        )
        assertEquals("", AgyAuthStateMachine.extractAuthorizeCode("   "))
    }

    @Test
    fun isValidLookingAuthCode_rejectsShortAndWhitespace() {
        assertFalse(AgyAuthStateMachine.isValidLookingAuthCode(""))
        assertFalse(AgyAuthStateMachine.isValidLookingAuthCode("abc123"))
        assertFalse(AgyAuthStateMachine.isValidLookingAuthCode("4/0AY0e-g7 invalid code with spaces"))
        assertTrue(AgyAuthStateMachine.isValidLookingAuthCode("4/0AY0e-g7SampleGoogleAuthCode_123456"))
    }

    @Test
    fun detectPasteBurst_triggersOnlyOnManualPasteOfValidCode() {
        assertFalse(AgyAuthStateMachine.detectPasteBurst("", "4"))
        assertFalse(AgyAuthStateMachine.detectPasteBurst("4/0AY0e-g7", "4/0AY0e-g7S"))
        assertFalse(AgyAuthStateMachine.detectPasteBurst("", "short paste"))
        assertTrue(AgyAuthStateMachine.detectPasteBurst("", "4/0AY0e-g7SampleGoogleAuthCode_123456"))
        assertTrue(
            AgyAuthStateMachine.detectPasteBurst(
                "",
                "http://localhost:8787/callback?code=4/0AY0e-g7SampleGoogleAuthCode_123456"
            )
        )
    }

    @Test
    fun classifyAuthFailure_separatesOfflineFromInvalidCode() {
        assertEquals(AgyAuthCardPhase.OFFLINE_OR_TIMEOUT, AgyAuthStateMachine.classifyAuthFailure("Request timed out"))
        assertEquals(AgyAuthCardPhase.OFFLINE_OR_TIMEOUT, AgyAuthStateMachine.classifyAuthFailure("Unable to resolve host"))
        assertEquals(AgyAuthCardPhase.OFFLINE_OR_TIMEOUT, AgyAuthStateMachine.classifyAuthFailure("Connection refused"))
        assertEquals(AgyAuthCardPhase.OFFLINE_OR_TIMEOUT, AgyAuthStateMachine.classifyAuthFailure("No internet connection"))
        assertEquals(AgyAuthCardPhase.INVALID_OR_EXPIRED, AgyAuthStateMachine.classifyAuthFailure("Bridge HTTP 400: invalid_grant"))
        assertEquals(AgyAuthCardPhase.INVALID_OR_EXPIRED, AgyAuthStateMachine.classifyAuthFailure("Authorization code expired"))
    }

    @Test
    fun fullStateTransitions_emptyToAwaitingToVerifyingToErrorOfflineCancelledSuccess() {
        val initial = AgyAuthCardState()
        assertEquals(AgyAuthCardPhase.EMPTY, initial.phase)

        val opened = AgyAuthStateMachine.onBrowserOpened(initial, "https://accounts.google.com/o/oauth2/auth")
        assertEquals(AgyAuthCardPhase.AWAITING_CODE, opened.phase)
        assertNull(opened.errorMessage)

        // Character-by-character typing shows manual fallback, does NOT auto-verify
        val (typed, autoVerifyTyped) = AgyAuthStateMachine.onCodeChanged(opened, "4")
        assertFalse(autoVerifyTyped)
        assertTrue(typed.isManualSubmitVisible)
        assertEquals(AgyAuthCardPhase.AWAITING_CODE, typed.phase)

        // Pasting full valid code triggers immediate auto-verify
        val (pasted, autoVerifyPaste) = AgyAuthStateMachine.onCodeChanged(opened, "4/0AY0e-g7SampleGoogleAuthCode_123456")
        assertTrue(autoVerifyPaste)
        assertEquals(AgyAuthCardPhase.VERIFYING, pasted.phase)
        assertFalse(pasted.isManualSubmitVisible)

        // Cancel cleanly returns CANCELLED state with message
        val cancelled = AgyAuthStateMachine.onVerifyCancelled(pasted)
        assertEquals(AgyAuthCardPhase.CANCELLED, cancelled.phase)
        assertNotNull(cancelled.errorMessage)

        // Invalid code failure increments retryCount
        val invalid = AgyAuthStateMachine.onVerifyFailed(pasted, "HTTP 400: invalid_grant")
        assertEquals(AgyAuthCardPhase.INVALID_OR_EXPIRED, invalid.phase)
        assertEquals(1, invalid.retryCount)

        // Offline failure classifies honestly
        val offline = AgyAuthStateMachine.onVerifyFailed(invalid, "SocketTimeoutException: timeout")
        assertEquals(AgyAuthCardPhase.OFFLINE_OR_TIMEOUT, offline.phase)
        assertEquals(2, offline.retryCount)

        // Retry clears error and returns to AWAITING_CODE
        val retried = AgyAuthStateMachine.onRetry(offline)
        assertEquals(AgyAuthCardPhase.AWAITING_CODE, retried.phase)
        assertNull(retried.errorMessage)

        // Success clears code input and error
        val success = AgyAuthStateMachine.onVerifySucceeded(retried)
        assertEquals(AgyAuthCardPhase.SUCCESS, success.phase)
        assertEquals("", success.codeInput)
        assertNull(success.errorMessage)
    }

    @Test
    fun phase1UiInvariants_clutterRemovedAndBackendPreserved() {
        val projectRoot = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/com/venomai/free/ui/screens/TasksTabContent.kt").exists() }
            ?: return

        val tasksTabSrc = File(projectRoot, "app/src/main/java/com/venomai/free/ui/screens/TasksTabContent.kt").readText()
        assertFalse("TasksTabContent must remove Image Gen tile clutter", tasksTabSrc.contains("\"Image Gen\""))
        assertFalse("TasksTabContent must remove Flow Video tile clutter", tasksTabSrc.contains("\"Flow Video\""))
        assertFalse("TasksTabContent must remove Image mode suggestion chip", tasksTabSrc.contains("Image mode on karo?"))

        // Backend MUST remain completely intact
        val providerClient = File(projectRoot, "app/src/main/java/com/venomai/free/taskagent/TaskProviderClient.kt")
        assertTrue("TaskProviderClient.kt must remain intact", providerClient.exists())
        assertTrue(
            "TaskProviderClient.generateImage backend must remain intact",
            providerClient.readText().contains("fun generateImage")
        )
    }
}
