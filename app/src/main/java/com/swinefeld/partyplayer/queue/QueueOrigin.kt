package com.swinefeld.partyplayer.queue

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** How a track entered the Spotify queue via PartyPlayer. */
enum class TrackOrigin {
    /** Picked from the selected Spotify playlists (Random / Never-Ending filler). */
    Playlist,
    /** Last.fm Discover / lane chart fill outside the playlist pool. */
    Random,
}

@Serializable
private data class OriginEntry(val id: String, val source: String)

/**
 * Remembers where each PartyPlayer-added track came from so Now Playing can
 * show "From: Playlist" vs "From: Random". Bounded JSON store (PartyQueue-style).
 */
class QueueOrigin(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    fun mark(ids: Collection<String>, origin: TrackOrigin) {
        val clean = ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return
        synchronized(lock) {
            val map = load().toMutableMap()
            for (id in clean) map[id] = origin
            trim(map)
            save(map)
        }
    }

    fun originOf(id: String?): TrackOrigin? {
        if (id.isNullOrBlank()) return null
        return synchronized(lock) { load()[id] }
    }

    fun labelOf(id: String?): String? = when (originOf(id)) {
        TrackOrigin.Playlist -> "Playlist"
        TrackOrigin.Random -> "Random"
        null -> null
    }

    private fun trim(map: MutableMap<String, TrackOrigin>) {
        if (map.size <= MAX) return
        val overflow = map.size - MAX
        val keys = map.keys.toList()
        repeat(overflow) { i -> map.remove(keys[i]) }
    }

    private fun load(): Map<String, TrackOrigin> {
        val raw = prefs.getString(KEY, null) ?: return emptyMap()
        return try {
            json.decodeFromString<List<OriginEntry>>(raw)
                .mapNotNull { e ->
                    val origin = when (e.source) {
                        "playlist", "filler" -> TrackOrigin.Playlist
                        "random", "discovered", "lane" -> TrackOrigin.Random
                        else -> null
                    }
                    if (e.id.isBlank() || origin == null) null else e.id to origin
                }
                .toMap()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun save(map: Map<String, TrackOrigin>) {
        val rows = map.map { (id, origin) ->
            OriginEntry(
                id = id,
                source = when (origin) {
                    TrackOrigin.Playlist -> "playlist"
                    TrackOrigin.Random -> "random"
                },
            )
        }
        prefs.edit().putString(KEY, json.encodeToString(rows)).apply()
    }

    companion object {
        private const val PREFS = "queue_origin"
        private const val KEY = "entries"
        private const val MAX = 1000
    }
}
