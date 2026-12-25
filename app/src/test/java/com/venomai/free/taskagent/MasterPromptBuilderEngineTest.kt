package com.venomai.free.taskagent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterPromptBuilderEngineTest {

    @Test
    fun detectComplexity_scalesSimpleToComplex() {
        assertEquals(PromptComplexity.SIMPLE, MasterPromptBuilderEngine.detectComplexity("Simple portfolio page"))
        assertEquals(
            PromptComplexity.COMPLEX,
            MasterPromptBuilderEngine.detectComplexity("Full-stack SaaS marketplace with auth, database, Stripe payments, and admin dashboard")
        )
    }

    @Test
    fun zeroDuplicateEngine_neverRepeatsTopicKeysOrOptionsEvenAfterExpanding() {
        var draft = MasterPromptBuilderEngine.createDraft("Nova", "Full-stack SaaS app with auth and database")
        assertEquals(22, draft.questions.size)
        val initialKeys = draft.questions.map { it.topicKey }
        assertEquals(initialKeys.size, initialKeys.toSet().size)

        draft = MasterPromptBuilderEngine.appendMoreQuestions(draft, count = 5)
        val expandedKeys = draft.questions.map { it.topicKey }
        assertEquals(expandedKeys.size, expandedKeys.toSet().size)
        assertTrue(expandedKeys.size > initialKeys.size)

        draft.questions.forEach { q ->
            val lowerOpts = q.options.map { it.lowercase() }
            assertEquals("Duplicate options found in ${q.topicKey}", lowerOpts.size, lowerOpts.toSet().size)
        }
    }

    @Test
    fun conditionalBackendSection_omittedForFrontendOnlyAndIncludedForBackend() {
        val staticDraft = MasterPromptBuilderEngine.createDraft("My Portfolio", "Simple static portfolio website")
            .let {
                it.copy(
                    answers = mapOf(
                        "data_persistence_mode" to MasterPromptAnswer(
                            "data_persistence_mode",
                            "Data mode",
                            selectedOptions = listOf("Frontend / static only (no backend)")
                        )
                    )
                )
            }
        val staticMd = MasterPromptBuilderEngine.generateMasterPromptMarkdown(staticDraft)
        assertFalse(MasterPromptBuilderEngine.requiresBackend(staticDraft))
        assertFalse(staticMd.contains("Backend, Auth, Database Schema & Security Guards"))
        assertTrue(staticMd.contains("## 1. Project Vision"))
        assertTrue(staticMd.contains("## 4. Testing, Quality Checks, Deployment & Edge Cases"))

        val backendDraft = MasterPromptBuilderEngine.createDraft("TaskCloud", "Cloud task manager")
            .let {
                it.copy(
                    answers = mapOf(
                        "data_persistence_mode" to MasterPromptAnswer(
                            "data_persistence_mode",
                            "Data mode",
                            selectedOptions = listOf("Cloud backend & database")
                        )
                    )
                )
            }
        val backendMd = MasterPromptBuilderEngine.generateMasterPromptMarkdown(backendDraft)
        assertTrue(MasterPromptBuilderEngine.requiresBackend(backendDraft))
        assertTrue(backendMd.contains("## 4. Backend, Auth, Database Schema & Security Guards"))
        assertTrue(backendMd.contains("## 5. Testing, Quality Checks, Deployment & Edge Cases"))
    }

    @Test
    fun buildPromptFileName_generatesCleanMarkdownSlug() {
        assertEquals(
            "nova-studio-master-prompt.md",
            MasterPromptBuilderEngine.buildPromptFileName("Nova Studio!", "ignored")
        )
    }
}
