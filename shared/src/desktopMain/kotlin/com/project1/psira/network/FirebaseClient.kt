package com.project1.psira.network

import com.project1.psira.config.PsiraConfig
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Firebase Realtime Database REST client for desktop.
 * Replaces the Android Firebase SDK with direct HTTP calls.
 *
 * Supports:
 *   - GET / PUT / POST / PATCH / DELETE
 *   - Server-Sent Events (SSE) for real-time listeners
 *   - Auth token management
 */
object FirebaseClient {

    private val baseUrl = PsiraConfig.FIREBASE_DB_URL.trimEnd('/')
    private var idToken: String? = null
    private var refreshToken: String? = null
    private var apiKey: String? = PsiraConfig.FIREBASE_API_KEY

    private val client = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                isLenient = true
            })
        }
    }

    fun configure(firebaseApiKey: String) {
        apiKey = firebaseApiKey
    }

    fun setTokens(id: String, refresh: String) {
        idToken = id
        refreshToken = refresh
    }

    private fun authParam(): String = idToken?.let { "?auth=$it" } ?: ""

    // ── CRUD Operations ───────────────────────────────────────────────────────

    suspend fun get(path: String): String {
        val response = client.get("$baseUrl/$path.json${authParam()}")
        return response.bodyAsText()
    }

    suspend fun put(path: String, json: String): String {
        val response = client.put("$baseUrl/$path.json${authParam()}") {
            contentType(ContentType.Application.Json)
            setBody(json)
        }
        return response.bodyAsText()
    }

    suspend fun post(path: String, json: String): String {
        val response = client.post("$baseUrl/$path.json${authParam()}") {
            contentType(ContentType.Application.Json)
            setBody(json)
        }
        return response.bodyAsText()
    }

    suspend fun patch(path: String, json: String): String {
        val response = client.patch("$baseUrl/$path.json${authParam()}") {
            contentType(ContentType.Application.Json)
            setBody(json)
        }
        return response.bodyAsText()
    }

    suspend fun delete(path: String): String {
        val response = client.delete("$baseUrl/$path.json${authParam()}")
        return response.bodyAsText()
    }

    // ── Server-Sent Events (Real-time Listener) ──────────────────────────────

    /**
     * Opens an SSE stream to [path] and calls [onEvent] for each data event.
     * Runs in [scope] until cancelled.
     * Replaces Firebase's addValueEventListener / addChildEventListener.
     */
    fun listenSSE(
        path: String,
        scope: CoroutineScope,
        onEvent: (event: String, data: String) -> Unit
    ): Job {
        return scope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    val url = URL("$baseUrl/$path.json${authParam()}")
                    val conn = url.openConnection() as HttpURLConnection
                    conn.setRequestProperty("Accept", "text/event-stream")
                    conn.connectTimeout = 30_000
                    conn.readTimeout = 0 // infinite for SSE

                    val reader = BufferedReader(InputStreamReader(conn.inputStream))
                    var currentEvent = ""

                    reader.use {
                        while (isActive) {
                            val line = it.readLine() ?: break

                            when {
                                line.startsWith("event:") -> {
                                    currentEvent = line.removePrefix("event:").trim()
                                }
                                line.startsWith("data:") -> {
                                    val data = line.removePrefix("data:").trim()
                                    if (currentEvent.isNotEmpty() && data.isNotEmpty()) {
                                        withContext(Dispatchers.Main) {
                                            onEvent(currentEvent, data)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    conn.disconnect()
                } catch (e: Exception) {
                    if (!isActive) break
                    // Reconnect after delay
                    delay(3_000)
                }
            }
        }
    }

    // ── Authentication ────────────────────────────────────────────────────────

    /**
     * Sign in with email/password via Firebase Auth REST API.
     * Returns Pair(idToken, refreshToken) on success.
     */
    suspend fun signIn(email: String, password: String): AuthResult {
        val key = apiKey ?: throw IllegalStateException("Firebase API key not configured")
        val response = client.post("${PsiraConfig.FIREBASE_AUTH_URL}/accounts:signInWithPassword?key=$key") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"$email","password":"$password","returnSecureToken":true}""")
        }
        val body = response.bodyAsText()
        val json = Json.parseToJsonElement(body).jsonObject

        if (json.containsKey("error")) {
            val errorMsg = json["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: "Unknown error"
            throw AuthException(errorMsg)
        }

        val result = AuthResult(
            idToken = json["idToken"]?.jsonPrimitive?.content ?: "",
            refreshToken = json["refreshToken"]?.jsonPrimitive?.content ?: "",
            localId = json["localId"]?.jsonPrimitive?.content ?: "",
            email = json["email"]?.jsonPrimitive?.content ?: "",
            displayName = json["displayName"]?.jsonPrimitive?.content ?: ""
        )
        setTokens(result.idToken, result.refreshToken)
        return result
    }

    /**
     * Create a new account via Firebase Auth REST API.
     */
    suspend fun signUp(email: String, password: String): AuthResult {
        val key = apiKey ?: throw IllegalStateException("Firebase API key not configured")
        val response = client.post("${PsiraConfig.FIREBASE_AUTH_URL}/accounts:signUp?key=$key") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"$email","password":"$password","returnSecureToken":true}""")
        }
        val body = response.bodyAsText()
        val json = Json.parseToJsonElement(body).jsonObject

        if (json.containsKey("error")) {
            val errorMsg = json["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: "Unknown error"
            throw AuthException(errorMsg)
        }

        val result = AuthResult(
            idToken = json["idToken"]?.jsonPrimitive?.content ?: "",
            refreshToken = json["refreshToken"]?.jsonPrimitive?.content ?: "",
            localId = json["localId"]?.jsonPrimitive?.content ?: "",
            email = json["email"]?.jsonPrimitive?.content ?: "",
            displayName = ""
        )
        setTokens(result.idToken, result.refreshToken)
        return result
    }

    /**
     * Refresh the ID token using the refresh token.
     */
    suspend fun refreshIdToken(): String {
        val key = apiKey ?: throw IllegalStateException("Firebase API key not configured")
        val rt = refreshToken ?: throw AuthException("No refresh token available")
        val response = client.post("${PsiraConfig.FIREBASE_TOKEN_URL}?key=$key") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("grant_type=refresh_token&refresh_token=$rt")
        }
        val body = response.bodyAsText()
        val json = Json.parseToJsonElement(body).jsonObject
        val newIdToken = json["id_token"]?.jsonPrimitive?.content
            ?: throw AuthException("Failed to refresh token")
        val newRefreshToken = json["refresh_token"]?.jsonPrimitive?.content ?: rt

        setTokens(newIdToken, newRefreshToken)
        return newIdToken
    }

    /**
     * Update the display name for the current user.
     */
    suspend fun updateDisplayName(displayName: String) {
        val key = apiKey ?: return
        val token = idToken ?: return
        client.post("${PsiraConfig.FIREBASE_AUTH_URL}/accounts:update?key=$key") {
            contentType(ContentType.Application.Json)
            setBody("""{"idToken":"$token","displayName":"$displayName","returnSecureToken":false}""")
        }
    }

    /**
     * Send password reset email via Firebase Auth.
     */
    suspend fun sendPasswordResetEmail(email: String) {
        val key = apiKey ?: throw IllegalStateException("Firebase API key not configured")
        val response = client.post("${PsiraConfig.FIREBASE_AUTH_URL}/accounts:sendOobCode?key=$key") {
            contentType(ContentType.Application.Json)
            setBody("""{"requestType":"PASSWORD_RESET","email":"$email"}""")
        }
        val body = response.bodyAsText()
        val json = Json.parseToJsonElement(body).jsonObject
        if (json.containsKey("error")) {
            val errorMsg = json["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: "Failed to send reset email"
            throw AuthException(errorMsg)
        }
    }

    fun signOut() {
        idToken = null
        refreshToken = null
        sharedKeyCache_clear()
    }

    private fun sharedKeyCache_clear() {
        try { com.project1.psira.crypto.ECDHKeyManager.clearCache() } catch (_: Exception) {}
    }

    data class AuthResult(
        val idToken: String,
        val refreshToken: String,
        val localId: String,
        val email: String,
        val displayName: String
    )

    class AuthException(message: String) : Exception(message)
}
