package com.venomai.free.comms

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class SmtpEmailConfig(
    val emailAddress: String = "",
    val appPassword: String = "",
    val senderName: String = "",
    val signature: String = "Regards,",
    val customHost: String = "",
    val customPort: Int = 465
) {
    val isConfigured: Boolean
        get() = emailAddress.contains("@") && appPassword.isNotBlank()
}

data class ResolvedSmtpServer(
    val host: String,
    val port: Int,
    val useImplicitSsl: Boolean
)

object SmtpProviderResolver {
    fun resolve(emailAddress: String, customHost: String, customPort: Int): ResolvedSmtpServer? {
        val manualHost = customHost.trim()
        if (manualHost.isNotEmpty()) {
            val port = if (customPort in 1..65535) customPort else 465
            return ResolvedSmtpServer(host = manualHost, port = port, useImplicitSsl = (port == 465))
        }
        val domain = emailAddress.trim().substringAfter("@", "").lowercase()
        return when {
            domain == "gmail.com" || domain == "googlemail.com" ->
                ResolvedSmtpServer("smtp.gmail.com", 465, useImplicitSsl = true)
            domain in setOf("outlook.com", "hotmail.com", "live.com", "msn.com") ->
                ResolvedSmtpServer("smtp.office365.com", 587, useImplicitSsl = false)
            domain.startsWith("yahoo.") || domain == "ymail.com" ->
                ResolvedSmtpServer("smtp.mail.yahoo.com", 465, useImplicitSsl = true)
            domain == "zoho.com" || domain == "zoho.in" || domain == "zohomail.com" ->
                ResolvedSmtpServer("smtp.zoho.com", 465, useImplicitSsl = true)
            domain == "icloud.com" || domain == "me.com" || domain == "mac.com" ->
                ResolvedSmtpServer("smtp.mail.me.com", 587, useImplicitSsl = false)
            else -> null
        }
    }
}

class SmtpEmailStore(context: Context) {
    private val prefs = try {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Throwable) {
        runCatching { context.applicationContext.deleteSharedPreferences(PREFS_NAME) }
        context.applicationContext.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
    }

    fun load(): SmtpEmailConfig = SmtpEmailConfig(
        emailAddress = prefs.getString(KEY_EMAIL, "") ?: "",
        appPassword = prefs.getString(KEY_APP_PASS, "") ?: "",
        senderName = prefs.getString(KEY_SENDER_NAME, "") ?: "",
        signature = prefs.getString(KEY_SIGNATURE, "Regards,") ?: "Regards,",
        customHost = prefs.getString(KEY_HOST, "") ?: "",
        customPort = prefs.getInt(KEY_PORT, 465)
    )

    fun save(config: SmtpEmailConfig) {
        prefs.edit()
            .putString(KEY_EMAIL, config.emailAddress.trim())
            .putString(KEY_APP_PASS, config.appPassword.trim())
            .putString(KEY_SENDER_NAME, config.senderName.trim())
            .putString(KEY_SIGNATURE, config.signature.trim())
            .putString(KEY_HOST, config.customHost.trim())
            .putInt(KEY_PORT, config.customPort)
            .apply()
    }

    fun delete() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_NAME = "venom_direct_tls_smtp_prefs"
        private const val KEY_EMAIL = "email"
        private const val KEY_APP_PASS = "app_password"
        private const val KEY_SENDER_NAME = "sender_name"
        private const val KEY_SIGNATURE = "signature"
        private const val KEY_HOST = "custom_host"
        private const val KEY_PORT = "custom_port"
    }
}

/**
 * Pure-Kotlin strict Direct TLS SMTP client.
 * - Connects directly from the phone to the user's mail provider over TLS (no middle server).
 * - Strictly refuses to send credentials if TLS encryption cannot be established.
 */
object DirectTlsSmtpClient {
    private const val TIMEOUT_MS = 15_000

    suspend fun checkConnection(config: SmtpEmailConfig): Result<String> = withContext(Dispatchers.IO) {
        runSmtpSession(config, sendPayload = null)
    }

