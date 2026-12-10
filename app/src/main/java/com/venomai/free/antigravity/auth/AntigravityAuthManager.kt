package com.venomai.free.antigravity.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.venomai.free.antigravity.AntigravityAccountState
import com.venomai.free.antigravity.AntigravityAuthMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

sealed class OAuthFlowResult {
    data class Success(val account: AntigravityAccountState) : OAuthFlowResult()
    data class Failure(val message: String) : OAuthFlowResult()
}

data class PendingPkceSession(
    val clientId: String,
    val clientSecret: String,
    val codeVerifier: String,
    val redirectUri: String,
    val state: String,
    val port: Int
)

class AntigravityAuthManager(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var activeServerSocket: ServerSocket? = null

    @Volatile
    var pendingSession: PendingPkceSession? = null
        private set

    fun stopCallbackServer() {
        runCatching { activeServerSocket?.close() }
        activeServerSocket = null
    }

    /**
     * Starts a local 127.0.0.1 callback server, builds the official Google OAuth 2.0 PKCE URL,
     * opens Chrome (or default browser) so the user can pick their Google account,
     * and awaits the localhost callback (up to 3 minutes).
     */
    suspend fun startChromeOAuthAndAwait(
        context: Context,
        clientId: String,
        clientSecret: String,
        includeGenerativeScope: Boolean = true,
        onBrowserOpened: (PendingPkceSession) -> Unit
    ): OAuthFlowResult = withContext(Dispatchers.IO) {
        val cleanClientId = clientId.trim()
        if (cleanClientId.isBlank()) {
            return@withContext OAuthFlowResult.Failure(
                "Enter your Google OAuth Desktop/Android Client ID first, or paste a Bearer/API token below."
            )
        }

        stopCallbackServer()

        val serverSocket = runCatching {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply {
                soTimeout = 180_000
            }
        }.getOrElse { err ->
            return@withContext OAuthFlowResult.Failure("Failed to bind local OAuth callback port: ${err.message}")
        }
        activeServerSocket = serverSocket

        val port = serverSocket.localPort
        val redirectUri = "http://127.0.0.1:$port/oauth2callback"
        val verifier = generateRandomUrlSafe(64)
        val challenge = sha256Base64Url(verifier)
        val state = generateRandomUrlSafe(24)

        val scopes = buildList {
            add("openid")
            add("email")
            add("profile")
            if (includeGenerativeScope) {
                add("https://www.googleapis.com/auth/generative-language.retriever")
            }
        }.joinToString(" ")

        val authUri = Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon()
            .appendQueryParameter("client_id", cleanClientId)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", scopes)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "select_account consent")
            .appendQueryParameter("state", state)
            .build()

        val session = PendingPkceSession(
            clientId = cleanClientId,
            clientSecret = clientSecret.trim(),
            codeVerifier = verifier,
            redirectUri = redirectUri,
            state = state,
            port = port
        )
        pendingSession = session

        withContext(Dispatchers.Main) {
            launchChromeIntent(context, authUri)
            onBrowserOpened(session)
        }

        try {
            val socket = serverSocket.accept()
            socket.use { client ->
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val requestLine = reader.readLine().orEmpty()
                val queryPart = requestLine.substringAfter("GET ", "")
                    .substringBefore(" HTTP/")
                    .substringAfter("?", "")
                val params = parseQueryParams(queryPart)
                val code = params["code"].orEmpty()
                val returnedError = params["error"].orEmpty()
                val returnedState = params["state"].orEmpty()

                val htmlBody = if (code.isNotBlank() && (returnedState == state || returnedState.isBlank())) {
                    "<html><body style='background:#0d1117;color:#e6edf3;font-family:sans-serif;text-align:center;padding:48px'><h2>Antigravity Connected!</h2><p>Google account verified. Return to Venom Ai now.</p></body></html>"
                } else {
                    "<html><body style='background:#0d1117;color:#ff7b72;font-family:sans-serif;text-align:center;padding:48px'><h2>OAuth Cancelled or Failed</h2><p>${returnedError.ifBlank { "No authorization code received." }}</p></body></html>"
                }

                val response = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: text/html; charset=utf-8\r\n")
                    append("Connection: close\r\n\r\n")
                    append(htmlBody)
                }
                client.getOutputStream().write(response.toByteArray(Charsets.UTF_8))
                client.getOutputStream().flush()

                if (returnedError.isNotBlank()) {
                    return@withContext OAuthFlowResult.Failure("Google OAuth error: $returnedError")
                }
                if (code.isBlank()) {
                    return@withContext OAuthFlowResult.Failure("No authorization code received from Chrome.")
                }
                return@withContext exchangeCodeForTokens(session, code)
            }
        } catch (_: SocketTimeoutException) {
            return@withContext OAuthFlowResult.Failure(
                "Chrome OAuth timed out. If you copied the code or URL from Chrome, paste it below."
            )
        } catch (err: Exception) {
            return@withContext OAuthFlowResult.Failure(
                err.message ?: "OAuth listener interrupted. You can paste the code/token manually below."
            )
        } finally {
            stopCallbackServer()
        }
    }

    /**
     * Handles manual paste from Chrome:
     * - Full redirect URL (http://127.0.0.1...?code=...)
     * - Raw authorization code (4/0A...)
     * - Direct OAuth Bearer access token (ya29....)
     */
    suspend fun handleManualTokenOrCodePaste(
        rawInput: String,
        currentAccount: AntigravityAccountState
    ): OAuthFlowResult = withContext(Dispatchers.IO) {
        val cleaned = rawInput.trim().removePrefix("Bearer ").trim()
        if (cleaned.isBlank()) {
            return@withContext OAuthFlowResult.Failure("Paste an OAuth redirect URL, auth code, or ya29 access token.")
        }

        // Case 1: Redirect URL containing ?code=
        if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) {
            val query = cleaned.substringAfter("?", "")
            val params = parseQueryParams(query)
            val code = params["code"].orEmpty()
            val accessToken = params["access_token"].orEmpty()
            if (accessToken.isNotBlank()) {
                return@withContext validateAndBuildBearerAccount(accessToken, currentAccount)
            }
            if (code.isNotBlank()) {
                val session = pendingSession ?: return@withContext OAuthFlowResult.Failure(
                    "Start 'Sign in with Chrome' first so PKCE verifier matches this auth code."
                )
                return@withContext exchangeCodeForTokens(session, code)
            }
            return@withContext OAuthFlowResult.Failure("No 'code' or 'access_token' found in pasted URL.")
        }

        // Case 2: Direct Google OAuth Access Token
        if (cleaned.startsWith("ya29.")) {
            return@withContext validateAndBuildBearerAccount(cleaned, currentAccount)
        }

        // Case 3: Raw OAuth Authorization Code (e.g. 4/0A...)
        val session = pendingSession
        if (session != null) {
            return@withContext exchangeCodeForTokens(session, cleaned)
        }

        // Case 4: Gemini API Key pasted by mistake -> still handle cleanly!
        if (cleaned.startsWith("AIza")) {
            return@withContext OAuthFlowResult.Success(
                currentAccount.copy(
                    authMode = AntigravityAuthMode.FREE_API_KEY,
                    freeApiKey = cleaned,
                    isAuthenticating = false,
                    authStatusMessage = "Connected with Free Gemini API Key.",
                    lastAuthError = ""
                )
            )
        }

        return@withContext validateAndBuildBearerAccount(cleaned, currentAccount)
    }

    private suspend fun exchangeCodeForTokens(
        session: PendingPkceSession,
        code: String
    ): OAuthFlowResult = withContext(Dispatchers.IO) {
        val formBuilder = FormBody.Builder()
            .add("code", code)
            .add("client_id", session.clientId)
            .add("redirect_uri", session.redirectUri)
            .add("grant_type", "authorization_code")
            .add("code_verifier", session.codeVerifier)
        if (session.clientSecret.isNotBlank()) {
            formBuilder.add("client_secret", session.clientSecret)
        }

        val req = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(formBuilder.build())
            .build()

        runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errObj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                    val errDesc = errObj?.get("error_description")?.jsonPrimitive?.contentOrNull
                        ?: errObj?.get("error")?.jsonPrimitive?.contentOrNull
                        ?: "HTTP ${resp.code}"
                    return@withContext OAuthFlowResult.Failure("Token exchange failed: $errDesc")
                }
                val obj = json.parseToJsonElement(body).jsonObject
                val accessToken = obj["access_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val refreshToken = obj["refresh_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val expiresIn = obj["expires_in"]?.jsonPrimitive?.intOrNull ?: 3600
                if (accessToken.isBlank()) {
                    return@withContext OAuthFlowResult.Failure("OAuth token response missing access_token.")
                }

                val profile = fetchGoogleUserProfile(accessToken)
                OAuthFlowResult.Success(
                    AntigravityAccountState(
                        authMode = AntigravityAuthMode.CHROME_OAUTH,
                        googleName = profile?.name.orEmpty(),
                        googleEmail = profile?.email.orEmpty(),
                        googlePictureUrl = profile?.picture.orEmpty(),
                        googleSubId = profile?.sub.orEmpty(),
                        oauthClientId = session.clientId,
                        oauthClientSecret = session.clientSecret,
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        tokenExpiresAtMs = System.currentTimeMillis() + (expiresIn * 1000L),
                        isAuthenticating = false,
                        authStatusMessage = "Signed in via Chrome as ${profile?.email?.ifBlank { "Google User" } ?: "Google User"}",
                        lastAuthError = ""
                    )
                )
            }
        }.getOrElse { err ->
            OAuthFlowResult.Failure("OAuth token request error: ${err.message}")
        }
    }

    private suspend fun validateAndBuildBearerAccount(
        token: String,
        current: AntigravityAccountState
    ): OAuthFlowResult = withContext(Dispatchers.IO) {
        val profile = fetchGoogleUserProfile(token)
        if (profile == null) {
            return@withContext OAuthFlowResult.Failure(
                "Token invalid or expired (userinfo check failed). Make sure you copied a valid Google OAuth token."
            )
        }
        OAuthFlowResult.Success(
            current.copy(
                authMode = AntigravityAuthMode.CHROME_OAUTH,
                googleName = profile.name,
                googleEmail = profile.email,
                googlePictureUrl = profile.picture,
                googleSubId = profile.sub,
                accessToken = token,
                tokenExpiresAtMs = System.currentTimeMillis() + 3_500_000L,
                isAuthenticating = false,
                authStatusMessage = "Connected via OAuth token (${profile.email.ifBlank { profile.name }})",
                lastAuthError = ""
            )
        )
    }

    suspend fun refreshAccessTokenIfNeeded(account: AntigravityAccountState): AntigravityAccountState =
        withContext(Dispatchers.IO) {
            if (account.authMode != AntigravityAuthMode.CHROME_OAUTH) return@withContext account
            if (account.refreshToken.isBlank() || account.oauthClientId.isBlank()) return@withContext account
            if (System.currentTimeMillis() < account.tokenExpiresAtMs - 60_000L && account.accessToken.isNotBlank()) {
                return@withContext account
            }

            val form = FormBody.Builder()
                .add("client_id", account.oauthClientId)
                .add("refresh_token", account.refreshToken)
                .add("grant_type", "refresh_token")
            if (account.oauthClientSecret.isNotBlank()) {
                form.add("client_secret", account.oauthClientSecret)
            }
            val req = Request.Builder()
                .url("https://oauth2.googleapis.com/token")
                .post(form.build())
                .build()

            runCatching {
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext account
                    val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val newAccess = obj["access_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val expiresIn = obj["expires_in"]?.jsonPrimitive?.intOrNull ?: 3600
                    if (newAccess.isBlank()) return@withContext account
                    account.copy(
                        accessToken = newAccess,
                        tokenExpiresAtMs = System.currentTimeMillis() + (expiresIn * 1000L)
                    )
                }
            }.getOrDefault(account)
        }

    private data class GoogleProfile(
        val name: String,
        val email: String,
        val picture: String,
        val sub: String
    )

    private fun fetchGoogleUserProfile(accessToken: String): GoogleProfile? {
        val req = Request.Builder()
            .url("https://www.googleapis.com/oauth2/v3/userinfo")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                GoogleProfile(
                    name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    email = obj["email"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    picture = obj["picture"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    sub = obj["sub"]?.jsonPrimitive?.contentOrNull.orEmpty()
                )
            }
        }.getOrNull()
    }

    private fun launchChromeIntent(context: Context, uri: Uri) {
        val chromeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.android.chrome")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(chromeIntent)
        }.onFailure {
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                k to v
            }
        }.toMap()
    }

    private fun generateRandomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
