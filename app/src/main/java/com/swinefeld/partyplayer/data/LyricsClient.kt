package com.swinefeld.partyplayer.data

import android.util.Log
import com.swinefeld.partyplayer.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

sealed class LyricsResult {
    data class Found(val text: String) : LyricsResult()
    data object Missing : LyricsResult()
    data class Error(val message: String) : LyricsResult()
}

/**
 * Plain lyrics via LRClib (Party Queue's primary provider). Synced lines ignored for v1.
 */
class LyricsClient(
    private val client: OkHttpClient = defaultClient(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val cache = LinkedHashMap<String, CacheEntry>(64, 0.75f, true)
    private val lock = Any()

    suspend fun lookup(artist: String, title: String): LyricsResult = withContext(Dispatchers.IO) {
        val a = artist.trim()
        val t = title.trim()
        if (a.isEmpty() || t.isEmpty()) return@withContext LyricsResult.Missing
        val key = "${a.lowercase()}|${t.lowercase()}"
        synchronized(lock) {
            cache[key]?.let { entry ->
                if (entry.expiresAt > System.currentTimeMillis()) return@withContext entry.result
                cache.remove(key)
            }
        }

        val result = runCatching { fetch(a, t) }.getOrElse {
            Log.w(TAG, "lookup failed: ${it.message}")
            LyricsResult.Error(it.message ?: "Lyrics lookup failed")
        }
        val ttl = when (result) {
            is LyricsResult.Found -> HIT_TTL_MS
            else -> MISS_TTL_MS
        }
        synchronized(lock) {
            cache[key] = CacheEntry(result, System.currentTimeMillis() + ttl)
            while (cache.size > CACHE_MAX) {
                val first = cache.entries.iterator().next()
                cache.remove(first.key)
            }
        }
        result
    }

    private fun fetch(artist: String, title: String): LyricsResult {
        val url = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("artist_name", artist)
            .addQueryParameter("track_name", title)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "PartyPlayer/${BuildConfig.VERSION_NAME}")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            when (response.code) {
                404 -> return LyricsResult.Missing
                in 200..299 -> {
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) return LyricsResult.Missing
                    val parsed = json.decodeFromString(LrclibTrack.serializer(), body)
                    val plain = parsed.plainLyrics?.trim().orEmpty()
                    return if (plain.isNotBlank()) LyricsResult.Found(plain) else LyricsResult.Missing
                }
                else -> return LyricsResult.Error("LRClib HTTP ${response.code}")
            }
        }
    }

    private data class CacheEntry(val result: LyricsResult, val expiresAt: Long)

    @Serializable
    private data class LrclibTrack(
        @SerialName("plainLyrics") val plainLyrics: String? = null,
    )

    companion object {
        private const val TAG = "LyricsClient"
        private const val CACHE_MAX = 64
        private const val HIT_TTL_MS = 24L * 60 * 60 * 1000
        private const val MISS_TTL_MS = 30L * 60 * 1000

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }
}
