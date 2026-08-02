package com.swinefeld.partyplayer.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Owns the live Spotify auth state and performs synchronous (blocking) token
 * refreshes for the OkHttp layer. A public client (PKCE) refreshes with
 * grant_type=refresh_token + client_id, no client secret.
 */
class SpotifySession(
    private val tokenStore: TokenStore,
    private val clientId: String,
) {
    private val refreshClient = OkHttpClient()
    private val refreshLock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    private val _loggedIn = MutableStateFlow(tokenStore.isLoggedIn)
    val loggedIn: StateFlow<Boolean> = _loggedIn.asStateFlow()

    fun accessToken(): String? = tokenStore.accessToken
    fun refreshToken(): String? = tokenStore.refreshToken
    fun isExpiredSoon(): Boolean = tokenStore.isExpiredSoon

    /** Called after the AppAuth code exchange persists the first tokens. */
    fun onAuthenticated() {
        _loggedIn.value = tokenStore.isLoggedIn
    }

    fun logout() {
        tokenStore.clear()
        _loggedIn.value = false
    }

    /**
     * Refresh the access token synchronously. Returns the new token, or null on
     * failure. A 400 means the refresh token is dead -> force logout.
     */
    fun refreshBlocking(): String? = synchronized(refreshLock) {
        val refresh = tokenStore.refreshToken ?: return null
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refresh)
            .add("client_id", clientId)
            .build()
        val request = Request.Builder()
            .url("https://accounts.spotify.com/api/token")
            .post(body)
            .build()

        return runCatching {
            refreshClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    if (resp.code == 400) logout()
                    return null
                }
                val payload = resp.body?.string() ?: return null
                val obj = json.parseToJsonElement(payload).jsonObject
                val access = obj["access_token"]?.jsonPrimitive?.content ?: return null
                val expiresIn = obj["expires_in"]?.jsonPrimitive?.long ?: 3600L
                val newRefresh = obj["refresh_token"]?.jsonPrimitive?.content
                tokenStore.save(access, newRefresh ?: refresh, expiresIn)
                access
            }
        }.getOrNull()
    }
}
