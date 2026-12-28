package com.venomai.free.elevenlabs

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException

/**
 * Maps ElevenLabs REST and WebSocket error payloads strictly by inspecting
 * the structured response body first (never guessing from HTTP status alone).
 */
object ElevenLabsErrorMapper {
    private val json = Json { ignoreUnknownKeys = true }

    fun fromHttpResponse(
        httpCode: Int,
        responseBody: String?,
        secretKey: String? = null,
        isVoiceLookupEndpoint: Boolean = false
    ): ElevenLabsError {
        val parsed = parseBodyFields(responseBody.orEmpty())
        val rawStatus = parsed.status.lowercase()
        val rawMsg = parsed.message.ifBlank { parsed.error }.trim()
        val safeMsg = ElevenLabsKeyMasker.redactSecrets(rawMsg, secretKey).take(240)
        val combined = "$rawStatus ${rawMsg.lowercase()} ${parsed.error.lowercase()}"

        val kind = classifyByBodyAndCode(
            httpCode = httpCode,
            statusLower = rawStatus,
            combinedLower = combined,
            isVoiceLookupEndpoint = isVoiceLookupEndpoint
        )

        val userMessage = buildUserMessage(kind, httpCode, safeMsg)
        val safeDetail = ElevenLabsKeyMasker.redactSecrets(
            buildString {
                append("http=").append(httpCode)
                if (rawStatus.isNotBlank()) append(" status=").append(rawStatus)
                if (safeMsg.isNotBlank()) append(" msg=").append(safeMsg)
            },
            secretKey
        )
        return ElevenLabsError(
            kind = kind,
            httpCode = httpCode,
            userMessage = userMessage,
            technicalDetail = safeDetail
        )
    }

    fun fromWebSocketErrorFrame(
        errorCode: String?,
        message: String?,
        secretKey: String? = null
    ): ElevenLabsError {
        val statusLower = errorCode?.trim()?.lowercase().orEmpty()
        val safeMsg = ElevenLabsKeyMasker.redactSecrets(message.orEmpty().trim(), secretKey).take(240)
        val combined = "$statusLower ${safeMsg.lowercase()}"
        val kind = classifyByBodyAndCode(
            httpCode = null,
            statusLower = statusLower,
            combinedLower = combined,
            isVoiceLookupEndpoint = false
        )
        return ElevenLabsError(
            kind = kind,
            httpCode = null,
            userMessage = buildUserMessage(kind, null, safeMsg),
            technicalDetail = ElevenLabsKeyMasker.redactSecrets(
                "ws_error status=${statusLower.ifBlank { "none" }} msg=$safeMsg",
                secretKey
            )
        )
    }

    fun fromThrowable(throwable: Throwable, secretKey: String? = null): ElevenLabsError {
        val safeDetail = ElevenLabsKeyMasker.redactSecrets(
            throwable.message ?: throwable.javaClass.simpleName,
            secretKey
        ).take(200)
        return if (throwable is IOException) {
            ElevenLabsError(
                kind = ElevenLabsErrorKind.NETWORK,
                httpCode = null,
                userMessage = "Network error while reaching ElevenLabs. Check your internet connection.",
                technicalDetail = safeDetail
            )
        } else {
            ElevenLabsError(
                kind = ElevenLabsErrorKind.UNKNOWN,
                httpCode = null,
                userMessage = "ElevenLabs request failed: ${safeDetail.ifBlank { "unexpected error" }}",
                technicalDetail = safeDetail
            )
        }
    }

    fun isQuotaPermissionMissing(error: ElevenLabsError): Boolean =
        error.kind == ElevenLabsErrorKind.MISSING_PERMISSION ||
            (error.httpCode == 403 && error.technicalDetail.contains("permission", ignoreCase = true)) ||
            (error.httpCode == 401 && error.technicalDetail.contains("missing_permissions", ignoreCase = true))

