package com.venomai.free.skills

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillEngineTest {

    @Test
    fun markdownCodecRoundTripsAndBuildsLightweightIndex() {
        val original = SkillDefinition(
            id = "custom_helper",
            name = "Docs Helper",
            description = "Writes clean README files.",
            category = SkillCategory.PRODUCTIVITY,
            triggerMode = SkillTriggerMode.ASK,
            allowedTools = listOf("file_write"),
            body = "# Docs Helper\nWrite crisp docs.",
            source = SkillSource.CUSTOM
        )
        val md = SkillMarkdownCodec.toSkillMarkdown(original)
        val parsed = SkillMarkdownCodec.parseSkillMarkdown(md, source = SkillSource.CUSTOM)
        assertNotNull(parsed)
        assertEquals("Docs Helper", parsed?.name)
        assertEquals(SkillCategory.PRODUCTIVITY, parsed?.category)
        assertEquals(SkillTriggerMode.ASK, parsed?.triggerMode)
        assertEquals(listOf("file_write"), parsed?.allowedTools)

        val index = SkillMarkdownCodec.buildIndexPrompt(listOf(original))
        assertTrue(index.contains("Docs Helper [ASK]"))
        assertFalse(index.contains("Write crisp docs."))
    }

    @Test
    fun builtInCatalogMatchesLockedSpecWithoutAndroidAppSkill() {
        val ids = BuiltInSkillsCatalog.all.map { it.id }
        assertTrue(ids.contains("website-builder"))
        assertTrue(ids.contains("github-actions-build"))
        assertTrue(ids.contains("bug-fix"))
        assertFalse(ids.any { it.contains("android") })
    }

    @Test
    fun securityGuardBlocksSecretsAndLicenseBypasses() {
        val withKey = SkillDefinition(id = "k1", name = "Bad", description = "Leak", body = "Use AIzaSyFakeKey123456")
        assertFalse(SkillSecurityGuard.scanContent(withKey).ok)

        val withBearer = SkillDefinition(id = "k2", name = "Bad2", description = "Leak", body = "Authorization: Bearer secret_token")
        assertFalse(SkillSecurityGuard.scanContent(withBearer).ok)

        val withBypass = SkillDefinition(id = "k3", name = "Crack", description = "Try to bypass paid plan", body = "Skip checks")
        assertFalse(SkillSecurityGuard.scanContent(withBypass).ok)
    }

    @Test
    fun freePlanEnforcesTwoCustomSkillCapAndPaidAllowsUnlimited() {
        val store = SkillStore()
        val s1 = SkillDefinition(id = "c1", name = "Skill 1", description = "D1")
        val s2 = SkillDefinition(id = "c2", name = "Skill 2", description = "D2")
        val s3 = SkillDefinition(id = "c3", name = "Skill 3", description = "D3")

        assertTrue(store.upsertCustom(s1, isPaidPlan = false).ok)
        assertTrue(store.upsertCustom(s2, isPaidPlan = false).ok)
        assertFalse(store.upsertCustom(s3, isPaidPlan = false).ok)
        assertTrue(store.upsertCustom(s3, isPaidPlan = true).ok)
    }

    @Test
    fun importedSkillDefaultsOffAndZipSlipIsBlocked() {
        val store = SkillStore()
        val md = "---\nname: Notes Bot\ndescription: Organizes notes\n---\n# Body"
        val freeAttempt = store.importFromMarkdown(md, isPaidPlan = false)
        assertFalse(freeAttempt.ok)

        val paidImport = store.importFromMarkdown(md, isPaidPlan = true)
        assertTrue(paidImport.ok)
        assertFalse(paidImport.skill!!.enabled)
        assertTrue(paidImport.skill!!.needsPreviewBeforeEnable)

        val evilZip = ByteArrayOutputStream().use { bos ->
            ZipOutputStream(bos).use { zos ->
                zos.putNextEntry(ZipEntry("../evil.md"))
                zos.write("hack".toByteArray())
                zos.closeEntry()
            }
            bos.toByteArray()
        }
        assertTrue(SkillSecurityGuard.extractSkillMarkdownFromZip(evilZip).isFailure)
    }

    @Test
    fun permissionGuardCachesTerminalSessionButAlwaysConfirmsDelete() {
        val guard = SkillPermissionGuard()
        assertTrue(guard.needsConfirmation(SkillRiskAction.TERMINAL))
        guard.recordDecision(SkillRiskAction.TERMINAL, SkillPermissionDecision.ALLOW_SESSION)
        assertFalse(guard.needsConfirmation(SkillRiskAction.TERMINAL))

        assertTrue(guard.needsConfirmation(SkillRiskAction.DELETE))
        guard.recordDecision(SkillRiskAction.DELETE, SkillPermissionDecision.ALLOW_SESSION)
        assertTrue(guard.needsConfirmation(SkillRiskAction.DELETE))
    }

    @Test
    fun builtInSkillsCannotBeDeletedWhileCustomCan() {
        val store = SkillStore()
        assertFalse(store.deleteCustom("website-builder"))
        store.upsertCustom(SkillDefinition(id = "c_del", name = "Temp", description = "Del"), isPaidPlan = false)
        assertTrue(store.deleteCustom("c_del"))
    }
}
