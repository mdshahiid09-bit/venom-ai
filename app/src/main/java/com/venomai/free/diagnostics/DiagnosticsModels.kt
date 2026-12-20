package com.venomai.free.diagnostics

enum class HealthStatus(val badgeLabel: String) {
    HEALTHY("OK"),
    WARN("WARN"),
    ISSUE("ISSUE"),
    OFF("OFF")
}

data class DiagnosticCheckItem(
    val id: String,
    val title: String,
    val value: String,
    val detail: String,
    val status: HealthStatus
)

data class DiagnosticsSnapshot(
    val capturedAtMs: Long,
    val appVersion: String,
    val versionCode: Int,
    val androidRelease: String,
    val sdkInt: Int,
    val deviceModel: String,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val batteryTempC: Float,
    val availableMemoryMb: Long,
    val totalMemoryMb: Long,
    val availableStorageMb: Long,
    val healthScorePercent: Int,
    val checks: List<DiagnosticCheckItem>,
    val redactedReport: String
)

object DiagnosticsMath {

    private val API_KEY_REGEX = Regex("""AIza[0-9A-Za-z\-_]{20,}""")
    private val QUERY_KEY_REGEX = Regex("""([?&]key=)[^&\s]+""", RegexOption.IGNORE_CASE)
    private val BEARER_REGEX = Regex("""Bearer\s+[A-Za-z0-9\-._~+/]+=*""", RegexOption.IGNORE_CASE)

    fun redactSensitiveText(raw: String): String {
        if (raw.isEmpty()) return raw
        return raw
            .replace(API_KEY_REGEX, "[REDACTED_KEY]")
            .replace(QUERY_KEY_REGEX, "$1[REDACTED]")
            .replace(BEARER_REGEX, "Bearer [REDACTED]")
    }

    fun computeHealthScore(checks: List<DiagnosticCheckItem>): Int {
        val scored = checks.filter { it.status != HealthStatus.OFF }
        if (scored.isEmpty()) return 100
        var points = 0
        for (c in scored) {
            points += when (c.status) {
                HealthStatus.HEALTHY -> 100
                HealthStatus.WARN -> 60
                HealthStatus.ISSUE -> 15
                HealthStatus.OFF -> 0
            }
        }
        return (points / scored.size).coerceIn(0, 100)
    }

    fun buildRedactedReport(
        appVersion: String,
        versionCode: Int,
        androidRelease: String,
        sdkInt: Int,
        deviceModel: String,
        batteryPercent: Int,
        isCharging: Boolean,
        batteryTempC: Float,
        availableMemoryMb: Long,
        totalMemoryMb: Long,
        availableStorageMb: Long,
        healthScorePercent: Int,
        checks: List<DiagnosticCheckItem>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("VENOM AI DIAGNOSTICS REPORT (REDACTED)")
        sb.appendLine("App: v$appVersion (code $versionCode)")
        sb.appendLine("Device: $deviceModel • Android $androidRelease (API $sdkInt)")
        sb.appendLine("Health Score: $healthScorePercent%")
        sb.appendLine("Battery: $batteryPercent%${if (isCharging) " (Charging)" else ""} • ${String.format(java.util.Locale.US, "%.1f", batteryTempC)}°C")
        sb.appendLine("RAM Free: ${availableMemoryMb} MB / ${totalMemoryMb} MB")
        sb.appendLine("Storage Free: ${availableStorageMb} MB")
        sb.appendLine()
        sb.appendLine("SYSTEM CHECKS:")
        for (item in checks) {
            sb.appendLine("- [${item.status.badgeLabel}] ${item.title}: ${item.value} (${item.detail})")
        }
        return redactSensitiveText(sb.toString().trim())
    }
}