    private fun classifyByBodyAndCode(
        httpCode: Int?,
        statusLower: String,
        combinedLower: String,
        isVoiceLookupEndpoint: Boolean
    ): ElevenLabsErrorKind {
        // Check specific body status/message tokens BEFORE falling back to HTTP status.
        return when {
            statusLower == "missing_permissions" ||
                combinedLower.contains("missing_permissions") ||
                combinedLower.contains("missing permission") ||
                combinedLower.contains("does not have permission") ||
                combinedLower.contains("lacks permission") ||
                combinedLower.contains("user_read") && combinedLower.contains("permission") ->
                ElevenLabsErrorKind.MISSING_PERMISSION

            statusLower == "quota_exceeded" ||
                statusLower == "insufficient_credits" ||
                statusLower == "character_limit_exceeded" ||
                combinedLower.contains("quota_exceeded") ||
                combinedLower.contains("exceeds your quota") ||
                combinedLower.contains("character limit") ||
                combinedLower.contains("insufficient credits") ||
                combinedLower.contains("not enough credits") ->
                ElevenLabsErrorKind.QUOTA_EXHAUSTED

            statusLower == "paid_plan_required" ||
                statusLower == "subscription_required" ||
                statusLower == "free_users_not_allowed" ||
                statusLower == "library_voice_requires_paid_plan" ||
                combinedLower.contains("paid_plan_required") ||
                combinedLower.contains("paid plan") ||
                combinedLower.contains("subscription required") ||
                combinedLower.contains("free plan") ||
                combinedLower.contains("voice library") ||
                combinedLower.contains("upgrade your subscription") ||
                combinedLower.contains("free users cannot use") ->
                ElevenLabsErrorKind.PAID_PLAN_REQUIRED

            statusLower == "voice_not_found" ||
                combinedLower.contains("voice_not_found") ||
                combinedLower.contains("voice not found") ||
                (combinedLower.contains("does not exist") && combinedLower.contains("voice")) ||
                (httpCode == 404 && isVoiceLookupEndpoint) ->
                ElevenLabsErrorKind.VOICE_NOT_FOUND

            statusLower == "invalid_api_key" ||
                statusLower == "unauthorized" ||
                combinedLower.contains("invalid_api_key") ||
                combinedLower.contains("invalid api key") ||
                combinedLower.contains("xi-api-key") && combinedLower.contains("invalid") ->
                ElevenLabsErrorKind.INVALID_KEY

            statusLower == "too_many_concurrent_requests" ||
                statusLower == "rate_limit_exceeded" ||
                statusLower == "system_busy" ||
                combinedLower.contains("rate limit") ||
                combinedLower.contains("too many requests") ||
                combinedLower.contains("concurrent requests") ->
                ElevenLabsErrorKind.RATE_LIMIT

            httpCode == 401 -> ElevenLabsErrorKind.INVALID_KEY
            httpCode == 402 -> ElevenLabsErrorKind.PAID_PLAN_REQUIRED
            httpCode == 403 -> ElevenLabsErrorKind.MISSING_PERMISSION
            httpCode == 404 -> ElevenLabsErrorKind.VOICE_NOT_FOUND
            httpCode == 429 -> ElevenLabsErrorKind.RATE_LIMIT
            else -> ElevenLabsErrorKind.UNKNOWN
        }
    }

    private fun buildUserMessage(
        kind: ElevenLabsErrorKind,
        httpCode: Int?,
        safeMsg: String
    ): String = when (kind) {
        ElevenLabsErrorKind.INVALID_KEY ->
            "Invalid ElevenLabs API key. Please check and re-enter your key."
        ElevenLabsErrorKind.MISSING_PERMISSION ->
            if (safeMsg.isNotBlank()) "ElevenLabs key lacks required permission: $safeMsg"
            else "Your ElevenLabs API key is missing a required permission."
        ElevenLabsErrorKind.QUOTA_EXHAUSTED ->
            if (safeMsg.isNotBlank()) "ElevenLabs quota exhausted: $safeMsg"
            else "Your ElevenLabs character quota is exhausted."
        ElevenLabsErrorKind.PAID_PLAN_REQUIRED ->
            if (safeMsg.isNotBlank()) "This voice or feature requires a paid ElevenLabs plan: $safeMsg"
            else "This voice is not allowed on your current ElevenLabs plan (paid plan required)."
        ElevenLabsErrorKind.VOICE_NOT_FOUND ->
            if (safeMsg.isNotBlank()) "ElevenLabs voice not found: $safeMsg"
            else "Selected ElevenLabs voice ID was not found in your account."
        ElevenLabsErrorKind.RATE_LIMIT ->
            "ElevenLabs rate limit reached. Please wait a moment and try again."
        ElevenLabsErrorKind.NETWORK ->
            "Network error while reaching ElevenLabs. Check your internet connection."
        ElevenLabsErrorKind.UNKNOWN ->
            if (safeMsg.isNotBlank()) "ElevenLabs error${httpCode?.let { " ($it)" } ?: ""}: $safeMsg"
            else "ElevenLabs request failed${httpCode?.let { " (HTTP $it)" } ?: ""}."
    }

    private data class ParsedBodyFields(
        val status: String = "",
        val message: String = "",
        val error: String = ""
    )

    private fun parseBodyFields(raw: String): ParsedBodyFields {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ParsedBodyFields()
        val obj: JsonObject = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
            ?: return ParsedBodyFields(message = trimmed)

        val detailEl = obj["detail"]
        val detailObj = runCatching { detailEl?.jsonObject }.getOrNull()
        val detailStr = if (detailObj == null) {
            runCatching { detailEl?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()
        } else {
            ""
        }
        val status = detailObj?.get("status")?.jsonPrimitive?.contentOrNull
            ?: obj["code"]?.jsonPrimitive?.contentOrNull
            ?: obj["status"]?.jsonPrimitive?.contentOrNull
            ?: ""
        val message = detailObj?.get("message")?.jsonPrimitive?.contentOrNull
            ?: detailStr.ifBlank { obj["message"]?.jsonPrimitive?.contentOrNull.orEmpty() }
        val error = obj["error"]?.jsonPrimitive?.contentOrNull.orEmpty()
        return ParsedBodyFields(status = status, message = message, error = error)
    }
}
