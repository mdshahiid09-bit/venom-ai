package com.venomai.free.telegram

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

data class TelegramBotIdentity(
    val id: Long,
    val username: String,
    val firstName: String
)

data class TelegramUpdatesResult(
    val updates: List<TelegramBotUpdate>,
    val discoveredChats: List<TelegramSavedChat>,
    val nextOffset: Long
)

data class TelegramApiResult<T>(
    val success: Boolean,
    val data: T? = null,
    val errorMessage: String = ""
)

class TelegramApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun getMe(botToken: String): TelegramApiResult<TelegramBotIdentity> = withContext(Dispatchers.IO) {
        val token = botToken.trim()
        if (!TelegramAutomationEngine.isPlausibleBotToken(token)) {
            return@withContext TelegramApiResult(false, errorMessage = "Invalid Telegram Bot Token format.")
        }
        runCatching {
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/getMe")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                if (root["ok"]?.jsonPrimitive?.booleanOrNull != true) {
                    val desc = root["description"]?.jsonPrimitive?.contentOrNull ?: "HTTP ${resp.code}"
                    return@withContext TelegramApiResult(false, errorMessage = desc)
                }
                val res = root["result"]?.jsonObject ?: return@withContext TelegramApiResult(false, errorMessage = "Empty result")
                TelegramApiResult(
                    success = true,
                    data = TelegramBotIdentity(
                        id = res["id"]?.jsonPrimitive?.longOrNull ?: 0L,
                        username = res["username"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        firstName = res["first_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    )
                )
            }
        }.getOrElse { e ->
            TelegramApiResult(false, errorMessage = e.message ?: "Network error while verifying Telegram bot.")
        }
    }

    suspend fun getUpdates(
        botToken: String,
        offset: Long = 0L,
        limit: Int = 25
    ): TelegramApiResult<TelegramUpdatesResult> = withContext(Dispatchers.IO) {
        val token = botToken.trim()
        if (!TelegramAutomationEngine.isPlausibleBotToken(token)) {
            return@withContext TelegramApiResult(false, errorMessage = "Bot token not configured.")
        }
        runCatching {
            val url = buildString {
                append("https://api.telegram.org/bot").append(token).append("/getUpdates?limit=").append(limit.coerceIn(1, 50))
                if (offset > 0L) append("&offset=").append(offset)
            }
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                if (root["ok"]?.jsonPrimitive?.booleanOrNull != true) {
                    val desc = root["description"]?.jsonPrimitive?.contentOrNull ?: "HTTP ${resp.code}"
                    return@withContext TelegramApiResult(false, errorMessage = desc)
                }
                val arr = root["result"]?.jsonArray ?: emptyList()
                val updates = mutableListOf<TelegramBotUpdate>()
                val discovered = LinkedHashMap<String, TelegramSavedChat>()
                var maxId = offset

                for (el in arr) {
                    val obj = el.jsonObject
                    val updateId = obj["update_id"]?.jsonPrimitive?.longOrNull ?: 0L
                    if (updateId >= maxId) maxId = updateId + 1L

                    val msgObj: JsonObject = obj["message"]?.jsonObject
                        ?: obj["channel_post"]?.jsonObject
                        ?: obj["edited_message"]?.jsonObject
                        ?: continue

                    val chatObj = msgObj["chat"]?.jsonObject ?: continue
                    val chatId = chatObj["id"]?.jsonPrimitive?.contentOrNull ?: continue
                    val chatType = chatObj["type"]?.jsonPrimitive?.contentOrNull ?: "private"
                    val chatUsername = chatObj["username"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val firstName = chatObj["first_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val lastName = chatObj["last_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val chatTitle = chatObj["title"]?.jsonPrimitive?.contentOrNull
                        ?: listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { chatUsername.ifBlank { "Chat $chatId" } }

                    discovered[chatId] = TelegramSavedChat(
                        chatId = chatId,
                        alias = chatTitle,
                        title = chatTitle,
                        chatType = chatType,
                        username = chatUsername
                    )

                    val fromObj = msgObj["from"]?.jsonObject
                    val senderName = fromObj?.let {
                        val fn = it["first_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val ln = it["last_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        listOf(fn, ln).filter { p -> p.isNotBlank() }.joinToString(" ")
                            .ifBlank { it["username"]?.jsonPrimitive?.contentOrNull.orEmpty() }
                    }?.ifBlank { chatTitle } ?: chatTitle

                    val text = msgObj["text"]?.jsonPrimitive?.contentOrNull
                        ?: msgObj["caption"]?.jsonPrimitive?.contentOrNull
                        ?: "[Media / Attachment]"
                    val dateSec = msgObj["date"]?.jsonPrimitive?.longOrNull ?: 0L

                    updates.add(
                        TelegramBotUpdate(
                            updateId = updateId,
                            chatId = chatId,
                            senderName = senderName,
                            chatTitle = chatTitle,
                            text = text.take(400),
                            timestampSec = dateSec
                        )
                    )
                }

                TelegramApiResult(
                    success = true,
                    data = TelegramUpdatesResult(
                        updates = updates.takeLast(20).reversed(),
                        discoveredChats = discovered.values.toList(),
                        nextOffset = maxId
                    )
                )
            }
        }.getOrElse { e ->
            TelegramApiResult(false, errorMessage = e.message ?: "Failed to fetch Telegram updates.")
        }
    }

    suspend fun sendMessage(
        botToken: String,
        chatId: String,
        text: String
    ): TelegramApiResult<Long> = withContext(Dispatchers.IO) {
        val token = botToken.trim()
        if (!TelegramAutomationEngine.isPlausibleBotToken(token)) {
            return@withContext TelegramApiResult(false, errorMessage = "Bot token not configured.")
        }
        runCatching {
            val payload = buildJsonObject {
                put("chat_id", chatId.trim())
                put("text", text.trim().take(4000))
            }.toString()
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/sendMessage")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                if (root["ok"]?.jsonPrimitive?.booleanOrNull != true) {
                    val desc = root["description"]?.jsonPrimitive?.contentOrNull ?: "HTTP ${resp.code}"
                    return@withContext TelegramApiResult(false, errorMessage = desc)
                }
                val msgId = root["result"]?.jsonObject?.get("message_id")?.jsonPrimitive?.longOrNull ?: 0L
                TelegramApiResult(true, data = msgId)
            }
        }.getOrElse { e ->
            TelegramApiResult(false, errorMessage = e.message ?: "Failed to send Telegram message.")
        }
    }

