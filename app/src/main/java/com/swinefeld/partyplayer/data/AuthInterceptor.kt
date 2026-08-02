package com.swinefeld.partyplayer.data

import com.swinefeld.partyplayer.auth.SpotifySession
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

/** Adds the bearer token, proactively refreshing it when it is about to expire. */
class AuthInterceptor(private val session: SpotifySession) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var token = session.accessToken()
        if (session.isExpiredSoon() && session.refreshToken() != null) {
            token = session.refreshBlocking() ?: token
        }
        val request = if (token != null) {
            chain.request().newBuilder()
                .header("Authorization", "Bearer $token")
                .build()
        } else {
            chain.request()
        }
        return chain.proceed(request)
    }
}

/** Reactively refreshes once on a 401 and retries the request. */
class TokenAuthenticator(private val session: SpotifySession) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) >= 2) return null
        val newToken = session.refreshBlocking() ?: return null
        return response.request.newBuilder()
            .header("Authorization", "Bearer $newToken")
            .build()
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
