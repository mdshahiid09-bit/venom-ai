package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AgySessionAuthStateMachineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun engineBootingWithSavedSession_neverShowsSignInCard() {
        val state = AgyAuthPersistenceMirror.resolveSessionAuthState(
            hasSavedSession = true,
            bridgeOnline = false,
            authenticated = false,
            errorMessage = "Connection refused"
        )
        assertEquals(AgySessionAuthState.BOOTING_WITH_SAVED_SESSION, state)
        assertFalse(AgyAuthPersistenceMirror.shouldShowGoogleSignInCard(state))
    }

    @Test
    fun bridgeTimeoutWithSavedSession_staysInBootingNeverShowsSignInCard() {
        val state = AgyAuthPersistenceMirror.resolveSessionAuthState(
            hasSavedSession = true,
            bridgeOnline = true,
            authenticated = false,
            errorMessage = "Socket timeout while contacting agy"
        )
        assertEquals(AgySessionAuthState.BOOTING_WITH_SAVED_SESSION, state)
        assertFalse(AgyAuthPersistenceMirror.shouldShowGoogleSignInCard(state))
    }

    @Test
    fun explicitAuthExpiredWhenBridgeOnline_showsSignInCard() {
        val state = AgyAuthPersistenceMirror.resolveSessionAuthState(
            hasSavedSession = true,
            bridgeOnline = true,
            authenticated = false,
            errorMessage = "401 Unauthorized: token expired"
        )
        assertEquals(AgySessionAuthState.EXPIRED, state)
        assertTrue(AgyAuthPersistenceMirror.shouldShowGoogleSignInCard(state))
    }

    @Test
    fun noSavedSessionAndBridgeOffline_isUnauthenticatedAndShowsSignInCard() {
        val state = AgyAuthPersistenceMirror.resolveSessionAuthState(
            hasSavedSession = false,
            bridgeOnline = false,
            authenticated = false,
            errorMessage = "Connection refused"
        )
        assertEquals(AgySessionAuthState.UNAUTHENTICATED, state)
        assertTrue(AgyAuthPersistenceMirror.shouldShowGoogleSignInCard(state))
    }

    @Test
    fun versionCodeUpgradeWithMissingProotToken_autoRestoresFromBackup() {
        val backupDir = tempFolder.newFolder("agy_auth_vault_backup")
        val targetVaultDir = tempFolder.newFolder("proot_vault")

        val tokenFile = File(backupDir, "gemini/oauth_creds.json")
        tokenFile.parentFile?.mkdirs()
        tokenFile.writeText("{\"refresh_token\":\"safe_demo_token\"}", Charsets.UTF_8)

        val restoredCount = AgyAuthPersistenceMirror.restoreMissingFilesFromBackup(
            backupDir = backupDir,
            targetDir = targetVaultDir,
            appWasUpdated = true
        )
        val restoredFile = File(targetVaultDir, "gemini/oauth_creds.json")
        assertEquals(1, restoredCount)
        assertTrue(restoredFile.exists())
        assertEquals("{\"refresh_token\":\"safe_demo_token\"}", restoredFile.readText(Charsets.UTF_8))
    }
}