    suspend fun sendFile(
        botToken: String,
        chatId: String,
        file: File,
        caption: String = ""
    ): TelegramApiResult<Long> = withContext(Dispatchers.IO) {
        val token = botToken.trim()
        if (!TelegramAutomationEngine.isPlausibleBotToken(token)) {
            return@withContext TelegramApiResult(false, errorMessage = "Bot token not configured.")
        }
        if (!file.exists() || !file.isFile) {
            return@withContext TelegramApiResult(false, errorMessage = "File not found: ${file.name}")
        }
        val ext = file.extension.lowercase()
        val isPhoto = ext in setOf("jpg", "jpeg", "png", "webp")
        val endpoint = if (isPhoto) "sendPhoto" else "sendDocument"
        val fieldName = if (isPhoto) "photo" else "document"
        val mime = when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "pdf" -> "application/pdf"
            else -> "application/octet-stream"
        }.toMediaTypeOrNull()

        runCatching {
            val bodyBuilder = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("chat_id", chatId.trim())
                .addFormDataPart(fieldName, file.name, file.asRequestBody(mime))
            if (caption.isNotBlank()) {
                bodyBuilder.addFormDataPart("caption", caption.trim().take(900))
            }
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/$endpoint")
                .post(bodyBuilder.build())
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                if (root["ok"]?.jsonPrimitive?.booleanOrNull != true) {
                    val desc = root["description"]?.jsonPrimitive?.contentOrNull ?: "HTTP ${resp.code}"
                    return@withContext TelegramApiResult(false, errorMessage = desc)
                }
                val msgId = root["result"]?.jsonObject?.get("message_id")?.jsonPrimitive?.longOrNull ?: 0L
                TelegramApiResult(true, data = msgId)
            }
        }.getOrElse { e ->
            TelegramApiResult(false, errorMessage = e.message ?: "Failed to upload file to Telegram.")
        }
    }
}