    suspend fun sendEmail(
        config: SmtpEmailConfig,
        toEmail: String,
        subject: String,
        body: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!toEmail.contains("@")) {
            return@withContext Result.failure(IllegalArgumentException("Invalid recipient email address."))
        }
        val finalBody = buildString {
            append(body.trim())
            if (config.signature.isNotBlank()) {
                append("\n\n")
                append(config.signature.trim())
                if (config.senderName.isNotBlank() && !config.signature.contains(config.senderName, ignoreCase = true)) {
                    append("\n")
                    append(config.senderName.trim())
                }
            }
        }
        runSmtpSession(config, sendPayload = Triple(toEmail.trim(), subject.trim(), finalBody))
    }

    fun openMailAppFallback(
        context: Context,
        toEmail: String,
        subject: String,
        body: String,
        signature: String
    ): Result<String> {
        return try {
            val fullBody = if (signature.isNotBlank()) "$body\n\n$signature" else body
            val uri = Uri.parse(
                "mailto:${Uri.encode(toEmail)}?subject=${Uri.encode(subject)}&body=${Uri.encode(fullBody)}"
            )
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success("Opened your mail app with pre-filled draft.")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun runSmtpSession(
        config: SmtpEmailConfig,
        sendPayload: Triple<String, String, String>?
    ): Result<String> {
        if (!config.isConfigured) {
            return Result.failure(IllegalStateException("Email address aur 16-char App Password enter karein."))
        }
        val server = SmtpProviderResolver.resolve(config.emailAddress, config.customHost, config.customPort)
            ?: return Result.failure(IllegalStateException("SMTP host auto-detect nahi hua. Optional Server field mein SMTP host daalein."))

        var socket: Socket? = null
        return try {
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            var activeSocket: Socket
            var reader: BufferedReader
            var writer: BufferedWriter

            if (server.useImplicitSsl) {
                val sslSock = sslFactory.createSocket() as SSLSocket
                sslSock.connect(InetSocketAddress(server.host, server.port), TIMEOUT_MS)
                sslSock.soTimeout = TIMEOUT_MS
                sslSock.startHandshake()
                activeSocket = sslSock
                reader = BufferedReader(InputStreamReader(activeSocket.getInputStream()))
                writer = BufferedWriter(OutputStreamWriter(activeSocket.getOutputStream()))
                expectCode(reader, 220)
                sendCmd(writer, "EHLO venom.local")
                expectCode(reader, 250)
            } else {
                val plain = Socket()
                plain.connect(InetSocketAddress(server.host, server.port), TIMEOUT_MS)
                plain.soTimeout = TIMEOUT_MS
                reader = BufferedReader(InputStreamReader(plain.getInputStream()))
                writer = BufferedWriter(OutputStreamWriter(plain.getOutputStream()))
                expectCode(reader, 220)
                sendCmd(writer, "EHLO venom.local")
                val ehloLines = expectCode(reader, 250)
                val supportsStartTls = ehloLines.any { it.contains("STARTTLS", ignoreCase = true) }
                if (!supportsStartTls) {
                    plain.close()
                    return Result.failure(
                        SecurityException("Server TLS encryption support nahi karta — security ke liye Venom ne login abort kar diya.")
                    )
                }
                sendCmd(writer, "STARTTLS")
                expectCode(reader, 220)
                val upgraded = sslFactory.createSocket(plain, server.host, server.port, true) as SSLSocket
                upgraded.soTimeout = TIMEOUT_MS
                upgraded.startHandshake()
                activeSocket = upgraded
                reader = BufferedReader(InputStreamReader(activeSocket.getInputStream()))
                writer = BufferedWriter(OutputStreamWriter(activeSocket.getOutputStream()))
                sendCmd(writer, "EHLO venom.local")
                expectCode(reader, 250)
            }
            socket = activeSocket

            // Strict TLS verified — authenticate with AUTH LOGIN
            sendCmd(writer, "AUTH LOGIN")
            expectCode(reader, 334)
            sendCmd(writer, Base64.encodeToString(config.emailAddress.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            expectCode(reader, 334)
            sendCmd(writer, Base64.encodeToString(config.appPassword.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
            expectCode(reader, 235)

            if (sendPayload != null) {
                val (toEmail, subject, bodyText) = sendPayload
                sendCmd(writer, "MAIL FROM:<${config.emailAddress}>")
                expectCode(reader, 250)
                sendCmd(writer, "RCPT TO:<$toEmail>")
                expectCode(reader, 250)
                sendCmd(writer, "DATA")
                expectCode(reader, 354)

                val fromHeader = if (config.senderName.isNotBlank()) {
                    "\"${config.senderName}\" <${config.emailAddress}>"
                } else {
                    "<${config.emailAddress}>"
                }
                writer.write("From: $fromHeader\r\n")
                writer.write("To: <$toEmail>\r\n")
                writer.write("Subject: $subject\r\n")
                writer.write("MIME-Version: 1.0\r\n")
                writer.write("Content-Type: text/plain; charset=UTF-8\r\n")
                writer.write("\r\n")
                bodyText.lines().forEach { line ->
                    val safeLine = if (line.startsWith(".")) ".$line" else line
                    writer.write("$safeLine\r\n")
                }
                writer.write(".\r\n")
                writer.flush()
                expectCode(reader, 250)
                sendCmd(writer, "QUIT")
                Result.success("Email securely sent via TLS (${server.host}:${server.port}).")
            } else {
                sendCmd(writer, "QUIT")
                Result.success("TLS connection & login verified on ${server.host}:${server.port}.")
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun sendCmd(writer: BufferedWriter, cmd: String) {
        writer.write("$cmd\r\n")
        writer.flush()
    }

    private fun expectCode(reader: BufferedReader, expected: Int): List<String> {
        val lines = mutableListOf<String>()
        while (true) {
            val line = reader.readLine() ?: throw IllegalStateException("SMTP server closed connection unexpectedly.")
            lines.add(line)
            if (line.length >= 4 && line[3] == ' ') {
                val code = line.substring(0, 3).toIntOrNull()
                if (code != expected) {
                    throw IllegalStateException("SMTP error ($code): $line")
                }
                return lines
            }
        }
    }
}
