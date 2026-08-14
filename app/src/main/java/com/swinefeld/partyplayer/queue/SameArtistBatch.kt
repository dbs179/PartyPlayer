package com.swinefeld.partyplayer.queue

import com.swinefeld.partyplayer.queue.genres.GenreBuckets
import java.util.concurrent.atomic.AtomicInteger

data class PoolArtist(
    val key: String,
    val name: String,
    val trackCount: Int,
)

/**
 * Same-artist showcase batches for Random / Never-Ending.
 * Port of PartyQueue `same-artist-batch.js` + `sampler.allowSameArtistBatch`.
 */
object SameArtistBatch {

    private val setsSinceLast = AtomicInteger(0)

    fun setsSinceLast(): Int = setsSinceLast.get()

    fun allow(
        enabled: Boolean,
        everyN: Int,
        setsSince: Int = setsSinceLast.get(),
    ): Boolean {
        if (!enabled) return false
        val every = everyN.coerceAtLeast(1)
        return setsSince.coerceAtLeast(0) >= every
    }

    fun noteSetBuilt(wasShowcase: Boolean) {
        if (wasShowcase) setsSinceLast.set(0)
        else setsSinceLast.incrementAndGet()
    }

    fun resetCounters() {
        setsSinceLast.set(0)
    }

    fun listPoolArtists(playlists: List<PlaylistPool>): List<PoolArtist> {
        val map = LinkedHashMap<String, PoolArtist>()
        for (pl in playlists) {
            for (t in pl.tracks) {
                val raw = t.artist.trim()
                val key = GenreBuckets.primaryArtist(raw)
                if (key.isEmpty()) continue
                val display = raw.split(",").firstOrNull()?.trim().orEmpty().ifBlank { key }
                val prev = map[key]
                if (prev != null) {
                    map[key] = prev.copy(
                        trackCount = prev.trackCount + 1,
                        name = if (display.length > prev.name.length) display else prev.name,
                    )
                } else {
                    map[key] = PoolArtist(key = key, name = display, trackCount = 1)
                }
            }
        }
        return map.values.sortedBy { it.name.lowercase() }
    }

    fun filterPlaylistsByPrimaryArtist(
        playlists: List<PlaylistPool>,
        artistKey: String,
    ): List<PlaylistPool> {
        val want = GenreBuckets.primaryArtist(artistKey)
        if (want.isEmpty()) return emptyList()
        return playlists.mapNotNull { pl ->
            val tracks = pl.tracks.filter { GenreBuckets.primaryArtist(it.artist) == want }
            if (tracks.isEmpty()) null else pl.copy(tracks = tracks)
        }
    }

    /**
     * Pick a surprise showcase artist from the pool (enough tracks preferred).
     */
    fun pickShowcaseArtistFromPlaylists(
        playlists: List<PlaylistPool>,
        minTracks: Int = 2,
        excludeKeys: Collection<String> = emptyList(),
    ): PoolArtist? {
        val min = minTracks.coerceAtLeast(1)
        val exclude = excludeKeys.map { GenreBuckets.primaryArtist(it) }.filter { it.isNotEmpty() }.toSet()
        val artists = listPoolArtists(playlists)
        val preferred = artists.filter { it.trackCount >= min && it.key !in exclude }
        val pool = preferred.ifEmpty { artists.filter { it.key !in exclude } }
        if (pool.isEmpty()) return null
        return pool.random()
    }
}
