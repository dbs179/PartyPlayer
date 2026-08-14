package com.swinefeld.partyplayer.queue.genres

import kotlinx.coroutines.delay

data class DiscoverySeed(val artist: String, val name: String)

data class DiscoveredTrack(
    val uri: String,
    val id: String,
    val name: String,
    val artist: String,
    val year: Int? = null,
    val explicit: Boolean = false,
)

/**
 * "Songs Like" discovery via Last.fm → Spotify resolve.
 * Simplified port of PartyQueue `src/similar.js` (no genre-lane / closing-time).
 */
class DiscoverService(
    private val lastFm: LastFmClient,
    private val genreCache: GenreCache,
    private val findTrack: suspend (artist: String, title: String) -> DiscoveredTrack?,
) {
    fun isAvailable(): Boolean = lastFm.hasKey()

    suspend fun getSimilarUris(
        seeds: List<DiscoverySeed>,
        count: Int,
        excludeIds: Set<String>,
        enabledGenres: Set<String>?,
        lastArtist: String? = null,
        discoveryArtistCap: Int = 1,
        artistCap: Int = Int.MAX_VALUE,
        artistSeedCounts: Map<String, Int> = emptyMap(),
        blockedArtists: Set<String>? = null,
        preferLane: String? = null,
        decadeId: String? = null,
        filterExplicit: Boolean = false,
    ): List<DiscoveredTrack> {
        if (!lastFm.hasKey() || count <= 0 || seeds.isEmpty()) return emptyList()

        val enabled = enabledGenres?.takeIf { it.isNotEmpty() }
        val exclude = excludeIds.toHashSet()
        val artistCount = HashMap<String, Int>()
        for ((artist, n) in artistSeedCounts) {
            val a = GenreBuckets.primaryArtist(artist)
            if (a.isNotEmpty() && n > 0) artistCount[a] = (artistCount[a] ?: 0) + n
        }
        val discArtistCount = HashMap<String, Int>()
        val chosen = ArrayList<DiscoveredTrack>()
        val chosenIds = HashSet<String>()
        var prevArtist = lastArtist?.let { GenreBuckets.primaryArtist(it) }?.ifEmpty { null }

        val seedQueue = seeds.shuffled().take(maxOf(count * 4, 12))
        var findTrackCalls = 0

        for (seed in seedQueue) {
            if (chosen.size >= count) break
            if (findTrackCalls >= MAX_FIND_TRACK_CALLS) break
            if (seed.artist.isBlank() || seed.name.isBlank()) continue

            delay(REQ_GAP_MS)
            var candidates = lastFm.similarTracks(seed.artist, seed.name)
            if (candidates.isEmpty()) {
                delay(REQ_GAP_MS)
                candidates = similarArtistTracksFor(seed)
            }
            candidates = candidates.sortedByDescending { it.match }

            if (prevArtist != null) {
                val different = candidates.filter {
                    GenreBuckets.primaryArtist(it.artist) != prevArtist
                }
                val same = candidates.filter {
                    GenreBuckets.primaryArtist(it.artist) == prevArtist
                }
                if (different.isNotEmpty()) candidates = different + same
            }

            for (c in candidates) {
                if (chosen.size >= count) break
                if (findTrackCalls >= MAX_FIND_TRACK_CALLS) break
                findTrackCalls++
                    val found = findTrack(c.artist, c.name) ?: continue
                if (found.id in exclude || found.id in chosenIds) continue
                if (filterExplicit && found.explicit) continue
                if (!DecadePacks.yearFits(found.year, DecadePacks.pack(decadeId))) continue

                val artist = GenreBuckets.primaryArtist(found.artist)
                if (blockedArtists != null && artist.isNotEmpty() && artist in blockedArtists) continue
                if (artist.isNotEmpty() && (artistCount[artist] ?: 0) >= artistCap) continue
                if (artist.isNotEmpty() && (discArtistCount[artist] ?: 0) >= discoveryArtistCap) continue

                val primary = found.artist.split(",").first().trim()
                var buckets = genreCache.bucketsForArtist(primary)
                if (buckets.isEmpty()) buckets = listOf("other")
                if (enabled != null && buckets.none { it in enabled }) continue
                if (!preferLane.isNullOrBlank()) {
                    if (!GenreFlow.fitsExactLane(buckets, preferLane)) continue
                }

                chosen.add(found)
                chosenIds.add(found.id)
                if (artist.isNotEmpty()) {
                    discArtistCount[artist] = (discArtistCount[artist] ?: 0) + 1
                    artistCount[artist] = (artistCount[artist] ?: 0) + 1
                    prevArtist = artist
                }
            }
        }
        return chosen
    }

    private suspend fun similarArtistTracksFor(seed: DiscoverySeed): List<SimilarCandidate> {
        val artists = lastFm.similarArtists(seed.artist)
        val candidates = ArrayList<SimilarCandidate>()
        for (a in artists.take(5)) {
            delay(REQ_GAP_MS)
            val tracks = lastFm.artistTopTracks(a.artist, limit = 3)
            for (t in tracks) {
                candidates.add(SimilarCandidate(a.artist, t, a.match))
            }
            if (candidates.size >= 12) break
        }
        return candidates
    }

    companion object {
        private const val REQ_GAP_MS = 250L
        private const val MAX_FIND_TRACK_CALLS = 20
    }
}
