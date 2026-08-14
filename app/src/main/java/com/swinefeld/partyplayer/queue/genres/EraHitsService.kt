package com.swinefeld.partyplayer.queue.genres

import android.content.Context
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Decade-chart top-ups when the playlist pool is thin for the active era.
 * Port of PartyQueue `src/moods.js` getMoodHits.
 */
class EraHitsService(
    context: Context,
    private val lastFm: LastFmClient,
    private val genreCache: GenreCache,
    private val findTrack: suspend (artist: String, title: String) -> DiscoveredTrack?,
    private val searchTracks: suspend (query: String, limit: Int, offset: Int) -> List<DiscoveredTrack>,
) {
    private val file = File(context.filesDir, "era-pool-cache.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private var cache: MutableMap<String, EraCacheEntry> = loadCache()

    fun isAvailable(): Boolean = lastFm.hasKey()

    suspend fun getEraHits(
        decadeId: String?,
        count: Int,
        excludeIds: Set<String>,
        enabledGenres: Set<String>?,
        artistCap: Int = Int.MAX_VALUE,
        artistSeedCounts: Map<String, Int> = emptyMap(),
        blockedArtists: Set<String>? = null,
        lastArtist: String? = null,
        preferLane: String? = null,
        filterExplicit: Boolean = false,
        eraArtistCap: Int = 1,
    ): List<DiscoveredTrack> {
        val pack = DecadePacks.pack(decadeId) ?: return emptyList()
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
            if (!DecadePacks.yearFits(found.year, pack) && found.year != null) return false
            val artist = GenreBuckets.primaryArtist(found.artist)
            if (blockedArtists != null && artist.isNotEmpty() && artist in blockedArtists) return false
            if (prevArtist != null && artist == prevArtist && chosen.size + 1 >= count) return false
            if (artist.isNotEmpty() && (artistCount[artist] ?: 0) >= artistCap) return false
            if (artist.isNotEmpty() && (batchArtistCount[artist] ?: 0) >= eraArtistCap) return false
            return true
        }

        fun passesBuckets(artist: String): Boolean {
            var buckets = genreCache.bucketsForArtistSync(artist.split(",").first().trim())
            if (buckets.isEmpty()) buckets = listOf("other")
            if (!preferLane.isNullOrBlank() && !GenreFlow.fitsExactLane(buckets, preferLane)) return false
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
            val candidates = getEraCandidates(pack.id).shuffled()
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
                val q = DecadePacks.searchYearQuery(pack)
                for (offset in FALLBACK_OFFSETS) {
                    if (chosen.size >= count) break
                    val items = runCatching { searchTracks(q, 50, offset) }.getOrDefault(emptyList())
                    if (items.isEmpty()) break
                    for (found in items.shuffled()) {
                        if (chosen.size >= count) break
                        if (!acceptable(found)) continue
                        if (!passesBuckets(found.artist)) continue
                        accept(found)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "era hits failed: ${e.message}")
        }
        return chosen
    }

    private suspend fun getEraCandidates(decadeId: String): List<SimilarCandidate> {
        if (!lastFm.hasKey()) return emptyList()
        val pack = DecadePacks.pack(decadeId) ?: return emptyList()
        val hit = cache[pack.id]
        if (
            hit != null &&
            System.currentTimeMillis() - hit.at < CACHE_TTL_MS &&
            hit.candidates.isNotEmpty()
        ) {
            return hit.candidates.map { SimilarCandidate(it.artist, it.name, 0.0) }
        }
        val seen = HashSet<String>()
        val out = ArrayList<SimilarCandidate>()
        for (tag in pack.lastfmTags) {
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
            cache[pack.id] = EraCacheEntry(
                at = System.currentTimeMillis(),
                candidates = out.map { EraCandidateDto(it.artist, it.name) },
            )
            persistCache()
        }
        return out
    }

    private fun loadCache(): MutableMap<String, EraCacheEntry> {
        return try {
            if (!file.exists()) return mutableMapOf()
            json.decodeFromString<Map<String, EraCacheEntry>>(file.readText()).toMutableMap()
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
        private const val TAG = "EraHits"
        private const val CACHE_TTL_MS = 24L * 60 * 60 * 1000
        private const val MAX_CANDIDATES = 300
        private const val MAX_RESOLVE_CALLS = 20
        private const val REQ_GAP_MS = 250L
        private val FALLBACK_OFFSETS = listOf(0, 50, 100, 150)
    }
}

@Serializable
private data class EraCacheEntry(
    val at: Long = 0L,
    val candidates: List<EraCandidateDto> = emptyList(),
)

@Serializable
private data class EraCandidateDto(val artist: String = "", val name: String = "")
