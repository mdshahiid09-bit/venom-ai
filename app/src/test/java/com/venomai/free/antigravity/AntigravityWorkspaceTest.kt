package com.venomai.free.antigravity

import com.venomai.free.antigravity.runtime.AntigravityShellRuntime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AntigravityWorkspaceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun modelCatalog_containsFreeAntigravityModels() {
        val ids = AntigravityModelCatalog.models.map { it.id }
        assertTrue(ids.contains("gemini-2.5-flash"))
        assertTrue(ids.contains("gemini-2.5-pro"))
        assertTrue(ids.contains("gemini-2.0-flash"))
        assertTrue(ids.contains("gemini-2.0-flash-lite"))
    }

    @Test
    fun accountState_masksCredentialsAndChecksValidity() {
        val empty = AntigravityAccountState()
        assertFalse(empty.hasValidCredential())
        assertEquals("Not Set", empty.maskedCredential())

        val oauth = AntigravityAccountState(
            authMode = AntigravityAuthMode.CHROME_OAUTH,
            accessToken = "ya29.a0AfB_byC1234567890xyz"
        )
        assertTrue(oauth.hasValidCredential())
        assertTrue(oauth.maskedCredential().startsWith("ya29.a"))
        assertTrue(oauth.maskedCredential().endsWith("0xyz"))
    }

    @Test
    fun shellRuntime_supportsFileOpsAndZipUnpack() = runBlocking {
        val root = tempFolder.newFolder("ws")
        val runtime = AntigravityShellRuntime()

        val mkdirRes = runtime.execute("mkdir -p src", root, root)
        assertFalse(mkdirRes.isError)

        val echoRes = runtime.execute("echo 'hello antigravity' > src/hello.txt", root, root)
        assertFalse(echoRes.isError)
        assertTrue(File(root, "src/hello.txt").readText().contains("hello antigravity"))

        val zipRes = runtime.execute("zip bundle.zip src", root, root)
        assertFalse(zipRes.isError)
        assertTrue(File(root, "bundle.zip").exists())

        val unzipRes = runtime.execute("unzip bundle.zip unpacked", root, root)
        assertFalse(unzipRes.isError)
        assertTrue(File(root, "unpacked/hello.txt").exists())
    }
}
