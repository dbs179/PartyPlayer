package com.swinefeld.partyplayer.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Drives the interactive Authorization Code + PKCE flow with AppAuth. AppAuth
 * generates the PKCE verifier/challenge automatically and performs the token
 * exchange; we persist the resulting tokens into [TokenStore].
 */
class AuthManager(
    context: Context,
    private val clientId: String,
    private val redirectUri: String,
    private val tokenStore: TokenStore,
    private val session: SpotifySession,
) {
    private val authService = AuthorizationService(context.applicationContext)

    private val serviceConfig = AuthorizationServiceConfiguration(
        Uri.parse("https://accounts.spotify.com/authorize"),
        Uri.parse("https://accounts.spotify.com/api/token"),
    )

    fun createAuthIntent(): Intent {
        val request = AuthorizationRequest.Builder(
            serviceConfig,
            clientId,
            ResponseTypeValues.CODE,
            Uri.parse(redirectUri),
        )
            .setScopes(SCOPES)
            .setAdditionalParameters(mapOf("show_dialog" to "true"))
            .build()
        return authService.getAuthorizationRequestIntent(request)
    }

    /** Handle the redirect Intent; exchanges the code for tokens. */
    suspend fun handleRedirect(data: Intent): Result<Unit> {
        val response = AuthorizationResponse.fromIntent(data)
        val error = AuthorizationException.fromIntent(data)
        if (response == null) {
            return Result.failure(error ?: IllegalStateException("Authorization cancelled"))
        }
        return exchangeCode(response)
    }

    private suspend fun exchangeCode(response: AuthorizationResponse): Result<Unit> =
        suspendCancellableCoroutine { cont ->
            authService.performTokenRequest(response.createTokenExchangeRequest()) { tokenResponse, ex ->
                if (tokenResponse?.accessToken != null) {
                    val expiresIn = tokenResponse.accessTokenExpirationTime?.let {
                        ((it - System.currentTimeMillis()) / 1000L).coerceAtLeast(60L)
                    } ?: 3600L
                    tokenStore.save(
                        accessToken = tokenResponse.accessToken!!,
                        refreshToken = tokenResponse.refreshToken,
                        expiresInSeconds = expiresIn,
                    )
                    session.onAuthenticated()
                    cont.resume(Result.success(Unit))
                } else {
                    cont.resume(Result.failure(ex ?: IllegalStateException("Token exchange failed")))
                }
            }
        }

    fun dispose() {
        authService.dispose()
    }

    private companion object {
        val SCOPES = listOf(
            "playlist-read-private",
            "playlist-read-collaborative",
            "playlist-modify-private",
            "user-read-playback-state",
            "user-modify-playback-state",
            "user-read-currently-playing",
            "app-remote-control",
            "streaming",
            "user-library-modify",
        )
    }
}
