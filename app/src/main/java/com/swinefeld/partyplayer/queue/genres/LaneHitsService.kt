package com.swinefeld.partyplayer.queue.genres

import android.content.Context
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

data class LaneSource(
    val id: String,
    val lastfmTags: List<String>,
    val searchTerms: List<String>,
)

/**
 * Exact-lane Spotify top-ups when the playlist pool is thin for the active lane.
 * Port of PartyQueue `src/lane-hits.js`.
 */
class LaneHitsService(
    context: Context,
    private val lastFm: LastFmClient,
    private val genreCache: GenreCache,
    private val findTrack: suspend (artist: String, title: String) -> DiscoveredTrack?,
    private val searchGenre: suspend (query: String, limit: Int, offset: Int) -> List<DiscoveredTrack>,
) {
    private val file = File(context.filesDir, "lane-pool-cache.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private var cache: MutableMap<String, LaneCacheEntry> = loadCache()

    fun isAvailable(): Boolean = lastFm.hasKey()

    suspend fun getLaneHits(
        lane: String?,
        count: Int,
        excludeIds: Set<String>,
        enabledGenres: Set<String>?,
        artistCap: Int = Int.MAX_VALUE,
        artistSeedCounts: Map<String, Int> = emptyMap(),
        blockedArtists: Set<String>? = null,
        lastArtist: String? = null,
        laneArtistCap: Int = 1,
        decadeId: String? = null,
        filterExplicit: Boolean = false,
    ): List<DiscoveredTrack> {
        val source = laneSource(lane) ?: return emptyList()
        if (count <= 0) return emptyList()

        val enabled = enabledGenres?.takeIf { it.isNotEmpty() }
        val exclude = excludeIds.toHashSet()
        val artistCount = HashMap<String, Int>()
        for ((artist, n) in artistSeedCounts) {
            val a = GenreBuckets.primaryArtist(artist)
            if (a.isNotEmpty() && n > 0) artistCount[a] = (artistCount[a] ?: 0) + n
        }
        val batchArtistCount = HashMap<String, Int>()
        val chosen = ArrayList<DiscoveredTrack>()
        val chosenIds = HashSet<String>()
        var prevArtist = lastArtist?.let { GenreBuckets.primaryArtist(it) }?.ifEmpty { null }

        fun acceptable(found: DiscoveredTrack): Boolean {
            if (found.id in exclude || found.id in chosenIds) return false
            if (filterExplicit && found.explicit) return false
            if (!DecadePacks.yearFits(found.year, DecadePacks.pack(decadeId))) return false
            val artist = GenreBuckets.primaryArtist(found.artist)
            if (blockedArtists != null && artist.isNotEmpty() && artist in blockedArtists) return false
            if (prevArtist != null && artist == prevArtist && chosen.size + 1 >= count) return false
            if (artist.isNotEmpty() && (artistCount[artist] ?: 0) >= artistCap) return false
            if (artist.isNotEmpty() && (batchArtistCount[artist] ?: 0) >= laneArtistCap) return false
            return true
        }

        fun passesBuckets(artist: String): Boolean {
            var buckets = genreCache.bucketsForArtistSync(artist.split(",").first().trim())
            if (buckets.isEmpty()) buckets = listOf("other")
            if (!GenreFlow.fitsExactLane(buckets, source.id)) return false
            if (enabled != null && buckets.none { it in enabled }) return false
            return true
        }

        fun accept(found: DiscoveredTrack) {
            chosen.add(found)
            chosenIds.add(found.id)
            val artist = GenreBuckets.primaryArtist(found.artist)
            if (artist.isNotEmpty()) {
                artistCount[artist] = (artistCount[artist] ?: 0) + 1
                batchArtistCount[artist] = (batchArtistCount[artist] ?: 0) + 1
                prevArtist = artist
            }
        }

        try {
            val candidates = getLaneCandidates(source.id).shuffled()
            var resolveCalls = 0
            for (c in candidates) {
                if (chosen.size >= count) break
                if (resolveCalls >= MAX_RESOLVE_CALLS) break
                resolveCalls++
                val found = findTrack(c.artist, c.name) ?: continue
                if (!acceptable(found)) continue
                if (!passesBuckets(found.artist)) continue
                accept(found)
            }

            if (chosen.size < count) {
                for (term in source.searchTerms) {
                    if (chosen.size >= count) break
                    for (offset in FALLBACK_OFFSETS) {
                        if (chosen.size >= count) break
                        val items = runCatching {
                            searchGenre("genre:$term", 50, offset).ifEmpty {
                                searchGenre(term, 50, offset)
                            }
                        }.getOrDefault(emptyList())
                        if (items.isEmpty()) break
                        for (found in items.shuffled()) {
                            if (chosen.size >= count) break
                            if (!acceptable(found)) continue
                            if (!passesBuckets(found.artist)) continue
                            accept(found)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "lane hits failed: ${e.message}")
        }
        return chosen
    }

    private suspend fun getLaneCandidates(laneId: String): List<SimilarCandidate> {
        if (!lastFm.hasKey()) return emptyList()
        val source = laneSource(laneId) ?: return emptyList()
        val hit = cache[source.id]
        if (
            hit != null &&
            System.currentTimeMillis() - hit.at < CACHE_TTL_MS &&
            hit.candidates.isNotEmpty()
        ) {
            return hit.candidates.map { SimilarCandidate(it.artist, it.name, 0.0) }
        }
        val seen = HashSet<String>()
        val out = ArrayList<SimilarCandidate>()
        for (tag in source.lastfmTags) {
            for (page in 1..2) {
                if (out.size >= MAX_CANDIDATES) break
                delay(REQ_GAP_MS)
                val rows = runCatching { lastFm.tagTopTracks(tag, limit = 100, page = page) }
                    .getOrDefault(emptyList())
                if (rows.isEmpty()) break
                for (r in rows) {
                    val key = "${r.artist.lowercase()}|||${r.name.lowercase()}"
                    if (!seen.add(key)) continue
                    out.add(r)
                    if (out.size >= MAX_CANDIDATES) break
                }
            }
        }
        if (out.isNotEmpty()) {
            cache[source.id] = LaneCacheEntry(
                at = System.currentTimeMillis(),
                candidates = out.map { LaneCandidateDto(it.artist, it.name) },
            )
            persistCache()
        }
        return out
    }

    private fun loadCache(): MutableMap<String, LaneCacheEntry> {
        return try {
            if (!file.exists()) return mutableMapOf()
            json.decodeFromString<Map<String, LaneCacheEntry>>(file.readText()).toMutableMap()
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    private fun persistCache() {
        try {
            file.writeText(json.encodeToString(cache))
        } catch (e: Exception) {
            Log.w(TAG, "cache save failed: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "LaneHits"
        private const val CACHE_TTL_MS = 24L * 60 * 60 * 1000
        private const val MAX_CANDIDATES = 300
        private const val MAX_RESOLVE_CALLS = 24
        private const val REQ_GAP_MS = 250L
        private val FALLBACK_OFFSETS = listOf(0, 50, 100)

        val LANE_SOURCES: Map<String, LaneSource> = mapOf(
            "rock" to LaneSource("rock", listOf("rock", "classic rock"), listOf("rock")),
            "metal" to LaneSource("metal", listOf("metal", "heavy metal"), listOf("metal")),
            "country" to LaneSource("country", listOf("country"), listOf("country")),
            "hiphop" to LaneSource("hiphop", listOf("hip-hop", "rap", "hip hop"), listOf("hip hop", "rap")),
            "electronic" to LaneSource("electronic", listOf("electronic", "edm", "house"), listOf("electronic", "edm")),
            "pop" to LaneSource("pop", listOf("pop", "pop rock"), listOf("pop")),
            "folk" to LaneSource("folk", listOf("folk", "indie folk"), listOf("folk")),
            "punk" to LaneSource("punk", listOf("punk", "punk rock"), listOf("punk")),
            "soul" to LaneSource("soul", listOf("soul", "funk", "rnb", "r&b"), listOf("soul", "funk", "r&b")),
            "jazz" to LaneSource("jazz", listOf("jazz"), listOf("jazz")),
            "blues" to LaneSource("blues", listOf("blues"), listOf("blues")),
            "classical" to LaneSource("classical", listOf("classical"), listOf("classical")),
            "soundtrack" to LaneSource("soundtrack", listOf("soundtrack", "score"), listOf("soundtrack")),
            "oldies" to LaneSource("oldies", listOf("oldies", "classic rock"), listOf("oldies")),
            "kids" to LaneSource("kids", listOf("children's music", "kids"), listOf("kids")),
        )

        fun laneSource(lane: String?): LaneSource? {
            val id = lane?.trim()?.lowercase().orEmpty()
            return LANE_SOURCES[id]
        }
    }
}

@Serializable
private data class LaneCacheEntry(
    val at: Long = 0L,
    val candidates: List<LaneCandidateDto> = emptyList(),
)

@Serializable
private data class LaneCandidateDto(val artist: String = "", val name: String = "")
