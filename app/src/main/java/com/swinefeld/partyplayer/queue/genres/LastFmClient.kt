package com.swinefeld.partyplayer.queue.genres

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class SimilarCandidate(val artist: String, val name: String, val match: Double)

/**
 * Thin Last.fm Web API client (no auth beyond the public API key).
 * Port of the fetch helpers in PartyQueue `genres.js` / `similar.js` / `lastfm.js`.
 */
class LastFmClient(
    private val apiKeyProvider: () -> String,
    private val client: OkHttpClient = defaultClient(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun hasKey(): Boolean = apiKeyProvider().isNotBlank()

    suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        val key = apiKeyProvider()
        if (key.isBlank()) return@withContext Result.failure(IllegalStateException("Set a Last.fm API key first."))
        try {
            val body = get(
                mapOf(
                    "method" to "chart.getTopArtists",
                    "limit" to "1",
                ),
                key,
            ) ?: return@withContext Result.failure(IllegalStateException("Last.fm returned an empty response."))
            val err = body["error"]
            if (err != null) {
                val msg = body["message"]?.jsonPrimitive?.contentOrNull ?: "Last.fm error"
                return@withContext Result.failure(IllegalStateException(msg))
            }
            Result.success("Last.fm API key works")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun artistTopTags(artist: String): List<LastFmTag> = withContext(Dispatchers.IO) {
        val key = apiKeyProvider()
        if (key.isBlank() || artist.isBlank()) return@withContext emptyList()
        val body = get(
            mapOf(
                "method" to "artist.gettoptags",
                "artist" to artist,
            ),
            key,
        ) ?: return@withContext emptyList()
        val tags = body["toptags"]?.jsonObject?.get("tag")?.jsonArray ?: return@withContext emptyList()
        // Store extra raw tags so mapping bumps can remap without another fetch.
        tags.take(GenreBuckets.RAW_TAG_STORE).mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val count = obj["count"]?.jsonPrimitive?.intOrNull
                ?: obj["count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            LastFmTag(name, count)
        }
    }

    suspend fun similarTracks(artist: String, track: String, limit: Int = 30): List<SimilarCandidate> =
        withContext(Dispatchers.IO) {
            val key = apiKeyProvider()
            if (key.isBlank() || artist.isBlank() || track.isBlank()) return@withContext emptyList()
            val body = get(
                mapOf(
                    "method" to "track.getsimilar",
                    "artist" to artist,
                    "track" to track,
                    "limit" to limit.toString(),
                ),
                key,
            ) ?: return@withContext emptyList()
            val tracks = body["similartracks"]?.jsonObject?.get("track")?.jsonArray
                ?: return@withContext emptyList()
            tracks.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val a = obj["artist"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                val match = obj["match"]?.jsonPrimitive?.doubleOrNull
                    ?: obj["match"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                    ?: 0.0
                if (match < MIN_MATCH) return@mapNotNull null
                SimilarCandidate(a, name, match)
            }
        }

    suspend fun similarArtists(artist: String, limit: Int = 12): List<SimilarCandidate> =
        withContext(Dispatchers.IO) {
            val key = apiKeyProvider()
            if (key.isBlank() || artist.isBlank()) return@withContext emptyList()
            val body = get(
                mapOf(
                    "method" to "artist.getsimilar",
                    "artist" to artist,
                    "limit" to limit.toString(),
                ),
                key,
            ) ?: return@withContext emptyList()
            val artists = body["similarartists"]?.jsonObject?.get("artist")?.jsonArray
                ?: return@withContext emptyList()
            artists.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val match = obj["match"]?.jsonPrimitive?.doubleOrNull
                    ?: obj["match"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                    ?: 0.0
                SimilarCandidate(name, "", match)
            }
        }

    suspend fun artistTopTracks(artist: String, limit: Int = 3): List<String> =
        withContext(Dispatchers.IO) {
            val key = apiKeyProvider()
            if (key.isBlank() || artist.isBlank()) return@withContext emptyList()
            val body = get(
                mapOf(
                    "method" to "artist.gettoptracks",
                    "artist" to artist,
                    "limit" to limit.toString(),
                ),
                key,
            ) ?: return@withContext emptyList()
            val tracks = body["toptracks"]?.jsonObject?.get("track")?.jsonArray
                ?: return@withContext emptyList()
            tracks.mapNotNull { el ->
                (el as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull
            }
        }

    /** Tag chart hits for lane top-ups (`tag.gettoptracks`). */
    suspend fun tagTopTracks(tag: String, limit: Int = 100, page: Int = 1): List<SimilarCandidate> =
        withContext(Dispatchers.IO) {
            val key = apiKeyProvider()
            if (key.isBlank() || tag.isBlank()) return@withContext emptyList()
            val body = get(
                mapOf(
                    "method" to "tag.gettoptracks",
                    "tag" to tag,
                    "limit" to limit.toString(),
                    "page" to page.toString(),
                ),
                key,
            ) ?: return@withContext emptyList()
            val tracks = body["tracks"]?.jsonObject?.get("track")?.jsonArray
                ?: return@withContext emptyList()
            tracks.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val a = obj["artist"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                SimilarCandidate(a, name, 0.0)
            }
        }

    private fun get(params: Map<String, String>, key: String): JsonObject? {
        val q = buildString {
            append("api_key=").append(urlEncode(key))
            append("&autocorrect=1&format=json")
            for ((k, v) in params) {
                append('&').append(urlEncode(k)).append('=').append(urlEncode(v))
            }
        }
        val request = Request.Builder()
            .url("$BASE_URL?$q")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val text = response.body?.string() ?: return null
            val el: JsonElement = json.parseToJsonElement(text)
            return el as? JsonObject
        }
    }

    private fun urlEncode(s: String): String =
        java.net.URLEncoder.encode(s, Charsets.UTF_8.name())

    companion object {
        private const val BASE_URL = "https://ws.audioscrobbler.com/2.0/"
        private const val MIN_MATCH = 0.1

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }
}
