package com.swinefeld.partyplayer.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Persists Spotify OAuth tokens in EncryptedSharedPreferences so the refresh
 * token survives restarts but is encrypted at rest.
 */
class TokenStore(context: Context) {

    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "spotify_tokens",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    var accessToken: String?
        get() = prefs.getString(KEY_ACCESS, null)
        private set(value) = prefs.edit().putString(KEY_ACCESS, value).apply()

    var refreshToken: String?
        get() = prefs.getString(KEY_REFRESH, null)
        private set(value) = prefs.edit().putString(KEY_REFRESH, value).apply()

    /** Epoch millis when the access token expires. */
    var expiresAt: Long
        get() = prefs.getLong(KEY_EXPIRES, 0L)
        private set(value) = prefs.edit().putLong(KEY_EXPIRES, value).apply()

    val isLoggedIn: Boolean get() = !refreshToken.isNullOrBlank()

    /** True when the access token is missing or within 60s of expiring. */
    val isExpiredSoon: Boolean
        get() = accessToken.isNullOrBlank() || System.currentTimeMillis() >= (expiresAt - 60_000L)

    fun save(accessToken: String, refreshToken: String?, expiresInSeconds: Long) {
        prefs.edit().apply {
            putString(KEY_ACCESS, accessToken)
            if (!refreshToken.isNullOrBlank()) putString(KEY_REFRESH, refreshToken)
            putLong(KEY_EXPIRES, System.currentTimeMillis() + expiresInSeconds * 1000L)
        }.apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES = "expires_at"
    }
}
