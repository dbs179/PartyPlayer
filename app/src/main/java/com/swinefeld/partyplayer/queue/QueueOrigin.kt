package com.swinefeld.partyplayer.queue

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** How a track entered the Spotify queue via PartyPlayer. */
enum class TrackOrigin {
    Playlist,
    Discover,
    Lane,
    Era,
}

data class OriginInfo(
    val origin: TrackOrigin,
    val year: Int? = null,
    val decadeId: String? = null,
) {
    val label: String
        get() = when (origin) {
            TrackOrigin.Playlist -> "Playlist"
            TrackOrigin.Discover -> "Discover"
            TrackOrigin.Lane -> "Lane hit"
            TrackOrigin.Era -> "Era hit"
        }
}

@Serializable
private data class OriginEntry(
    val id: String,
    val source: String,
    val year: Int? = null,
    val decadeId: String? = null,
)

/**
 * Remembers where each PartyPlayer-added track came from so Listen / Queue
 * can show Playlist vs Discover / Lane / Era. Bounded JSON store.
 */
class QueueOrigin(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    fun mark(
        ids: Collection<String>,
        origin: TrackOrigin,
        year: Int? = null,
        decadeId: String? = null,
    ) {
        val clean = ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return
        synchronized(lock) {
            val map = load().toMutableMap()
            for (id in clean) map[id] = OriginInfo(origin, year, decadeId)
            trim(map)
            save(map)
        }
    }

    fun infoOf(id: String?): OriginInfo? {
        if (id.isNullOrBlank()) return null
        return synchronized(lock) { load()[id] }
    }

    fun originOf(id: String?): TrackOrigin? = infoOf(id)?.origin

    fun labelOf(id: String?): String? = infoOf(id)?.label

    private fun trim(map: MutableMap<String, OriginInfo>) {
        if (map.size <= MAX) return
        val overflow = map.size - MAX
        val keys = map.keys.toList()
        repeat(overflow) { i -> map.remove(keys[i]) }
    }

    private fun load(): Map<String, OriginInfo> {
        val raw = prefs.getString(KEY, null) ?: return emptyMap()
        return try {
            json.decodeFromString<List<OriginEntry>>(raw)
                .mapNotNull { e ->
                    val origin = when (e.source) {
                        "playlist", "filler" -> TrackOrigin.Playlist
                        "discover", "discovered" -> TrackOrigin.Discover
                        "lane" -> TrackOrigin.Lane
                        "era" -> TrackOrigin.Era
                        "random" -> TrackOrigin.Discover
                        else -> null
                    }
                    if (e.id.isBlank() || origin == null) null
                    else e.id to OriginInfo(origin, e.year, e.decadeId)
                }
                .toMap()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun save(map: Map<String, OriginInfo>) {
        val rows = map.map { (id, info) ->
            OriginEntry(
                id = id,
                source = when (info.origin) {
                    TrackOrigin.Playlist -> "playlist"
                    TrackOrigin.Discover -> "discover"
                    TrackOrigin.Lane -> "lane"
                    TrackOrigin.Era -> "era"
                },
                year = info.year,
                decadeId = info.decadeId,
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
