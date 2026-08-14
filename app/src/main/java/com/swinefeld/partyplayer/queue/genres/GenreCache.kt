package com.swinefeld.partyplayer.queue.genres

import android.content.Context
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class GenreCacheEntry(
    val buckets: List<String> = emptyList(),
    val tags: List<LastFmTagDto> = emptyList(),
    val at: Long = 0L,
    val v: Int = 1,
)

@Serializable
data class LastFmTagDto(val name: String = "", val count: Int? = null)

/**
 * Disk-backed artist → genre-bucket cache + throttled Last.fm warm.
 * Port of PartyQueue `src/genres.js` cache / warm / match helpers.
 */
class GenreCache(
    context: Context,
    private val lastFm: LastFmClient,
) {
    private val file = File(context.filesDir, "genre-cache.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val mutex = Mutex()
    private var cache: MutableMap<String, GenreCacheEntry> = loadFromDisk()
    private var warming = false
    @Volatile private var dirty = false

    init {
        val n = remapInPlace()
        if (n > 0) {
            Log.i(TAG, "remapped $n artist(s) to top-${GenreBuckets.TOP_TAGS} tags from stored Last.fm tags")
            persistLocked()
        }
    }

    fun isEnabled(): Boolean = lastFm.hasKey()

    /** Sync cache lookup; remaps from stored tags when mapping version bumped. */
    fun bucketsForArtistSync(artist: String?): List<String> {
        val key = GenreBuckets.normName(artist)
        if (key.isEmpty()) return emptyList()
        val entry = cache[key] ?: return emptyList()
        if (entry.tags.isNotEmpty() && entry.v < GenreBuckets.MAPPING_VERSION) {
            val remapped = GenreBuckets.tagsToBuckets(
                entry.tags.map { LastFmTag(it.name, it.count) },
            )
            cache[key] = entry.copy(buckets = remapped, v = GenreBuckets.MAPPING_VERSION)
            dirty = true
            return remapped
        }
        return entry.buckets
    }

    fun artistMatchesGenres(artist: String?, enabled: Set<String>): Boolean {
        var buckets = bucketsForArtistSync(artist)
        if (buckets.isEmpty()) buckets = listOf("other")
        return buckets.any { it in enabled }
    }

    /**
     * Whether an artist should be (re)fetched from Last.fm.
     * Outdated rows that still have tags remap locally (no fetch).
     */
    private fun needsFetch(name: String): Boolean {
        val entry = cache[GenreBuckets.normName(name)] ?: return true
        if (entry.v >= GenreBuckets.MAPPING_VERSION) return false
        // Legacy bucket-only rows / empty tags → refetch so top-2 can apply.
        return entry.tags.isEmpty()
    }

    /** Re-derive buckets from stored tags for outdated cache rows. */
    fun remapInPlace(): Int {
        var n = 0
        for ((key, entry) in cache.toList()) {
            if (entry.tags.isEmpty()) continue
            if (entry.v >= GenreBuckets.MAPPING_VERSION) continue
            val remapped = GenreBuckets.tagsToBuckets(
                entry.tags.map { LastFmTag(it.name, it.count) },
            )
            cache[key] = entry.copy(buckets = remapped, v = GenreBuckets.MAPPING_VERSION)
            dirty = true
            n++
        }
        return n
    }

    suspend fun bucketsForArtist(artist: String?): List<String> {
        val name = (artist ?: "").trim()
        if (name.isEmpty()) return emptyList()
        if (!needsFetch(name)) return bucketsForArtistSync(name)
        if (!lastFm.hasKey()) return emptyList()
        return resolveArtist(name)
    }

    private suspend fun resolveArtist(artist: String): List<String> = mutex.withLock {
        val name = artist.trim()
        if (name.isEmpty()) return emptyList()
        if (!needsFetch(name)) return bucketsForArtistSync(name)

        var buckets = emptyList<String>()
        var tags = emptyList<LastFmTagDto>()
        try {
            val fetched = lastFm.artistTopTags(name)
            tags = fetched.map { LastFmTagDto(it.name, it.count) }
            buckets = GenreBuckets.tagsToBuckets(fetched)
        } catch (e: Exception) {
            Log.w(TAG, "lookup failed for \"$name\": ${e.message}")
        }
        cache[GenreBuckets.normName(name)] = GenreCacheEntry(
            buckets = buckets,
            tags = tags,
            at = System.currentTimeMillis(),
            v = GenreBuckets.MAPPING_VERSION,
        )
        dirty = true
        persistLocked()
        return buckets
    }

    /**
     * Resolve uncached artists from [artistNames], throttled. Safe to call
     * repeatedly; skips already-cached names.
     */
    suspend fun warmArtists(artistNames: Collection<String>) {
        if (!lastFm.hasKey()) return
        if (warming) return
        warming = true
        try {
            val todo = artistNames
                .map { it.trim() }
                .filter { it.isNotEmpty() && needsFetch(it) }
                .distinctBy { GenreBuckets.normName(it) }
            if (todo.isEmpty()) return
            Log.i(TAG, "warming ${todo.size} artist(s) from Last.fm...")
            for (name in todo) {
                resolveArtist(name)
                delay(REQ_GAP_MS)
            }
            Log.i(TAG, "warm complete")
        } finally {
            warming = false
            flush()
        }
    }

    /** Counts unique tracks per bucket in [pools] (by track URI id). */
    fun genreCounts(pools: List<com.swinefeld.partyplayer.queue.PlaylistPool>): Map<String, Int> {
        val counts = GenreBuckets.ALL_IDS.associateWith { 0 }.toMutableMap()
        val seen = HashSet<String>()
        for (pl in pools) {
            for (t in pl.tracks) {
                val id = trackId(t.uri) ?: continue
                if (!seen.add(id)) continue
                var buckets = bucketsForArtistSync(t.artist)
                if (buckets.isEmpty()) buckets = listOf("other")
                for (b in buckets) counts[b] = (counts[b] ?: 0) + 1
            }
        }
        return counts
    }

    /** Unique track count matching [enabledGenres] (null = all). */
    fun eligiblePoolSize(
        pools: List<com.swinefeld.partyplayer.queue.PlaylistPool>,
        enabledGenres: Set<String>?,
        decadeId: String? = null,
        filterExplicit: Boolean = false,
    ): Int {
        val enabled = enabledGenres?.takeIf { it.isNotEmpty() }
        val pack = DecadePacks.pack(decadeId)
        val ids = HashSet<String>()
        for (pl in pools) {
            for (t in pl.tracks) {
                val id = trackId(t.uri) ?: continue
                if (filterExplicit && t.explicit) continue
                if (!DecadePacks.trackFits(t, pack)) continue
                if (enabled != null && !artistMatchesGenres(t.artist, enabled)) continue
                ids.add(id)
            }
        }
        return ids.size
    }

    /**
     * Filter each playlist's tracks to those matching [enabledGenres].
     * null / empty / all-buckets → no filter.
     */
    fun filterPools(
        pools: List<com.swinefeld.partyplayer.queue.PlaylistPool>,
        enabledGenres: Set<String>?,
    ): List<com.swinefeld.partyplayer.queue.PlaylistPool> {
        val enabled = enabledGenres?.takeIf { it.isNotEmpty() && it != GenreBuckets.ALL_IDS }
            ?: return pools
        return pools.mapNotNull { pl ->
            val tracks = pl.tracks.filter { artistMatchesGenres(it.artist, enabled) }
            if (tracks.isEmpty()) null
            else pl.copy(tracks = tracks)
        }
    }

    suspend fun flush() {
        mutex.withLock { persistLocked() }
    }

    private fun persistLocked() {
        if (!dirty) return
        try {
            file.writeText(json.encodeToString(cache))
            dirty = false
        } catch (e: Exception) {
            Log.e(TAG, "cache save failed: ${e.message}")
        }
    }

    private fun loadFromDisk(): MutableMap<String, GenreCacheEntry> {
        return try {
            if (!file.exists()) return mutableMapOf()
            json.decodeFromString<Map<String, GenreCacheEntry>>(file.readText()).toMutableMap()
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    private fun trackId(uri: String?): String? {
        if (uri == null) return null
        return TRACK_ID.find(uri)?.groupValues?.get(1)
    }

    companion object {
        private const val TAG = "GenreCache"
        private const val REQ_GAP_MS = 250L
        private val TRACK_ID = Regex("spotify:track:([A-Za-z0-9]+)")
    }
}
