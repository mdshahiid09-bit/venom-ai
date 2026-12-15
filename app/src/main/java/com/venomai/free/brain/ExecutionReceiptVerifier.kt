package com.venomai.free.brain

enum class StepExecutionStatus {
    PENDING,
    RUNNING,
    RETRYING,
    PASS,
    FAIL,
    SKIPPED
}

data class StepExecutionReceipt(
    val stepId: String,
    val toolName: String,
    val status: StepExecutionStatus,
    val retried: Boolean = false,
    val realOutput: String = "",
    val errorReason: String? = null
)

data class MultiActionExecutionReceipt(
    val planId: String,
    val title: String,
    val receipts: List<StepExecutionReceipt>
) {
    val passedCount: Int get() = receipts.count { it.status == StepExecutionStatus.PASS }
    val failedCount: Int get() = receipts.count { it.status == StepExecutionStatus.FAIL }
    val skippedCount: Int get() = receipts.count { it.status == StepExecutionStatus.SKIPPED }
    val allPassed: Boolean get() = receipts.isNotEmpty() && failedCount == 0 && skippedCount == 0
}

/**
 * Strict Anti-Hallucination ExecutionReceipt Verifier:
 * Formats verified tool outcomes so Venom AI NEVER falsely claims "sab ho gaya"
 * when any step failed or was skipped.
 */
object ExecutionReceiptVerifier {

    fun buildPromptReceiptBlock(receipt: MultiActionExecutionReceipt): String {
        val sb = StringBuilder()
        sb.appendLine("=== VERIFIED MULTI-ACTION EXECUTION RECEIPT (${receipt.title}) ===")
        sb.appendLine("Summary: ${receipt.passedCount} PASSED, ${receipt.failedCount} FAILED, ${receipt.skippedCount} SKIPPED.")
        receipt.receipts.forEach { r ->
            val retryTag = if (r.retried) " [RETRIED]" else ""
            val detail = when (r.status) {
                StepExecutionStatus.PASS -> r.realOutput.ifBlank { "OK" }
                StepExecutionStatus.FAIL -> "ERROR: ${r.errorReason ?: "Execution failed"}"
                StepExecutionStatus.SKIPPED -> "SKIPPED: ${r.errorReason ?: "Dependency failed"}"
                else -> r.status.name
            }
            sb.appendLine("- [${r.status.name}$retryTag] ${r.stepId} (${r.toolName}): $detail")
        }
        sb.appendLine(
            "ANTI-HALLUCINATION RULE: Report ONLY steps marked PASS as completed. " +
                "For every FAIL or SKIPPED step, state the exact errorReason honestly. " +
                "NEVER say 'sab ho gaya' or claim full success if failedCount > 0 or skippedCount > 0."
        )
        return sb.toString().trim()
    }

    fun buildHonestVoiceSummary(receipt: MultiActionExecutionReceipt): String {
        if (receipt.receipts.isEmpty()) return "Koi step execute nahi hua."
        if (receipt.allPassed) {
            return "Saare ${receipt.passedCount} steps successfully complete ho gaye."
        }
        val failedNames = receipt.receipts
            .filter { it.status == StepExecutionStatus.FAIL || it.status == StepExecutionStatus.SKIPPED }
            .joinToString(", ") { "${it.toolName} (${it.errorReason ?: it.status.name})" }
        return "${receipt.passedCount} steps ho gaye, lekin ${receipt.failedCount + receipt.skippedCount} step complete nahi ho paaye: $failedNames."
    }
}
